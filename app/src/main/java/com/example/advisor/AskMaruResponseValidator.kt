package com.example.advisor

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Validates and sanitizes raw Gemini responses against the exact local [AskMaruContextBundle].
 *
 * Enforces:
 * - Safe JSON parsing (strips accidental markdown fences). A reply that isn't complete JSON with a real
 *   headline and summary is refused: raw model output and invented filler are never shown.
 * - Strict item ID allowlist: only IDs present in [AskMaruContextBundle.allowedItemIds] survive,
 *   and displayed names/rarities/badges are ALWAYS hydrated from local verified evidence.
 * - Strengthened numerical evidence validation: gold/silver/copper values, percentages, drop-rate
 *   claims, gold-per-hour rates, and DPS/HPS gains are cross-checked against exact local evidence.
 *   Unsupported claims are counted and flagged with a clear player-facing honesty caveat.
 * - Arbitrary URL stripping (`http://`, `https://`, `www.`, `javascript:`).
 * - Deterministic staleness caveats appended when relevant.
 */
object AskMaruResponseValidator {

    private const val MAX_HEADLINE_CHARS = 110
    private const val MAX_SUMMARY_CHARS = 700
    private const val MAX_REC_TITLE_CHARS = 70
    private const val MAX_REC_DETAIL_CHARS = 240
    private const val MAX_RECOMMENDATIONS = 4
    private const val MAX_ITEM_REFS = 6
    private const val MAX_CAVEATS = 5
    private const val MAX_REFLECTION_CAVEATS = 2
    private const val MAX_DREAM_CHARS = 420
    private const val MAX_FOLLOW_UPS = 3
    private const val MAX_FOLLOW_UP_CHARS = 64

    private val urlRegex = Regex("""(?i)\b(?:https?://|www\.|javascript:)[^\s<>)]+""")
    private val goldCompoundRegex = Regex("""(?i)\b(\d+(?:[.,]\d+)?)\s*g(?:\s*(\d+)\s*s)?(?:\s*(\d+)\s*c)?\b""")
    private val silverOnlyRegex = Regex("""(?i)\b(\d+)\s*s(?:\s*(\d+)\s*c)?\b""")
    private val percentRegex = Regex("""(?i)([+-]?\d+(?:\.\d+)?)\s*%""")
    private val gphRegex = Regex("""(?i)\b\d+(?:\.\d+)?\s*(?:g/h|g/hr|gph|gold\s*(?:per|/)\s*h(?:ou)?r)\b""")
    private val dpsClaimRegex = Regex("""(?i)[+-]?\d+(?:\.\d+)?\s*(?:dps|hps)\b""")
    private val dropClaimRegex = Regex("""(?i)(?:drop\s*rate|drop\s*chance|drops\s*at|\d+(?:\.\d+)?%\s*(?:drop|chance))""")

    /**
     * Strict check for a Campfire reflection. Null means the reply can't be trusted as a whole (not JSON,
     * empty, wrong types, cut short or stopped early), and the caller shows Maru's local notes instead.
     */
    fun validateReflection(
        rawText: String,
        contextBundle: AskMaruContextBundle,
        finishReason: String? = null
    ): ValidatedReflection? {
        if (!finishReason.isNullOrBlank() && !finishReason.equals("STOP", ignoreCase = true)) return null
        val json = parseObject(rawText) ?: return null
        val headline = displayText(json, "headline", MAX_HEADLINE_CHARS) ?: return null
        val summary = displayText(json, "summary", MAX_SUMMARY_CHARS) ?: return null

        val caveats = LinkedHashSet<String>()
        // Our own honesty checks come first: the Campfire shows only the first few caveats.
        val numericAudit = auditNumbers("$headline\n$summary", contextBundle.numberEvidence)
        if (numericAudit.flaggedCount > 0) caveats.add(numericAudit.caveatMessage)
        val caveatArray = json.optJSONArray("caveats") ?: JSONArray()
        for (i in 0 until caveatArray.length()) {
            (caveatArray.opt(i) as? String)
                ?.let { sanitizePlainText(it, 160) }
                ?.takeIf { it.isNotBlank() && !looksStructured(it) }
                ?.let(caveats::add)
        }
        return ValidatedReflection(
            headline = headline,
            summary = summary,
            caveats = caveats.take(MAX_REFLECTION_CAVEATS)
        )
    }

    data class ValidatedReflection(
        val headline: String,
        val summary: String,
        val caveats: List<String>
    )

    /** Strict check for a sleeping dream. Null means malformed, empty, or cut short. */
    fun validateDream(
        rawText: String,
        finishReason: String? = null
    ): String? {
        if (!finishReason.isNullOrBlank() && !finishReason.equals("STOP", ignoreCase = true)) return null
        val json = parseObject(rawText) ?: return null
        return displayText(json, "dream", MAX_DREAM_CHARS)
    }

    /** Like [validateOrNull], but always returns something displayable. Never contains raw model output. */
    fun validate(
        rawText: String,
        contextBundle: AskMaruContextBundle,
        finishReason: String? = null
    ): AskMaruValidatedAnswer =
        validateOrNull(rawText, contextBundle, finishReason) ?: AskMaruValidatedAnswer(
            headline = "Couldn't read that reply",
            summary = "Maru received an incomplete answer and kept it out of your notes rather than guessing.",
            caveats = listOf("Try asking again with a shorter question."),
            isTruncated = finishReason.equals("MAX_TOKENS", ignoreCase = true)
        )

    /** Null when the reply isn't complete JSON with a real headline and summary. */
    fun validateOrNull(
        rawText: String,
        contextBundle: AskMaruContextBundle,
        finishReason: String? = null
    ): AskMaruValidatedAnswer? {
        val isTruncated = finishReason.equals("MAX_TOKENS", ignoreCase = true)
        val json = parseObject(rawText) ?: return null
        val headline = displayText(json, "headline", MAX_HEADLINE_CHARS) ?: return null
        val summary = displayText(json, "summary", MAX_SUMMARY_CHARS) ?: return null

        val hydratedRefs = LinkedHashMap<Int, AskMaruItemRef>()
        fun tryHydrateItem(rawId: Int?): AskMaruItemRef? {
            if (rawId == null || rawId <= 0) return null
            if (rawId !in contextBundle.allowedItemIds) return null
            val evidence = contextBundle.itemEvidenceById[rawId] ?: return null
            return hydratedRefs.getOrPut(rawId) {
                AskMaruItemRef(
                    itemId = evidence.itemId,
                    name = evidence.name,
                    rarity = evidence.rarity,
                    localBadge = evidence.badgeText,
                    isStale = evidence.isStale
                )
            }
        }

        val recommendations = mutableListOf<AskMaruRecommendation>()
        val recArray = json.optJSONArray("recommendations") ?: JSONArray()
        for (i in 0 until recArray.length().coerceAtMost(MAX_RECOMMENDATIONS)) {
            val itemObj = recArray.optJSONObject(i) ?: continue
            val title = sanitizePlainText(itemObj.optString("title", ""), MAX_REC_TITLE_CHARS)
            val detail = sanitizePlainText(itemObj.optString("detail", ""), MAX_REC_DETAIL_CHARS)
            if (title.isBlank() && detail.isBlank()) continue
            val rawItemId = if (itemObj.has("itemId") && !itemObj.isNull("itemId")) {
                itemObj.optInt("itemId", -1).takeIf { it > 0 }
            } else {
                null
            }
            recommendations.add(
                AskMaruRecommendation(
                    title = title.ifBlank { "Suggestion" },
                    detail = detail,
                    itemRef = tryHydrateItem(rawItemId)
                )
            )
        }

        val itemIdArray = json.optJSONArray("itemIds") ?: JSONArray()
        for (i in 0 until itemIdArray.length()) {
            if (hydratedRefs.size >= MAX_ITEM_REFS) break
            val id = itemIdArray.optInt(i, -1)
            if (id > 0) tryHydrateItem(id)
        }

        val caveats = LinkedHashSet<String>()
        val caveatArray = json.optJSONArray("caveats") ?: JSONArray()
        for (i in 0 until caveatArray.length().coerceAtMost(MAX_CAVEATS)) {
            val c = sanitizePlainText(caveatArray.optString(i, ""), 160)
            if (c.isNotBlank()) caveats.add(c)
        }

        // Strengthened numerical evidence check across headline, summary, and recommendations.
        val combinedText = buildString {
            appendLine(headline)
            appendLine(summary)
            recommendations.forEach {
                appendLine(it.title)
                appendLine(it.detail)
            }
        }
        val numericAudit = auditNumbers(combinedText, contextBundle.numberEvidence)
        if (numericAudit.flaggedCount > 0) {
            caveats.add(numericAudit.caveatMessage)
        }
        if (isTruncated) {
            caveats.add("This reply was cut short before finishing.")
        }
        // Always preserve deterministic local staleness notes even if the model omitted them.
        for (staleNote in contextBundle.stalenessWarnings) {
            if (caveats.size >= MAX_CAVEATS) break
            if (caveats.none { it.contains("stale", ignoreCase = true) || it.contains("old", ignoreCase = true) }) {
                caveats.add(staleNote)
            }
        }

        val followUps = mutableListOf<String>()
        val followArray = json.optJSONArray("followUpPrompts") ?: JSONArray()
        for (i in 0 until followArray.length().coerceAtMost(MAX_FOLLOW_UPS)) {
            val f = sanitizePlainText(followArray.optString(i, ""), MAX_FOLLOW_UP_CHARS)
            if (f.isNotBlank() && followUps.none { it.equals(f, ignoreCase = true) }) {
                followUps.add(f)
            }
        }

        return AskMaruValidatedAnswer(
            headline = headline,
            summary = summary,
            recommendations = recommendations,
            itemRefs = hydratedRefs.values.take(MAX_ITEM_REFS),
            caveats = caveats.take(MAX_CAVEATS),
            followUpPrompts = followUps,
            unverifiedClaimsFlagged = numericAudit.flaggedCount,
            isTruncated = isTruncated
        )
    }

    private data class NumericAuditResult(
        val flaggedCount: Int,
        val caveatMessage: String
    )

    private fun auditNumbers(
        text: String,
        evidence: AskMaruNumberEvidence
    ): NumericAuditResult {
        var flagged = 0
        val reasons = LinkedHashSet<String>()

        // 1. Gold-per-hour claims are never measured by local snapshots.
        if (!evidence.allowGoldPerHourClaims && gphRegex.containsMatchIn(text)) {
            flagged++
            reasons.add("gold-per-hour estimate")
        }

        // 2. DPS/HPS numerical gains without supporting sim evidence.
        if (!evidence.allowDpsClaims && dpsClaimRegex.containsMatchIn(text)) {
            flagged++
            reasons.add("DPS/HPS figure")
        }

        // 3. Drop-rate statements when local context carries no drop chance.
        if (!evidence.allowDropRatePercent && dropClaimRegex.containsMatchIn(text)) {
            flagged++
            reasons.add("drop-rate claim")
        }

        // 4. Gold / silver / copper price amounts vs allowedCopperValues.
        if (evidence.allowedCopperValues.isEmpty()) {
            if (goldCompoundRegex.containsMatchIn(text)) {
                flagged++
                reasons.add("gold figure")
            }
        } else {
            for (match in goldCompoundRegex.findAll(text)) {
                val goldPart = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: continue
                val silverPart = match.groupValues.getOrNull(2)?.toLongOrNull() ?: 0L
                val copperPart = match.groupValues.getOrNull(3)?.toLongOrNull() ?: 0L
                val parsedCopper = (goldPart * 10_000.0).toLong() + (silverPart * 100L) + copperPart
                if (parsedCopper > 0L && !matchesCopperEvidence(parsedCopper, evidence.allowedCopperValues)) {
                    flagged++
                    reasons.add("price or margin")
                }
            }
            for (match in silverOnlyRegex.findAll(text)) {
                // Skip matches already inside "Xg Ys"
                val startIdx = match.range.first
                if (startIdx >= 2 && text.substring((startIdx - 3).coerceAtLeast(0), startIdx).contains('g', ignoreCase = true)) {
                    continue
                }
                val silverPart = match.groupValues[1].toLongOrNull() ?: continue
                val copperPart = match.groupValues.getOrNull(2)?.toLongOrNull() ?: 0L
                val parsedCopper = silverPart * 100L + copperPart
                if (parsedCopper >= 100L && !matchesCopperEvidence(parsedCopper, evidence.allowedCopperValues)) {
                    flagged++
                    reasons.add("silver figure")
                }
            }
        }

        // 5. Percentage claims vs allowedPercentValues.
        for (match in percentRegex.findAll(text)) {
            val pct = abs(match.groupValues[1].toDoubleOrNull() ?: continue)
            if (pct == 0.0) continue
            val supported = evidence.allowedPercentValues.any { allowed ->
                abs(allowed - pct) <= 0.6 || (allowed >= 10.0 && abs(allowed - pct) / allowed <= 0.03)
            }
            if (!supported) {
                flagged++
                reasons.add("percentage")
            }
        }

        val summaryReason = if (reasons.isNotEmpty()) {
            reasons.take(2).joinToString(" and ")
        } else {
            "figure"
        }
        val message = "Unverified $summaryReason noted: double-check numbers not shown on your local item cards."
        return NumericAuditResult(flaggedCount = flagged, caveatMessage = message)
    }

    private fun matchesCopperEvidence(value: Long, allowed: Set<Long>): Boolean {
        return allowed.any { ref ->
            if (ref == 0L) {
                value == 0L
            } else {
                val tolerance = maxOf(100L, (ref * 0.025).toLong()) // 1s minimum or 2.5% formatting rounding
                abs(ref - value) <= tolerance
            }
        }
    }

    private fun parseObject(rawText: String): JSONObject? =
        runCatching { JSONObject(stripMarkdownFence(rawText)) }.getOrNull()

    /** A real, non-blank string field. Numbers, objects, nulls and nested JSON text are all refused. */
    private fun displayText(json: JSONObject, field: String, maxChars: Int): String? =
        (json.opt(field) as? String)
            ?.let { sanitizePlainText(it, maxChars) }
            ?.takeIf { it.any(Char::isLetterOrDigit) && !it.equals("null", ignoreCase = true) && !looksStructured(it) }

    private fun looksStructured(text: String): Boolean =
        text.startsWith("{") || text.startsWith("[") || text.startsWith("```") ||
            text.contains("\"headline\"") || text.contains("\"summary\"") || text.contains("\"dream\"")

    private fun stripMarkdownFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val withoutStart = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
        return withoutStart.removeSuffix("```").trim()
    }

    private fun sanitizePlainText(input: String, maxChars: Int): String {
        return urlRegex.replace(input, "")
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxChars)
    }
}
