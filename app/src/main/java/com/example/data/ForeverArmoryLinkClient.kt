package com.example.data

import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.RandomSuffixResolver
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowIconResolver
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ParsedArmoryUrl(
    val canonicalUrl: String,
    val locale: String,
    val region: WowRegion,
    val characterSlug: String
)

data class ArmoryProfessionSnapshot(
    val name: String,
    val skillPoints: Int,
    val maxSkillPoints: Int,
    val isPrimary: Boolean
)

/**
 * Exact stats explicitly exposed by the official WoW: Forever Armory page.
 * Every field is nullable so missing/unexposed fields stay unknown rather than fabricated.
 */
data class ArmoryReportedStats(
    val health: Int? = null,
    val mana: Int? = null,
    val itemLevel: Int? = null,
    val strength: Int? = null,
    val agility: Int? = null,
    val intellect: Int? = null,
    val stamina: Int? = null,
    val spirit: Int? = null,
    val critPct: Double? = null,
    val hastePct: Double? = null,
    val hitPct: Double? = null,
    val attackPower: Int? = null,
    val attackDps: Double? = null,
    val spellPower: Int? = null,
    val healingPower: Int? = null,
    val manaRegen: Int? = null,
    val armor: Int? = null,
    val dodgePct: Double? = null,
    val parryPct: Double? = null,
    val blockPct: Double? = null
)

data class ArmoryTalent(val id: Int, val name: String, val rank: Int)
data class ArmoryTalentTree(val id: String, val name: String, val spent: Int, val talents: List<ArmoryTalent>)

internal fun readArmoryTalents(specs: JSONArray?): List<ArmoryTalentTree> = buildList {
    if (specs == null) return@buildList
    for (i in 0 until specs.length()) {
        val tree = specs.optJSONObject(i) ?: continue
        val rows = tree.optJSONArray("talents") ?: continue
        val talents = (0 until rows.length()).mapNotNull { j ->
            val row = rows.optJSONObject(j) ?: return@mapNotNull null
            ArmoryTalent(row.optInt("id"), row.optString("name"), row.optInt("rank"))
                .takeIf { it.id > 0 && it.name.isNotBlank() && it.rank > 0 }
        }
        val spent = tree.optInt("spentPoints", -1)
        if (talents.size == rows.length() && talents.distinctBy { it.id }.size == talents.size &&
            spent > 0 && talents.sumOf { it.rank } == spent) {
            add(ArmoryTalentTree(tree.optString("id"), tree.optString("name"), spent, talents))
        }
    }
}

data class ArmoryProfilePreview(
    val armoryUrl: String,
    val locale: String,
    val character: ForeverCharacter,
    val localizedClassName: String?,
    val raceName: String?,
    val guildName: String?,
    val professions: List<ArmoryProfessionSnapshot>,
    val reportedStats: ArmoryReportedStats,
    val missingFields: List<String>,
    val blizzardLastUpdatedIso: String?,
    val fetchedAtEpochMs: Long,
    val talentTrees: List<ArmoryTalentTree> = emptyList(),
    val canonicalEnglishItemNames: Map<Int, String> = emptyMap()
)

/**
 * Device-local offline record for the remembered official WoW: Forever Armory link and last
 * successfully imported profile snapshot.
 * If [cachedCharacter] is null, only the official link was saved so "Open on Blizzard" still works
 * without falsely claiming an automatic import succeeded.
 */
data class SavedArmoryProfileRecord(
    val armoryUrl: String,
    val locale: String,
    val characterId: String? = null,
    val cachedCharacter: ForeverCharacter? = null,
    val localizedClassName: String? = null,
    val raceName: String? = null,
    val guildName: String? = null,
    val professions: List<ArmoryProfessionSnapshot> = emptyList(),
    val reportedStats: ArmoryReportedStats = ArmoryReportedStats(),
    val missingFields: List<String> = emptyList(),
    val blizzardLastUpdatedIso: String? = null,
    val lastSuccessfulImportMs: Long? = null,
    val talentTrees: List<ArmoryTalentTree> = emptyList()
) {
    val hasImportedSnapshot: Boolean
        get() = cachedCharacter != null && lastSuccessfulImportMs != null
}

enum class ArmoryFetchFailureReason {
    INVALID_URL,
    NETWORK_ERROR,
    HTTP_ERROR,
    PROFILE_NOT_FOUND,
    UNSUPPORTED_OR_CHANGED_PAGE,
    INCOMPLETE_PROFILE
}

sealed class ArmoryFetchResult {
    data class Success(val preview: ArmoryProfilePreview) : ArmoryFetchResult()
    data class Failure(
        val reason: ArmoryFetchFailureReason,
        val userMessage: String,
        val technicalDetail: String,
        val canonicalUrl: String? = null
    ) : ArmoryFetchResult()
}

private const val ARMORY_HEX_DIGITS = "0123456789ABCDEF"

private val ARMORY_CHARACTER_PATH_REGEX = Regex(
    """^/(?:([a-z]{2}-[a-z]{2})/)?forever/(eu|us)/armory/character/([^/?#]+)(?:/[a-z0-9-]*)?/?$""",
    RegexOption.IGNORE_CASE
)

private val DECODED_ARMORY_SLUG_REGEX = Regex("""^[\p{L}0-9-]+$""")

/**
 * Decodes a single URI path segment as strict UTF-8 without converting `+` to spaces.
 * Returns null on malformed percent escapes or invalid UTF-8 byte sequences.
 */
internal fun decodeArmoryPathSegmentUtf8(rawSegment: String): String? {
    if (rawSegment.isEmpty()) return null
    val out = ByteArrayOutputStream(rawSegment.length)
    var i = 0
    while (i < rawSegment.length) {
        val ch = rawSegment[i]
        if (ch == '%') {
            if (i + 2 >= rawSegment.length) return null
            val hi = rawSegment[i + 1].digitToIntOrNull(16) ?: return null
            val lo = rawSegment[i + 2].digitToIntOrNull(16) ?: return null
            out.write((hi shl 4) or lo)
            i += 3
        } else {
            val end = rawSegment.indexOf('%', startIndex = i).takeIf { it >= 0 } ?: rawSegment.length
            out.write(rawSegment.substring(i, end).toByteArray(Charsets.UTF_8))
            i = end
        }
    }
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return runCatching { decoder.decode(ByteBuffer.wrap(out.toByteArray())).toString() }.getOrNull()
}

/**
 * Percent-encodes a decoded character slug using RFC 3986 path-segment rules (uppercase hex UTF-8).
 */
internal fun encodeArmoryPathSegmentUtf8(decodedSegment: String): String {
    val bytes = decodedSegment.toByteArray(Charsets.UTF_8)
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val v = b.toInt() and 0xFF
        val isUnreserved = (v in 'a'.code..'z'.code) ||
            (v in 'A'.code..'Z'.code) ||
            (v in '0'.code..'9'.code) ||
            v == '-'.code || v == '_'.code || v == '.'.code || v == '~'.code
        if (isUnreserved) {
            sb.append(v.toChar())
        } else {
            sb.append('%')
            sb.append(ARMORY_HEX_DIGITS[v ushr 4])
            sb.append(ARMORY_HEX_DIGITS[v and 0x0F])
        }
    }
    return sb.toString()
}

/**
 * Strictly validates an official World of Warcraft: Forever Armory character URL.
 * Allowlists only HTTPS on `worldofwarcraft.blizzard.com` with `/forever/<region>/armory/character/<slug>`
 * (with optional locale segment such as `/de-de/` or `/en-us/`).
 * Accepts both percent-encoded UTF-8 slugs and raw Unicode slugs; decodes [ParsedArmoryUrl.characterSlug]
 * to normalized lowercase NFC while preserving proper UTF-8 percent-encoding in [ParsedArmoryUrl.canonicalUrl].
 * Rejects non-HTTPS schemes, credentials in URL, custom ports, path traversal, malformed escapes, and non-Blizzard hosts.
 */
fun parseOfficialForeverArmoryUrl(rawInput: String): ParsedArmoryUrl? {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank() || trimmed.length > 512) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (!uri.host.equals("worldofwarcraft.blizzard.com", ignoreCase = true)) return null
    if (uri.userInfo != null || uri.port != -1) return null

    val path = uri.rawPath ?: return null
    if (path.contains("..") || path.contains("//")) return null

    val match = ARMORY_CHARACTER_PATH_REGEX.matchEntire(path) ?: return null
    val locale = match.groupValues[1].lowercase(Locale.ROOT).ifBlank { "en-us" }
    val region = WowRegion.fromCode(match.groupValues[2].uppercase(Locale.ROOT))
    val decodedRaw = decodeArmoryPathSegmentUtf8(match.groupValues[3]) ?: return null
    val slug = Normalizer.normalize(decodedRaw, Normalizer.Form.NFC)
        .lowercase(Locale.ROOT)
    if (slug.isBlank() || slug.contains("..") || !DECODED_ARMORY_SLUG_REGEX.matches(slug)) {
        return null
    }
    val encodedSlug = encodeArmoryPathSegmentUtf8(slug)
    val canonical = "https://worldofwarcraft.blizzard.com/$locale/forever/${region.code.lowercase(Locale.ROOT)}/armory/character/$encodedSlug"
    return ParsedArmoryUrl(
        canonicalUrl = canonical,
        locale = locale,
        region = region,
        characterSlug = slug
    )
}

/**
 * Validates that a Blizzard render/avatar image URL uses HTTPS on Blizzard's official render host.
 */
internal fun sanitizeBlizzardRenderUrl(rawUrl: String?): String? {
    val trimmed = rawUrl?.trim().takeIf { !it.isNullOrBlank() } ?: return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (!uri.host.equals("render.worldofwarcraft.com", ignoreCase = true)) return null
    if (uri.userInfo != null || uri.port != -1) return null
    return trimmed
}

data class ArmoryHttpResponse(
    val statusCode: Int,
    val body: String
)

/**
 * Unauthenticated phone-friendly fetcher and parser for official World of Warcraft: Forever
 * public Armory character pages. Requires zero Blizzard API credentials or secrets.
 */
class ForeverArmoryLinkClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val htmlFetcher: (suspend (ParsedArmoryUrl) -> Result<ArmoryHttpResponse>)? = null
) {

    suspend fun fetchCharacterPreview(rawUrl: String, previous: ForeverCharacter? = null, confirmed: Pair<WowRuleset, WowFaction>? = null): ArmoryFetchResult = withContext(ioDispatcher) {
        val parsedUrl = parseOfficialForeverArmoryUrl(rawUrl)
            ?: return@withContext ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.INVALID_URL,
                userMessage = "Paste a valid official WoW: Forever Armory character link (https://worldofwarcraft.blizzard.com/…/forever/eu/armory/character/…).",
                technicalDetail = "URL failed strict https://worldofwarcraft.blizzard.com Forever Armory allowlist."
            )

        val responseResult = if (htmlFetcher != null) {
            htmlFetcher.invoke(parsedUrl)
        } else {
            fetchPublicPageHttp(parsedUrl)
        }

        val httpResponse = responseResult.getOrElse { err ->
            return@withContext ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.NETWORK_ERROR,
                userMessage = "Could not reach Blizzard Armory. Check your connection or open the official page in your browser.",
                technicalDetail = "${err::class.java.simpleName}: ${err.message ?: "network error"}",
                canonicalUrl = parsedUrl.canonicalUrl
            )
        }

        if (httpResponse.statusCode == 404) {
            return@withContext ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.PROFILE_NOT_FOUND,
                userMessage = "Blizzard returned 404 (character not found) for this Armory link.",
                technicalDetail = "HTTP 404 from ${parsedUrl.canonicalUrl}",
                canonicalUrl = parsedUrl.canonicalUrl
            )
        }
        if (httpResponse.statusCode !in 200..299) {
            return@withContext ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.HTTP_ERROR,
                userMessage = "Blizzard Armory returned HTTP ${httpResponse.statusCode}. Try again later or open the official page.",
                technicalDetail = "HTTP ${httpResponse.statusCode} from ${parsedUrl.canonicalUrl}",
                canonicalUrl = parsedUrl.canonicalUrl
            )
        }

        val parsed = parseArmoryHtml(
            html = httpResponse.body,
            parsedUrl = parsedUrl,
            fetchedAtEpochMs = clockMillis(), previous = previous, confirmed = confirmed
        )
        if (parsed is ArmoryFetchResult.Success &&
            !parsedUrl.locale.equals("en-us", ignoreCase = true) &&
            htmlFetcher == null
        ) {
            val enUrl = parsedUrl.copy(
                locale = "en-us",
                canonicalUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/${parsedUrl.region.code.lowercase(Locale.ROOT)}/armory/character/${encodeArmoryPathSegmentUtf8(parsedUrl.characterSlug)}"
            )
            val enResp = fetchPublicPageHttp(enUrl).getOrNull()
            if (enResp != null && enResp.statusCode in 200..299) {
                val enNames = extractEnglishItemNamesFromHtml(enResp.body)
                if (enNames.isNotEmpty()) {
                    ItemDisplayResolver.registerEnglishNames(enNames)
                    return@withContext ArmoryFetchResult.Success(
                        parsed.preview.copy(
                            canonicalEnglishItemNames = parsed.preview.canonicalEnglishItemNames + enNames
                        )
                    )
                }
            }
        }
        parsed
    }

    /**
     * Extracts verified `(itemId -> English base/worn item name)` pairs from an official `/en-us/`
     * Armory HTML payload without mutating any character stats or enchants.
     */
    internal fun extractEnglishItemNamesFromHtml(enHtml: String): Map<Int, String> {
        val initialStateJson = extractInitialStateJson(enHtml) ?: return emptyMap()
        val root = runCatching { JSONObject(initialStateJson) }.getOrNull() ?: return emptyMap()
        val gear = root.optJSONObject("character")?.optJSONObject("gear") ?: return emptyMap()
        val parsedGear = parseGear(gear)
        return buildMap {
            parsedGear.forEach { item ->
                val clean = item.name.trim()
                if (item.itemId > 0 && clean.isNotBlank() && !clean.startsWith("Item #")) {
                    // Only register the base name when there is no English random-enchant suffix
                    val hasRandomSuffix = ItemDisplayResolver.extractLocalizedRandomSuffix(clean, "") != null ||
                        RandomSuffixResolver.splitBaseNameAndSuffix(clean) != null
                    if (!hasRandomSuffix) {
                        put(item.itemId, clean)
                    }
                }
            }
        }
    }

    private fun fetchPublicPageHttp(parsedUrl: ParsedArmoryUrl): Result<ArmoryHttpResponse> = runCatching {
        val acceptLang = buildAcceptLanguageHeader(parsedUrl.locale)
        var currentUrl = parsedUrl.canonicalUrl
        var redirects = 0

        while (true) {
            val req = Request.Builder()
                .url(currentUrl)
                .get()
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", acceptLang)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Maru/1.0")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.code in setOf(301, 302, 303, 307, 308) && redirects < MAX_REDIRECTS) {
                    val location = resp.header("Location")
                        ?: throw IOException("Redirect without Location header")
                    val resolved = URI(currentUrl).resolve(location)
                    if (!resolved.scheme.equals("https", ignoreCase = true) ||
                        !resolved.host.equals("worldofwarcraft.blizzard.com", ignoreCase = true) ||
                        resolved.userInfo != null ||
                        resolved.port != -1
                    ) {
                        throw IOException("Blocked redirect outside worldofwarcraft.blizzard.com")
                    }
                    currentUrl = resolved.toASCIIString()
                    redirects++
                } else {
                    val bodyStream = resp.body?.byteStream()
                    val bodyStr = if (bodyStream != null) {
                        readBoundedUtf8(bodyStream, MAX_HTML_BYTES)
                    } else {
                        ""
                    }
                    return@runCatching ArmoryHttpResponse(resp.code, bodyStr)
                }
            }
        }
        error("Unreachable")
    }

    fun parseArmoryHtml(
        html: String,
        parsedUrl: ParsedArmoryUrl,
        fetchedAtEpochMs: Long = clockMillis(), previous: ForeverCharacter? = null,
        confirmed: Pair<WowRuleset, WowFaction>? = null
    ): ArmoryFetchResult {
        if (html.isBlank()) {
            return ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.UNSUPPORTED_OR_CHANGED_PAGE,
                userMessage = "Blizzard returned an empty page with no character data.",
                technicalDetail = "Empty HTML response for ${parsedUrl.canonicalUrl}",
                canonicalUrl = parsedUrl.canonicalUrl
            )
        }

        val initialStateJson = extractInitialStateJson(html)
            ?: return ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.UNSUPPORTED_OR_CHANGED_PAGE,
                userMessage = "This page did not expose structured WoW: Forever character data. You can still open it in your browser.",
                technicalDetail = "Could not locate characterProfileInitialState or reactMounts character-profile-mount JSON.",
                canonicalUrl = parsedUrl.canonicalUrl
            )

        val root = runCatching { JSONObject(initialStateJson) }.getOrNull()
            ?: return ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.UNSUPPORTED_OR_CHANGED_PAGE,
                userMessage = "Blizzard's character data could not be parsed cleanly.",
                technicalDetail = "Invalid JSON inside characterProfileInitialState.",
                canonicalUrl = parsedUrl.canonicalUrl
            )

        val ch = root.optJSONObject("character")
            ?: return ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.INCOMPLETE_PROFILE,
                userMessage = "Blizzard returned a page without character details.",
                technicalDetail = "Missing 'character' object in initial state JSON.",
                canonicalUrl = parsedUrl.canonicalUrl
            )

        val firstName = ch.optString("name").trim()
        val surname = ch.optString("surname").trim()
        val fullName = listOf(firstName, surname).filter { it.isNotBlank() }.joinToString(" ")
        val level = ch.optInt("level", -1)
        val classObj = ch.optJSONObject("class")
        val rawClassEnum = classObj?.optString("enum")?.takeIf { it.isNotBlank() }
            ?: classObj?.optString("slug")?.takeIf { it.isNotBlank() }
            ?: classObj?.optString("name")?.takeIf { it.isNotBlank() }
        val wowClass = rawClassEnum?.let(::parseWowClassStrict)
            ?: classObj?.optInt("id", -1)?.takeIf { it > 0 }?.let(::parseWowClassId)

        if (fullName.isBlank() || level !in 1..60 || wowClass == null) {
            return ArmoryFetchResult.Failure(
                reason = ArmoryFetchFailureReason.INCOMPLETE_PROFILE,
                userMessage = "Blizzard's response was incomplete (missing name, class, or level). Nothing was overwritten.",
                technicalDetail = "Incomplete required fields: name='${fullName}', level=$level, class='$rawClassEnum'.",
                canonicalUrl = parsedUrl.canonicalUrl
            )
        }

        val localizedClassName = classObj?.optString("name")?.takeIf { it.isNotBlank() }
        val raceName = ch.optJSONObject("race")?.optString("name")?.takeIf { it.isNotBlank() }
        val guildName = ch.optJSONObject("guild")?.optString("name")?.takeIf { it.isNotBlank() }

        val rawFaction = ch.optJSONObject("faction")?.optString("enum")?.takeIf { it.isNotBlank() }
            ?: ch.optJSONObject("faction")?.optString("slug")?.takeIf { it.isNotBlank() }
        val prior = previous?.takeIf { it.id == "armory_${parsedUrl.region.code.lowercase(Locale.ROOT)}_${parsedUrl.characterSlug}" }
        val faction = WowFaction.entries.firstOrNull { it.name.equals(rawFaction, true) } ?: prior?.faction ?: confirmed?.second

        val regionCode = ch.optString("region").takeIf { it.isNotBlank() } ?: parsedUrl.region.code
        val region = WowRegion.entries.firstOrNull { it.code.equals(regionCode, true) }

        // IMPORTANT: Match Forever ruleset strictly by name/slug — NOT rulesetId (Blizzard returns rulesetId=2 for Normal!)
        val rulesetObj = ch.optJSONObject("ruleset")
        val rulesetNameRaw = rulesetObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: rulesetObj?.optString("slug")?.takeIf { it.isNotBlank() }
        val ruleset = parseRulesetStrict(rulesetNameRaw) ?: parseRulesetStrict(rulesetObj?.optString("slug")) ?: prior?.ruleset ?: confirmed?.first
        if (region == null || faction == null || ruleset == null) {
            return ArmoryFetchResult.Failure(ArmoryFetchFailureReason.INCOMPLETE_PROFILE,
                "Choose the ruleset and faction below, then confirm that market for this profile.",
                "Missing or unrecognized market identity", parsedUrl.canonicalUrl)
        }

        val avatarUrl = sanitizeBlizzardRenderUrl(ch.optJSONObject("avatar")?.optString("url"))
        val renderUrl = sanitizeBlizzardRenderUrl(
            ch.optJSONObject("render")?.optJSONObject("foreground")?.optString("url")
        ) ?: avatarUrl

        val lastUpdatedIso = ch.optJSONObject("lastUpdatedTimestamp")
            ?.optString("iso8601")
            ?.takeIf { it.isNotBlank() }

        // Talent trees & primary spec (falls back cleanly to default leveling spec when unspec'd / low level)
        val (primarySpec, talentsSummary) = parseSpecs(ch.optJSONArray("specs"), wowClass)

        // Professions (primaries + secondaries; recipes are not exposed on the public Armory page)
        val professions = parseProfessions(ch.optJSONObject("professions"))

        // Reported effective stats + unequipped base stats from overview/groups
        val (reportedStats, baseStats) = parseCharacterStats(ch.optJSONObject("stats"))

        // Equipped combat items (never calls fallback stat inference!)
        val gear = ch.optJSONObject("gear")
        val fetched = parseGear(gear)
        val replaced = fetched.map { it.slot }.toMutableSet()
        gear?.keys()?.forEach { key ->
            if (gear.isNull(key)) mapArmorySlot(key, "")?.let { replaced.add(it) }
        }
        val equippedItems = fetched + prior?.equippedItems.orEmpty().filter { it.slot !in replaced }

        val missingFields = buildMissingFieldsList(
            reportedStats = reportedStats,
            equippedItems = equippedItems,
            professions = professions,
            talentsSummary = talentsSummary
        )

        val characterId = "armory_${region.code.lowercase(Locale.ROOT)}_${parsedUrl.characterSlug}"
        val character = ForeverCharacter(
            id = characterId,
            name = fullName,
            region = region,
            ruleset = ruleset,
            faction = faction,
            wowClass = wowClass,
            spec = primarySpec,
            level = level,
            averageItemLevel = reportedStats.itemLevel ?: prior?.averageItemLevel ?: 0,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            renderUrl = avatarUrl ?: renderUrl,
            talentsSummary = talentsSummary,
            equippedItems = equippedItems,
            baseStats = if (ch.optJSONObject("stats") == null && prior != null) prior.baseStats else baseStats
        )

        val canonicalEnglishNames = if (parsedUrl.locale.equals("en-us", ignoreCase = true)) {
            buildMap {
                fetched.forEach { item ->
                    val clean = item.name.trim()
                    if (item.itemId > 0 && clean.isNotBlank() && !clean.startsWith("Item #")) {
                        val hasRandomSuffix = ItemDisplayResolver.extractLocalizedRandomSuffix(clean, "") != null ||
                            RandomSuffixResolver.splitBaseNameAndSuffix(clean) != null
                        if (!hasRandomSuffix) put(item.itemId, clean)
                    }
                }
            }.also { if (it.isNotEmpty()) ItemDisplayResolver.registerEnglishNames(it) }
        } else {
            emptyMap()
        }

        return ArmoryFetchResult.Success(
            ArmoryProfilePreview(
                armoryUrl = parsedUrl.canonicalUrl,
                locale = parsedUrl.locale,
                character = character,
                localizedClassName = localizedClassName,
                raceName = raceName,
                guildName = guildName,
                professions = professions,
                reportedStats = reportedStats,
                missingFields = missingFields,
                blizzardLastUpdatedIso = lastUpdatedIso,
                talentTrees = readArmoryTalents(ch.optJSONArray("specs")),
                fetchedAtEpochMs = fetchedAtEpochMs,
                canonicalEnglishItemNames = canonicalEnglishNames
            )
        )
    }

    private fun parseWowClassStrict(raw: String): WowClass? {
        val cleaned = raw.trim().uppercase().replace("-", "_")
        return WowClass.entries.firstOrNull {
            it.name == cleaned || it.displayName.equals(raw.trim(), ignoreCase = true)
        } ?: ItemDisplayResolver.canonicalWowClass(raw)
    }

    private fun parseWowClassId(id: Int): WowClass? = when (id) {
        1 -> WowClass.WARRIOR
        2 -> WowClass.PALADIN
        3 -> WowClass.HUNTER
        4 -> WowClass.ROGUE
        5 -> WowClass.PRIEST
        7 -> WowClass.SHAMAN
        8 -> WowClass.MAGE
        9 -> WowClass.WARLOCK
        11 -> WowClass.DRUID
        else -> null
    }

    private fun parseRulesetStrict(raw: String?): WowRuleset? {
        val cleaned = raw?.trim()?.lowercase() ?: return null
        return when (cleaned) {
            "normal", "pve" -> WowRuleset.Normal
            "pvp" -> WowRuleset.PvP
            "rp" -> WowRuleset.RP
            "rp-pvp", "rppvp" -> WowRuleset.RP_PvP
            "hardcore", "hc" -> WowRuleset.Hardcore
            else -> null
        }
    }

    private fun parseSpecs(specsArr: JSONArray?, wowClass: WowClass): Pair<String, String?> {
        val fallbackSpec = com.example.domain.ClassEquipmentRules.defaultLevelingSpec(wowClass)
        if (specsArr == null || specsArr.length() == 0) return fallbackSpec to null
        val trees = mutableListOf<Triple<String, String, Int>>() // (canonicalName, localizedName, points)
        for (i in 0 until specsArr.length()) {
            val obj = specsArr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val locName = obj.optString("name").trim()
            val pts = obj.optInt("spentPoints", 0).coerceAtLeast(0)
            val canonical = canonicalSpecName(id, locName)
            trees += Triple(canonical, locName.ifBlank { canonical }, pts)
        }
        if (trees.isEmpty()) return fallbackSpec to null
        val totalPoints = trees.sumOf { it.third }
        if (totalPoints == 0) return fallbackSpec to null
        val sortedDesc = trees.sortedByDescending { it.third }
        val top = sortedDesc.first()
        val second = sortedDesc.getOrNull(1)
        val split = trees.joinToString("/") { it.third.toString() }
        if (second != null && top.third == second.third) {
            return "Hybrid" to "Hybrid ($split)"
        }
        return top.first to "${top.first} ($split)"
    }

    private fun canonicalSpecName(id: String, fallbackName: String): String =
        ItemDisplayResolver.canonicalSpecName(id, fallbackName)

    private fun parseProfessions(profObj: JSONObject?): List<ArmoryProfessionSnapshot> {
        if (profObj == null) return emptyList()
        val result = mutableListOf<ArmoryProfessionSnapshot>()
        fun readGroup(arr: JSONArray?, isPrimary: Boolean) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val name = p.optString("name").trim()
                if (name.isBlank()) continue
                val tiers = p.optJSONArray("tiers")
                var skill = 0
                var maxSkill = 0
                if (tiers != null && tiers.length() > 0) {
                    for (t in 0 until tiers.length()) {
                        val tier = tiers.optJSONObject(t) ?: continue
                        val sp = tier.optInt("skillPoints", 0).coerceAtLeast(0)
                        val msp = tier.optInt("maxSkillPoints", 0).coerceAtLeast(0)
                        if (msp > maxSkill || (msp == maxSkill && sp >= skill)) {
                            skill = sp
                            maxSkill = msp
                        }
                    }
                }
                result += ArmoryProfessionSnapshot(
                    name = name,
                    skillPoints = skill,
                    maxSkillPoints = if (maxSkill > 0) maxSkill.coerceAtLeast(skill) else 0,
                    isPrimary = isPrimary
                )
            }
        }
        readGroup(profObj.optJSONArray("primaries"), isPrimary = true)
        readGroup(profObj.optJSONArray("secondaries"), isPrimary = false)
        return result
    }

    private fun parseCharacterStats(statsObj: JSONObject?): Pair<ArmoryReportedStats, CharacterStats> {
        if (statsObj == null) return ArmoryReportedStats() to CharacterStats()

        val effectiveByEnum = mutableMapOf<String, Double>()
        val baseByEnum = mutableMapOf<String, Double>()

        fun consumeArray(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val stat = arr.optJSONObject(i) ?: continue
                val key = stat.optString("enum").trim().uppercase()
                if (key.isBlank()) continue
                val valObj = stat.optJSONObject("value")
                if (valObj != null && valObj.has("value") && !valObj.isNull("value")) {
                    val v = valObj.optDouble("value", Double.NaN)
                    if (!v.isNaN()) {
                        effectiveByEnum.putIfAbsent(key, v)
                    }
                }
                val baseObj = stat.optJSONObject("details")?.optJSONObject("base")
                if (baseObj != null && baseObj.has("value") && !baseObj.isNull("value")) {
                    val b = baseObj.optDouble("value", Double.NaN)
                    if (!b.isNaN()) {
                        baseByEnum.putIfAbsent(key, b)
                    }
                }
            }
        }

        consumeArray(statsObj.optJSONArray("overview"))
        val groups = statsObj.optJSONArray("groups")
        if (groups != null) {
            for (g in 0 until groups.length()) {
                consumeArray(groups.optJSONObject(g)?.optJSONArray("stats"))
            }
        }

        val reported = ArmoryReportedStats(
            health = effectiveByEnum["HEALTH"]?.toInt(),
            mana = effectiveByEnum["MANA"]?.toInt(),
            itemLevel = effectiveByEnum["ITEMLEVEL"]?.toInt()?.takeIf { it > 0 },
            strength = effectiveByEnum["STRENGTH"]?.toInt(),
            agility = effectiveByEnum["AGILITY"]?.toInt(),
            intellect = effectiveByEnum["INTELLECT"]?.toInt(),
            stamina = effectiveByEnum["STAMINA"]?.toInt(),
            spirit = effectiveByEnum["SPIRIT"]?.toInt(),
            critPct = effectiveByEnum["CRITICALSTRIKE"],
            hastePct = effectiveByEnum["HASTE"],
            hitPct = effectiveByEnum["HIT"] ?: effectiveByEnum["SPELLHIT"],
            attackPower = effectiveByEnum["ATTACKPOWER"]?.toInt(),
            attackDps = effectiveByEnum["ATTACKDPS"],
            spellPower = effectiveByEnum["SPELLPOWER"]?.toInt(),
            healingPower = effectiveByEnum["HEALINGPOWER"]?.toInt() ?: effectiveByEnum["SPELLHEALING"]?.toInt(),
            manaRegen = effectiveByEnum["MANAREGEN"]?.toInt(),
            armor = effectiveByEnum["ARMOR"]?.toInt(),
            dodgePct = effectiveByEnum["DODGE"],
            parryPct = effectiveByEnum["PARRY"],
            blockPct = effectiveByEnum["BLOCK"]
        )

        // Store ONLY actual unequipped base attributes reported by Blizzard (never fabricated!)
        val baseStats = CharacterStats(
            strength = baseByEnum["STRENGTH"] ?: 0.0,
            agility = baseByEnum["AGILITY"] ?: 0.0,
            stamina = baseByEnum["STAMINA"] ?: 0.0,
            intellect = baseByEnum["INTELLECT"] ?: 0.0,
            spirit = baseByEnum["SPIRIT"] ?: 0.0
        )

        return reported to baseStats
    }

    private fun parseGear(gearObj: JSONObject?): List<EquippedSlotItem> {
        if (gearObj == null) return emptyList()
        val parsedBySlot = linkedMapOf<GearSlot, EquippedSlotItem>()

        val keys = gearObj.keys()
        while (keys.hasNext()) {
            val gearKey = keys.next()
            val itemObj = gearObj.optJSONObject(gearKey) ?: continue
            val slotType = itemObj.optJSONObject("slot")?.optString("type").orEmpty()
            val slot = mapArmorySlot(gearKey, slotType) ?: continue

            val itemId = itemObj.optInt("id", itemObj.optJSONObject("item")?.optInt("id", 0) ?: 0)
            val name = itemObj.optString("name").trim()
            if (name.isBlank() && itemId <= 0) continue

            val rarity = parseRarity(itemObj.optJSONObject("quality")?.optString("type"))
            val itemLevel = itemObj.optJSONObject("level")?.optInt("value", 0)?.coerceAtLeast(0) ?: 0

            val enchArr = itemObj.optJSONArray("enchantments")
            val enchantName = buildList {
                if (enchArr != null) {
                    for (i in 0 until enchArr.length()) {
                        val disp = enchArr.optJSONObject(i)?.optString("display_string")?.trim()
                        if (!disp.isNullOrBlank()) add(disp)
                    }
                }
            }.joinToString(" · ").takeIf { it.isNotBlank() }

            var str = 0.0
            var agi = 0.0
            var sta = 0.0
            var intel = 0.0
            var spi = 0.0
            var ap = 0.0
            var sp = 0.0
            var heal = 0.0
            var mp5 = 0.0
            val armor = itemObj.optJSONObject("armor")?.optDouble("value", 0.0) ?: 0.0
            val weaponObj = itemObj.optJSONObject("weapon")
            val weaponDps = weaponObj?.optJSONObject("dps")?.optDouble("value", 0.0) ?: 0.0
            val rawWeaponSpeed = weaponObj?.optJSONObject("attack_speed")?.optDouble("value", Double.NaN)
                ?.takeIf { !it.isNaN() }
                ?: weaponObj?.optJSONObject("speed")?.optDouble("value", Double.NaN)
                    ?.takeIf { !it.isNaN() }
            val weaponSpeedSec = rawWeaponSpeed?.takeIf { it > 0.0 && it <= 10.0 }

            val statsArr = itemObj.optJSONArray("stats")
            if (statsArr != null) {
                for (i in 0 until statsArr.length()) {
                    val s = statsArr.optJSONObject(i) ?: continue
                    val value = s.optDouble("value", 0.0)
                    when (s.optJSONObject("type")?.optString("type")?.uppercase()) {
                        "STRENGTH" -> str += value
                        "AGILITY" -> agi += value
                        "STAMINA" -> sta += value
                        "INTELLECT" -> intel += value
                        "SPIRIT" -> spi += value
                        "ATTACK_POWER" -> ap += value
                        "SPELL_POWER", "SPELL_DAMAGE_DONE" -> sp += value
                        "SPELL_HEALING_DONE", "HEALING_POWER" -> heal += value
                        "MANA_REGEN" -> mp5 += value
                        // HIT_RATING / CRIT_RATING are raw ratings; do not guess a rating-to-% conversion
                    }
                }
            }

            val iconName = extractArmoryItemIconName(itemObj)
            parsedBySlot[slot] = EquippedSlotItem(
                slot = slot,
                itemId = itemId,
                name = name.ifBlank { "Item #$itemId" },
                itemLevel = itemLevel,
                rarity = rarity,
                enchantName = enchantName,
                stats = CharacterStats(
                    strength = str,
                    agility = agi,
                    stamina = sta,
                    intellect = intel,
                    spirit = spi,
                    attackPower = ap,
                    spellPower = sp,
                    healingPower = heal,
                    mp5 = mp5,
                    armor = armor,
                    weaponDps = weaponDps
                ),
                weaponSpeedSec = weaponSpeedSec,
                iconName = iconName
            )
        }

        return GearSlot.entries.mapNotNull { parsedBySlot[it] }
    }

    internal fun extractArmoryItemIconName(itemObj: JSONObject): String? {
        WowIconResolver.parseBlizzardRenderAssetIconToken(itemObj.optString("icon"))?.let { return it }
        val mediaObj = itemObj.optJSONObject("media")
        if (mediaObj != null) {
            WowIconResolver.parseBlizzardRenderAssetIconToken(mediaObj.optString("icon"))?.let { return it }
            val assetArrays = listOfNotNull(
                mediaObj.optJSONArray("assets"),
                mediaObj.optJSONObject("content")?.optJSONArray("assets")
            )
            for (assets in assetArrays) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    if (asset.optString("key").equals("icon", ignoreCase = true)) {
                        val rawValue = asset.optString("value").trim()
                        WowIconResolver.parseBlizzardRenderAssetIconToken(rawValue)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun mapArmorySlot(gearKey: String, slotType: String): GearSlot? {
        return when (slotType.uppercase()) {
            "HEAD" -> GearSlot.HEAD
            "NECK" -> GearSlot.NECK
            "SHOULDER" -> GearSlot.SHOULDERS
            "BACK" -> GearSlot.BACK
            "CHEST" -> GearSlot.CHEST
            "WRIST" -> GearSlot.WRIST
            "HANDS" -> GearSlot.HANDS
            "WAIST" -> GearSlot.WAIST
            "LEGS" -> GearSlot.LEGS
            "FEET" -> GearSlot.FEET
            "FINGER_1" -> GearSlot.FINGER1
            "FINGER_2" -> GearSlot.FINGER2
            "TRINKET_1" -> GearSlot.TRINKET1
            "TRINKET_2" -> GearSlot.TRINKET2
            "MAIN_HAND" -> GearSlot.MAIN_HAND
            "OFF_HAND" -> GearSlot.OFF_HAND
            "RANGED" -> GearSlot.RANGED
            "SHIRT", "TABARD" -> null
            else -> when (gearKey) {
                "head" -> GearSlot.HEAD
                "neck" -> GearSlot.NECK
                "shoulder" -> GearSlot.SHOULDERS
                "back" -> GearSlot.BACK
                "chest" -> GearSlot.CHEST
                "wrist" -> GearSlot.WRIST
                "hand" -> GearSlot.HANDS
                "waist" -> GearSlot.WAIST
                "leg" -> GearSlot.LEGS
                "foot" -> GearSlot.FEET
                "leftFinger" -> GearSlot.FINGER1
                "rightFinger" -> GearSlot.FINGER2
                "leftTrinket" -> GearSlot.TRINKET1
                "rightTrinket" -> GearSlot.TRINKET2
                "weapon" -> GearSlot.MAIN_HAND
                "offHand" -> GearSlot.OFF_HAND
                "ranged" -> GearSlot.RANGED
                else -> null
            }
        }
    }

    private fun parseRarity(raw: String?): ItemRarity = when (raw?.uppercase()) {
        "POOR", "COMMON" -> ItemRarity.COMMON
        "UNCOMMON" -> ItemRarity.UNCOMMON
        "RARE" -> ItemRarity.RARE
        "EPIC" -> ItemRarity.EPIC
        "LEGENDARY" -> ItemRarity.LEGENDARY
        else -> ItemRarity.COMMON
    }

    private fun buildMissingFieldsList(
        reportedStats: ArmoryReportedStats,
        equippedItems: List<EquippedSlotItem>,
        professions: List<ArmoryProfessionSnapshot>,
        talentsSummary: String?
    ): List<String> = buildList {
        if (reportedStats.itemLevel == null) add("Item level (not exposed by Forever Armory)")
        if (reportedStats.hitPct == null) add("Hit %")
        if (reportedStats.healingPower == null) add("Healing power")
        if (talentsSummary == null) add("Talent build")
        if (professions.isEmpty()) {
            add("Professions")
        }
        add("Known recipes (not exposed by Armory)")
        val presentSlots = equippedItems.map { it.slot }.toSet()
        val missingSlots = GearSlot.entries.filterNot { it in presentSlots }
        if (missingSlots.isNotEmpty()) {
            add("Empty / unequipped slots: ${missingSlots.joinToString(", ") { it.label }}")
        }
    }

    internal fun extractInitialStateJson(html: String): String? {
        // Primary: <script id="character-profile-mount-initial-state">var characterProfileInitialState = {...};</script>
        val markerRegex = Regex("""var\s+characterProfileInitialState\s*=\s*""")
        markerRegex.find(html)?.let { match ->
            extractBalancedJsonObject(html, match.range.last + 1)?.let { return it }
        }
        // Fallback: reactMounts entry with "id":"character-profile-mount" -> "initialState":{...}
        val mountIdx = html.indexOf("\"character-profile-mount\"")
        if (mountIdx >= 0) {
            val stateKeyIdx = html.indexOf("\"initialState\"", mountIdx)
            if (stateKeyIdx > mountIdx) {
                val colonIdx = html.indexOf(':', stateKeyIdx + 14)
                if (colonIdx > 0) {
                    extractBalancedJsonObject(html, colonIdx + 1)?.let { return it }
                }
            }
        }
        return null
    }

    private fun extractBalancedJsonObject(source: String, startFrom: Int): String? {
        var i = startFrom
        while (i < source.length && source[i].isWhitespace()) i++
        if (i >= source.length || source[i] != '{') return null

        val start = i
        var depth = 0
        var inString = false
        var escaped = false

        while (i < source.length) {
            val ch = source[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return source.substring(start, i + 1)
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    private fun buildAcceptLanguageHeader(locale: String): String {
        val parts = locale.split("-")
        return if (parts.size == 2) {
            val lang = parts[0].lowercase()
            val region = parts[1].uppercase()
            "$lang-$region,$lang;q=0.9,en;q=0.8"
        } else {
            "en-US,en;q=0.9"
        }
    }

    private fun readBoundedUtf8(input: java.io.InputStream, maxBytes: Int): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                val allowed = (maxBytes - total).coerceAtMost(read)
                if (allowed > 0) {
                    out.write(buffer, 0, allowed)
                    total += allowed
                }
                if (total >= maxBytes) break
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_REDIRECTS = 3
        private const val MAX_HTML_BYTES = 2 * 1024 * 1024 // 2 MB cap
    }
}
