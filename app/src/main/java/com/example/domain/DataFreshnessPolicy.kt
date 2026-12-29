package com.example.domain

import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * All external or file-backed data sources synchronized by Maru.
 * Freshness thresholds are centralized here rather than scattered across screens.
 */
enum class FreshnessSource(
    val id: String,
    val displayName: String,
    val freshThresholdMs: Long,
    val staleThresholdMs: Long
) {
    /**
     * Market price snapshots shared across Gold, Gear, and Campfire. Fresh for an hour, because Umbral
     * allows one request per hour and an earlier refresh could not bring anything new.
     */
    AH_MARKET(
        id = "ah_market",
        displayName = "AH market",
        freshThresholdMs = TimeUnit.MINUTES.toMillis(60),
        staleThresholdMs = TimeUnit.HOURS.toMillis(6)
    ),

    /** Character-scoped Gear AH upgrade scan results (depends on AH market + character scoring). */
    GEAR_AH_UPGRADES(
        id = "gear_ah_upgrades",
        displayName = "Gear AH upgrades",
        freshThresholdMs = TimeUnit.MINUTES.toMillis(60),
        staleThresholdMs = TimeUnit.HOURS.toMillis(6)
    ),

    /** Official WoW: Forever Character Armory profile. */
    CHARACTER_ARMORY(
        id = "character_armory",
        displayName = "Character Armory",
        freshThresholdMs = TimeUnit.HOURS.toMillis(2),
        staleThresholdMs = TimeUnit.HOURS.toMillis(24)
    ),

    /** Official WoW: Forever Guild roster snapshot. */
    GUILD_ROSTER(
        id = "guild_roster",
        displayName = "Guild roster",
        freshThresholdMs = TimeUnit.HOURS.toMillis(4),
        staleThresholdMs = TimeUnit.HOURS.toMillis(24)
    ),

    /** Guild member Armory detail profiles (existing 6h policy preserved centrally). */
    GUILD_MEMBER_PROFILES(
        id = "guild_member_profiles",
        displayName = "Guild member profiles",
        freshThresholdMs = TimeUnit.HOURS.toMillis(6),
        staleThresholdMs = TimeUnit.HOURS.toMillis(24)
    ),

    /** Linked SavedVariables `.lua` files (per-URI source modification when available). */
    LINKED_SAVED_VARIABLES(
        id = "linked_saved_variables",
        displayName = "Linked Lua files",
        freshThresholdMs = TimeUnit.HOURS.toMillis(2),
        staleThresholdMs = TimeUnit.HOURS.toMillis(24)
    ),

    /** Local SQLite item database (`forever-upgrade-items.db`, preserving existing 7-day cache policy). */
    ITEM_DATABASE(
        id = "item_database",
        displayName = "Item database",
        freshThresholdMs = TimeUnit.DAYS.toMillis(7),
        staleThresholdMs = TimeUnit.DAYS.toMillis(14)
    )
}

/**
 * Visual and semantic freshness tier used consistently by scan/refresh controls.
 */
enum class DataFreshnessTier {
    NEVER_SCANNED,
    FRESH,
    REFRESH_USEFUL,
    STALE,
    SCANNING,
    FAILED
}

/**
 * Persisted freshness timestamps for a single scoped data source.
 *
 * Explicitly separates:
 * - [lastSyncedAtMs]: when Maru last successfully completed a synchronization check
 * - [dataObservedAtMs]: when the underlying provider/file data was actually observed
 *
 * Failed attempts, incomplete refreshes, and cached fallbacks MUST NOT overwrite these fields.
 */
data class PersistedSourceFreshness(
    val scopeKey: String,
    val sourceId: String,
    val lastSyncedAtMs: Long? = null,
    val dataObservedAtMs: Long? = null,
    val scoringProfileKey: String? = null,
    val sourceModifiedAtMs: Long? = null,
    val marketObservedAtMs: Long? = null,
    val itemDbModifiedAtMs: Long? = null
) {
    /**
     * Effective observation timestamp for freshness decisions:
     * a newly downloaded old snapshot must never appear newly observed.
     */
    val effectiveDataTimestampMs: Long?
        get() {
            val observed = dataObservedAtMs?.takeIf { it > 0L }
            val synced = lastSyncedAtMs?.takeIf { it > 0L }
            return when {
                observed != null && synced != null -> minOf(observed, synced)
                observed != null -> observed
                else -> synced
            }
        }
}

/**
 * Evaluated freshness state for a single source or scan button at a specific instant.
 */
data class DataFreshnessEvaluation(
    val source: FreshnessSource,
    val tier: DataFreshnessTier,
    val lastSyncedAtMs: Long?,
    val dataObservedAtMs: Long?,
    val effectiveTimestampMs: Long?,
    val ageMs: Long?,
    val relativeAgeLabel: String?,
    val primaryButtonLabel: String,
    val secondaryLabel: String? = null,
    val detailHint: String? = null,
    val isDerivedScoringOutdated: Boolean = false,
    val isSourceFileModified: Boolean = false
) {
    val isFresh: Boolean get() = tier == DataFreshnessTier.FRESH
    val isScanning: Boolean get() = tier == DataFreshnessTier.SCANNING
    val isFailed: Boolean get() = tier == DataFreshnessTier.FAILED
    val needsAttention: Boolean get() = tier == DataFreshnessTier.STALE || tier == DataFreshnessTier.FAILED

    /**
     * Says when the source accepts its next request, for example "Next update in 12m". Unchanged when a
     * refresh is possible now, while scanning, and when local rescoring is what is needed.
     */
    fun withNextUpdate(nextUpdateAtMs: Long?, nowMs: Long): DataFreshnessEvaluation {
        val label = DataFreshnessPolicy.nextUpdateLabel(nextUpdateAtMs, nowMs) ?: return this
        if (isScanning || isDerivedScoringOutdated) return this
        val text = if (isFailed) listOfNotNull(secondaryLabel, label).joinToString(" · ") else label
        return copy(secondaryLabel = text, detailHint = text)
    }
}

/**
 * Aggregate freshness assessment for multi-source "Sync All" controls (e.g. Campfire Gather Latest).
 */
data class AggregateFreshnessEvaluation(
    val tier: DataFreshnessTier,
    val freshCount: Int,
    val outdatedCount: Int,
    val missingCount: Int,
    val failedCount: Int,
    val totalCount: Int,
    val oldestEffectiveTimestampMs: Long?,
    val summaryLabel: String,
    val buttonSubLabel: String?
)

/**
 * Centralized source freshness policy, scope key builders, relative-age formatting, and
 * derived recommendation freshness checks.
 */
object DataFreshnessPolicy {

    /** "Next update in 12m" while the source accepts no new request, null once it does. */
    fun nextUpdateLabel(nextUpdateAtMs: Long?, nowMs: Long): String? {
        val waitMs = (nextUpdateAtMs ?: return null) - nowMs
        if (waitMs <= 0L) return null
        val mins = (waitMs + 59_999L) / 60_000L
        return if (mins <= 60L) "Next update in ${mins}m" else "Next update in ${mins / 60L}h ${mins % 60L}m"
    }

    fun ahMarketScopeKey(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): String =
        "ah|${region.code}|${ruleset.apiName}|${faction.name}"

    fun gearScanScopeKey(
        characterId: String,
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction
    ): String = "gear|$characterId|${region.code}|${ruleset.apiName}|${faction.name}"

    fun armoryScopeKey(characterId: String): String = "armory|$characterId"

    fun guildScopeKey(guildKey: String): String = "guild|$guildKey"

    fun linkedLuaScopeKey(uriString: String): String = "lua|$uriString"

    fun itemDatabaseScopeKey(): String = "itemdb|forever"

    /**
     * Parses ISO-8601 Blizzard Armory timestamps (e.g. `2026-04-12T10:15:00Z` or
     * `2026-04-12T10:15:00.000+00:00`) without requiring java.time desugaring quirks.
     */
    fun parseIsoTimestampMillis(rawIso: String?): Long? {
        val clean = rawIso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = ISO_TIMESTAMP_REGEX.matchEntire(clean) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val day = match.groupValues[3].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        val hour = match.groupValues[4].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val minute = match.groupValues[5].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        val second = match.groupValues[6].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        val tzRaw = match.groupValues[8]
        val offsetMillis = when {
            tzRaw.isEmpty() || tzRaw.equals("Z", ignoreCase = true) -> 0
            else -> {
                val sign = if (tzRaw.startsWith("-")) -1 else 1
                val digits = tzRaw.substring(1).replace(":", "")
                val offH = digits.take(2).toIntOrNull() ?: return null
                val offM = digits.drop(2).take(2).toIntOrNull() ?: 0
                sign * ((offH * 60 + offM) * 60_000)
            }
        }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }
        return (cal.timeInMillis - offsetMillis).takeIf { it > 0L }
    }

    /**
     * Formats an epoch timestamp into a compact, human-readable relative age label
     * matching Maru's freshness-aware buttons ("just now", "12m ago", "2h ago", "Yesterday", "3d ago").
     */
    fun formatFreshnessAge(
        epochMs: Long?,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String? {
        if (epochMs == null || epochMs <= 0L) return null
        val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
        val mins = diffMs / 60_000L
        val hours = mins / 60L
        if (mins < 1L) return "just now"
        if (mins < 60L) return "${mins}m ago"

        val dayDiff = calendarDayDiff(epochMs, nowMs, timeZone)
        if (dayDiff == 1L && hours >= 12L) return "Yesterday"
        if (hours < 24L) return "${hours}h ago"
        if (dayDiff <= 1L || hours < 48L) return "Yesterday"
        val days = (hours / 24L).coerceAtLeast(2L)
        return if (days < 14L) "${days}d ago" else "${days / 7L}w ago"
    }

    private fun calendarDayDiff(olderMs: Long, newerMs: Long, timeZone: TimeZone): Long {
        if (newerMs <= olderMs) return 0L
        val olderCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = olderMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val newerCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = newerMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMillis = newerCal.timeInMillis - olderCal.timeInMillis
        return (diffMillis + TimeUnit.HOURS.toMillis(12)) / TimeUnit.DAYS.toMillis(1)
    }

    /**
     * Evaluates a single data source's freshness, distinguishing sync time from underlying data
     * observation time, failed scans, modified local files, and outdated derived scoring.
     */
    fun evaluate(
        source: FreshnessSource,
        nowMs: Long,
        lastSyncedAtMs: Long? = null,
        dataObservedAtMs: Long? = null,
        isScanning: Boolean = false,
        lastAttemptFailed: Boolean = false,
        isDerivedScoringOutdated: Boolean = false,
        isSourceFileModified: Boolean = false,
        scanNoun: String = "scan",
        timeZone: TimeZone = TimeZone.getDefault()
    ): DataFreshnessEvaluation {
        val cleanSynced = lastSyncedAtMs?.takeIf { it > 0L }
        val cleanObserved = dataObservedAtMs?.takeIf { it > 0L }
        val effectiveTs = when {
            cleanObserved != null && cleanSynced != null -> minOf(cleanObserved, cleanSynced)
            cleanObserved != null -> cleanObserved
            else -> cleanSynced
        }
        val ageMs = effectiveTs?.let { (nowMs - it).coerceAtLeast(0L) }
        val ageLabel = formatFreshnessAge(effectiveTs, nowMs, timeZone)

        // Note when a newly downloaded snapshot contains older provider data
        val snapshotOlderThanSync = cleanObserved != null &&
            cleanSynced != null &&
            cleanSynced - cleanObserved >= TimeUnit.MINUTES.toMillis(15)

        if (isScanning) {
            return DataFreshnessEvaluation(
                source = source,
                tier = DataFreshnessTier.SCANNING,
                lastSyncedAtMs = cleanSynced,
                dataObservedAtMs = cleanObserved,
                effectiveTimestampMs = effectiveTs,
                ageMs = ageMs,
                relativeAgeLabel = ageLabel,
                primaryButtonLabel = "Scanning…",
                secondaryLabel = null,
                detailHint = null,
                isDerivedScoringOutdated = isDerivedScoringOutdated,
                isSourceFileModified = isSourceFileModified
            )
        }

        if (lastAttemptFailed) {
            val secondary = ageLabel?.let { "Last successful $scanNoun $it" }
            return DataFreshnessEvaluation(
                source = source,
                tier = DataFreshnessTier.FAILED,
                lastSyncedAtMs = cleanSynced,
                dataObservedAtMs = cleanObserved,
                effectiveTimestampMs = effectiveTs,
                ageMs = ageMs,
                relativeAgeLabel = ageLabel,
                primaryButtonLabel = "Retry $scanNoun",
                secondaryLabel = secondary,
                detailHint = secondary,
                isDerivedScoringOutdated = isDerivedScoringOutdated,
                isSourceFileModified = isSourceFileModified
            )
        }

        if (effectiveTs == null || ageMs == null || ageLabel == null) {
            return DataFreshnessEvaluation(
                source = source,
                tier = DataFreshnessTier.NEVER_SCANNED,
                lastSyncedAtMs = null,
                dataObservedAtMs = null,
                effectiveTimestampMs = null,
                ageMs = null,
                relativeAgeLabel = null,
                primaryButtonLabel = "Scan now",
                secondaryLabel = null,
                detailHint = null,
                isDerivedScoringOutdated = isDerivedScoringOutdated,
                isSourceFileModified = isSourceFileModified
            )
        }

        if (isSourceFileModified) {
            return DataFreshnessEvaluation(
                source = source,
                tier = DataFreshnessTier.REFRESH_USEFUL,
                lastSyncedAtMs = cleanSynced,
                dataObservedAtMs = cleanObserved,
                effectiveTimestampMs = effectiveTs,
                ageMs = ageMs,
                relativeAgeLabel = ageLabel,
                primaryButtonLabel = "File updated · Sync",
                secondaryLabel = "Last synced $ageLabel",
                detailHint = "Source file changed since last sync ($ageLabel)",
                isDerivedScoringOutdated = isDerivedScoringOutdated,
                isSourceFileModified = true
            )
        }

        if (isDerivedScoringOutdated) {
            val isUnderlyingFresh = ageMs < source.freshThresholdMs
            val tier = if (ageMs >= source.staleThresholdMs) {
                DataFreshnessTier.STALE
            } else {
                DataFreshnessTier.REFRESH_USEFUL
            }
            return DataFreshnessEvaluation(
                source = source,
                tier = tier,
                lastSyncedAtMs = cleanSynced,
                dataObservedAtMs = cleanObserved,
                effectiveTimestampMs = effectiveTs,
                ageMs = ageMs,
                relativeAgeLabel = ageLabel,
                primaryButtonLabel = if (isUnderlyingFresh) "Recalculate" else "Refresh · $ageLabel",
                secondaryLabel = if (isUnderlyingFresh) "AH fresh ($ageLabel) · scoring outdated" else "Scoring outdated",
                detailHint = if (isUnderlyingFresh) {
                    "AH data is fresh ($ageLabel), but Gear scoring needs recalculation for current setup"
                } else {
                    "Gear scoring outdated · AH $ageLabel"
                },
                isDerivedScoringOutdated = true,
                isSourceFileModified = false
            )
        }

        val tier = when {
            ageMs < source.freshThresholdMs -> DataFreshnessTier.FRESH
            ageMs < source.staleThresholdMs -> DataFreshnessTier.REFRESH_USEFUL
            else -> DataFreshnessTier.STALE
        }

        val primaryLabel = when (tier) {
            DataFreshnessTier.FRESH -> "✓ Scanned $ageLabel"
            DataFreshnessTier.REFRESH_USEFUL, DataFreshnessTier.STALE -> "Refresh · $ageLabel"
            else -> "Scan now"
        }

        val detailHint = if (snapshotOlderThanSync) {
            val checkedLabel = formatFreshnessAge(cleanSynced, nowMs, timeZone)
            "Checked $checkedLabel · Snapshot $ageLabel"
        } else {
            null
        }

        return DataFreshnessEvaluation(
            source = source,
            tier = tier,
            lastSyncedAtMs = cleanSynced,
            dataObservedAtMs = cleanObserved,
            effectiveTimestampMs = effectiveTs,
            ageMs = ageMs,
            relativeAgeLabel = ageLabel,
            primaryButtonLabel = primaryLabel,
            secondaryLabel = detailHint,
            detailHint = detailHint,
            isDerivedScoringOutdated = false,
            isSourceFileModified = false
        )
    }

    /**
     * Evaluates Gear AH upgrade freshness, explicitly combining compatible shared AH market
     * freshness with whether character-specific derived scoring matches the current equipment,
     * talents, play intent, and Poise configuration.
     */
    fun evaluateGearRecommendations(
        nowMs: Long,
        marketFreshness: PersistedSourceFreshness?,
        gearFreshness: PersistedSourceFreshness?,
        currentScoringProfileKey: String?,
        inMemoryScanObservedMs: Long? = null,
        hasExactCurrentScanInMemory: Boolean = false,
        isScanning: Boolean = false,
        lastAttemptFailed: Boolean = false,
        timeZone: TimeZone = TimeZone.getDefault()
    ): DataFreshnessEvaluation {
        val marketObserved = marketFreshness?.effectiveDataTimestampMs
        val scanObserved = inMemoryScanObservedMs?.takeIf { it > 0L }
            ?: gearFreshness?.effectiveDataTimestampMs
        val effectiveObserved = maxOf(marketObserved ?: 0L, scanObserved ?: 0L).takeIf { it > 0L }
        val effectiveSynced = maxOf(
            marketFreshness?.lastSyncedAtMs ?: 0L,
            gearFreshness?.lastSyncedAtMs ?: 0L,
            scanObserved ?: 0L
        ).takeIf { it > 0L }

        val persistedMatchesProfile = !currentScoringProfileKey.isNullOrBlank() &&
            gearFreshness?.scoringProfileKey == currentScoringProfileKey
        val persistedMatchesMarket = marketObserved == null ||
            (gearFreshness?.marketObservedAtMs != null && gearFreshness.marketObservedAtMs >= marketObserved) ||
            (scanObserved != null && scanObserved >= marketObserved)

        val hasAnyGearScoring = hasExactCurrentScanInMemory || gearFreshness?.scoringProfileKey != null
        val scoringOutdated = effectiveObserved != null && !hasExactCurrentScanInMemory && (
            !hasAnyGearScoring || !persistedMatchesProfile || !persistedMatchesMarket
        )

        return evaluate(
            source = FreshnessSource.GEAR_AH_UPGRADES,
            nowMs = nowMs,
            lastSyncedAtMs = effectiveSynced,
            dataObservedAtMs = effectiveObserved,
            isScanning = isScanning,
            lastAttemptFailed = lastAttemptFailed,
            isDerivedScoringOutdated = scoringOutdated,
            timeZone = timeZone
        )
    }

    /**
     * Explains whether an outdated Gear scoring state can be recalculated purely offline from
     * data already on the phone, or why a manual download/refresh is still needed.
     */
    enum class GearLocalRescoreReason {
        READY_LOCALLY,
        MISSING_DB_AND_AH_SNAPSHOT,
        MISSING_ITEM_DATABASE,
        MISSING_AH_SNAPSHOT,
        LOCAL_RESCORE_FAILED
    }

    fun resolveGearLocalRescoreReason(
        hasCachedItemDatabase: Boolean,
        hasCachedMarketSnapshot: Boolean,
        localRescoreFailed: Boolean = false
    ): GearLocalRescoreReason = when {
        localRescoreFailed -> GearLocalRescoreReason.LOCAL_RESCORE_FAILED
        !hasCachedItemDatabase && !hasCachedMarketSnapshot -> GearLocalRescoreReason.MISSING_DB_AND_AH_SNAPSHOT
        !hasCachedItemDatabase -> GearLocalRescoreReason.MISSING_ITEM_DATABASE
        !hasCachedMarketSnapshot -> GearLocalRescoreReason.MISSING_AH_SNAPSHOT
        else -> GearLocalRescoreReason.READY_LOCALLY
    }

    fun outdatedScoringReasonLabel(reason: GearLocalRescoreReason): String? = when (reason) {
        GearLocalRescoreReason.READY_LOCALLY -> null
        GearLocalRescoreReason.MISSING_DB_AND_AH_SNAPSHOT ->
            "Scoring outdated · needs item DB & AH scan"
        GearLocalRescoreReason.MISSING_ITEM_DATABASE ->
            "Scoring outdated · item DB not on phone"
        GearLocalRescoreReason.MISSING_AH_SNAPSHOT ->
            "Scoring outdated · no local AH scan"
        GearLocalRescoreReason.LOCAL_RESCORE_FAILED ->
            "Scoring outdated · couldn't rescore locally"
    }

    /**
     * Aggregates per-source freshness evaluations for Campfire's "Gather Latest" (Sync All) action.
     * Always preserves clear full-refresh intent while communicating whether sources are all fresh,
     * partially outdated, missing, or failed.
     */
    fun evaluateSyncAll(
        evaluations: List<DataFreshnessEvaluation>,
        isScanning: Boolean,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): AggregateFreshnessEvaluation {
        if (isScanning) {
            return AggregateFreshnessEvaluation(
                tier = DataFreshnessTier.SCANNING,
                freshCount = 0,
                outdatedCount = 0,
                missingCount = 0,
                failedCount = 0,
                totalCount = evaluations.size,
                oldestEffectiveTimestampMs = null,
                summaryLabel = "Scanning…",
                buttonSubLabel = null
            )
        }
        val freshCount = evaluations.count { it.tier == DataFreshnessTier.FRESH }
        val failedCount = evaluations.count { it.tier == DataFreshnessTier.FAILED }
        val missingCount = evaluations.count { it.tier == DataFreshnessTier.NEVER_SCANNED }
        val staleCount = evaluations.count { it.tier == DataFreshnessTier.STALE }
        val refreshUsefulCount = evaluations.count { it.tier == DataFreshnessTier.REFRESH_USEFUL }
        val outdatedCount = staleCount + refreshUsefulCount
        val timestamps = evaluations.mapNotNull { it.effectiveTimestampMs }
        val oldestTs = timestamps.minOrNull()
        val oldestAge = formatFreshnessAge(oldestTs, nowMs, timeZone)

        val tier = when {
            evaluations.isEmpty() -> DataFreshnessTier.NEVER_SCANNED
            failedCount > 0 -> DataFreshnessTier.FAILED
            missingCount == evaluations.size -> DataFreshnessTier.NEVER_SCANNED
            freshCount == evaluations.size -> DataFreshnessTier.FRESH
            staleCount > 0 -> DataFreshnessTier.STALE
            else -> DataFreshnessTier.REFRESH_USEFUL
        }

        val summaryLabel = when {
            evaluations.isEmpty() -> "No sources configured"
            failedCount > 0 -> "$failedCount source${if (failedCount == 1) "" else "s"} failed · retry available"
            missingCount == evaluations.size -> "Never scanned"
            freshCount == evaluations.size -> "All fresh${oldestAge?.let { " · $it" } ?: ""}"
            missingCount > 0 && freshCount > 0 -> "$freshCount fresh · $missingCount not scanned"
            missingCount > 0 -> "$missingCount not scanned${if (outdatedCount > 0) " · $outdatedCount outdated" else ""}"
            freshCount > 0 && outdatedCount > 0 -> "$freshCount fresh · $outdatedCount outdated"
            else -> "${outdatedCount} outdated${oldestAge?.let { " · $it" } ?: ""}"
        }

        val buttonSubLabel = when (tier) {
            DataFreshnessTier.FRESH -> oldestAge?.let { "✓ Fresh · $it" } ?: "✓ All fresh"
            DataFreshnessTier.FAILED -> oldestAge?.let { "Retry · last $it" } ?: "Retry scan"
            DataFreshnessTier.NEVER_SCANNED -> "Scan now"
            DataFreshnessTier.STALE -> oldestAge?.let { "Refresh · $it" } ?: "Refresh needed"
            DataFreshnessTier.REFRESH_USEFUL -> when {
                missingCount > 0 -> "$missingCount unsynced"
                oldestAge != null -> "Refresh · $oldestAge"
                else -> "Refresh available"
            }
            else -> null
        }

        return AggregateFreshnessEvaluation(
            tier = tier,
            freshCount = freshCount,
            outdatedCount = outdatedCount,
            missingCount = missingCount,
            failedCount = failedCount,
            totalCount = evaluations.size,
            oldestEffectiveTimestampMs = oldestTs,
            summaryLabel = summaryLabel,
            buttonSubLabel = buttonSubLabel
        )
    }

    private val ISO_TIMESTAMP_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(\.\d+)?(Z|[+-]\d{2}:?\d{2})?$"""
    )
}
