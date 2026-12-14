package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.ItemDisplayResolver
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatRelativeAge
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ArmoryCharacterSearchCandidate(
    val armoryUrl: String,
    val slug: String,
    val name: String,
    val region: WowRegion,
    val level: Int? = null,
    val wowClass: WowClass? = null,
    val ruleset: WowRuleset? = null,
    val faction: WowFaction? = null,
    val guildName: String? = null
)

sealed class ArmoryCharacterSearchResult {
    data class Success(
        val query: String,
        val region: WowRegion,
        val candidates: List<ArmoryCharacterSearchCandidate>
    ) : ArmoryCharacterSearchResult()

    data class Failure(
        val userMessage: String,
        val technicalDetail: String
    ) : ArmoryCharacterSearchResult()
}

data class ArmoryGuildSearchCandidate(
    val guildUrl: String,
    val slug: String,
    val name: String,
    val region: WowRegion,
    val faction: WowFaction? = null,
    val ruleset: WowRuleset? = null
)

sealed class ArmoryGuildSearchResult {
    data class Success(
        val query: String,
        val region: WowRegion,
        val candidates: List<ArmoryGuildSearchCandidate>
    ) : ArmoryGuildSearchResult()

    data class Failure(
        val userMessage: String,
        val technicalDetail: String
    ) : ArmoryGuildSearchResult()
}

data class GuildRosterMemberSnapshot(
    val characterSlug: String,
    val name: String,
    val level: Int,
    val wowClass: WowClass? = null,
    val rankId: Int = -1,
    val rankName: String? = null,
    val raceName: String? = null,
    val armoryUrl: String? = null,
    val isOutdated: Boolean = false,
    val rosterSpecName: String? = null,
    val rosterRoleRaw: String? = null,
    val averageItemLevel: Int? = null,
    val isOnline: Boolean? = null,
    val zoneName: String? = null,
    val lastSeenEpochMs: Long? = null
) {
    val normalizedSlug: String
        get() = characterSlug.trim().lowercase(Locale.ROOT)

    /** True only when Blizzard returned a real level in 1..60; never fabricated from parser defaults. */
    val hasVerifiedLevel: Boolean
        get() = level in 1..60

    val displayLevel: String
        get() = if (hasVerifiedLevel) "Lv $level" else "Level unknown"

    /** True when Blizzard supplied a public Armory link for this member (false when Blizzard returned url=null). */
    val hasPublicArmoryProfile: Boolean
        get() = !armoryUrl.isNullOrBlank()

    val displayRank: String?
        get() = rankName?.takeIf { it.isNotBlank() } ?: when {
            rankId == 0 -> "Guild Master (Rank 0)"
            rankId > 0 -> "Rank $rankId"
            else -> null
        }
}

data class GuildSnapshot(
    val guildKey: String,
    val slug: String,
    val name: String,
    val region: WowRegion,
    val faction: WowFaction? = null,
    val ruleset: WowRuleset? = null,
    val memberCount: Int,
    val members: List<GuildRosterMemberSnapshot>,
    val observedAtEpochMs: Long,
    val guildUrl: String,
    val isComplete: Boolean = members.isNotEmpty() && members.size >= memberCount,
    val checkedMemberCount: Int = members.size
) {
    val maxLevelCount: Int
        get() = members.count { it.hasVerifiedLevel && it.level >= 60 }

    val verifiedLevelCount: Int
        get() = members.count { it.hasVerifiedLevel }

    val classCounts: Map<WowClass, Int>
        get() = members.mapNotNull { it.wowClass }.groupingBy { it }.eachCount()

    val isPartialRoster: Boolean
        get() = !isComplete || (memberCount > 0 && checkedMemberCount < memberCount) || (memberCount > 0 && members.size < memberCount)
}

enum class GuildMilestoneKind {
    HIT_MAX_LEVEL,
    LEVEL_UP,
    RANK_CHANGE,
    JOINED,
    LEFT,
    ROSTER_COUNT
}

data class GuildMilestone(
    val kind: GuildMilestoneKind,
    val headline: String,
    val detail: String,
    val characterSlug: String? = null,
    /** Confirmed level-up detail (both observations verified); null for other milestone kinds. */
    val memberName: String? = null,
    val fromLevel: Int? = null,
    val toLevel: Int? = null,
    /** Original epoch millis when this specific guild event was first detected. */
    val detectedAtMillis: Long? = null
) {
    fun effectiveDetectedAtMillis(fallbackObservedAt: Long?): Long? =
        detectedAtMillis?.takeIf { it > 0L } ?: fallbackObservedAt?.takeIf { it > 0L }
}

/** A confirmed guildmate level-up surfaced on Guild and as a one-time Campfire reaction. */
data class GuildLevelUpEvent(
    val guildKey: String,
    val memberName: String,
    val characterSlug: String,
    val fromLevel: Int,
    val toLevel: Int,
    val observedAtEpochMs: Long
) {
    /** Stable per member and level change so refreshes never mint a second reaction. */
    val arrivalKey: String
        get() = "guild_level|$guildKey|$characterSlug|$fromLevel|$toLevel"
    val activityLine: String
        get() = "$memberName reached Lv $toLevel · $fromLevel → $toLevel"
    val maruLine: String
        get() = "${memberName.trim().substringBefore(' ')} reached Lv $toLevel. Word travels."
    val levelChangeLabel: String
        get() = "Lv $fromLevel → $toLevel"
}

data class FollowedGuildRecord(
    val guildKey: String,
    val slug: String,
    val name: String,
    val region: WowRegion,
    val faction: WowFaction? = null,
    val ruleset: WowRuleset? = null,
    val guildUrl: String,
    val followedAtEpochMs: Long,
    val baseline: GuildSnapshot? = null,
    val latest: GuildSnapshot? = null,
    val previous: GuildSnapshot? = null,
    val lastCompleteSnapshot: GuildSnapshot? = baseline?.takeIf { it.isComplete },
    val lastCheckedAtEpochMs: Long? = null,
    val syncCount: Int = 0,
    val lastMilestones: List<GuildMilestone> = emptyList(),
    val lastMilestonesObservedAtEpochMs: Long? = null
) {
    val hasBaseline: Boolean
        get() = baseline != null && latest != null

    fun milestonesObservedAtEpochMs(): Long? =
        lastMilestones.mapNotNull { it.detectedAtMillis?.takeIf { ts -> ts > 0L } }.maxOrNull()
            ?: lastMilestonesObservedAtEpochMs
            ?: lastCheckedAtEpochMs
            ?: latest?.observedAtEpochMs

    fun recentMilestones(
        nowMs: Long,
        maxAgeMs: Long = GuildLedger.MILESTONE_EXPIRY_MS
    ): List<GuildMilestone> {
        if (syncCount <= 1 || lastMilestones.isEmpty()) return emptyList()
        val fallbackObservedAt = lastMilestonesObservedAtEpochMs
            ?: lastCheckedAtEpochMs
            ?: latest?.observedAtEpochMs
        return lastMilestones.mapNotNull { milestone ->
            val observedAt = milestone.effectiveDetectedAtMillis(fallbackObservedAt) ?: return@mapNotNull null
            if (observedAt <= 0L) return@mapNotNull null
            if (nowMs - observedAt > maxAgeMs) return@mapNotNull null
            if (milestone.detectedAtMillis == observedAt) milestone
            else milestone.copy(detectedAtMillis = observedAt)
        }.sortedByDescending { it.detectedAtMillis ?: 0L }
    }

    /**
     * Filters confirmed guild milestones for the Campfire feed using shorter automatic retention:
     * - [GuildMilestoneKind.JOINED]: hidden once older than 8 hours
     * - [GuildMilestoneKind.LEVEL_UP] / [GuildMilestoneKind.HIT_MAX_LEVEL] (and other routine events): hidden once older than 24 hours
     * The Guild tab continues to use [recentMilestones] (7 days) so recent roster activity remains reviewable.
     */
    fun campfireRecentMilestones(nowMs: Long): List<GuildMilestone> =
        recentMilestones(nowMs).filter { milestone ->
            val observedAt = milestone.detectedAtMillis ?: return@filter false
            val ageMs = nowMs - observedAt
            when (milestone.kind) {
                GuildMilestoneKind.JOINED -> ageMs <= GuildLedger.CAMPFIRE_JOIN_EXPIRY_MS
                GuildMilestoneKind.LEVEL_UP,
                GuildMilestoneKind.HIT_MAX_LEVEL -> ageMs <= GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
                GuildMilestoneKind.LEFT,
                GuildMilestoneKind.RANK_CHANGE,
                GuildMilestoneKind.ROSTER_COUNT -> ageMs <= GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
            }
        }
}

/**
 * Single source of truth for which guild is shown on BOTH Campfire and the dedicated Guild screen.
 * Prefers the active character's verified guild (matched strictly by region + stable guild slug).
 * Never silently falls back to `followedGuilds.firstOrNull()` for an unguilded or different-guild character.
 */
data class ActiveGuildSelection(
    val verifiedGuildName: String?,
    val verifiedGuildRegion: WowRegion,
    val verifiedGuildKey: String?,
    val resolvedGuild: FollowedGuildRecord?,
    val isManuallySelected: Boolean,
    val hasOtherFollowedGuilds: Boolean
) {
    val needsFollowVerifiedGuild: Boolean
        get() = resolvedGuild == null && verifiedGuildName != null && verifiedGuildKey != null
}

data class FilteredGuildRosterResult(
    val members: List<GuildRosterMemberSnapshot>,
    val totalCachedCount: Int,
    val verifiedCheckedCount: Int,
    val nearbyMatchCount: Int
)

data class CampfireGuildEventLine(
    val headline: String,
    val ageLabel: String,
    val detectedAtMillis: Long
)

data class CampfireGuildRowSummary(
    val title: String,
    val subtitle: String,
    val ageLabel: String,
    val isManuallySelected: Boolean,
    val isActionPrompt: Boolean = false,
    val eventKey: String = "",
    val isOffline: Boolean = false,
    val eventLines: List<CampfireGuildEventLine> = emptyList(),
    val overflowCount: Int = 0
)

sealed class GuildFetchResult {
    data class Success(val snapshot: GuildSnapshot) : GuildFetchResult()
    data class Failure(
        val userMessage: String,
        val technicalDetail: String
    ) : GuildFetchResult()
}

object GuildLedger {
    const val MILESTONE_EXPIRY_MS: Long = 7L * 24L * 60L * 60L * 1000L
    const val CAMPFIRE_JOIN_EXPIRY_MS: Long = 8L * 60L * 60L * 1000L
    const val CAMPFIRE_LEVEL_UP_EXPIRY_MS: Long = 24L * 60L * 60L * 1000L

    fun slugify(rawName: String): String =
        rawName.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("""['’]"""), "")
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-')

    fun guildKey(region: WowRegion, slug: String): String =
        "${region.code.lowercase(Locale.ROOT)}|${slug.trim().lowercase(Locale.ROOT)}"

    private val knownRegionCodes = setOf("eu", "us", "kr", "tw")

    fun canonicalGuildUrl(region: WowRegion, slug: String, locale: String = "en-us"): String =
        "https://worldofwarcraft.blizzard.com/${normalizeLocale(locale)}/forever/${region.code.lowercase(Locale.ROOT)}/armory/guild/${slug.trim().lowercase(Locale.ROOT)}"

    fun canonicalCharacterUrl(region: WowRegion, slug: String, locale: String = "en-us"): String =
        "https://worldofwarcraft.blizzard.com/${normalizeLocale(locale)}/forever/${region.code.lowercase(Locale.ROOT)}/armory/character/${slug.trim().lowercase(Locale.ROOT)}"

    private fun normalizeLocale(raw: String?): String {
        val clean = raw?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT).orEmpty()
        return if (Regex("""^[a-z]{2}-[a-z]{2}$""").matches(clean)) clean else "en-us"
    }

    /**
     * Extracts the character slug from any official Blizzard Forever character URL or GraphQL `_id`:
     * - Web Armory: `https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/drug-freeyth`
     * - GraphQL `character.url`: `/en_us/character/eu/drug-freeyth` (region BEFORE slug!)
     * - Legacy `/character/<slug>` (strictly rejecting bare region codes like `eu`/`us`)
     * - GraphQL `character._id`: `eu-drug-freeyth`
     */
    fun extractCharacterSlug(
        rawUrl: String?,
        rawGraphqlId: String? = null,
        fallbackName: String? = null,
        region: WowRegion? = null
    ): String {
        val url = rawUrl?.trim().orEmpty()
        if (url.isNotBlank()) {
            // 1. Official Web Armory path: /forever/<region>/armory/character/<slug>
            Regex("""/forever/(?:eu|us|kr|tw)/armory/character/([a-z0-9%-]+)/?""", RegexOption.IGNORE_CASE)
                .find(url)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotBlank() && it !in knownRegionCodes }
                ?.let { return it }

            // 2. Blizzard GraphQL roster `character.url`: /en_us/character/<region>/<slug>
            Regex("""/character/(?:eu|us|kr|tw)/([a-z0-9%-]+)/?""", RegexOption.IGNORE_CASE)
                .find(url)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotBlank() && it !in knownRegionCodes }
                ?.let { return it }

            // 3. Fallback /character/<slug> only when not a region token
            Regex("""/character/([a-z0-9%-]+)/?""", RegexOption.IGNORE_CASE)
                .find(url)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotBlank() && it !in knownRegionCodes }
                ?.let { return it }
        }

        // 4. Blizzard GraphQL `_id` format: "<region>-<slug>" (e.g. "eu-elorah-dahna")
        val id = rawGraphqlId?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (id.isNotBlank()) {
            val regionPrefix = region?.code?.lowercase(Locale.ROOT)
            val stripped = when {
                regionPrefix != null && id.startsWith("$regionPrefix-") -> id.removePrefix("$regionPrefix-")
                knownRegionCodes.any { id.startsWith("$it-") } -> id.substringAfter('-')
                else -> id
            }
            if (stripped.isNotBlank() && stripped !in knownRegionCodes) {
                return stripped
            }
        }

        return fallbackName?.let(::slugify).orEmpty()
    }

    /**
     * Converts a Blizzard-supplied `character.url` (e.g. `/en_us/character/eu/gloria-lewiz` or full
     * `/en-us/forever/eu/armory/character/gloria-lewiz`) into a verified HTTPS Forever Armory URL.
     * Returns `null` if Blizzard omitted `character.url` (e.g. a Level 1 character with no public page).
     */
    fun resolveCanonicalCharacterUrl(
        rawBlizzardUrl: String?,
        fallbackRegion: WowRegion,
        rawRegion: String? = null
    ): String? {
        val url = rawBlizzardUrl?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: return null

        val slug = extractCharacterSlug(rawUrl = url, region = fallbackRegion)
            .takeIf { it.isNotBlank() && it !in knownRegionCodes }
            ?: return null

        val urlRegionCode = Regex("""/(?:forever|character)/(eu|us)/""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
            ?: rawRegion?.trim()?.uppercase(Locale.ROOT)?.takeIf { it == "EU" || it == "US" }
        val resolvedRegion = urlRegionCode?.let { WowRegion.fromCode(it) } ?: fallbackRegion
        return canonicalCharacterUrl(resolvedRegion, slug, locale = "en-us")
    }

    /**
     * Computes verifiable milestones between two confirmed guild snapshots.
     * Order-independent and idempotent: two snapshots with the same roster and levels
     * ALWAYS produce an empty list (zero false milestones).
     */
    fun diff(old: GuildSnapshot, new: GuildSnapshot): List<GuildMilestone> {
        if (old.guildKey != new.guildKey) return emptyList()

        val oldBySlug = old.members
            .filter { it.normalizedSlug.isNotBlank() }
            .associateBy { it.normalizedSlug }
        val newBySlug = new.members
            .filter { it.normalizedSlug.isNotBlank() }
            .associateBy { it.normalizedSlug }

        val detectedAt = new.observedAtEpochMs.takeIf { it > 0L }
        val milestones = mutableListOf<GuildMilestone>()

        if (oldBySlug.isNotEmpty() && newBySlug.isNotEmpty()) {
            // 1. Level-ups & hitting level 60 (only when both observations have verified levels in 1..60)
            val levelChanges = newBySlug.values
                .mapNotNull { after ->
                    val before = oldBySlug[after.normalizedSlug] ?: return@mapNotNull null
                    if (before.hasVerifiedLevel && after.hasVerifiedLevel && after.level > before.level) {
                        Triple(before, after, after.level - before.level)
                    } else null
                }
                .sortedWith(
                    compareByDescending<Triple<GuildRosterMemberSnapshot, GuildRosterMemberSnapshot, Int>> { it.second.level >= 60 }
                        .thenByDescending { it.third }
                        .thenBy { it.second.name.lowercase(Locale.ROOT) }
                )

            levelChanges.forEach { (before, after, gain) ->
                if (before.level < 60 && after.level >= 60) {
                    milestones += GuildMilestone(
                        kind = GuildMilestoneKind.HIT_MAX_LEVEL,
                        headline = "${after.name} hit Level ${after.level}!",
                        detail = "Up from Lv ${before.level} (+$gain)${after.wowClass?.let { " · ${it.displayName}" }.orEmpty()}",
                        characterSlug = after.normalizedSlug,
                        memberName = after.name,
                        fromLevel = before.level,
                        toLevel = after.level,
                        detectedAtMillis = detectedAt
                    )
                } else {
                    milestones += GuildMilestone(
                        kind = GuildMilestoneKind.LEVEL_UP,
                        headline = "${after.name} reached Lv ${after.level} (+$gain)",
                        detail = "Up from Lv ${before.level}${after.wowClass?.let { " · ${it.displayName}" }.orEmpty()}",
                        characterSlug = after.normalizedSlug,
                        memberName = after.name,
                        fromLevel = before.level,
                        toLevel = after.level,
                        detectedAtMillis = detectedAt
                    )
                }
            }

            // 2. Confirmed rank changes among continuing members (only when both observations carry a verified rank)
            val rankChanges = newBySlug.values
                .mapNotNull { after ->
                    val before = oldBySlug[after.normalizedSlug] ?: return@mapNotNull null
                    val idChanged = before.rankId >= 0 && after.rankId >= 0 && before.rankId != after.rankId
                    val nameChanged = !before.rankName.isNullOrBlank() &&
                        !after.rankName.isNullOrBlank() &&
                        !before.rankName.equals(after.rankName, ignoreCase = true)
                    if (idChanged || nameChanged) before to after else null
                }
                .sortedBy { it.second.name.lowercase(Locale.ROOT) }

            rankChanges.forEach { (before, after) ->
                val verb = if (before.rankId >= 0 && after.rankId >= 0 && after.rankId < before.rankId) "promoted to" else "moved to"
                val beforeLabel = before.displayRank ?: "previous rank"
                val afterLabel = after.displayRank ?: "new rank"
                milestones += GuildMilestone(
                    kind = GuildMilestoneKind.RANK_CHANGE,
                    headline = "${after.name} $verb $afterLabel",
                    detail = "$beforeLabel → $afterLabel · ${after.displayLevel}${after.wowClass?.let { " ${it.displayName}" }.orEmpty()}",
                    characterSlug = after.normalizedSlug,
                    memberName = after.name,
                    detectedAtMillis = detectedAt
                )
            }

            // 3. Joined / departed members — strictly ONLY when both observations are complete so partial pages never fabricate joins/departures
            if (old.isComplete && new.isComplete) {
                val joined = newBySlug.values
                    .filter { it.normalizedSlug !in oldBySlug }
                    .sortedBy { it.name.lowercase(Locale.ROOT) }
                if (joined.size == 1) {
                    val m = joined.first()
                    milestones += GuildMilestone(
                        kind = GuildMilestoneKind.JOINED,
                        headline = "${m.name} joined ${new.name}",
                        detail = "${m.displayLevel}${m.wowClass?.let { " ${it.displayName}" }.orEmpty()}",
                        characterSlug = m.normalizedSlug,
                        memberName = m.name,
                        detectedAtMillis = detectedAt
                    )
                } else if (joined.size > 1) {
                    val previewNames = joined.take(3).joinToString(", ") { it.name } +
                        if (joined.size > 3) " +${joined.size - 3} more" else ""
                    milestones += GuildMilestone(
                        kind = GuildMilestoneKind.JOINED,
                        headline = "${joined.size} new members joined",
                        detail = previewNames,
                        detectedAtMillis = detectedAt
                    )
                }

                val left = oldBySlug.values
                    .filter { it.normalizedSlug !in newBySlug }
                    .sortedBy { it.name.lowercase(Locale.ROOT) }
                if (left.size == 1) {
                    val m = left.first()
                    milestones += GuildMilestone(
                        kind = GuildMilestoneKind.LEFT,
                        headline = "${m.name} left ${new.name}",
                        detail = "Was ${m.displayLevel}${m.wowClass?.let { " ${it.displayName}" }.orEmpty()}",
                        characterSlug = m.normalizedSlug,
                        memberName = m.name,
                        detectedAtMillis = detectedAt
                    )
                } else if (left.size > 1) {
                    milestones += GuildMilestone(
                        kind = GuildMilestoneKind.LEFT,
                        headline = "${left.size} members departed",
                        detail = left.take(3).joinToString(", ") { it.name } +
                            if (left.size > 3) " +${left.size - 3} more" else "",
                        detectedAtMillis = detectedAt
                    )
                }
            }
        } else if (old.memberCount > 0 && new.memberCount > 0 && old.memberCount != new.memberCount) {
            val delta = new.memberCount - old.memberCount
            val sign = if (delta > 0) "+" else ""
            milestones += GuildMilestone(
                kind = GuildMilestoneKind.ROSTER_COUNT,
                headline = "Guild roster ${if (delta > 0) "grew" else "changed"} ($sign$delta)",
                detail = "${old.memberCount} → ${new.memberCount} members",
                detectedAtMillis = detectedAt
            )
        }

        return milestones
    }

    /**
     * Stable deduplication key `(guildKey, character, eventType, targetValue)` so repeated
     * roster syncs preserve each event's original [GuildMilestone.detectedAtMillis].
     */
    fun milestoneEventKey(guildKey: String, milestone: GuildMilestone): String {
        val normalizedGuild = guildKey.trim().lowercase(Locale.ROOT)
        val actor = (milestone.characterSlug?.takeIf { it.isNotBlank() }
            ?: milestone.memberName?.let(::slugify)?.takeIf { it.isNotBlank() }
            ?: milestone.headline.trim().lowercase(Locale.ROOT))
            .trim()
            .lowercase(Locale.ROOT)
        val typeAndTarget = when (milestone.kind) {
            GuildMilestoneKind.LEVEL_UP, GuildMilestoneKind.HIT_MAX_LEVEL -> {
                val targetLevel = milestone.toLevel?.toString()
                    ?: Regex("""(?:Lv|Level)\s+(\d+)""", RegexOption.IGNORE_CASE)
                        .find(milestone.headline)?.groupValues?.getOrNull(1)
                    ?: milestone.headline.trim().lowercase(Locale.ROOT)
                "LEVEL:$targetLevel"
            }
            GuildMilestoneKind.JOINED -> "JOIN:$normalizedGuild"
            GuildMilestoneKind.LEFT -> "LEFT:$normalizedGuild"
            GuildMilestoneKind.RANK_CHANGE -> "RANK:${milestone.headline.trim().lowercase(Locale.ROOT)}"
            GuildMilestoneKind.ROSTER_COUNT -> "ROSTER:${milestone.detail.trim().lowercase(Locale.ROOT)}"
        }
        return "$normalizedGuild|$actor|$typeAndTarget"
    }

    /**
     * Merges [existing] and [incoming] guild milestones for [guildKey], deduplicating by
     * [milestoneEventKey] so each event retains its original [GuildMilestone.detectedAtMillis]
     * across subsequent roster refreshes, while pruning individually expired events.
     */
    fun mergeMilestones(
        guildKey: String,
        existing: List<GuildMilestone>,
        existingFallbackObservedAt: Long?,
        incoming: List<GuildMilestone>,
        incomingFallbackObservedAt: Long?,
        nowMs: Long,
        maxAgeMs: Long = MILESTONE_EXPIRY_MS
    ): List<GuildMilestone> {
        fun isExpired(ts: Long?): Boolean =
            nowMs > 0L && ts != null && ts > 0L && (nowMs - ts) > maxAgeMs

        val mergedByKey = LinkedHashMap<String, GuildMilestone>()
        existing.forEach { raw ->
            val resolvedTs = raw.effectiveDetectedAtMillis(existingFallbackObservedAt)
            if (isExpired(resolvedTs)) return@forEach
            val normalized = if (raw.detectedAtMillis == resolvedTs) raw else raw.copy(detectedAtMillis = resolvedTs)
            val key = milestoneEventKey(guildKey, normalized)
            val prior = mergedByKey[key]
            if (prior == null) {
                mergedByKey[key] = normalized
            } else {
                val earliestTs = listOfNotNull(prior.detectedAtMillis, normalized.detectedAtMillis)
                    .filter { it > 0L }
                    .minOrNull()
                mergedByKey[key] = prior.copy(detectedAtMillis = earliestTs)
            }
        }
        incoming.forEach { raw ->
            val resolvedTs = raw.effectiveDetectedAtMillis(incomingFallbackObservedAt)
            if (isExpired(resolvedTs)) return@forEach
            val normalized = if (raw.detectedAtMillis == resolvedTs) raw else raw.copy(detectedAtMillis = resolvedTs)
            val key = milestoneEventKey(guildKey, normalized)
            val prior = mergedByKey[key]
            if (prior == null) {
                mergedByKey[key] = normalized
            } else {
                // Preserve the original detectedAtMillis when the same event is seen again
                val originalTs = listOfNotNull(prior.detectedAtMillis, normalized.detectedAtMillis)
                    .filter { it > 0L }
                    .minOrNull()
                mergedByKey[key] = prior.copy(detectedAtMillis = originalTs)
            }
        }
        return mergedByKey.values.sortedByDescending { it.detectedAtMillis ?: 0L }
    }

    /**
     * Returns guildmates closest to [activeLevel] (excluding the active character itself) for
     * first-visit usefulness ("Who's near my level?"). Never claims online or LFG status.
     *
     * Prefers members within ±[window] levels (default ±5). Sorts strictly by
     * `abs(member.level - activeLevel)` ascending, tie-breaking by closest higher level, then name.
     * Returns `(members, true)` when near-level matches exist, or `(closestMembers, false)` when
     * falling back to "Closest in guild".
     */
    fun membersNearLevel(
        snapshot: GuildSnapshot,
        activeLevel: Int,
        activeCharacterName: String? = null,
        activeCharacterSlug: String? = null,
        window: Int = 5,
        limit: Int = 6
    ): Pair<List<GuildRosterMemberSnapshot>, Boolean> {
        val selfSlug = activeCharacterSlug?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val derivedSlug = activeCharacterName?.let(::slugify)?.takeIf { it.isNotBlank() }
        val selfName = activeCharacterName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val closestComparator = compareBy<GuildRosterMemberSnapshot> { kotlin.math.abs(it.level - activeLevel) }
            .thenByDescending { it.level }
            .thenBy { it.name.lowercase(Locale.ROOT) }
        val others = snapshot.members
            .filter { it.hasVerifiedLevel }
            .filterNot { m ->
                (selfSlug != null && m.normalizedSlug == selfSlug) ||
                    (derivedSlug != null && m.normalizedSlug == derivedSlug) ||
                    (selfName != null && m.name.trim().lowercase(Locale.ROOT) == selfName)
            }
            .sortedWith(closestComparator)
        val withinWindow = others
            .filter { kotlin.math.abs(it.level - activeLevel) <= window }
            .take(limit)
        if (withinWindow.isNotEmpty()) return withinWindow to true
        return others.take(limit) to false
    }

    /**
     * Records a new confirmed guild snapshot into [existing], establishing a baseline on first sync
     * and strictly emitting zero milestones when an identical snapshot is synced again.
     * Protects a complete baseline roster from being overwritten by a partial/truncated response.
     */
    fun recordSync(existing: FollowedGuildRecord?, incoming: GuildSnapshot): FollowedGuildRecord {
        if (existing == null || existing.baseline == null || existing.latest == null) {
            return FollowedGuildRecord(
                guildKey = incoming.guildKey,
                slug = incoming.slug,
                name = incoming.name,
                region = incoming.region,
                faction = incoming.faction ?: existing?.faction,
                ruleset = incoming.ruleset ?: existing?.ruleset,
                guildUrl = incoming.guildUrl,
                followedAtEpochMs = existing?.followedAtEpochMs ?: incoming.observedAtEpochMs,
                baseline = incoming,
                latest = incoming,
                previous = null,
                lastCompleteSnapshot = incoming.takeIf { it.isComplete },
                lastCheckedAtEpochMs = incoming.observedAtEpochMs,
                syncCount = (existing?.syncCount ?: 0) + 1,
                lastMilestones = emptyList(),
                lastMilestonesObservedAtEpochMs = null
            )
        }

        // Heal legacy cached snapshots corrupted by the old `/character/<region>/` regex bug (slug == "eu"/"us")
        val legacyCorrupted = existing.latest.members.any { it.normalizedSlug in knownRegionCodes }
        if (legacyCorrupted) {
            return existing.copy(
                name = incoming.name.ifBlank { existing.name },
                faction = incoming.faction ?: existing.faction,
                ruleset = incoming.ruleset ?: existing.ruleset,
                guildUrl = incoming.guildUrl.ifBlank { existing.guildUrl },
                baseline = incoming,
                latest = incoming,
                previous = null,
                lastCompleteSnapshot = incoming.takeIf { it.isComplete },
                lastCheckedAtEpochMs = incoming.observedAtEpochMs,
                syncCount = 1,
                lastMilestones = emptyList(),
                lastMilestonesObservedAtEpochMs = null
            )
        }

        val lastComplete = existing.lastCompleteSnapshot
            ?: existing.latest.takeIf { it.isComplete }
            ?: existing.baseline.takeIf { it.isComplete }

        // Diff continuing member level/rank updates against the latest snapshot;
        // if recovering from partial reads back to a complete snapshot, compare joins/departures
        // against the last complete baseline rather than inventing departures from missing partial rows.
        val primaryMilestones = diff(existing.latest, incoming)
        val milestones = if (!existing.latest.isComplete && incoming.isComplete && lastComplete != null) {
            val membershipMilestones = diff(lastComplete, incoming)
                .filter { it.kind == GuildMilestoneKind.JOINED || it.kind == GuildMilestoneKind.LEFT }
            primaryMilestones + membershipMilestones
        } else {
            primaryMilestones
        }

        val existingFallbackObservedAt = existing.lastMilestonesObservedAtEpochMs
            ?: existing.lastCheckedAtEpochMs
            ?: existing.latest.observedAtEpochMs
        val incomingObservedAt = incoming.observedAtEpochMs.takeIf { it > 0L } ?: existing.lastCheckedAtEpochMs
        val nextMilestones = mergeMilestones(
            guildKey = existing.guildKey,
            existing = existing.lastMilestones,
            existingFallbackObservedAt = existingFallbackObservedAt,
            incoming = milestones,
            incomingFallbackObservedAt = incomingObservedAt,
            nowMs = incoming.observedAtEpochMs.takeIf { it > 0L } ?: 0L
        )
        val nextMilestonesObservedAt = nextMilestones
            .mapNotNull { it.detectedAtMillis?.takeIf { ts -> ts > 0L } }
            .maxOrNull()

        val updatedPrevious = if (milestones.isNotEmpty()) existing.latest else existing.previous
        val existingBySlug = existing.latest.members
            .filter { it.normalizedSlug.isNotBlank() }
            .associateBy { it.normalizedSlug }
        // Never regress a member's verified level backward if a lagging roster endpoint still
        // reports an older level after a fresher individual Armory refresh already observed a level-up.
        fun nonRegressingMember(candidate: GuildRosterMemberSnapshot): GuildRosterMemberSnapshot {
            val prev = existingBySlug[candidate.normalizedSlug] ?: return candidate
            val keepPrevLevel = prev.hasVerifiedLevel && (!candidate.hasVerifiedLevel || prev.level > candidate.level)
            return if (keepPrevLevel || (candidate.wowClass == null && prev.wowClass != null)) {
                candidate.copy(
                    level = if (keepPrevLevel) prev.level else candidate.level,
                    wowClass = candidate.wowClass ?: prev.wowClass
                )
            } else {
                candidate
            }
        }
        val mergedLatest = when {
            incoming.members.isEmpty() && existing.latest.members.isNotEmpty() -> {
                // Never clobber a previously captured roster with an empty roster
                existing.latest.copy(
                    memberCount = incoming.memberCount.coerceAtLeast(existing.latest.memberCount),
                    observedAtEpochMs = incoming.observedAtEpochMs,
                    isComplete = false,
                    checkedMemberCount = 0
                )
            }
            !incoming.isComplete && existing.latest.members.isNotEmpty() -> {
                // Keep the cached complete/larger roster usable across one or more partial reads,
                // while accurately tracking how many members were checked in this partial response.
                val incomingBySlug = incoming.members
                    .map(::nonRegressingMember)
                    .associateBy { it.normalizedSlug }
                val existingSlugs = existing.latest.members.map { it.normalizedSlug }.toSet()
                val mergedMembers = existing.latest.members.map { prev ->
                    incomingBySlug[prev.normalizedSlug] ?: prev
                } + incoming.members.filter { it.normalizedSlug !in existingSlugs }
                existing.latest.copy(
                    memberCount = incoming.memberCount.coerceAtLeast(mergedMembers.size),
                    members = mergedMembers.distinctBy { it.normalizedSlug },
                    observedAtEpochMs = incoming.observedAtEpochMs,
                    isComplete = false,
                    checkedMemberCount = incoming.checkedMemberCount.coerceAtMost(incoming.members.size)
                )
            }
            else -> incoming.copy(members = incoming.members.map(::nonRegressingMember))
        }
        return existing.copy(
            name = incoming.name.ifBlank { existing.name },
            faction = incoming.faction ?: existing.faction,
            ruleset = incoming.ruleset ?: existing.ruleset,
            guildUrl = incoming.guildUrl.ifBlank { existing.guildUrl },
            latest = mergedLatest,
            previous = updatedPrevious,
            lastCompleteSnapshot = if (incoming.isComplete) mergedLatest else lastComplete,
            lastCheckedAtEpochMs = incoming.observedAtEpochMs,
            syncCount = existing.syncCount + 1,
            lastMilestones = nextMilestones,
            lastMilestonesObservedAtEpochMs = nextMilestonesObservedAt
        )
    }

    /**
     * Propagates a verified individual Armory level observation into [existing] without touching
     * unrelated members or duplicating milestones when the guild roster later catches up.
     */
    fun recordMemberArmoryLevelUpdate(
        existing: FollowedGuildRecord,
        characterSlug: String,
        verifiedLevel: Int,
        observedAtEpochMs: Long,
        wowClass: WowClass? = null,
        memberName: String? = null
    ): FollowedGuildRecord {
        if (verifiedLevel !in 1..60) return existing
        val slug = characterSlug.trim().lowercase(Locale.ROOT)
        val latest = existing.latest ?: return existing
        if (slug.isBlank()) return existing
        val before = latest.members.firstOrNull { it.normalizedSlug == slug } ?: return existing

        val levelImproved = !before.hasVerifiedLevel || verifiedLevel > before.level
        val needsClassFill = before.wowClass == null && wowClass != null
        if (!levelImproved && !needsClassFill) return existing

        val nextLevel = if (levelImproved) verifiedLevel else before.level
        val updatedMember = before.copy(
            level = nextLevel,
            wowClass = before.wowClass ?: wowClass,
            name = before.name.ifBlank { memberName.orEmpty() }
        )
        val updatedLatest = latest.copy(
            members = latest.members.map { if (it.normalizedSlug == slug) updatedMember else it }
        )
        val updatedLastComplete = existing.lastCompleteSnapshot?.let { snap ->
            if (snap.members.any { it.normalizedSlug == slug }) {
                snap.copy(members = snap.members.map { if (it.normalizedSlug == slug) updatedMember else it })
            } else snap
        }

        if (!before.hasVerifiedLevel || verifiedLevel <= before.level) {
            return existing.copy(
                latest = updatedLatest,
                lastCompleteSnapshot = updatedLastComplete
            )
        }

        val existingFallbackObservedAt = existing.lastMilestonesObservedAtEpochMs
            ?: existing.lastCheckedAtEpochMs
            ?: existing.latest.observedAtEpochMs
        val effectiveObservedAt = observedAtEpochMs.takeIf { it > 0L } ?: existingFallbackObservedAt
        val gain = verifiedLevel - before.level
        val newMilestone = if (before.level < 60 && verifiedLevel >= 60) {
            GuildMilestone(
                kind = GuildMilestoneKind.HIT_MAX_LEVEL,
                headline = "${updatedMember.name} hit Level $verifiedLevel!",
                detail = "Up from Lv ${before.level} (+$gain)${updatedMember.wowClass?.let { " · ${it.displayName}" }.orEmpty()}",
                characterSlug = slug,
                memberName = updatedMember.name,
                fromLevel = before.level,
                toLevel = verifiedLevel,
                detectedAtMillis = effectiveObservedAt.takeIf { it > 0L }
            )
        } else {
            GuildMilestone(
                kind = GuildMilestoneKind.LEVEL_UP,
                headline = "${updatedMember.name} reached Lv $verifiedLevel (+$gain)",
                detail = "Up from Lv ${before.level}${updatedMember.wowClass?.let { " · ${it.displayName}" }.orEmpty()}",
                characterSlug = slug,
                memberName = updatedMember.name,
                fromLevel = before.level,
                toLevel = verifiedLevel,
                detectedAtMillis = effectiveObservedAt.takeIf { it > 0L }
            )
        }

        // Keep older unrelated events (like earlier guild joins) with their original timestamps,
        // while superseding any lower-level milestone for this same member.
        val priorWithoutSuperseded = existing.lastMilestones.filterNot { m ->
            m.characterSlug.equals(slug, ignoreCase = true) &&
                (m.kind == GuildMilestoneKind.LEVEL_UP || m.kind == GuildMilestoneKind.HIT_MAX_LEVEL) &&
                (m.toLevel == null || m.toLevel < verifiedLevel)
        }
        val mergedMilestones = mergeMilestones(
            guildKey = existing.guildKey,
            existing = priorWithoutSuperseded,
            existingFallbackObservedAt = existingFallbackObservedAt,
            incoming = listOf(newMilestone),
            incomingFallbackObservedAt = effectiveObservedAt.takeIf { it > 0L },
            nowMs = effectiveObservedAt
        )
        val mergedNewestAt = mergedMilestones
            .mapNotNull { it.detectedAtMillis?.takeIf { ts -> ts > 0L } }
            .maxOrNull()

        return existing.copy(
            latest = updatedLatest,
            previous = latest,
            lastCompleteSnapshot = updatedLastComplete,
            syncCount = maxOf(existing.syncCount, 2),
            lastMilestones = mergedMilestones,
            lastMilestonesObservedAtEpochMs = mergedNewestAt ?: existing.lastMilestonesObservedAtEpochMs
        )
    }

    /**
     * Resolves which guild Campfire and the Guild screen should display for [activeCharacter].
     *
     * Priority:
     * 1. Explicit manual selection ([manualSelectedGuildKey]) if still in [followedGuilds].
     *    Labeled [ActiveGuildSelection.isManuallySelected] = true whenever it differs from the
     *    active character's verified guild key.
     * 2. Active character's verified guild matched strictly by region + stable slug (`guildKey`).
     * 3. Otherwise `resolvedGuild = null` — never silently falls back to `followedGuilds.firstOrNull()`.
     */
    fun resolveActiveGuildSelection(
        activeCharacter: ForeverCharacter?,
        savedArmoryProfile: SavedArmoryProfileRecord?,
        followedGuilds: List<FollowedGuildRecord>,
        fallbackRegion: WowRegion = WowRegion.EU,
        manualSelectedGuildKey: String? = null
    ): ActiveGuildSelection {
        val verifiedRegion = activeCharacter?.region ?: fallbackRegion
        val profileBelongsToActive = activeCharacter == null ||
            savedArmoryProfile == null ||
            savedArmoryProfile.characterId == activeCharacter.id ||
            savedArmoryProfile.cachedCharacter?.id == activeCharacter.id ||
            (savedArmoryProfile.cachedCharacter?.name.equals(activeCharacter.name, ignoreCase = true) &&
                savedArmoryProfile.cachedCharacter?.region == activeCharacter.region)
        val verifiedGuildName = if (profileBelongsToActive) {
            savedArmoryProfile?.guildName?.trim()?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val verifiedGuildKey = verifiedGuildName?.let { name ->
            val slug = slugify(name)
            if (slug.isNotBlank()) guildKey(verifiedRegion, slug) else null
        }

        val manualMatch = manualSelectedGuildKey
            ?.takeIf { it.isNotBlank() }
            ?.let { key -> followedGuilds.firstOrNull { it.guildKey == key } }
        if (manualMatch != null) {
            return ActiveGuildSelection(
                verifiedGuildName = verifiedGuildName,
                verifiedGuildRegion = verifiedRegion,
                verifiedGuildKey = verifiedGuildKey,
                resolvedGuild = manualMatch,
                isManuallySelected = manualMatch.guildKey != verifiedGuildKey,
                hasOtherFollowedGuilds = followedGuilds.any { it.guildKey != manualMatch.guildKey }
            )
        }

        val verifiedSlug = verifiedGuildName?.let(::slugify)?.takeIf { it.isNotBlank() }
        val verifiedMatch = if (verifiedGuildKey != null && verifiedSlug != null) {
            followedGuilds.firstOrNull {
                it.guildKey == verifiedGuildKey ||
                    (it.region == verifiedRegion && it.slug.equals(verifiedSlug, ignoreCase = true))
            }
        } else {
            null
        }
        if (verifiedMatch != null) {
            return ActiveGuildSelection(
                verifiedGuildName = verifiedGuildName,
                verifiedGuildRegion = verifiedRegion,
                verifiedGuildKey = verifiedGuildKey,
                resolvedGuild = verifiedMatch,
                isManuallySelected = false,
                hasOtherFollowedGuilds = followedGuilds.any { it.guildKey != verifiedMatch.guildKey }
            )
        }

        return ActiveGuildSelection(
            verifiedGuildName = verifiedGuildName,
            verifiedGuildRegion = verifiedRegion,
            verifiedGuildKey = verifiedGuildKey,
            resolvedGuild = null,
            isManuallySelected = false,
            hasOtherFollowedGuilds = followedGuilds.isNotEmpty()
        )
    }

    /**
     * Filters and sorts cached guild roster members for the dedicated Guild screen.
     *
     * When [nearLevelOnly] is enabled, compares verified levels ONLY (`member.hasVerifiedLevel`)
     * within ±[window] of [activeLevel] (excluding the active character itself) and NEVER
     * promotes a distant level-1 character as a leveling match.
     */
    fun filterGuildRoster(
        snapshot: GuildSnapshot,
        query: String,
        nearLevelOnly: Boolean,
        activeLevel: Int?,
        activeCharacterName: String? = null,
        activeCharacterSlug: String? = null,
        window: Int = 5
    ): FilteredGuildRosterResult {
        val selfSlug = activeCharacterSlug?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val derivedSlug = activeCharacterName?.let(::slugify)?.takeIf { it.isNotBlank() }
        val selfName = activeCharacterName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        fun isSelf(m: GuildRosterMemberSnapshot): Boolean =
            (selfSlug != null && m.normalizedSlug == selfSlug) ||
                (derivedSlug != null && m.normalizedSlug == derivedSlug) ||
                (selfName != null && m.name.trim().lowercase(Locale.ROOT) == selfName)

        val nearbyMembers = if (activeLevel != null && activeLevel in 1..60) {
            snapshot.members
                .filter { it.hasVerifiedLevel && !isSelf(it) && kotlin.math.abs(it.level - activeLevel) <= window }
                .sortedWith(
                    compareBy<GuildRosterMemberSnapshot> { kotlin.math.abs(it.level - activeLevel) }
                        .thenByDescending { it.level }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
        } else {
            emptyList()
        }

        val baseList = if (nearLevelOnly && activeLevel != null && activeLevel in 1..60) {
            nearbyMembers
        } else {
            snapshot.members.sortedWith(
                compareByDescending<GuildRosterMemberSnapshot> { it.hasVerifiedLevel }
                    .thenByDescending { if (it.hasVerifiedLevel) it.level else -1 }
                    .thenBy { if (it.rankId >= 0) it.rankId else Int.MAX_VALUE }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
        }

        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        val filtered = if (normalizedQuery.isBlank()) {
            baseList
        } else {
            baseList.filter { m ->
                m.name.lowercase(Locale.ROOT).contains(normalizedQuery)
            }
        }

        return FilteredGuildRosterResult(
            members = filtered,
            totalCachedCount = snapshot.members.size,
            verifiedCheckedCount = snapshot.verifiedLevelCount,
            nearbyMatchCount = nearbyMembers.size
        )
    }

    /**
     * Derives a stable, deterministic key for the guild's latest recent activity event(s)
     * from the guild key, observation timestamp, and milestone content so seen state persists
     * across reloads and automatically resets whenever a newer guild event arrives.
     */
    fun latestGuildEventKey(
        guild: FollowedGuildRecord,
        nowMs: Long
    ): String? {
        val recent = guild.campfireRecentMilestones(nowMs)
        if (recent.isEmpty()) return null
        val newestObservedAt = recent.mapNotNull { it.detectedAtMillis }.maxOrNull()
            ?: guild.milestonesObservedAtEpochMs()
            ?: return null
        val signature = recent.take(4).joinToString(";") { m ->
            "${m.kind.name}:${m.characterSlug.orEmpty()}:${m.headline.trim()}@${m.detectedAtMillis ?: newestObservedAt}"
        }
        return "${guild.guildKey}|$newestObservedAt|$signature"
    }

    /**
     * Newest confirmed guildmate level-up still inside the recent-activity window, ignoring the
     * active character itself (their own progress stays in the personal milestones). Requires both
     * observations to have been verified, so first snapshots, missing levels and members omitted
     * from partial rosters can never produce one.
     */
    fun latestGuildmateLevelUp(
        guild: FollowedGuildRecord?,
        nowMs: Long,
        activeCharacterName: String? = null,
        maxAgeMs: Long = MILESTONE_EXPIRY_MS
    ): GuildLevelUpEvent? {
        guild ?: return null
        val fallbackObservedAt = guild.milestonesObservedAtEpochMs()
        val selfName = activeCharacterName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val selfSlug = activeCharacterName?.let(::slugify)?.takeIf { it.isNotBlank() }
        return guild.recentMilestones(nowMs, maxAgeMs = maxAgeMs).firstNotNullOfOrNull { m ->
            if (m.kind != GuildMilestoneKind.LEVEL_UP && m.kind != GuildMilestoneKind.HIT_MAX_LEVEL) return@firstNotNullOfOrNull null
            val from = m.fromLevel ?: return@firstNotNullOfOrNull null
            val to = m.toLevel ?: return@firstNotNullOfOrNull null
            val slug = m.characterSlug?.takeIf { it.isNotBlank() } ?: return@firstNotNullOfOrNull null
            val name = m.memberName?.takeIf { it.isNotBlank() } ?: return@firstNotNullOfOrNull null
            if (from !in 1..60 || to !in 1..60 || to <= from) return@firstNotNullOfOrNull null
            if (slug == selfSlug || name.trim().lowercase(Locale.ROOT) == selfName) return@firstNotNullOfOrNull null
            val observedAt = m.effectiveDetectedAtMillis(fallbackObservedAt) ?: return@firstNotNullOfOrNull null
            GuildLevelUpEvent(guild.guildKey, name, slug, from, to, observedAt)
        }
    }

    /**
     * The guildmate level-up Campfire should still react to. Deliberately independent of
     * [latestGuildEventKey] / the Guild "seen" flag so visiting Guild never consumes the reaction;
     * only the shared arrival acknowledgement does.
     */
    fun pendingGuildLevelUpArrival(
        selection: ActiveGuildSelection,
        activeCharacterName: String?,
        acknowledgedArrivalKeys: Set<String>,
        nowMs: Long
    ): GuildLevelUpEvent? =
        latestGuildmateLevelUp(selection.resolvedGuild, nowMs, activeCharacterName)
            ?.takeIf { it.arrivalKey !in acknowledgedArrivalKeys }

    /**
     * Reconciles a character's effective current level across stored Armory profile data,
     * Guild roster snapshots, and level-up milestones without regressing unexpectedly.
     */
    fun reconcileCharacterLevel(
        character: ForeverCharacter,
        followedGuilds: List<FollowedGuildRecord>,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>
    ): Int {
        val charNameLower = character.name.trim().lowercase(Locale.ROOT)
        val charSlug = slugify(character.name)
        var maxLevel = character.level.coerceIn(1, 60)

        savedArmoryProfiles[character.id]?.cachedCharacter?.let { saved ->
            if (saved.level in 1..60 && saved.level > maxLevel) {
                maxLevel = saved.level
            }
        }

        for (guild in followedGuilds) {
            if (guild.region != character.region) continue
            val allMembers = (guild.latest?.members.orEmpty() + guild.baseline?.members.orEmpty())
            for (m in allMembers) {
                if (m.hasVerifiedLevel && (m.normalizedSlug == charSlug || m.name.trim().lowercase(Locale.ROOT) == charNameLower)) {
                    if (m.level in 1..60 && m.level > maxLevel) {
                        maxLevel = m.level
                    }
                }
            }
            for (milestone in guild.lastMilestones) {
                if (milestone.kind == GuildMilestoneKind.LEVEL_UP || milestone.kind == GuildMilestoneKind.HIT_MAX_LEVEL) {
                    if ((milestone.characterSlug == charSlug || milestone.memberName?.trim()?.lowercase(Locale.ROOT) == charNameLower) && milestone.toLevel != null) {
                        val toLv = milestone.toLevel!!.coerceIn(1, 60)
                        if (toLv > maxLevel) {
                            maxLevel = toLv
                        }
                    }
                }
            }
        }

        return maxLevel
    }

    /**
     * Produces the Campfire dated guild-changes summary only when recent guild changes exist

     * inside Campfire's automatic retention windows (8h for joins, 24h for level-ups).
     * Each displayed event carries its own individual relative timestamp instead of sharing a
     * single container header timestamp.
     */
    fun campfireGuildRowSummary(
        selection: ActiveGuildSelection,
        isOffline: Boolean,
        nowMs: Long
    ): CampfireGuildRowSummary? {
        val guild = selection.resolvedGuild ?: return null
        val recent = guild.campfireRecentMilestones(nowMs)
        if (recent.isEmpty()) return null

        val fallbackObservedAt = guild.milestonesObservedAtEpochMs() ?: return null
        val eventKey = latestGuildEventKey(guild, nowMs) ?: return null
        val visibleEvents = recent.take(2).mapNotNull { milestone ->
            val eventObservedAt = milestone.effectiveDetectedAtMillis(fallbackObservedAt) ?: return@mapNotNull null
            CampfireGuildEventLine(
                headline = milestone.headline,
                ageLabel = formatRelativeAge(eventObservedAt, nowMs),
                detectedAtMillis = eventObservedAt
            )
        }
        if (visibleEvents.isEmpty()) return null

        val newestAge = visibleEvents.first().ageLabel
        val ageLabel = if (isOffline) "Offline · $newestAge" else newestAge
        val overflowCount = (recent.size - visibleEvents.size).coerceAtLeast(0)
        val changeLines = visibleEvents.joinToString(" · ") { "${it.headline} (${it.ageLabel})" }
        val overflow = if (overflowCount > 0) " (+$overflowCount more)" else ""

        return CampfireGuildRowSummary(
            title = guild.name,
            subtitle = "$changeLines$overflow",
            ageLabel = ageLabel,
            isManuallySelected = selection.isManuallySelected,
            isActionPrompt = false,
            eventKey = eventKey,
            isOffline = isOffline,
            eventLines = visibleEvents,
            overflowCount = overflowCount
        )
    }
}

/**
 * Unauthenticated official WoW: Forever Armory search & guild roster client.
 * Allowlists only HTTPS on `worldofwarcraft.blizzard.com`. Zero API secrets required.
 */
class ForeverArmorySearchAndGuildClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val rawGetFetcher: (suspend (String) -> Result<ArmoryHttpResponse>)? = null,
    private val graphqlPostFetcher: (suspend (String, String) -> Result<ArmoryHttpResponse>)? = null
) {

    suspend fun searchCharacters(
        region: WowRegion,
        rawQuery: String
    ): ArmoryCharacterSearchResult = withContext(ioDispatcher) {
        val query = rawQuery.trim()
        if (query.length < 2) {
            return@withContext ArmoryCharacterSearchResult.Failure(
                userMessage = "Enter at least 2 letters of the character's name.",
                technicalDetail = "Query too short: '$query'"
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://worldofwarcraft.blizzard.com/en-us/forever/${region.code.lowercase(Locale.ROOT)}/armory/character?q=$encoded"
        val resp = fetchGet(url).getOrElse { err ->
            return@withContext ArmoryCharacterSearchResult.Failure(
                userMessage = "Could not reach Blizzard Armory search. Check your connection or open a saved character offline.",
                technicalDetail = "${err::class.java.simpleName}: ${err.message ?: "network error"}"
            )
        }
        if (resp.statusCode !in 200..299) {
            return@withContext ArmoryCharacterSearchResult.Failure(
                userMessage = "Blizzard Armory search returned HTTP ${resp.statusCode}.",
                technicalDetail = "HTTP ${resp.statusCode} for $url"
            )
        }
        val parsed = parseCharacterSearchHtml(resp.body, region, query)
        ArmoryCharacterSearchResult.Success(
            query = query,
            region = region,
            candidates = parsed
        )
    }

    suspend fun searchGuilds(
        region: WowRegion,
        rawQuery: String
    ): ArmoryGuildSearchResult = withContext(ioDispatcher) {
        val query = rawQuery.trim()
        if (query.length < 2) {
            return@withContext ArmoryGuildSearchResult.Failure(
                userMessage = "Enter at least 2 letters of the guild name.",
                technicalDetail = "Guild query too short: '$query'"
            )
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://worldofwarcraft.blizzard.com/en-us/forever/${region.code.lowercase(Locale.ROOT)}/armory/guild?q=$encoded"
        val resp = fetchGet(url).getOrElse { err ->
            return@withContext ArmoryGuildSearchResult.Failure(
                userMessage = "Could not reach Blizzard Guild search. Check your connection or view saved guilds offline.",
                technicalDetail = "${err::class.java.simpleName}: ${err.message ?: "network error"}"
            )
        }
        if (resp.statusCode !in 200..299) {
            return@withContext ArmoryGuildSearchResult.Failure(
                userMessage = "Blizzard Guild search returned HTTP ${resp.statusCode}.",
                technicalDetail = "HTTP ${resp.statusCode} for $url"
            )
        }
        val parsed = parseGuildSearchHtml(resp.body, region, query)
        ArmoryGuildSearchResult.Success(
            query = query,
            region = region,
            candidates = parsed
        )
    }

    suspend fun fetchGuildSnapshot(
        region: WowRegion,
        guildSlug: String,
        fallbackName: String? = null
    ): GuildFetchResult = withContext(ioDispatcher) {
        val cleanSlug = GuildLedger.slugify(guildSlug)
        if (cleanSlug.isBlank()) {
            return@withContext GuildFetchResult.Failure(
                userMessage = "Invalid guild name.",
                technicalDetail = "Empty guild slug from '$guildSlug'"
            )
        }

        val regionCode = region.code.lowercase(Locale.ROOT)
        val guildUrl = GuildLedger.canonicalGuildUrl(region, cleanSlug)
        val graphqlUrl = "https://worldofwarcraft.blizzard.com/en-us/graphql"

        // 1. Fetch guild roster via Blizzard's public Armory GraphQL endpoint
        val rosterVars = JSONObject()
            .put("guild", JSONObject().put("nameSlug", cleanSlug).put("region", regionCode))
            .put("showMessageOfTheDay", false)
            .put("showRoles", false)

        val essentialVars = JSONObject()
            .put("guild", JSONObject().put("nameSlug", cleanSlug).put("region", regionCode))

        val essentialResp = executeGraphql(
            url = graphqlUrl,
            operationName = "GetEssentialGuildData",
            sha256 = ESSENTIAL_GUILD_HASH,
            query = ESSENTIAL_GUILD_QUERY,
            variables = essentialVars,
            referer = guildUrl
        )

        val rosterResp = executeGraphql(
            url = graphqlUrl,
            operationName = "GetGuildRoster",
            sha256 = GUILD_ROSTER_HASH,
            query = GUILD_ROSTER_QUERY,
            variables = rosterVars,
            referer = guildUrl
        )

        val essentialGuild = essentialResp.getOrNull()
            ?.takeIf { it.statusCode in 200..299 }
            ?.let { runCatching { JSONObject(it.body).optJSONObject("data")?.optJSONObject("Guild") }.getOrNull() }

        val rosterGuild = rosterResp.getOrNull()
            ?.takeIf { it.statusCode in 200..299 }
            ?.let { runCatching { JSONObject(it.body).optJSONObject("data")?.optJSONObject("Guild") }.getOrNull() }

        if (essentialGuild == null && rosterGuild == null) {
            // Fallback: check guild search page to see if the guild exists even when GraphQL is throttled
            val err = rosterResp.exceptionOrNull() ?: essentialResp.exceptionOrNull()
            val statusCode = rosterResp.getOrNull()?.statusCode ?: essentialResp.getOrNull()?.statusCode
            return@withContext GuildFetchResult.Failure(
                userMessage = if (err != null) {
                    "Could not reach Blizzard Armory to sync guild roster. Your last saved baseline is intact."
                } else {
                    "Blizzard did not return guild roster data (HTTP ${statusCode ?: "?"}). Your saved baseline is intact."
                },
                technicalDetail = err?.let { "${it::class.java.simpleName}: ${it.message}" }
                    ?: "GraphQL returned empty Guild object (status=$statusCode)"
            )
        }

        var members = parseGuildRosterMembers(rosterGuild?.optJSONArray("roster"), region)
        val name = essentialGuild?.optString("name")?.takeIf { it.isNotBlank() }
            ?: fallbackName?.takeIf { it.isNotBlank() }
            ?: cleanSlug.split('-').joinToString(" ") { part ->
                part.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }
            }
        val faction = parseFaction(essentialGuild?.optJSONObject("faction")?.optString("enum"))
            ?: parseFaction(rosterGuild?.optJSONArray("roster")?.optJSONObject(0)?.optJSONObject("character")?.optJSONObject("faction")?.optString("enum"))
        val ruleset = parseRuleset(essentialGuild?.optJSONObject("ruleset")?.optString("name"))
        val memberCount = essentialGuild?.optInt("memberCount", 0)?.takeIf { it > 0 } ?: members.size

        // If GraphQL returned a partial roster (e.g. paginated/truncated vs memberCount), try bounded HTML guild pagination fallback
        if (members.size < memberCount) {
            val htmlMembers = fetchPaginatedGuildHtmlMembers(
                baseGuildUrl = guildUrl,
                region = region,
                existingMembers = members,
                expectedTotal = memberCount
            )
            if (htmlMembers.size > members.size) {
                members = htmlMembers
            }
        }

        if (memberCount == 0) {
            return@withContext GuildFetchResult.Failure(
                userMessage = "No roster members were returned for $name. Nothing was overwritten.",
                technicalDetail = "Guild '$cleanSlug' returned memberCount=0 and empty roster."
            )
        }

        val isComplete = members.isNotEmpty() && members.size >= memberCount

        GuildFetchResult.Success(
            GuildSnapshot(
                guildKey = GuildLedger.guildKey(region, cleanSlug),
                slug = cleanSlug,
                name = name,
                region = region,
                faction = faction,
                ruleset = ruleset,
                memberCount = memberCount,
                members = members,
                observedAtEpochMs = clockMillis(),
                guildUrl = guildUrl,
                isComplete = isComplete
            )
        )
    }

    private suspend fun fetchPaginatedGuildHtmlMembers(
        baseGuildUrl: String,
        region: WowRegion,
        existingMembers: List<GuildRosterMemberSnapshot>,
        expectedTotal: Int,
        maxPages: Int = 5
    ): List<GuildRosterMemberSnapshot> {
        val bySlug = LinkedHashMap<String, GuildRosterMemberSnapshot>()
        existingMembers.forEach { if (it.normalizedSlug.isNotBlank()) bySlug[it.normalizedSlug] = it }
        for (page in 1..maxPages) {
            if (bySlug.size >= expectedTotal) break
            val pageUrl = if (page == 1) baseGuildUrl else "$baseGuildUrl?page=$page"
            val resp = fetchGet(pageUrl).getOrNull()?.takeIf { it.statusCode in 200..299 } ?: break
            val parsedPage = parseGuildRosterHtmlPage(resp.body, region)
            if (parsedPage.isEmpty()) break
            var addedOnPage = 0
            parsedPage.forEach { candidate ->
                val existing = bySlug[candidate.normalizedSlug]
                if (existing == null) {
                    bySlug[candidate.normalizedSlug] = candidate
                    addedOnPage++
                } else {
                    bySlug[candidate.normalizedSlug] = existing.copy(
                        level = if (existing.hasVerifiedLevel) existing.level else candidate.level,
                        wowClass = existing.wowClass ?: candidate.wowClass,
                        armoryUrl = existing.armoryUrl ?: candidate.armoryUrl,
                        rosterSpecName = existing.rosterSpecName ?: candidate.rosterSpecName,
                        rosterRoleRaw = existing.rosterRoleRaw ?: candidate.rosterRoleRaw
                    )
                }
            }
            if (addedOnPage == 0 && page > 1) break
        }
        return bySlug.values.toList()
    }

    internal fun parseGuildRosterHtmlPage(
        html: String,
        region: WowRegion
    ): List<GuildRosterMemberSnapshot> {
        if (html.isBlank()) return emptyList()
        val regionLower = region.code.lowercase(Locale.ROOT)
        val anchorRegex = Regex(
            """<a\b[^>]*href=["'](?:https://worldofwarcraft\.blizzard\.com)?(?:/[a-z]{2}(?:-[a-z]{2}|_[a-z]{2}))?(?:/forever/$regionLower/armory/character|/character/$regionLower)/([a-z0-9%-]+)/?["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val out = LinkedHashMap<String, GuildRosterMemberSnapshot>()
        for (match in anchorRegex.findAll(html)) {
            val slug = match.groupValues[1].lowercase(Locale.ROOT)
            if (slug.isBlank()) continue
            val lines = stripHtmlToLines(match.groupValues[2])
            val candidate = parseCharacterCandidateText(slug, lines, region)
            val prev = out[slug]
            val snap = GuildRosterMemberSnapshot(
                characterSlug = slug,
                name = candidate.name,
                level = candidate.level ?: 0,
                wowClass = candidate.wowClass,
                armoryUrl = GuildLedger.canonicalCharacterUrl(region, slug)
            )
            out[slug] = if (prev == null) snap else prev.copy(
                level = if (prev.hasVerifiedLevel) prev.level else snap.level,
                wowClass = prev.wowClass ?: snap.wowClass
            )
        }
        return out.values.toList()
    }

    internal fun parseCharacterSearchHtml(
        html: String,
        region: WowRegion,
        query: String
    ): List<ArmoryCharacterSearchCandidate> {
        val regionLower = region.code.lowercase(Locale.ROOT)
        // Match anchors pointing to /forever/<region>/armory/character/<slug>
        val anchorRegex = Regex(
            """<a\b[^>]*href=["'](?:https://worldofwarcraft\.blizzard\.com)?(?:/[a-z]{2}-[a-z]{2})?/forever/$regionLower/armory/character/([a-z0-9-]+)/?["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val seen = LinkedHashMap<String, ArmoryCharacterSearchCandidate>()
        for (match in anchorRegex.findAll(html)) {
            val slug = match.groupValues[1].lowercase(Locale.ROOT)
            if (slug.isBlank()) continue
            val innerHtml = match.groupValues[2]
            val plainText = stripHtmlToLines(innerHtml)
            val candidate = parseCharacterCandidateText(slug, plainText, region)
            val prev = seen[slug]
            seen[slug] = if (prev == null) {
                candidate
            } else {
                prev.copy(
                    name = if (prev.level == null && candidate.level != null) candidate.name else prev.name,
                    level = prev.level ?: candidate.level,
                    wowClass = prev.wowClass ?: candidate.wowClass,
                    ruleset = prev.ruleset ?: candidate.ruleset,
                    faction = prev.faction ?: candidate.faction,
                    guildName = prev.guildName ?: candidate.guildName
                )
            }
        }
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        val querySlug = GuildLedger.slugify(query)
        return seen.values.sortedWith(
            compareByDescending<ArmoryCharacterSearchCandidate> {
                it.slug == querySlug || it.name.equals(query.trim(), ignoreCase = true)
            }.thenByDescending {
                it.name.lowercase(Locale.ROOT).startsWith(normalizedQuery)
            }.thenByDescending {
                it.level ?: 0
            }.thenBy {
                it.name.lowercase(Locale.ROOT)
            }
        )
    }

    internal fun parseGuildSearchHtml(
        html: String,
        region: WowRegion,
        query: String
    ): List<ArmoryGuildSearchCandidate> {
        val regionLower = region.code.lowercase(Locale.ROOT)
        val anchorRegex = Regex(
            """<a\b[^>]*href=["'](?:https://worldofwarcraft\.blizzard\.com)?(?:/[a-z]{2}-[a-z]{2})?/forever/$regionLower/armory/guild/([a-z0-9-]+)/?["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val seen = LinkedHashMap<String, ArmoryGuildSearchCandidate>()
        for (match in anchorRegex.findAll(html)) {
            val slug = match.groupValues[1].lowercase(Locale.ROOT)
            if (slug.isBlank()) continue
            val innerHtml = match.groupValues[2]
            val tokens = stripHtmlToLines(innerHtml)
            val fullText = tokens.joinToString(" ").trim()
            val faction = when {
                fullText.contains("Horde", ignoreCase = true) -> WowFaction.HORDE
                fullText.contains("Alliance", ignoreCase = true) -> WowFaction.ALLIANCE
                else -> null
            }
            val ruleset = extractRulesetFromText(fullText)
            var name = tokens.firstOrNull().orEmpty()
            if (name.isBlank()) {
                name = slug.split('-').joinToString(" ") { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } }
            } else {
                name = name
                    .replace(Regex("""(Horde|Alliance)(Roleplay PvP|RP-PvP|Roleplay|Normal|PvP|Hardcore)?$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { name }
            }
            val candidate = ArmoryGuildSearchCandidate(
                guildUrl = GuildLedger.canonicalGuildUrl(region, slug),
                slug = slug,
                name = name,
                region = region,
                faction = faction,
                ruleset = ruleset
            )
            val prev = seen[slug]
            seen[slug] = if (prev == null) {
                candidate
            } else {
                prev.copy(
                    name = if (prev.faction == null && candidate.faction != null) candidate.name else prev.name,
                    faction = prev.faction ?: candidate.faction,
                    ruleset = prev.ruleset ?: candidate.ruleset
                )
            }
        }
        val querySlug = GuildLedger.slugify(query)
        return seen.values.sortedWith(
            compareByDescending<ArmoryGuildSearchCandidate> {
                it.slug == querySlug || it.name.equals(query.trim(), ignoreCase = true)
            }.thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    private fun parseCharacterCandidateText(
        slug: String,
        lines: List<String>,
        region: WowRegion
    ): ArmoryCharacterSearchCandidate {
        val joined = lines.joinToString(" ").trim()
        val classNames = WowClass.entries.map { it.displayName }
        val classPattern = classNames.joinToString("|") { Regex.escape(it) }
        // Blizzard character search anchors typically render e.g. "Drug Freeyth 52 Shaman Normal" or "Drug Freeyth52 ShamanNormal"
        val structured = Regex(
            """^(.*?)\s*(\d{1,2})\s+($classPattern)\s*(Roleplay\s+PvP|RP-PvP|Roleplay|Normal|PvP|Hardcore)?.*$""",
            RegexOption.IGNORE_CASE
        ).matchEntire(joined)

        val fallbackName = slug.split('-').joinToString(" ") { part ->
            part.replaceFirstChar { c -> c.titlecase(Locale.ROOT) }
        }

        if (structured != null) {
            val rawName = structured.groupValues[1].trim().ifBlank { fallbackName }
            val level = structured.groupValues[2].toIntOrNull()?.takeIf { it in 1..60 }
            val wowClass = WowClass.entries.firstOrNull {
                it.displayName.equals(structured.groupValues[3].trim(), ignoreCase = true)
            }
            val ruleset = parseRuleset(structured.groupValues[4].trim())
            return ArmoryCharacterSearchCandidate(
                armoryUrl = GuildLedger.canonicalCharacterUrl(region, slug),
                slug = slug,
                name = rawName,
                region = region,
                level = level,
                wowClass = wowClass,
                ruleset = ruleset
            )
        }

        val level = Regex("""\b([1-5]?\d|60)\b""").find(joined)?.groupValues?.get(1)?.toIntOrNull()
        val wowClass = WowClass.entries.firstOrNull { joined.contains(it.displayName, ignoreCase = true) }
        val ruleset = extractRulesetFromText(joined)
        val rawName = lines.firstOrNull()?.takeIf { it.isNotBlank() && it.length <= 48 } ?: fallbackName
        return ArmoryCharacterSearchCandidate(
            armoryUrl = GuildLedger.canonicalCharacterUrl(region, slug),
            slug = slug,
            name = rawName,
            region = region,
            level = level,
            wowClass = wowClass,
            ruleset = ruleset
        )
    }

    private fun JSONObject.optCleanString(key: String): String =
        if (isNull(key)) "" else optString(key, "").trim()

    private fun parseGuildRosterMembers(
        rosterArr: JSONArray?,
        region: WowRegion
    ): List<GuildRosterMemberSnapshot> {
        if (rosterArr == null) return emptyList()
        val out = mutableListOf<GuildRosterMemberSnapshot>()
        for (i in 0 until rosterArr.length()) {
            val row = rosterArr.optJSONObject(i) ?: continue
            val ch = row.optJSONObject("character") ?: continue
            val rank = row.optJSONObject("rank")
            val first = ch.optCleanString("name")
            val surname = ch.optCleanString("surname")
            val fullName = listOf(first, surname).filter { it.isNotBlank() }.joinToString(" ")
            if (fullName.isBlank()) continue

            // Preserve missing/null level as 0 ("Level unknown"); never default to 1 and never drop the member row
            val level = if (ch.has("level") && !ch.isNull("level")) {
                ch.optInt("level", 0).coerceIn(0, 60)
            } else {
                0
            }

            val rawUrl = ch.optCleanString("url")
            val rawId = ch.optCleanString("_id")
            val rawRegion = ch.optCleanString("region")
            val slug = GuildLedger.extractCharacterSlug(
                rawUrl = rawUrl,
                rawGraphqlId = rawId,
                fallbackName = fullName,
                region = region
            ).ifBlank { GuildLedger.slugify(fullName) }

            // Only attach a public Armory URL when Blizzard actually provided a non-null `character.url`
            val resolvedArmoryUrl = GuildLedger.resolveCanonicalCharacterUrl(
                rawBlizzardUrl = rawUrl,
                fallbackRegion = region,
                rawRegion = rawRegion
            )

            val classObj = ch.optJSONObject("class")
            val rawClass = classObj?.optCleanString("enum")?.takeIf { it.isNotBlank() }
                ?: classObj?.optCleanString("name")?.takeIf { it.isNotBlank() }
            val wowClass = rawClass?.let { rc ->
                WowClass.entries.firstOrNull {
                    it.name.equals(rc, true) || it.displayName.equals(rc, true)
                } ?: ItemDisplayResolver.canonicalWowClass(rc)
            }

            val rankId = if (rank != null && rank.has("rankId") && !rank.isNull("rankId")) {
                rank.optInt("rankId", -1)
            } else {
                -1
            }

            val specObj = ch.optJSONObject("spec")
            val rosterSpecName = specObj?.optCleanString("name")?.takeIf { it.isNotBlank() }
            val rosterRoleRaw = specObj?.optJSONObject("role")?.let { rObj ->
                rObj.optCleanString("enum").ifBlank { rObj.optCleanString("name") }
            }?.takeIf { it.isNotBlank() }
            val averageItemLevel = if (ch.has("averageItemLevel") && !ch.isNull("averageItemLevel")) {
                ch.optInt("averageItemLevel", 0).takeIf { it > 0 }
            } else {
                null
            }

            out += GuildRosterMemberSnapshot(
                characterSlug = slug,
                name = fullName,
                level = level,
                wowClass = wowClass,
                rankId = rankId,
                rankName = rank?.optCleanString("name")?.takeIf { it.isNotBlank() },
                raceName = ch.optJSONObject("race")?.optCleanString("name")?.takeIf { it.isNotBlank() },
                armoryUrl = resolvedArmoryUrl,
                isOutdated = ch.optBoolean("isOutdated", false),
                rosterSpecName = rosterSpecName,
                rosterRoleRaw = rosterRoleRaw,
                averageItemLevel = averageItemLevel
            )
        }
        return out.distinctBy { it.normalizedSlug }
    }

    private suspend fun executeGraphql(
        url: String,
        operationName: String,
        sha256: String,
        query: String,
        variables: JSONObject,
        referer: String = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory"
    ): Result<ArmoryHttpResponse> {
        // First try persisted query + query text (works across Blizzard APQ and direct GraphQL)
        val payload = JSONObject()
            .put("operationName", operationName)
            .put("variables", variables)
            .put("query", query)
            .put(
                "extensions",
                JSONObject().put(
                    "persistedQuery",
                    JSONObject().put("version", 1).put("sha256Hash", sha256)
                )
            )
            .toString()

        val first = fetchPost(url, payload, referer)
        val firstBody = first.getOrNull()?.body.orEmpty()
        if (first.isSuccess && first.getOrNull()!!.statusCode in 200..299 && firstBody.contains("\"Guild\"")) {
            return first
        }
        // Fallback: APQ-only payload without inline query (some Apollo servers reject inline query when APQ hash is enforced)
        val apqOnly = JSONObject()
            .put("operationName", operationName)
            .put("variables", variables)
            .put(
                "extensions",
                JSONObject().put(
                    "persistedQuery",
                    JSONObject().put("version", 1).put("sha256Hash", sha256)
                )
            )
            .toString()
        val second = fetchPost(url, apqOnly, referer)
        return if (second.isSuccess && second.getOrNull()!!.statusCode in 200..299) second else first
    }

    private suspend fun fetchGet(url: String): Result<ArmoryHttpResponse> {
        if (rawGetFetcher != null) return rawGetFetcher.invoke(url)
        return runCatching {
            var currentUrl = url
            var redirects = 0
            while (true) {
                validateBlizzardUrl(currentUrl)
                val req = Request.Builder()
                    .url(currentUrl)
                    .get()
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("User-Agent", USER_AGENT)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code in setOf(301, 302, 303, 307, 308) && redirects < MAX_REDIRECTS) {
                        val location = resp.header("Location") ?: throw IOException("Redirect without Location")
                        currentUrl = URI(currentUrl).resolve(location).toString()
                        redirects++
                    } else {
                        val body = resp.body?.byteStream()?.let { readBounded(it, MAX_BYTES) }.orEmpty()
                        return@runCatching ArmoryHttpResponse(resp.code, body)
                    }
                }
            }
            error("Unreachable")
        }
    }

    private suspend fun fetchPost(
        url: String,
        jsonBody: String,
        referer: String = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory"
    ): Result<ArmoryHttpResponse> {
        if (graphqlPostFetcher != null) return graphqlPostFetcher.invoke(url, jsonBody)
        return runCatching {
            var currentUrl = url
            var redirects = 0
            while (true) {
                validateBlizzardUrl(currentUrl)
                val req = Request.Builder()
                    .url(currentUrl)
                    .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .header("Accept", "application/json")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", referer)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.code in setOf(307, 308) && redirects < MAX_REDIRECTS) {
                        val location = resp.header("Location") ?: throw IOException("Redirect without Location")
                        currentUrl = URI(currentUrl).resolve(location).toString()
                        redirects++
                    } else {
                        val body = resp.body?.byteStream()?.let { readBounded(it, MAX_BYTES) }.orEmpty()
                        return@runCatching ArmoryHttpResponse(resp.code, body)
                    }
                }
            }
            error("Unreachable")
        }
    }

    private fun validateBlizzardUrl(raw: String) {
        val uri = URI(raw)
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            !uri.host.equals("worldofwarcraft.blizzard.com", ignoreCase = true) ||
            uri.userInfo != null ||
            uri.port != -1
        ) {
            throw IOException("Blocked request outside https://worldofwarcraft.blizzard.com")
        }
    }

    private fun stripHtmlToLines(html: String): List<String> {
        val withBreaks = html
            .replace(Regex("""</(?:div|span|p|li|td|h\d)>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        return withBreaks.lines()
            .map { it.replace(Regex("""\s+"""), " ").trim() }
            .filter { it.isNotBlank() }
    }

    private fun extractRulesetFromText(text: String): WowRuleset? = when {
        text.contains("Roleplay PvP", ignoreCase = true) || text.contains("RP-PvP", ignoreCase = true) -> WowRuleset.RP_PvP
        text.contains("Hardcore", ignoreCase = true) -> WowRuleset.Hardcore
        text.contains("Roleplay", ignoreCase = true) -> WowRuleset.RP
        text.contains("PvP", ignoreCase = true) -> WowRuleset.PvP
        text.contains("Normal", ignoreCase = true) -> WowRuleset.Normal
        else -> null
    }

    private fun parseRuleset(raw: String?): WowRuleset? = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        "normal", "pve" -> WowRuleset.Normal
        "pvp" -> WowRuleset.PvP
        "rp", "roleplay" -> WowRuleset.RP
        "rp-pvp", "rppvp", "roleplay pvp" -> WowRuleset.RP_PvP
        "hardcore", "hc" -> WowRuleset.Hardcore
        else -> null
    }

    private fun parseFaction(raw: String?): WowFaction? = when (raw?.trim()?.uppercase(Locale.ROOT)) {
        "HORDE" -> WowFaction.HORDE
        "ALLIANCE" -> WowFaction.ALLIANCE
        else -> null
    }

    private fun readBounded(stream: java.io.InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            val toWrite = minOf(n, maxBytes - total)
            if (toWrite > 0) {
                out.write(buf, 0, toWrite)
                total += toWrite
            }
            if (total >= maxBytes) break
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_REDIRECTS = 3
        private const val MAX_BYTES = 2 * 1024 * 1024
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Maru/1.0"

        const val ESSENTIAL_GUILD_HASH =
            "a38169a9f8c90daf2c1bb1bd8a608e34b43e075ddd7f96d657c2eb83282b310f"
        const val GUILD_ROSTER_HASH =
            "5f32b85faa248d321a08645d470fb38b82be64b9abd8b5b5fd2816620546794b"

        private val ESSENTIAL_GUILD_QUERY = """
            query GetEssentialGuildData(${'$'}guild: GuildFetchInput!) {
              Guild(guild: ${'$'}guild) {
                name
                created
                achievementPoints
                memberCount
                realm { name slug }
                faction { enum }
                ruleset { name }
                crest { url }
              }
            }
        """.trimIndent()

        private val GUILD_ROSTER_QUERY = """
            query GetGuildRoster(
              ${'$'}guild: GuildFetchInput!
              ${'$'}showMessageOfTheDay: Boolean!
              ${'$'}showRoles: Boolean!
            ) {
              PlayableClasses { enum name slug }
              PlayableRoles @include(if: ${'$'}showRoles) { enum name slug }
              GameConstants { maxLevel }
              Guild(guild: ${'$'}guild) {
                _id
                roster {
                  rank { rankId name }
                  character {
                    _id
                    url
                    name
                    surname
                    level
                    region
                    achievementPoints
                    averageItemLevel
                    pvpRating
                    isOutdated
                    race { name enum slug }
                    realm { slug }
                    gender { name enum slug }
                    class { name enum slug }
                    spec { name role { name enum slug } }
                    faction { name enum slug }
                  }
                }
                messageOfTheDay @include(if: ${'$'}showMessageOfTheDay) { _id text errorState }
              }
            }
        """.trimIndent()
    }
}
