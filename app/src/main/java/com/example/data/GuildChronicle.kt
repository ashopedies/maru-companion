package com.example.data

import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class GuildChronicleEventKind {
    GUILD_FIRST_OBSERVED,
    FIRST_RECORDED_LEVEL_60,
    LEVEL_60_ACHIEVED,
    LEVEL_MILESTONE,
    LEVEL_PROGRESSION,
    PROFESSION_MASTERY,
    PROFESSION_MILESTONE,
    PROFESSION_PROGRESSION,
    MEMBER_JOINED,
    MEMBER_LEFT
}

enum class GuildChronicleEvidenceKind(val strength: Int) {
    /** Already achieved when Maru first observed the guild or member; no original completion date claimed. */
    BASELINE_OBSERVED(1),

    /** Achieved between observations without knowing the exact completion date. */
    DISCOVERED_LATER(2),

    /** Confirmed progression observed between two reliable observations. */
    CONFIRMED_PROGRESSION(3)
}

enum class GuildChronicleObservationSource {
    GUILD_ROSTER,
    GUILD_PROFILE,
    ARMORY_PROFILE,
    CAMPFIRE_SYNC,
    TRAINER_SPELLS_LUA,
    LEGACY_MIGRATION
}

data class GuildChronicleEvent(
    val id: String,
    val guildKey: String,
    val guildName: String,
    val region: WowRegion,
    val ruleset: WowRuleset? = null,
    val faction: WowFaction? = null,
    val kind: GuildChronicleEventKind,
    val evidence: GuildChronicleEvidenceKind,
    val source: GuildChronicleObservationSource,
    val observedAtEpochMs: Long,
    val previousObservedAtEpochMs: Long? = null,
    val characterSlug: String? = null,
    val characterName: String? = null,
    val wowClass: WowClass? = null,
    val fromLevel: Int? = null,
    val toLevel: Int? = null,
    val milestoneLevel: Int? = null,
    val professionName: String? = null,
    val fromSkill: Int? = null,
    val toSkill: Int? = null,
    val milestoneSkill: Int? = null,
    val headline: String,
    val detail: String
)

data class GuildChronicleMemberState(
    val characterSlug: String,
    val characterName: String,
    val wowClass: WowClass? = null,
    val firstSeenEpochMs: Long,
    val lastObservedEpochMs: Long,
    val firstSeenLevel: Int? = null,
    val highestObservedLevel: Int? = null,
    val firstSeenProfessionSkills: Map<String, Int> = emptyMap(),
    val highestObservedProfessionSkills: Map<String, Int> = emptyMap(),
    val professionNamesByKey: Map<String, String> = emptyMap(),
    val hasEverObservedProfessions: Boolean = false,
    val isCurrentlyInRoster: Boolean = true,
    val lastJoinedEpochMs: Long? = null,
    val lastLeftEpochMs: Long? = null,
    val joinCount: Int = 0,
    val leaveCount: Int = 0
)

data class GuildChronicleGuildRecord(
    val guildKey: String,
    val slug: String,
    val name: String,
    val region: WowRegion,
    val ruleset: WowRuleset? = null,
    val faction: WowFaction? = null,
    val firstObservedEpochMs: Long,
    val lastObservedEpochMs: Long,
    val hadLevel60AtFirstObservation: Boolean = false,
    val firstRecordedLevel60Slug: String? = null,
    val firstRecordedLevel60Name: String? = null,
    val firstRecordedLevel60ObservedAtMs: Long? = null,
    val firstRecordedLevel60Ambiguous: Boolean = false,
    val lastCompleteMemberSlugs: Set<String> = emptySet(),
    val lastCompleteObservedAtMs: Long? = null,
    val members: Map<String, GuildChronicleMemberState> = emptyMap(),
    val events: List<GuildChronicleEvent> = emptyList()
)

data class GuildChronicleState(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val guilds: Map<String, GuildChronicleGuildRecord> = emptyMap()
) {
    fun guild(guildKey: String): GuildChronicleGuildRecord? = guilds[guildKey]

    val totalEventCount: Int
        get() = guilds.values.sumOf { it.events.size }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class GuildChronicleDisplayEntry(
    val id: String,
    val kind: GuildChronicleEventKind,
    val evidence: GuildChronicleEvidenceKind,
    val badgeLabel: String,
    val evidenceCaption: String?,
    val title: String,
    val subtitle: String,
    val observedAtEpochMs: Long,
    val earliestObservedAtEpochMs: Long? = null,
    val underlyingEventCount: Int = 1
)

object GuildChronicle {
    val SIGNIFICANT_LEVEL_MILESTONES: List<Int> = listOf(10, 20, 30, 40, 50, 55, 60)
    private val INTERMEDIATE_LEVEL_MILESTONES: List<Int> = listOf(10, 20, 30, 40, 50, 55)
    private val SIGNIFICANT_LEVEL_MILESTONE_SET: Set<Int> = SIGNIFICANT_LEVEL_MILESTONES.toSet()

    val PROFESSION_MILESTONE_THRESHOLDS: List<Int> = listOf(75, 150, 225)
    const val PROFESSION_MASTERY_THRESHOLD: Int = 300
    private val ALL_PROFESSION_THRESHOLD_SET: Set<Int> =
        (PROFESSION_MILESTONE_THRESHOLDS + PROFESSION_MASTERY_THRESHOLD).toSet()

    private const val DISCOVERED_LATER_GAP_MS: Long = 24L * 60L * 60L * 1000L
    private val KNOWN_REGION_CODES = setOf("eu", "us", "kr", "tw")

    fun firstObservedEventId(guildKey: String): String = "guild_first_observed|$guildKey"
    fun levelMilestoneEventId(guildKey: String, slug: String, threshold: Int): String =
        "level_milestone|$guildKey|$slug|$threshold"
    fun level60EventId(guildKey: String, slug: String): String = "level_60|$guildKey|$slug"
    fun levelProgressionEventId(guildKey: String, slug: String, toLevel: Int): String =
        "level_prog|$guildKey|$slug|$toLevel"
    fun professionMasteryEventId(guildKey: String, slug: String, profKey: String): String =
        "prof_mastery|$guildKey|$slug|$profKey"
    fun professionMilestoneEventId(guildKey: String, slug: String, profKey: String, threshold: Int): String =
        "prof_milestone|$guildKey|$slug|$profKey|$threshold"
    fun professionProgressionEventId(guildKey: String, slug: String, profKey: String, toSkill: Int): String =
        "prof_prog|$guildKey|$slug|$profKey|$toSkill"
    fun memberJoinedEventId(guildKey: String, slug: String, joinIndex: Int): String =
        "member_joined|$guildKey|$slug|$joinIndex"
    fun memberLeftEventId(guildKey: String, slug: String, leaveIndex: Int): String =
        "member_left|$guildKey|$slug|$leaveIndex"

    private fun isValidSlug(slug: String): Boolean =
        slug.isNotBlank() && slug !in KNOWN_REGION_CODES

    private fun eventSortPriority(kind: GuildChronicleEventKind): Int = when (kind) {
        GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 -> 0
        GuildChronicleEventKind.LEVEL_60_ACHIEVED -> 1
        GuildChronicleEventKind.LEVEL_MILESTONE -> 2
        GuildChronicleEventKind.PROFESSION_MASTERY -> 3
        GuildChronicleEventKind.PROFESSION_MILESTONE -> 4
        GuildChronicleEventKind.MEMBER_JOINED -> 5
        GuildChronicleEventKind.MEMBER_LEFT -> 6
        GuildChronicleEventKind.LEVEL_PROGRESSION -> 7
        GuildChronicleEventKind.PROFESSION_PROGRESSION -> 8
        GuildChronicleEventKind.GUILD_FIRST_OBSERVED -> 9
    }

    private fun sortEventsNewestFirst(events: Iterable<GuildChronicleEvent>): List<GuildChronicleEvent> =
        events.sortedWith(
            compareByDescending<GuildChronicleEvent> { it.observedAtEpochMs }
                .thenBy { eventSortPriority(it.kind) }
                .thenBy { it.id }
        )

    private fun buildLevelTransitionEvents(
        guildKey: String,
        guildName: String,
        region: WowRegion,
        ruleset: WowRuleset?,
        faction: WowFaction?,
        slug: String,
        memberName: String,
        wowClass: WowClass?,
        fromLevel: Int,
        toLevel: Int,
        observedAtEpochMs: Long,
        previousObservedAtEpochMs: Long?,
        source: GuildChronicleObservationSource,
        awardFirstRecorded60: Boolean,
        ambiguousFirst60: Boolean
    ): List<GuildChronicleEvent> {
        if (fromLevel !in 1..60 || toLevel !in 1..60 || toLevel <= fromLevel) return emptyList()
        val out = mutableListOf<GuildChronicleEvent>()

        for (threshold in INTERMEDIATE_LEVEL_MILESTONES) {
            if (fromLevel < threshold && toLevel >= threshold) {
                val exact = toLevel == threshold
                out += GuildChronicleEvent(
                    id = levelMilestoneEventId(guildKey, slug, threshold),
                    guildKey = guildKey,
                    guildName = guildName,
                    region = region,
                    ruleset = ruleset,
                    faction = faction,
                    kind = GuildChronicleEventKind.LEVEL_MILESTONE,
                    evidence = if (exact) {
                        GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION
                    } else {
                        GuildChronicleEvidenceKind.DISCOVERED_LATER
                    },
                    source = source,
                    observedAtEpochMs = observedAtEpochMs,
                    previousObservedAtEpochMs = previousObservedAtEpochMs,
                    characterSlug = slug,
                    characterName = memberName,
                    wowClass = wowClass,
                    fromLevel = fromLevel,
                    toLevel = toLevel,
                    milestoneLevel = threshold,
                    headline = if (exact) {
                        "$memberName reached Level $threshold"
                    } else {
                        "$memberName crossed Level $threshold"
                    },
                    detail = if (exact) {
                        "Confirmed progression · Lv $fromLevel → $toLevel"
                    } else {
                        "Observed between Lv $fromLevel and Lv $toLevel (exact date unknown)"
                    }
                )
            }
        }

        if (fromLevel < 60 && toLevel >= 60) {
            val isFirst60 = awardFirstRecorded60 && !ambiguousFirst60
            out += GuildChronicleEvent(
                id = level60EventId(guildKey, slug),
                guildKey = guildKey,
                guildName = guildName,
                region = region,
                ruleset = ruleset,
                faction = faction,
                kind = if (isFirst60) {
                    GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60
                } else {
                    GuildChronicleEventKind.LEVEL_60_ACHIEVED
                },
                evidence = if (ambiguousFirst60) {
                    GuildChronicleEvidenceKind.DISCOVERED_LATER
                } else {
                    GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION
                },
                source = source,
                observedAtEpochMs = observedAtEpochMs,
                previousObservedAtEpochMs = previousObservedAtEpochMs,
                characterSlug = slug,
                characterName = memberName,
                wowClass = wowClass,
                fromLevel = fromLevel,
                toLevel = 60,
                milestoneLevel = 60,
                headline = "$memberName reached Level 60",
                detail = when {
                    isFirst60 -> "First level 60 recorded by Maru · Lv $fromLevel → 60"
                    ambiguousFirst60 -> "Reached Level 60 between observations · Lv $fromLevel → 60"
                    else -> "Confirmed Level 60 · Lv $fromLevel → 60"
                }
            )
        }

        if (toLevel !in SIGNIFICANT_LEVEL_MILESTONE_SET) {
            out += GuildChronicleEvent(
                id = levelProgressionEventId(guildKey, slug, toLevel),
                guildKey = guildKey,
                guildName = guildName,
                region = region,
                ruleset = ruleset,
                faction = faction,
                kind = GuildChronicleEventKind.LEVEL_PROGRESSION,
                evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                source = source,
                observedAtEpochMs = observedAtEpochMs,
                previousObservedAtEpochMs = previousObservedAtEpochMs,
                characterSlug = slug,
                characterName = memberName,
                wowClass = wowClass,
                fromLevel = fromLevel,
                toLevel = toLevel,
                headline = "$memberName reached Lv $toLevel",
                detail = "Confirmed progression · Lv $fromLevel → $toLevel"
            )
        }

        return out
    }

    private fun normalizeValidMembers(members: List<GuildRosterMemberSnapshot>): Map<String, GuildRosterMemberSnapshot> {
        val bySlug = LinkedHashMap<String, GuildRosterMemberSnapshot>()
        members.forEach { raw ->
            val slug = raw.normalizedSlug
            if (!isValidSlug(slug)) return@forEach
            val existing = bySlug[slug]
            if (existing == null) {
                bySlug[slug] = raw
            } else {
                val keepIncomingLevel = raw.hasVerifiedLevel &&
                    (!existing.hasVerifiedLevel || raw.level > existing.level)
                bySlug[slug] = existing.copy(
                    name = existing.name.ifBlank { raw.name },
                    level = if (keepIncomingLevel) raw.level else existing.level,
                    wowClass = existing.wowClass ?: raw.wowClass
                )
            }
        }
        return bySlug
    }

    private fun isStrictlyCompleteSnapshot(
        snapshot: GuildSnapshot,
        validMemberCount: Int
    ): Boolean = snapshot.isComplete &&
        !snapshot.isPartialRoster &&
        validMemberCount > 0 &&
        validMemberCount >= snapshot.memberCount &&
        snapshot.checkedMemberCount >= snapshot.memberCount

    /**
     * Records a verified guild roster snapshot into [state].
     * First observation records only the guild baseline (never fabricating levels 10..55 or joins).
     * Departures and joins are recorded strictly between complete, reliable snapshots.
     */
    fun observeRosterSnapshot(
        state: GuildChronicleState,
        snapshot: GuildSnapshot,
        source: GuildChronicleObservationSource = GuildChronicleObservationSource.GUILD_ROSTER
    ): GuildChronicleState {
        val guildKey = snapshot.guildKey.trim()
        val guildSlug = snapshot.slug.trim().lowercase(Locale.ROOT)
        if (guildKey.isBlank() || !isValidSlug(guildSlug)) return state

        val validMembers = normalizeValidMembers(snapshot.members)
        if (validMembers.isEmpty()) return state

        val observedAt = snapshot.observedAtEpochMs.coerceAtLeast(0L)
        val guildName = snapshot.name.ifBlank { guildSlug }
        val isStrictlyComplete = isStrictlyCompleteSnapshot(snapshot, validMembers.size)
        val incomingSlugs = validMembers.keys.toSet()

        val existing = state.guilds[guildKey]
        if (existing == null) {
            val events = mutableListOf<GuildChronicleEvent>()
            val members = LinkedHashMap<String, GuildChronicleMemberState>()
            var baseline60Count = 0

            validMembers.values.forEach { member ->
                val slug = member.normalizedSlug
                val verifiedLevel = member.level.takeIf { it in 1..60 }
                val memberName = member.name.ifBlank { slug }
                members[slug] = GuildChronicleMemberState(
                    characterSlug = slug,
                    characterName = memberName,
                    wowClass = member.wowClass,
                    firstSeenEpochMs = observedAt,
                    lastObservedEpochMs = observedAt,
                    firstSeenLevel = verifiedLevel,
                    highestObservedLevel = verifiedLevel,
                    isCurrentlyInRoster = true
                )
                if (verifiedLevel != null && verifiedLevel >= 60) {
                    baseline60Count++
                    events += GuildChronicleEvent(
                        id = level60EventId(guildKey, slug),
                        guildKey = guildKey,
                        guildName = guildName,
                        region = snapshot.region,
                        ruleset = snapshot.ruleset,
                        faction = snapshot.faction,
                        kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                        evidence = GuildChronicleEvidenceKind.BASELINE_OBSERVED,
                        source = source,
                        observedAtEpochMs = observedAt,
                        characterSlug = slug,
                        characterName = memberName,
                        wowClass = member.wowClass,
                        toLevel = 60,
                        milestoneLevel = 60,
                        headline = "$memberName already at Level 60",
                        detail = "Already Level 60 when first recorded by Maru"
                    )
                }
            }

            val baseDetail = "${snapshot.memberCount.coerceAtLeast(validMembers.size)} member${
                if (snapshot.memberCount.coerceAtLeast(validMembers.size) == 1) "" else "s"
            } observed" + if (baseline60Count > 0) " · $baseline60Count already at Lv 60" else ""

            events += GuildChronicleEvent(
                id = firstObservedEventId(guildKey),
                guildKey = guildKey,
                guildName = guildName,
                region = snapshot.region,
                ruleset = snapshot.ruleset,
                faction = snapshot.faction,
                kind = GuildChronicleEventKind.GUILD_FIRST_OBSERVED,
                evidence = GuildChronicleEvidenceKind.BASELINE_OBSERVED,
                source = source,
                observedAtEpochMs = observedAt,
                headline = "$guildName first recorded by Maru",
                detail = baseDetail
            )

            val record = GuildChronicleGuildRecord(
                guildKey = guildKey,
                slug = guildSlug,
                name = guildName,
                region = snapshot.region,
                ruleset = snapshot.ruleset,
                faction = snapshot.faction,
                firstObservedEpochMs = observedAt,
                lastObservedEpochMs = observedAt,
                hadLevel60AtFirstObservation = baseline60Count > 0,
                lastCompleteMemberSlugs = if (isStrictlyComplete) incomingSlugs else emptySet(),
                lastCompleteObservedAtMs = if (isStrictlyComplete) observedAt else null,
                members = members,
                events = sortEventsNewestFirst(events)
            )
            return state.copy(guilds = state.guilds + (guildKey to record))
        }

        val resolvedRuleset = existing.ruleset ?: snapshot.ruleset
        val resolvedFaction = existing.faction ?: snapshot.faction
        val resolvedName = snapshot.name.ifBlank { existing.name }
        val eventsById = existing.events.associateByTo(LinkedHashMap()) { it.id }
        val nextMembers = existing.members.toMutableMap()
        var first60Slug = existing.firstRecordedLevel60Slug
        var first60Name = existing.firstRecordedLevel60Name
        var first60ObservedAt = existing.firstRecordedLevel60ObservedAtMs
        var first60Ambiguous = existing.firstRecordedLevel60Ambiguous
        var eventsAddedOrChanged = false
        var membersChanged = false

        val hasAnyRecorded60 = eventsById.values.any {
            it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED ||
                it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60
        }
        val eligibleForFirst60 = !existing.hadLevel60AtFirstObservation &&
            first60Slug == null &&
            !first60Ambiguous &&
            !hasAnyRecorded60

        val newSixtySlugs = validMembers.values
            .filter { m ->
                val slug = m.normalizedSlug
                val prev = existing.members[slug]?.highestObservedLevel
                prev != null && prev in 1..59 && m.hasVerifiedLevel && m.level >= 60 &&
                    level60EventId(guildKey, slug) !in eventsById
            }
            .map { it.normalizedSlug }
            .sorted()

        val awardSingleFirst60Slug = if (eligibleForFirst60 && newSixtySlugs.size == 1) {
            newSixtySlugs.first()
        } else {
            null
        }
        val simultaneousSixtyAmbiguous = eligibleForFirst60 && newSixtySlugs.size > 1
        if (simultaneousSixtyAmbiguous) {
            first60Ambiguous = true
        }

        validMembers.values.forEach { member ->
            val slug = member.normalizedSlug
            val verifiedLevel = member.level.takeIf { it in 1..60 }
            val prev = nextMembers[slug]

            if (prev == null) {
                val memberName = member.name.ifBlank { slug }
                nextMembers[slug] = GuildChronicleMemberState(
                    characterSlug = slug,
                    characterName = memberName,
                    wowClass = member.wowClass,
                    firstSeenEpochMs = observedAt,
                    lastObservedEpochMs = observedAt,
                    firstSeenLevel = verifiedLevel,
                    highestObservedLevel = verifiedLevel,
                    isCurrentlyInRoster = true
                )
                membersChanged = true
                if (verifiedLevel != null && verifiedLevel >= 60) {
                    val eventId = level60EventId(guildKey, slug)
                    if (eventId !in eventsById) {
                        eventsById[eventId] = GuildChronicleEvent(
                            id = eventId,
                            guildKey = guildKey,
                            guildName = resolvedName,
                            region = snapshot.region,
                            ruleset = resolvedRuleset,
                            faction = resolvedFaction,
                            kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                            evidence = GuildChronicleEvidenceKind.BASELINE_OBSERVED,
                            source = source,
                            observedAtEpochMs = observedAt,
                            characterSlug = slug,
                            characterName = memberName,
                            wowClass = member.wowClass,
                            toLevel = 60,
                            milestoneLevel = 60,
                            headline = "$memberName already at Level 60",
                            detail = "Already Level 60 when first observed in $resolvedName"
                        )
                        eventsAddedOrChanged = true
                    }
                }
            } else {
                val resolvedMemberName = member.name.ifBlank { prev.characterName }
                val resolvedClass = prev.wowClass ?: member.wowClass
                val prevHighest = prev.highestObservedLevel
                val nextLastObserved = maxOf(prev.lastObservedEpochMs, observedAt)
                val nextFirstSeen = if (prev.firstSeenEpochMs <= 0L && observedAt > 0L) observedAt else prev.firstSeenEpochMs

                var nextFirstLevel = prev.firstSeenLevel
                var nextHighestLevel = prevHighest
                if (verifiedLevel != null) {
                    if (prevHighest == null) {
                        nextFirstLevel = verifiedLevel
                        nextHighestLevel = verifiedLevel
                        if (verifiedLevel >= 60) {
                            val eventId = level60EventId(guildKey, slug)
                            if (eventId !in eventsById) {
                                eventsById[eventId] = GuildChronicleEvent(
                                    id = eventId,
                                    guildKey = guildKey,
                                    guildName = resolvedName,
                                    region = snapshot.region,
                                    ruleset = resolvedRuleset,
                                    faction = resolvedFaction,
                                    kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                                    evidence = GuildChronicleEvidenceKind.BASELINE_OBSERVED,
                                    source = source,
                                    observedAtEpochMs = observedAt,
                                    characterSlug = slug,
                                    characterName = resolvedMemberName,
                                    wowClass = resolvedClass,
                                    toLevel = 60,
                                    milestoneLevel = 60,
                                    headline = "$resolvedMemberName already at Level 60",
                                    detail = "Already Level 60 when first observed by Maru"
                                )
                                eventsAddedOrChanged = true
                            }
                        }
                    } else if (verifiedLevel > prevHighest) {
                        nextHighestLevel = verifiedLevel
                        val isAwardedFirst = slug == awardSingleFirst60Slug
                        val newEvents = buildLevelTransitionEvents(
                            guildKey = guildKey,
                            guildName = resolvedName,
                            region = snapshot.region,
                            ruleset = resolvedRuleset,
                            faction = resolvedFaction,
                            slug = slug,
                            memberName = resolvedMemberName,
                            wowClass = resolvedClass,
                            fromLevel = prevHighest,
                            toLevel = verifiedLevel,
                            observedAtEpochMs = observedAt,
                            previousObservedAtEpochMs = prev.lastObservedEpochMs.takeIf { it > 0L },
                            source = source,
                            awardFirstRecorded60 = isAwardedFirst,
                            ambiguousFirst60 = simultaneousSixtyAmbiguous && slug in newSixtySlugs
                        )
                        newEvents.forEach { ev ->
                            val existingEv = eventsById[ev.id]
                            if (existingEv == null) {
                                eventsById[ev.id] = ev
                                eventsAddedOrChanged = true
                                if (ev.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60) {
                                    first60Slug = slug
                                    first60Name = resolvedMemberName
                                    first60ObservedAt = observedAt
                                }
                            } else {
                                val mergedEv = mergeSingleEvent(existingEv, ev)
                                if (mergedEv != existingEv) {
                                    eventsById[ev.id] = mergedEv
                                    eventsAddedOrChanged = true
                                }
                            }
                        }
                    }
                }

                val updated = prev.copy(
                    characterName = resolvedMemberName,
                    wowClass = resolvedClass,
                    firstSeenEpochMs = nextFirstSeen,
                    lastObservedEpochMs = nextLastObserved,
                    firstSeenLevel = nextFirstLevel,
                    highestObservedLevel = nextHighestLevel
                )
                if (updated != prev) {
                    nextMembers[slug] = updated
                    membersChanged = true
                }
            }
        }

        // Membership changes strictly ONLY between complete, reliable snapshots
        var nextLastCompleteSlugs = existing.lastCompleteMemberSlugs
        var nextLastCompleteObservedAt = existing.lastCompleteObservedAtMs
        if (isStrictlyComplete) {
            if (existing.lastCompleteMemberSlugs.isNotEmpty()) {
                val joinedSlugs = (incomingSlugs - existing.lastCompleteMemberSlugs).sorted()
                val leftSlugs = (existing.lastCompleteMemberSlugs - incomingSlugs).sorted()

                joinedSlugs.forEach { slug ->
                    val member = validMembers[slug] ?: return@forEach
                    val prev = nextMembers[slug]
                    val joinIndex = prev?.leaveCount ?: 0
                    val eventId = memberJoinedEventId(guildKey, slug, joinIndex)
                    val memberName = member.name.ifBlank { prev?.characterName ?: slug }
                    val resolvedClass = member.wowClass ?: prev?.wowClass
                    if (eventId !in eventsById) {
                        eventsById[eventId] = GuildChronicleEvent(
                            id = eventId,
                            guildKey = guildKey,
                            guildName = resolvedName,
                            region = snapshot.region,
                            ruleset = resolvedRuleset,
                            faction = resolvedFaction,
                            kind = GuildChronicleEventKind.MEMBER_JOINED,
                            evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                            source = source,
                            observedAtEpochMs = observedAt,
                            previousObservedAtEpochMs = existing.lastCompleteObservedAtMs?.takeIf { it > 0L },
                            characterSlug = slug,
                            characterName = memberName,
                            wowClass = resolvedClass,
                            toLevel = member.level.takeIf { it in 1..60 },
                            headline = "$memberName joined $resolvedName",
                            detail = "${member.displayLevel}${resolvedClass?.let { " · ${it.displayName}" }.orEmpty()}"
                        )
                        eventsAddedOrChanged = true
                    }
                    if (prev != null) {
                        nextMembers[slug] = prev.copy(
                            isCurrentlyInRoster = true,
                            lastJoinedEpochMs = observedAt,
                            joinCount = prev.joinCount + 1
                        )
                        membersChanged = true
                    }
                }

                leftSlugs.forEach { slug ->
                    val prev = nextMembers[slug] ?: return@forEach
                    val leaveIndex = prev.leaveCount
                    val eventId = memberLeftEventId(guildKey, slug, leaveIndex)
                    if (eventId !in eventsById) {
                        eventsById[eventId] = GuildChronicleEvent(
                            id = eventId,
                            guildKey = guildKey,
                            guildName = resolvedName,
                            region = snapshot.region,
                            ruleset = resolvedRuleset,
                            faction = resolvedFaction,
                            kind = GuildChronicleEventKind.MEMBER_LEFT,
                            evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                            source = source,
                            observedAtEpochMs = observedAt,
                            previousObservedAtEpochMs = existing.lastCompleteObservedAtMs?.takeIf { it > 0L },
                            characterSlug = slug,
                            characterName = prev.characterName,
                            wowClass = prev.wowClass,
                            fromLevel = prev.highestObservedLevel,
                            headline = "${prev.characterName} left $resolvedName",
                            detail = prev.highestObservedLevel?.let { "Last observed at Lv $it" }.orEmpty()
                        )
                        eventsAddedOrChanged = true
                    }
                    nextMembers[slug] = prev.copy(
                        isCurrentlyInRoster = false,
                        lastLeftEpochMs = observedAt,
                        leaveCount = prev.leaveCount + 1
                    )
                    membersChanged = true
                }
            }
            nextLastCompleteSlugs = incomingSlugs
            nextLastCompleteObservedAt = maxOf(existing.lastCompleteObservedAtMs ?: 0L, observedAt)
        }

        val nextLastObserved = maxOf(existing.lastObservedEpochMs, observedAt)
        val nextFirstObserved = if (existing.firstObservedEpochMs <= 0L && observedAt > 0L) {
            observedAt
        } else {
            existing.firstObservedEpochMs
        }

        val unchangedMeta = resolvedName == existing.name &&
            resolvedRuleset == existing.ruleset &&
            resolvedFaction == existing.faction &&
            nextFirstObserved == existing.firstObservedEpochMs &&
            nextLastObserved == existing.lastObservedEpochMs &&
            first60Slug == existing.firstRecordedLevel60Slug &&
            first60Ambiguous == existing.firstRecordedLevel60Ambiguous &&
            nextLastCompleteSlugs == existing.lastCompleteMemberSlugs &&
            nextLastCompleteObservedAt == existing.lastCompleteObservedAtMs

        if (unchangedMeta && !eventsAddedOrChanged && !membersChanged) return state

        val updatedRecord = existing.copy(
            name = resolvedName,
            ruleset = resolvedRuleset,
            faction = resolvedFaction,
            firstObservedEpochMs = nextFirstObserved,
            lastObservedEpochMs = nextLastObserved,
            firstRecordedLevel60Slug = first60Slug,
            firstRecordedLevel60Name = first60Name,
            firstRecordedLevel60ObservedAtMs = first60ObservedAt,
            firstRecordedLevel60Ambiguous = first60Ambiguous,
            lastCompleteMemberSlugs = nextLastCompleteSlugs,
            lastCompleteObservedAtMs = nextLastCompleteObservedAt,
            members = nextMembers,
            events = if (eventsAddedOrChanged) sortEventsNewestFirst(eventsById.values) else existing.events
        )
        return state.copy(guilds = state.guilds + (guildKey to updatedRecord))
    }

    /**
     * Records a verified individual character level and/or profession observation for a member
     * of an existing guild chronicle record. Missing/empty professions never erase or reduce
     * previously observed progress.
     */
    fun observeMemberProfile(
        state: GuildChronicleState,
        guildKey: String,
        guildName: String,
        region: WowRegion,
        ruleset: WowRuleset? = null,
        faction: WowFaction? = null,
        characterSlug: String,
        characterName: String,
        wowClass: WowClass? = null,
        verifiedLevel: Int? = null,
        professions: List<ArmoryProfessionSnapshot> = emptyList(),
        observedAtEpochMs: Long,
        source: GuildChronicleObservationSource = GuildChronicleObservationSource.ARMORY_PROFILE
    ): GuildChronicleState {
        val cleanGuildKey = guildKey.trim()
        val slug = characterSlug.trim().lowercase(Locale.ROOT)
        if (cleanGuildKey.isBlank() || !isValidSlug(slug)) return state
        val existing = state.guilds[cleanGuildKey] ?: return state

        val validLevel = verifiedLevel?.takeIf { it in 1..60 }
        val normalizedProfs = LinkedHashMap<String, Pair<String, Int>>()
        professions.forEach { prof ->
            if (prof.skillPoints <= 0) return@forEach
            val canon = GuildPlanning.canonicalProfessionName(prof.name).ifBlank { return@forEach }
            val key = canon.lowercase(Locale.ROOT)
            val prev = normalizedProfs[key]
            if (prev == null || prof.skillPoints > prev.second) {
                normalizedProfs[key] = canon to prof.skillPoints
            }
        }
        if (validLevel == null && normalizedProfs.isEmpty()) return state

        val observedAt = observedAtEpochMs.coerceAtLeast(0L)
        val resolvedGuildName = existing.name.ifBlank { guildName }
        val resolvedRuleset = existing.ruleset ?: ruleset
        val resolvedFaction = existing.faction ?: faction
        val eventsById = existing.events.associateByTo(LinkedHashMap()) { it.id }
        val prevMember = existing.members[slug]
        val resolvedMemberName = prevMember?.characterName?.takeIf { it.isNotBlank() }
            ?: characterName.ifBlank { slug }
        val resolvedClass = prevMember?.wowClass ?: wowClass

        var first60Slug = existing.firstRecordedLevel60Slug
        var first60Name = existing.firstRecordedLevel60Name
        var first60ObservedAt = existing.firstRecordedLevel60ObservedAtMs
        var eventsChanged = false

        val memberFirstSeen = prevMember?.firstSeenEpochMs?.takeIf { it > 0L } ?: observedAt
        var nextFirstLevel = prevMember?.firstSeenLevel
        var nextHighestLevel = prevMember?.highestObservedLevel

        val hasAnyRecorded60 = eventsById.values.any {
            it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED ||
                it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60
        }
        val eligibleForFirst60 = !existing.hadLevel60AtFirstObservation &&
            first60Slug == null &&
            !existing.firstRecordedLevel60Ambiguous &&
            !hasAnyRecorded60

        if (validLevel != null) {
            if (nextHighestLevel == null) {
                nextFirstLevel = validLevel
                nextHighestLevel = validLevel
                if (validLevel >= 60) {
                    val eventId = level60EventId(cleanGuildKey, slug)
                    if (eventId !in eventsById) {
                        eventsById[eventId] = GuildChronicleEvent(
                            id = eventId,
                            guildKey = cleanGuildKey,
                            guildName = resolvedGuildName,
                            region = region,
                            ruleset = resolvedRuleset,
                            faction = resolvedFaction,
                            kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                            evidence = GuildChronicleEvidenceKind.BASELINE_OBSERVED,
                            source = source,
                            observedAtEpochMs = observedAt,
                            characterSlug = slug,
                            characterName = resolvedMemberName,
                            wowClass = resolvedClass,
                            toLevel = 60,
                            milestoneLevel = 60,
                            headline = "$resolvedMemberName already at Level 60",
                            detail = "Already Level 60 when first observed by Maru"
                        )
                        eventsChanged = true
                    }
                }
            } else if (validLevel > nextHighestLevel) {
                val fromLevel = nextHighestLevel
                nextHighestLevel = validLevel
                val awardFirst = eligibleForFirst60 && fromLevel < 60 && validLevel >= 60
                val newEvents = buildLevelTransitionEvents(
                    guildKey = cleanGuildKey,
                    guildName = resolvedGuildName,
                    region = region,
                    ruleset = resolvedRuleset,
                    faction = resolvedFaction,
                    slug = slug,
                    memberName = resolvedMemberName,
                    wowClass = resolvedClass,
                    fromLevel = fromLevel,
                    toLevel = validLevel,
                    observedAtEpochMs = observedAt,
                    previousObservedAtEpochMs = prevMember?.lastObservedEpochMs?.takeIf { it > 0L },
                    source = source,
                    awardFirstRecorded60 = awardFirst,
                    ambiguousFirst60 = false
                )
                newEvents.forEach { ev ->
                    val existingEv = eventsById[ev.id]
                    if (existingEv == null) {
                        eventsById[ev.id] = ev
                        eventsChanged = true
                        if (ev.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60) {
                            first60Slug = slug
                            first60Name = resolvedMemberName
                            first60ObservedAt = observedAt
                        }
                    } else {
                        val mergedEv = mergeSingleEvent(existingEv, ev)
                        if (mergedEv != existingEv) {
                            eventsById[ev.id] = mergedEv
                            eventsChanged = true
                        }
                    }
                }
            }
        }

        val nextFirstProfs = (prevMember?.firstSeenProfessionSkills.orEmpty()).toMutableMap()
        val nextHighestProfs = (prevMember?.highestObservedProfessionSkills.orEmpty()).toMutableMap()
        val nextProfNames = (prevMember?.professionNamesByKey.orEmpty()).toMutableMap()
        val hadProfsBefore = prevMember?.hasEverObservedProfessions == true
        var nextHasProfs = hadProfsBefore

        if (normalizedProfs.isNotEmpty()) {
            nextHasProfs = true
            normalizedProfs.forEach { (profKey, pair) ->
                val (canonName, skill) = pair
                nextProfNames[profKey] = canonName
                val priorSkill = nextHighestProfs[profKey]
                if (priorSkill == null) {
                    nextFirstProfs[profKey] = skill
                    nextHighestProfs[profKey] = skill
                    if (skill >= PROFESSION_MASTERY_THRESHOLD) {
                        val eventId = professionMasteryEventId(cleanGuildKey, slug, profKey)
                        if (eventId !in eventsById) {
                            val isDelayedDiscovery = !hadProfsBefore &&
                                memberFirstSeen > 0L &&
                                observedAt > memberFirstSeen &&
                                (observedAt - memberFirstSeen) > DISCOVERED_LATER_GAP_MS
                            eventsById[eventId] = GuildChronicleEvent(
                                id = eventId,
                                guildKey = cleanGuildKey,
                                guildName = resolvedGuildName,
                                region = region,
                                ruleset = resolvedRuleset,
                                faction = resolvedFaction,
                                kind = GuildChronicleEventKind.PROFESSION_MASTERY,
                                evidence = if (isDelayedDiscovery) {
                                    GuildChronicleEvidenceKind.DISCOVERED_LATER
                                } else {
                                    GuildChronicleEvidenceKind.BASELINE_OBSERVED
                                },
                                source = source,
                                observedAtEpochMs = observedAt,
                                characterSlug = slug,
                                characterName = resolvedMemberName,
                                wowClass = resolvedClass,
                                toSkill = skill,
                                milestoneSkill = PROFESSION_MASTERY_THRESHOLD,
                                professionName = canonName,
                                headline = if (isDelayedDiscovery) {
                                    "$resolvedMemberName mastered $canonName (300/300)"
                                } else {
                                    "$resolvedMemberName · $canonName 300/300"
                                },
                                detail = if (isDelayedDiscovery) {
                                    "Observed at 300/300 (completion date unknown)"
                                } else {
                                    "Already at 300/300 when first observed by Maru"
                                }
                            )
                            eventsChanged = true
                        }
                    }
                } else if (skill > priorSkill) {
                    nextHighestProfs[profKey] = skill
                    for (threshold in PROFESSION_MILESTONE_THRESHOLDS) {
                        if (priorSkill < threshold && skill >= threshold) {
                            val exact = skill == threshold
                            val eventId = professionMilestoneEventId(cleanGuildKey, slug, profKey, threshold)
                            if (eventId !in eventsById) {
                                eventsById[eventId] = GuildChronicleEvent(
                                    id = eventId,
                                    guildKey = cleanGuildKey,
                                    guildName = resolvedGuildName,
                                    region = region,
                                    ruleset = resolvedRuleset,
                                    faction = resolvedFaction,
                                    kind = GuildChronicleEventKind.PROFESSION_MILESTONE,
                                    evidence = if (exact) {
                                        GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION
                                    } else {
                                        GuildChronicleEvidenceKind.DISCOVERED_LATER
                                    },
                                    source = source,
                                    observedAtEpochMs = observedAt,
                                    previousObservedAtEpochMs = prevMember?.lastObservedEpochMs?.takeIf { it > 0L },
                                    characterSlug = slug,
                                    characterName = resolvedMemberName,
                                    wowClass = resolvedClass,
                                    fromSkill = priorSkill,
                                    toSkill = skill,
                                    milestoneSkill = threshold,
                                    professionName = canonName,
                                    headline = if (exact) {
                                        "$resolvedMemberName reached $canonName $threshold"
                                    } else {
                                        "$resolvedMemberName crossed $canonName $threshold"
                                    },
                                    detail = if (exact) {
                                        "Confirmed progression · $priorSkill → $skill"
                                    } else {
                                        "Observed between $priorSkill and $skill (exact date unknown)"
                                    }
                                )
                                eventsChanged = true
                            }
                        }
                    }
                    if (priorSkill < PROFESSION_MASTERY_THRESHOLD && skill >= PROFESSION_MASTERY_THRESHOLD) {
                        val eventId = professionMasteryEventId(cleanGuildKey, slug, profKey)
                        val incomingEv = GuildChronicleEvent(
                            id = eventId,
                            guildKey = cleanGuildKey,
                            guildName = resolvedGuildName,
                            region = region,
                            ruleset = resolvedRuleset,
                            faction = resolvedFaction,
                            kind = GuildChronicleEventKind.PROFESSION_MASTERY,
                            evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                            source = source,
                            observedAtEpochMs = observedAt,
                            previousObservedAtEpochMs = prevMember?.lastObservedEpochMs?.takeIf { it > 0L },
                            characterSlug = slug,
                            characterName = resolvedMemberName,
                            wowClass = resolvedClass,
                            fromSkill = priorSkill,
                            toSkill = skill,
                            milestoneSkill = PROFESSION_MASTERY_THRESHOLD,
                            professionName = canonName,
                            headline = "$resolvedMemberName mastered $canonName (300/300)",
                            detail = "Confirmed mastery · $priorSkill → $skill"
                        )
                        val existingEv = eventsById[eventId]
                        if (existingEv == null) {
                            eventsById[eventId] = incomingEv
                            eventsChanged = true
                        } else {
                            val mergedEv = mergeSingleEvent(existingEv, incomingEv)
                            if (mergedEv != existingEv) {
                                eventsById[eventId] = mergedEv
                                eventsChanged = true
                            }
                        }
                    }
                    if (skill !in ALL_PROFESSION_THRESHOLD_SET) {
                        val eventId = professionProgressionEventId(cleanGuildKey, slug, profKey, skill)
                        if (eventId !in eventsById) {
                            eventsById[eventId] = GuildChronicleEvent(
                                id = eventId,
                                guildKey = cleanGuildKey,
                                guildName = resolvedGuildName,
                                region = region,
                                ruleset = resolvedRuleset,
                                faction = resolvedFaction,
                                kind = GuildChronicleEventKind.PROFESSION_PROGRESSION,
                                evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                                source = source,
                                observedAtEpochMs = observedAt,
                                previousObservedAtEpochMs = prevMember?.lastObservedEpochMs?.takeIf { it > 0L },
                                characterSlug = slug,
                                characterName = resolvedMemberName,
                                wowClass = resolvedClass,
                                fromSkill = priorSkill,
                                toSkill = skill,
                                professionName = canonName,
                                headline = "$resolvedMemberName · $canonName $priorSkill → $skill",
                                detail = "Confirmed skill gain (+${skill - priorSkill})"
                            )
                            eventsChanged = true
                        }
                    }
                }
            }
        }

        val updatedMember = (prevMember ?: GuildChronicleMemberState(
            characterSlug = slug,
            characterName = resolvedMemberName,
            wowClass = resolvedClass,
            firstSeenEpochMs = observedAt,
            lastObservedEpochMs = observedAt,
            firstSeenLevel = nextFirstLevel,
            highestObservedLevel = nextHighestLevel,
            isCurrentlyInRoster = true
        )).copy(
            characterName = resolvedMemberName,
            wowClass = resolvedClass,
            lastObservedEpochMs = maxOf(prevMember?.lastObservedEpochMs ?: 0L, observedAt),
            firstSeenLevel = nextFirstLevel,
            highestObservedLevel = nextHighestLevel,
            firstSeenProfessionSkills = nextFirstProfs,
            highestObservedProfessionSkills = nextHighestProfs,
            professionNamesByKey = nextProfNames,
            hasEverObservedProfessions = nextHasProfs
        )

        if (updatedMember == prevMember && !eventsChanged &&
            first60Slug == existing.firstRecordedLevel60Slug
        ) {
            return state
        }

        val updatedRecord = existing.copy(
            ruleset = resolvedRuleset,
            faction = resolvedFaction,
            lastObservedEpochMs = maxOf(existing.lastObservedEpochMs, observedAt),
            firstRecordedLevel60Slug = first60Slug,
            firstRecordedLevel60Name = first60Name,
            firstRecordedLevel60ObservedAtMs = first60ObservedAt,
            members = existing.members + (slug to updatedMember),
            events = if (eventsChanged) sortEventsNewestFirst(eventsById.values) else existing.events
        )
        return state.copy(guilds = state.guilds + (cleanGuildKey to updatedRecord))
    }

    /**
     * Safely recovers permanent history for pre-4A guilds not yet present in [currentChronicle]
     * using existing baselines, retained milestones, latest snapshots, and cached profession profiles,
     * without fabricating expired or unavailable events.
     */
    fun recoverFromLegacyState(
        currentChronicle: GuildChronicleState,
        followedGuilds: Map<String, FollowedGuildRecord>,
        cachedMemberProfiles: Map<String, CachedGuildMemberProfile>,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>
    ): GuildChronicleState {
        if (followedGuilds.isEmpty()) return currentChronicle
        var acc = currentChronicle

        followedGuilds.values.forEach { followed ->
            if (followed.guildKey in acc.guilds) return@forEach
            val rawSeed = followed.baseline ?: followed.latest ?: return@forEach
            val seedSnap = if (rawSeed.observedAtEpochMs <= 0L && followed.followedAtEpochMs > 0L) {
                rawSeed.copy(observedAtEpochMs = followed.followedAtEpochMs)
            } else {
                rawSeed
            }
            acc = observeRosterSnapshot(acc, seedSnap, GuildChronicleObservationSource.LEGACY_MIGRATION)
            if (followed.guildKey !in acc.guilds) return@forEach

            val fallbackTs = followed.lastMilestonesObservedAtEpochMs
                ?: followed.lastCheckedAtEpochMs
                ?: followed.latest?.observedAtEpochMs
                ?: followed.followedAtEpochMs
            val orderedMilestones = followed.lastMilestones
                .mapNotNull { m ->
                    val ts = m.effectiveDetectedAtMillis(fallbackTs) ?: fallbackTs.takeIf { it > 0L } ?: 0L
                    m to ts
                }
                .sortedBy { it.second }

            orderedMilestones.forEach { (milestone, ts) ->
                val slug = milestone.characterSlug?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (!isValidSlug(slug)) return@forEach
                val record = acc.guilds[followed.guildKey] ?: return@forEach
                val name = milestone.memberName?.takeIf { it.isNotBlank() }
                    ?: record.members[slug]?.characterName
                    ?: slug

                when (milestone.kind) {
                    GuildMilestoneKind.LEVEL_UP, GuildMilestoneKind.HIT_MAX_LEVEL -> {
                        val fromLv = milestone.fromLevel?.takeIf { it in 1..60 } ?: return@forEach
                        val toLv = milestone.toLevel?.takeIf { it in 1..60 } ?: return@forEach
                        if (toLv <= fromLv) return@forEach
                        val prevMember = record.members[slug]
                        val seededRecord = if (prevMember == null || prevMember.highestObservedLevel == null) {
                            val seededMember = (prevMember ?: GuildChronicleMemberState(
                                characterSlug = slug,
                                characterName = name,
                                firstSeenEpochMs = ts,
                                lastObservedEpochMs = ts
                            )).copy(
                                firstSeenLevel = prevMember?.firstSeenLevel ?: fromLv,
                                highestObservedLevel = prevMember?.highestObservedLevel ?: fromLv
                            )
                            record.copy(members = record.members + (slug to seededMember))
                        } else {
                            record
                        }
                        acc = acc.copy(guilds = acc.guilds + (followed.guildKey to seededRecord))
                        acc = observeMemberProfile(
                            state = acc,
                            guildKey = followed.guildKey,
                            guildName = followed.name,
                            region = followed.region,
                            ruleset = followed.ruleset,
                            faction = followed.faction,
                            characterSlug = slug,
                            characterName = name,
                            verifiedLevel = toLv,
                            observedAtEpochMs = ts,
                            source = GuildChronicleObservationSource.LEGACY_MIGRATION
                        )
                    }
                    GuildMilestoneKind.JOINED -> {
                        val eventsById = record.events.associateByTo(LinkedHashMap()) { it.id }
                        val prev = record.members[slug]
                        val joinIndex = prev?.leaveCount ?: 0
                        val eventId = memberJoinedEventId(followed.guildKey, slug, joinIndex)
                        if (eventId !in eventsById) {
                            eventsById[eventId] = GuildChronicleEvent(
                                id = eventId,
                                guildKey = followed.guildKey,
                                guildName = followed.name,
                                region = followed.region,
                                ruleset = followed.ruleset,
                                faction = followed.faction,
                                kind = GuildChronicleEventKind.MEMBER_JOINED,
                                evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                                source = GuildChronicleObservationSource.LEGACY_MIGRATION,
                                observedAtEpochMs = ts,
                                characterSlug = slug,
                                characterName = name,
                                wowClass = prev?.wowClass,
                                headline = milestone.headline,
                                detail = milestone.detail
                            )
                            acc = acc.copy(
                                guilds = acc.guilds + (followed.guildKey to record.copy(
                                    events = sortEventsNewestFirst(eventsById.values)
                                ))
                            )
                        }
                    }
                    GuildMilestoneKind.LEFT -> {
                        val eventsById = record.events.associateByTo(LinkedHashMap()) { it.id }
                        val prev = record.members[slug]
                        val leaveIndex = prev?.leaveCount ?: 0
                        val eventId = memberLeftEventId(followed.guildKey, slug, leaveIndex)
                        if (eventId !in eventsById) {
                            eventsById[eventId] = GuildChronicleEvent(
                                id = eventId,
                                guildKey = followed.guildKey,
                                guildName = followed.name,
                                region = followed.region,
                                ruleset = followed.ruleset,
                                faction = followed.faction,
                                kind = GuildChronicleEventKind.MEMBER_LEFT,
                                evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                                source = GuildChronicleObservationSource.LEGACY_MIGRATION,
                                observedAtEpochMs = ts,
                                characterSlug = slug,
                                characterName = name,
                                wowClass = prev?.wowClass,
                                headline = milestone.headline,
                                detail = milestone.detail
                            )
                            acc = acc.copy(
                                guilds = acc.guilds + (followed.guildKey to record.copy(
                                    events = sortEventsNewestFirst(eventsById.values)
                                ))
                            )
                        }
                    }
                    GuildMilestoneKind.RANK_CHANGE, GuildMilestoneKind.ROSTER_COUNT -> Unit
                }
            }

            if (followed.latest != null && followed.latest != rawSeed) {
                acc = observeRosterSnapshot(acc, followed.latest, GuildChronicleObservationSource.LEGACY_MIGRATION)
            }

            val guildAfterRoster = acc.guilds[followed.guildKey] ?: return@forEach
            val knownSlugs = guildAfterRoster.members.keys

            cachedMemberProfiles.values.forEach { profile ->
                if (profile.region != followed.region) return@forEach
                val slug = profile.normalizedSlug
                if (slug !in knownSlugs || profile.professions.isEmpty()) return@forEach
                acc = observeMemberProfile(
                    state = acc,
                    guildKey = followed.guildKey,
                    guildName = followed.name,
                    region = followed.region,
                    ruleset = followed.ruleset,
                    faction = followed.faction,
                    characterSlug = slug,
                    characterName = profile.name,
                    wowClass = profile.wowClass,
                    verifiedLevel = null,
                    professions = profile.professions,
                    observedAtEpochMs = profile.lastCheckedAtEpochMs.takeIf { it > 0L }
                        ?: guildAfterRoster.lastObservedEpochMs,
                    source = GuildChronicleObservationSource.LEGACY_MIGRATION
                )
            }

            savedArmoryProfiles.values.forEach { saved ->
                val ch = saved.cachedCharacter ?: return@forEach
                if (ch.region != followed.region) return@forEach
                if (followed.ruleset != null && ch.ruleset != followed.ruleset) return@forEach
                if (followed.faction != null && ch.faction != followed.faction) return@forEach
                if (saved.professions.isEmpty()) return@forEach
                val slug = GuildLedger.extractCharacterSlug(
                    rawUrl = saved.armoryUrl,
                    fallbackName = ch.name,
                    region = ch.region
                ).lowercase(Locale.ROOT)
                val guildMatches = !saved.guildName.isNullOrBlank() &&
                    GuildLedger.slugify(saved.guildName) == followed.slug
                if (slug !in knownSlugs && !guildMatches) return@forEach
                acc = observeMemberProfile(
                    state = acc,
                    guildKey = followed.guildKey,
                    guildName = followed.name,
                    region = followed.region,
                    ruleset = followed.ruleset,
                    faction = followed.faction,
                    characterSlug = slug,
                    characterName = ch.name,
                    wowClass = ch.wowClass,
                    verifiedLevel = null,
                    professions = saved.professions,
                    observedAtEpochMs = saved.lastSuccessfulImportMs?.takeIf { it > 0L }
                        ?: guildAfterRoster.lastObservedEpochMs,
                    source = GuildChronicleObservationSource.LEGACY_MIGRATION
                )
            }
        }

        return acc
    }

    private fun mergeSingleEvent(
        existing: GuildChronicleEvent,
        incoming: GuildChronicleEvent
    ): GuildChronicleEvent {
        val preferred = when {
            incoming.evidence.strength > existing.evidence.strength -> incoming
            incoming.evidence.strength < existing.evidence.strength -> existing
            existing.observedAtEpochMs <= 0L && incoming.observedAtEpochMs > 0L -> incoming
            incoming.observedAtEpochMs > 0L && incoming.observedAtEpochMs < existing.observedAtEpochMs -> incoming
            else -> existing
        }
        val other = if (preferred === existing) incoming else existing
        return preferred.copy(
            ruleset = preferred.ruleset ?: other.ruleset,
            faction = preferred.faction ?: other.faction,
            wowClass = preferred.wowClass ?: other.wowClass,
            previousObservedAtEpochMs = preferred.previousObservedAtEpochMs ?: other.previousObservedAtEpochMs,
            fromLevel = preferred.fromLevel ?: other.fromLevel,
            toLevel = preferred.toLevel ?: other.toLevel,
            milestoneLevel = preferred.milestoneLevel ?: other.milestoneLevel,
            professionName = preferred.professionName ?: other.professionName,
            fromSkill = preferred.fromSkill ?: other.fromSkill,
            toSkill = preferred.toSkill ?: other.toSkill,
            milestoneSkill = preferred.milestoneSkill ?: other.milestoneSkill
        )
    }

    private fun minPositive(a: Long, b: Long): Long = when {
        a <= 0L -> b
        b <= 0L -> a
        else -> minOf(a, b)
    }

    private fun mergeMemberStates(
        a: GuildChronicleMemberState,
        b: GuildChronicleMemberState
    ): GuildChronicleMemberState {
        val latest = if (b.lastObservedEpochMs > a.lastObservedEpochMs) b else a
        val firstProfs = a.firstSeenProfessionSkills.toMutableMap()
        b.firstSeenProfessionSkills.forEach { (k, v) ->
            val prior = firstProfs[k]
            firstProfs[k] = if (prior == null) v else minOf(prior, v)
        }
        val highestProfs = (a.highestObservedProfessionSkills.keys + b.highestObservedProfessionSkills.keys)
            .associateWith { k ->
                maxOf(a.highestObservedProfessionSkills[k] ?: 0, b.highestObservedProfessionSkills[k] ?: 0)
            }
        val profNames = a.professionNamesByKey + b.professionNamesByKey
        val firstLevel = listOfNotNull(a.firstSeenLevel, b.firstSeenLevel).minOrNull()
        val highestLevel = listOfNotNull(a.highestObservedLevel, b.highestObservedLevel).maxOrNull()
        return latest.copy(
            characterName = latest.characterName.ifBlank { a.characterName.ifBlank { b.characterName } },
            wowClass = a.wowClass ?: b.wowClass,
            firstSeenEpochMs = minPositive(a.firstSeenEpochMs, b.firstSeenEpochMs),
            lastObservedEpochMs = maxOf(a.lastObservedEpochMs, b.lastObservedEpochMs),
            firstSeenLevel = firstLevel,
            highestObservedLevel = highestLevel,
            firstSeenProfessionSkills = firstProfs,
            highestObservedProfessionSkills = highestProfs,
            professionNamesByKey = profNames,
            hasEverObservedProfessions = a.hasEverObservedProfessions || b.hasEverObservedProfessions,
            joinCount = maxOf(a.joinCount, b.joinCount),
            leaveCount = maxOf(a.leaveCount, b.leaveCount),
            lastJoinedEpochMs = maxOfNotNull(a.lastJoinedEpochMs, b.lastJoinedEpochMs),
            lastLeftEpochMs = maxOfNotNull(a.lastLeftEpochMs, b.lastLeftEpochMs)
        )
    }

    /**
     * Strictly idempotent merge of two [GuildChronicleGuildRecord] objects for the same guild.
     */
    fun mergeGuildRecords(
        current: GuildChronicleGuildRecord,
        incoming: GuildChronicleGuildRecord
    ): GuildChronicleGuildRecord {
        val mergedEventsById = LinkedHashMap<String, GuildChronicleEvent>()
        current.events.forEach { ev -> mergedEventsById[ev.id] = ev }
        incoming.events.forEach { ev ->
            val prior = mergedEventsById[ev.id]
            mergedEventsById[ev.id] = if (prior == null) ev else mergeSingleEvent(prior, ev)
        }

        val mergedMembers = LinkedHashMap<String, GuildChronicleMemberState>()
        (current.members.keys + incoming.members.keys).forEach { slug ->
            val a = current.members[slug]
            val b = incoming.members[slug]
            mergedMembers[slug] = when {
                a == null -> b!!
                b == null -> a
                else -> mergeMemberStates(a, b)
            }
        }

        val firstObserved = minPositive(current.firstObservedEpochMs, incoming.firstObservedEpochMs)
        val lastObserved = maxOf(current.lastObservedEpochMs, incoming.lastObservedEpochMs)

        val had60AtFirst = when {
            current.firstObservedEpochMs > 0L && incoming.firstObservedEpochMs > 0L &&
                current.firstObservedEpochMs < incoming.firstObservedEpochMs -> current.hadLevel60AtFirstObservation
            current.firstObservedEpochMs > 0L && incoming.firstObservedEpochMs > 0L &&
                incoming.firstObservedEpochMs < current.firstObservedEpochMs -> incoming.hadLevel60AtFirstObservation
            else -> current.hadLevel60AtFirstObservation || incoming.hadLevel60AtFirstObservation
        }

        val level60Events = mergedEventsById.values.filter {
            it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 ||
                it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED
        }

        var first60Slug: String? = null
        var first60Name: String? = null
        var first60ObservedAt: Long? = null
        var first60Ambiguous = current.firstRecordedLevel60Ambiguous || incoming.firstRecordedLevel60Ambiguous

        if (had60AtFirst) {
            level60Events.filter { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 }.forEach { ev ->
                mergedEventsById[ev.id] = ev.copy(
                    kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                    detail = if (ev.fromLevel != null) {
                        "Confirmed Level 60 · Lv ${ev.fromLevel} → 60"
                    } else {
                        "Already Level 60 when first recorded by Maru"
                    }
                )
            }
        } else if (level60Events.isNotEmpty()) {
            val nonBaseline = level60Events.filter { it.evidence != GuildChronicleEvidenceKind.BASELINE_OBSERVED }
            val baseline = level60Events.filter { it.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED }
            val earliestNonBaselineTs = nonBaseline.minOfOrNull { it.observedAtEpochMs }
            val hasEarlierOrEqualBaseline = earliestNonBaselineTs != null &&
                baseline.any { it.observedAtEpochMs in 1..earliestNonBaselineTs }
            if (nonBaseline.isNotEmpty() && !hasEarlierOrEqualBaseline) {
                val atEarliest = nonBaseline.filter { it.observedAtEpochMs == earliestNonBaselineTs }
                if (atEarliest.size == 1 && !first60Ambiguous) {
                    val winner = atEarliest.first()
                    val fromText = winner.fromLevel?.let { " · Lv $it → 60" }.orEmpty()
                    mergedEventsById[winner.id] = winner.copy(
                        kind = GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60,
                        detail = "First level 60 recorded by Maru$fromText"
                    )
                    first60Slug = winner.characterSlug
                    first60Name = winner.characterName
                    first60ObservedAt = winner.observedAtEpochMs
                    nonBaseline.filter { it.id != winner.id }.forEach { other ->
                        mergedEventsById[other.id] = other.copy(
                            kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                            detail = if (other.fromLevel != null) {
                                "Confirmed Level 60 · Lv ${other.fromLevel} → 60"
                            } else {
                                "Reached Level 60"
                            }
                        )
                    }
                } else {
                    first60Ambiguous = true
                    nonBaseline.forEach { ev ->
                        if (ev.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60) {
                            mergedEventsById[ev.id] = ev.copy(
                                kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                                detail = if (ev.fromLevel != null) {
                                    "Reached Level 60 between observations · Lv ${ev.fromLevel} → 60"
                                } else {
                                    "Reached Level 60"
                                }
                            )
                        }
                    }
                }
            }
        }

        val currentCompleteTs = current.lastCompleteObservedAtMs ?: 0L
        val incomingCompleteTs = incoming.lastCompleteObservedAtMs ?: 0L
        val useIncomingComplete = incoming.lastCompleteMemberSlugs.isNotEmpty() &&
            (current.lastCompleteMemberSlugs.isEmpty() || incomingCompleteTs > currentCompleteTs)

        val primary = if (incoming.lastObservedEpochMs >= current.lastObservedEpochMs) incoming else current
        return GuildChronicleGuildRecord(
            guildKey = current.guildKey,
            slug = primary.slug.ifBlank { current.slug },
            name = primary.name.ifBlank { current.name },
            region = primary.region,
            ruleset = current.ruleset ?: incoming.ruleset,
            faction = current.faction ?: incoming.faction,
            firstObservedEpochMs = firstObserved,
            lastObservedEpochMs = lastObserved,
            hadLevel60AtFirstObservation = had60AtFirst,
            firstRecordedLevel60Slug = first60Slug,
            firstRecordedLevel60Name = first60Name,
            firstRecordedLevel60ObservedAtMs = first60ObservedAt,
            firstRecordedLevel60Ambiguous = first60Ambiguous,
            lastCompleteMemberSlugs = if (useIncomingComplete) incoming.lastCompleteMemberSlugs else current.lastCompleteMemberSlugs,
            lastCompleteObservedAtMs = if (useIncomingComplete) incoming.lastCompleteObservedAtMs else current.lastCompleteObservedAtMs,
            members = mergedMembers,
            events = sortEventsNewestFirst(mergedEventsById.values)
        )
    }

    /**
     * Strictly idempotent merge of two [GuildChronicleState] objects preserving all guilds independently.
     */
    fun mergeStates(
        current: GuildChronicleState,
        incoming: GuildChronicleState
    ): GuildChronicleState {
        if (incoming.guilds.isEmpty()) return current
        if (current.guilds.isEmpty()) return incoming
        val mergedGuilds = LinkedHashMap<String, GuildChronicleGuildRecord>(current.guilds)
        incoming.guilds.forEach { (key, inc) ->
            val cur = mergedGuilds[key]
            mergedGuilds[key] = if (cur == null) inc else mergeGuildRecords(cur, inc)
        }
        return GuildChronicleState(
            schemaVersion = maxOf(current.schemaVersion, incoming.schemaVersion, GuildChronicleState.CURRENT_SCHEMA_VERSION),
            guilds = mergedGuilds
        )
    }

    /**
     * O(N) presentation grouper that keeps significant milestones individual while collapsing
     * consecutive ordinary level or profession gains for the same member without losing durable data.
     */
    fun buildDisplayEntries(record: GuildChronicleGuildRecord): List<GuildChronicleDisplayEntry> {
        if (record.events.isEmpty()) return emptyList()
        val ordered = record.events

        val milestoneLevelSignatures = HashSet<String>()
        val milestoneProfSignatures = HashSet<String>()
        ordered.forEach { ev ->
            when (ev.kind) {
                GuildChronicleEventKind.LEVEL_MILESTONE,
                GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60,
                GuildChronicleEventKind.LEVEL_60_ACHIEVED -> {
                    val slug = ev.characterSlug ?: return@forEach
                    val fromLv = ev.fromLevel ?: return@forEach
                    val toLv = ev.toLevel ?: return@forEach
                    milestoneLevelSignatures += "$slug|$fromLv|$toLv|${ev.observedAtEpochMs}"
                }
                GuildChronicleEventKind.PROFESSION_MILESTONE,
                GuildChronicleEventKind.PROFESSION_MASTERY -> {
                    val slug = ev.characterSlug ?: return@forEach
                    val profKey = ev.professionName?.lowercase(Locale.ROOT) ?: return@forEach
                    val fromSkill = ev.fromSkill ?: return@forEach
                    val toSkill = ev.toSkill ?: return@forEach
                    milestoneProfSignatures += "$slug|$profKey|$fromSkill|$toSkill|${ev.observedAtEpochMs}"
                }
                else -> Unit
            }
        }

        val result = ArrayList<GuildChronicleDisplayEntry>(ordered.size)
        var i = 0
        while (i < ordered.size) {
            val ev = ordered[i]
            when (ev.kind) {
                GuildChronicleEventKind.LEVEL_PROGRESSION -> {
                    val slug = ev.characterSlug
                    val sig = if (slug != null && ev.fromLevel != null && ev.toLevel != null) {
                        "$slug|${ev.fromLevel}|${ev.toLevel}|${ev.observedAtEpochMs}"
                    } else null
                    if (sig != null && sig in milestoneLevelSignatures) {
                        i++
                        continue
                    }
                    val group = mutableListOf(ev)
                    var j = i + 1
                    while (slug != null && j < ordered.size) {
                        val next = ordered[j]
                        if (next.kind == GuildChronicleEventKind.LEVEL_PROGRESSION &&
                            next.characterSlug == slug
                        ) {
                            val nextSig = if (next.fromLevel != null && next.toLevel != null) {
                                "$slug|${next.fromLevel}|${next.toLevel}|${next.observedAtEpochMs}"
                            } else null
                            if (nextSig == null || nextSig !in milestoneLevelSignatures) {
                                group += next
                            }
                            j++
                        } else {
                            break
                        }
                    }
                    if (group.size == 1) {
                        result += singleDisplayEntry(ev)
                    } else {
                        val newest = group.first()
                        val oldest = group.last()
                        val memberName = newest.characterName ?: slug.orEmpty()
                        val fromLv = oldest.fromLevel
                        val toLv = newest.toLevel
                        val title = if (fromLv != null && toLv != null) {
                            "$memberName · Lv $fromLv → $toLv"
                        } else {
                            newest.headline
                        }
                        result += GuildChronicleDisplayEntry(
                            id = "group_lvl_${slug}_${oldest.observedAtEpochMs}_${newest.observedAtEpochMs}",
                            kind = GuildChronicleEventKind.LEVEL_PROGRESSION,
                            evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                            badgeLabel = "Progress",
                            evidenceCaption = null,
                            title = title,
                            subtitle = "${group.size} confirmed level-ups",
                            observedAtEpochMs = newest.observedAtEpochMs,
                            earliestObservedAtEpochMs = oldest.observedAtEpochMs.takeIf { it < newest.observedAtEpochMs },
                            underlyingEventCount = group.size
                        )
                    }
                    i = j
                }
                GuildChronicleEventKind.PROFESSION_PROGRESSION -> {
                    val slug = ev.characterSlug
                    val profKey = ev.professionName?.lowercase(Locale.ROOT)
                    val sig = if (slug != null && profKey != null && ev.fromSkill != null && ev.toSkill != null) {
                        "$slug|$profKey|${ev.fromSkill}|${ev.toSkill}|${ev.observedAtEpochMs}"
                    } else null
                    if (sig != null && sig in milestoneProfSignatures) {
                        i++
                        continue
                    }
                    val group = mutableListOf(ev)
                    var j = i + 1
                    while (slug != null && profKey != null && j < ordered.size) {
                        val next = ordered[j]
                        if (next.kind == GuildChronicleEventKind.PROFESSION_PROGRESSION &&
                            next.characterSlug == slug &&
                            next.professionName?.equals(profKey, ignoreCase = true) == true
                        ) {
                            val nextSig = if (next.fromSkill != null && next.toSkill != null) {
                                "$slug|$profKey|${next.fromSkill}|${next.toSkill}|${next.observedAtEpochMs}"
                            } else null
                            if (nextSig == null || nextSig !in milestoneProfSignatures) {
                                group += next
                            }
                            j++
                        } else {
                            break
                        }
                    }
                    if (group.size == 1) {
                        result += singleDisplayEntry(ev)
                    } else {
                        val newest = group.first()
                        val oldest = group.last()
                        val memberName = newest.characterName ?: slug.orEmpty()
                        val profName = newest.professionName.orEmpty()
                        val fromSkill = oldest.fromSkill
                        val toSkill = newest.toSkill
                        val title = if (fromSkill != null && toSkill != null) {
                            "$memberName · $profName $fromSkill → $toSkill"
                        } else {
                            newest.headline
                        }
                        result += GuildChronicleDisplayEntry(
                            id = "group_prof_${slug}_${profKey}_${oldest.observedAtEpochMs}_${newest.observedAtEpochMs}",
                            kind = GuildChronicleEventKind.PROFESSION_PROGRESSION,
                            evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                            badgeLabel = "Skill Gain",
                            evidenceCaption = null,
                            title = title,
                            subtitle = "${group.size} confirmed skill gains",
                            observedAtEpochMs = newest.observedAtEpochMs,
                            earliestObservedAtEpochMs = oldest.observedAtEpochMs.takeIf { it < newest.observedAtEpochMs },
                            underlyingEventCount = group.size
                        )
                    }
                    i = j
                }
                else -> {
                    result += singleDisplayEntry(ev)
                    i++
                }
            }
        }
        return result
    }

    private fun singleDisplayEntry(ev: GuildChronicleEvent): GuildChronicleDisplayEntry {
        val badgeLabel = when (ev.kind) {
            GuildChronicleEventKind.GUILD_FIRST_OBSERVED -> "First record"
            GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 -> "First Lv 60"
            GuildChronicleEventKind.LEVEL_60_ACHIEVED -> "Level 60"
            GuildChronicleEventKind.LEVEL_MILESTONE -> "Milestone"
            GuildChronicleEventKind.LEVEL_PROGRESSION -> "Progress"
            GuildChronicleEventKind.PROFESSION_MASTERY -> "Mastery"
            GuildChronicleEventKind.PROFESSION_MILESTONE -> "Skill Tier"
            GuildChronicleEventKind.PROFESSION_PROGRESSION -> "Skill Gain"
            GuildChronicleEventKind.MEMBER_JOINED -> "Joined"
            GuildChronicleEventKind.MEMBER_LEFT -> "Departed"
        }
        val evidenceCaption = when {
            ev.kind == GuildChronicleEventKind.GUILD_FIRST_OBSERVED -> null
            ev.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED -> "Observed at first record"
            ev.evidence == GuildChronicleEvidenceKind.DISCOVERED_LATER -> "Exact date unknown"
            else -> null
        }
        return GuildChronicleDisplayEntry(
            id = ev.id,
            kind = ev.kind,
            evidence = ev.evidence,
            badgeLabel = badgeLabel,
            evidenceCaption = evidenceCaption,
            title = ev.headline,
            subtitle = ev.detail,
            observedAtEpochMs = ev.observedAtEpochMs,
            earliestObservedAtEpochMs = null,
            underlyingEventCount = 1
        )
    }

    fun latestConfirmedGuildmateLevelUp(
        record: GuildChronicleGuildRecord,
        activeCharacterName: String? = null
    ): GuildLevelUpEvent? {
        val selfName = activeCharacterName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val selfSlug = activeCharacterName?.let(GuildLedger::slugify)?.takeIf { it.isNotBlank() }
        return record.events.firstNotNullOfOrNull { ev ->
            if (ev.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED) return@firstNotNullOfOrNull null
            if (ev.kind != GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 &&
                ev.kind != GuildChronicleEventKind.LEVEL_60_ACHIEVED &&
                ev.kind != GuildChronicleEventKind.LEVEL_MILESTONE &&
                ev.kind != GuildChronicleEventKind.LEVEL_PROGRESSION
            ) return@firstNotNullOfOrNull null
            val fromLv = ev.fromLevel?.takeIf { it in 1..60 } ?: return@firstNotNullOfOrNull null
            val toLv = ev.toLevel?.takeIf { it in 1..60 && it > fromLv } ?: return@firstNotNullOfOrNull null
            val slug = ev.characterSlug?.takeIf { it.isNotBlank() } ?: return@firstNotNullOfOrNull null
            val name = ev.characterName?.takeIf { it.isNotBlank() } ?: return@firstNotNullOfOrNull null
            if (slug == selfSlug || name.trim().lowercase(Locale.ROOT) == selfName) return@firstNotNullOfOrNull null
            GuildLevelUpEvent(
                guildKey = ev.guildKey,
                memberName = name,
                characterSlug = slug,
                fromLevel = fromLv,
                toLevel = toLv,
                observedAtEpochMs = ev.observedAtEpochMs
            )
        }
    }

    fun earliestConfirmedLevelUpEvent(record: GuildChronicleGuildRecord): GuildChronicleEvent? =
        record.events
            .filter { ev ->
                ev.evidence != GuildChronicleEvidenceKind.BASELINE_OBSERVED && (
                    ev.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 ||
                        ev.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED ||
                        ev.kind == GuildChronicleEventKind.LEVEL_MILESTONE ||
                        ev.kind == GuildChronicleEventKind.LEVEL_PROGRESSION
                    )
            }
            .minByOrNull { if (it.observedAtEpochMs > 0L) it.observedAtEpochMs else Long.MAX_VALUE }

    fun firstRecordedLevel60Event(record: GuildChronicleGuildRecord): GuildChronicleEvent? =
        record.events.firstOrNull { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 }

    fun earliestAnyLevel60Event(record: GuildChronicleGuildRecord): GuildChronicleEvent? =
        record.events
            .filter {
                it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 ||
                    it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED
            }
            .minByOrNull { if (it.observedAtEpochMs > 0L) it.observedAtEpochMs else Long.MAX_VALUE }

    fun masteredProfessionEvents(record: GuildChronicleGuildRecord): List<GuildChronicleEvent> =
        record.events.filter { it.kind == GuildChronicleEventKind.PROFESSION_MASTERY }
}

// ---------- JSON serialization helpers ----------

private fun encodeIntMap(map: Map<String, Int>): JSONObject = JSONObject().apply {
    map.forEach { (k, v) -> put(k, v) }
}

private fun decodeIntMap(obj: JSONObject?): Map<String, Int> {
    if (obj == null) return emptyMap()
    val out = LinkedHashMap<String, Int>()
    obj.keys().forEach { k ->
        if (k.isNotBlank()) out[k] = obj.optInt(k, 0)
    }
    return out
}

private fun encodeStringMap(map: Map<String, String>): JSONObject = JSONObject().apply {
    map.forEach { (k, v) -> put(k, v) }
}

private fun decodeStringMap(obj: JSONObject?): Map<String, String> {
    if (obj == null) return emptyMap()
    val out = LinkedHashMap<String, String>()
    obj.keys().forEach { k ->
        val v = obj.optString(k)
        if (k.isNotBlank() && v.isNotBlank() && v != "null") out[k] = v
    }
    return out
}

internal fun encodeGuildChronicleEventJson(event: GuildChronicleEvent): JSONObject = JSONObject()
    .put("id", event.id)
    .put("guildKey", event.guildKey)
    .put("guildName", event.guildName)
    .put("region", event.region.code)
    .put("ruleset", event.ruleset?.apiName ?: JSONObject.NULL)
    .put("faction", event.faction?.name ?: JSONObject.NULL)
    .put("kind", event.kind.name)
    .put("evidence", event.evidence.name)
    .put("source", event.source.name)
    .put("observedAtEpochMs", event.observedAtEpochMs)
    .put("previousObservedAtEpochMs", event.previousObservedAtEpochMs ?: JSONObject.NULL)
    .put("characterSlug", event.characterSlug ?: JSONObject.NULL)
    .put("characterName", event.characterName ?: JSONObject.NULL)
    .put("wowClass", event.wowClass?.name ?: JSONObject.NULL)
    .put("fromLevel", event.fromLevel ?: JSONObject.NULL)
    .put("toLevel", event.toLevel ?: JSONObject.NULL)
    .put("milestoneLevel", event.milestoneLevel ?: JSONObject.NULL)
    .put("professionName", event.professionName ?: JSONObject.NULL)
    .put("fromSkill", event.fromSkill ?: JSONObject.NULL)
    .put("toSkill", event.toSkill ?: JSONObject.NULL)
    .put("milestoneSkill", event.milestoneSkill ?: JSONObject.NULL)
    .put("headline", event.headline)
    .put("detail", event.detail)

internal fun decodeGuildChronicleEventJson(obj: JSONObject?): GuildChronicleEvent? {
    if (obj == null) return null
    val id = obj.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val guildKey = obj.optString("guildKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val guildName = obj.optString("guildName").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val headline = obj.optString("headline").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val kind = runCatching { GuildChronicleEventKind.valueOf(obj.optString("kind")) }.getOrNull() ?: return null
    val evidence = runCatching { GuildChronicleEvidenceKind.valueOf(obj.optString("evidence")) }
        .getOrDefault(GuildChronicleEvidenceKind.BASELINE_OBSERVED)
    val source = runCatching { GuildChronicleObservationSource.valueOf(obj.optString("source")) }
        .getOrDefault(GuildChronicleObservationSource.LEGACY_MIGRATION)

    fun optStr(k: String): String? =
        if (!obj.has(k) || obj.isNull(k)) null else obj.optString(k).takeIf { it.isNotBlank() && it != "null" }

    fun optPosInt(k: String): Int? =
        if (!obj.has(k) || obj.isNull(k)) null else obj.optInt(k, 0).takeIf { it > 0 }

    fun optPosLong(k: String): Long? =
        if (!obj.has(k) || obj.isNull(k)) null else obj.optLong(k, 0L).takeIf { it > 0L }

    return GuildChronicleEvent(
        id = id,
        guildKey = guildKey,
        guildName = guildName,
        region = WowRegion.fromCode(obj.optString("region")),
        ruleset = optStr("ruleset")?.let { WowRuleset.fromApiName(it) },
        faction = optStr("faction")?.let { runCatching { WowFaction.valueOf(it) }.getOrNull() },
        kind = kind,
        evidence = evidence,
        source = source,
        observedAtEpochMs = obj.optLong("observedAtEpochMs", 0L).coerceAtLeast(0L),
        previousObservedAtEpochMs = optPosLong("previousObservedAtEpochMs"),
        characterSlug = optStr("characterSlug"),
        characterName = optStr("characterName"),
        wowClass = optStr("wowClass")?.let { runCatching { WowClass.valueOf(it) }.getOrNull() },
        fromLevel = optPosInt("fromLevel"),
        toLevel = optPosInt("toLevel"),
        milestoneLevel = optPosInt("milestoneLevel"),
        professionName = optStr("professionName"),
        fromSkill = optPosInt("fromSkill"),
        toSkill = optPosInt("toSkill"),
        milestoneSkill = optPosInt("milestoneSkill"),
        headline = headline,
        detail = obj.optString("detail", "").takeUnless { it == "null" }.orEmpty()
    )
}

internal fun encodeGuildChronicleMemberStateJson(member: GuildChronicleMemberState): JSONObject = JSONObject()
    .put("characterSlug", member.characterSlug)
    .put("characterName", member.characterName)
    .put("wowClass", member.wowClass?.name ?: JSONObject.NULL)
    .put("firstSeenEpochMs", member.firstSeenEpochMs)
    .put("lastObservedEpochMs", member.lastObservedEpochMs)
    .put("firstSeenLevel", member.firstSeenLevel ?: JSONObject.NULL)
    .put("highestObservedLevel", member.highestObservedLevel ?: JSONObject.NULL)
    .put("firstSeenProfessionSkills", encodeIntMap(member.firstSeenProfessionSkills))
    .put("highestObservedProfessionSkills", encodeIntMap(member.highestObservedProfessionSkills))
    .put("professionNamesByKey", encodeStringMap(member.professionNamesByKey))
    .put("hasEverObservedProfessions", member.hasEverObservedProfessions)
    .put("isCurrentlyInRoster", member.isCurrentlyInRoster)
    .put("lastJoinedEpochMs", member.lastJoinedEpochMs ?: JSONObject.NULL)
    .put("lastLeftEpochMs", member.lastLeftEpochMs ?: JSONObject.NULL)
    .put("joinCount", member.joinCount)
    .put("leaveCount", member.leaveCount)

internal fun decodeGuildChronicleMemberStateJson(obj: JSONObject?): GuildChronicleMemberState? {
    if (obj == null) return null
    val slug = obj.optString("characterSlug").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val name = obj.optString("characterName").takeIf { it.isNotBlank() && it != "null" } ?: slug
    val wowClass = if (!obj.has("wowClass") || obj.isNull("wowClass")) null
    else obj.optString("wowClass").takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { WowClass.valueOf(it) }.getOrNull() }
    val firstLv = if (!obj.has("firstSeenLevel") || obj.isNull("firstSeenLevel")) null
    else obj.optInt("firstSeenLevel", 0).takeIf { it in 1..60 }
    val highLv = if (!obj.has("highestObservedLevel") || obj.isNull("highestObservedLevel")) null
    else obj.optInt("highestObservedLevel", 0).takeIf { it in 1..60 }
    return GuildChronicleMemberState(
        characterSlug = slug,
        characterName = name,
        wowClass = wowClass,
        firstSeenEpochMs = obj.optLong("firstSeenEpochMs", 0L).coerceAtLeast(0L),
        lastObservedEpochMs = obj.optLong("lastObservedEpochMs", 0L).coerceAtLeast(0L),
        firstSeenLevel = firstLv,
        highestObservedLevel = highLv,
        firstSeenProfessionSkills = decodeIntMap(obj.optJSONObject("firstSeenProfessionSkills")),
        highestObservedProfessionSkills = decodeIntMap(obj.optJSONObject("highestObservedProfessionSkills")),
        professionNamesByKey = decodeStringMap(obj.optJSONObject("professionNamesByKey")),
        hasEverObservedProfessions = obj.optBoolean("hasEverObservedProfessions", false),
        isCurrentlyInRoster = obj.optBoolean("isCurrentlyInRoster", true),
        lastJoinedEpochMs = if (!obj.has("lastJoinedEpochMs") || obj.isNull("lastJoinedEpochMs")) null
        else obj.optLong("lastJoinedEpochMs", 0L).takeIf { it > 0L },
        lastLeftEpochMs = if (!obj.has("lastLeftEpochMs") || obj.isNull("lastLeftEpochMs")) null
        else obj.optLong("lastLeftEpochMs", 0L).takeIf { it > 0L },
        joinCount = obj.optInt("joinCount", 0).coerceAtLeast(0),
        leaveCount = obj.optInt("leaveCount", 0).coerceAtLeast(0)
    )
}

internal fun encodeGuildChronicleGuildRecordJson(record: GuildChronicleGuildRecord): JSONObject {
    val membersObj = JSONObject()
    record.members.forEach { (slug, member) ->
        membersObj.put(slug, encodeGuildChronicleMemberStateJson(member))
    }
    val eventsArr = JSONArray()
    record.events.forEach { ev ->
        eventsArr.put(encodeGuildChronicleEventJson(ev))
    }
    return JSONObject()
        .put("guildKey", record.guildKey)
        .put("slug", record.slug)
        .put("name", record.name)
        .put("region", record.region.code)
        .put("ruleset", record.ruleset?.apiName ?: JSONObject.NULL)
        .put("faction", record.faction?.name ?: JSONObject.NULL)
        .put("firstObservedEpochMs", record.firstObservedEpochMs)
        .put("lastObservedEpochMs", record.lastObservedEpochMs)
        .put("hadLevel60AtFirstObservation", record.hadLevel60AtFirstObservation)
        .put("firstRecordedLevel60Slug", record.firstRecordedLevel60Slug ?: JSONObject.NULL)
        .put("firstRecordedLevel60Name", record.firstRecordedLevel60Name ?: JSONObject.NULL)
        .put("firstRecordedLevel60ObservedAtMs", record.firstRecordedLevel60ObservedAtMs ?: JSONObject.NULL)
        .put("firstRecordedLevel60Ambiguous", record.firstRecordedLevel60Ambiguous)
        .put("lastCompleteMemberSlugs", JSONArray(record.lastCompleteMemberSlugs.sorted()))
        .put("lastCompleteObservedAtMs", record.lastCompleteObservedAtMs ?: JSONObject.NULL)
        .put("members", membersObj)
        .put("events", eventsArr)
}

internal fun decodeGuildChronicleGuildRecordJson(obj: JSONObject?): GuildChronicleGuildRecord? {
    if (obj == null) return null
    val guildKey = obj.optString("guildKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val slug = obj.optString("slug").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val name = obj.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: return null
    fun optStr(k: String): String? =
        if (!obj.has(k) || obj.isNull(k)) null else obj.optString(k).takeIf { it.isNotBlank() && it != "null" }
    val completeSlugs = linkedSetOf<String>()
    obj.optJSONArray("lastCompleteMemberSlugs")?.let { arr ->
        for (i in 0 until arr.length()) {
            arr.optString(i).trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { completeSlugs += it }
        }
    }
    val members = LinkedHashMap<String, GuildChronicleMemberState>()
    obj.optJSONObject("members")?.let { mObj ->
        mObj.keys().forEach { key ->
            decodeGuildChronicleMemberStateJson(mObj.optJSONObject(key))?.let { m ->
                members[m.characterSlug] = m
            }
        }
    }
    val events = mutableListOf<GuildChronicleEvent>()
    obj.optJSONArray("events")?.let { arr ->
        for (i in 0 until arr.length()) {
            decodeGuildChronicleEventJson(arr.optJSONObject(i))?.let { events += it }
        }
    }
    val sortedEvents = events.sortedWith(
        compareByDescending<GuildChronicleEvent> { it.observedAtEpochMs }
            .thenBy {
                when (it.kind) {
                    GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 -> 0
                    GuildChronicleEventKind.LEVEL_60_ACHIEVED -> 1
                    GuildChronicleEventKind.LEVEL_MILESTONE -> 2
                    GuildChronicleEventKind.PROFESSION_MASTERY -> 3
                    GuildChronicleEventKind.PROFESSION_MILESTONE -> 4
                    GuildChronicleEventKind.MEMBER_JOINED -> 5
                    GuildChronicleEventKind.MEMBER_LEFT -> 6
                    GuildChronicleEventKind.LEVEL_PROGRESSION -> 7
                    GuildChronicleEventKind.PROFESSION_PROGRESSION -> 8
                    GuildChronicleEventKind.GUILD_FIRST_OBSERVED -> 9
                }
            }
            .thenBy { it.id }
    )
    return GuildChronicleGuildRecord(
        guildKey = guildKey,
        slug = slug,
        name = name,
        region = WowRegion.fromCode(obj.optString("region")),
        ruleset = optStr("ruleset")?.let { WowRuleset.fromApiName(it) },
        faction = optStr("faction")?.let { runCatching { WowFaction.valueOf(it) }.getOrNull() },
        firstObservedEpochMs = obj.optLong("firstObservedEpochMs", 0L).coerceAtLeast(0L),
        lastObservedEpochMs = obj.optLong("lastObservedEpochMs", 0L).coerceAtLeast(0L),
        hadLevel60AtFirstObservation = obj.optBoolean("hadLevel60AtFirstObservation", false),
        firstRecordedLevel60Slug = optStr("firstRecordedLevel60Slug"),
        firstRecordedLevel60Name = optStr("firstRecordedLevel60Name"),
        firstRecordedLevel60ObservedAtMs = if (!obj.has("firstRecordedLevel60ObservedAtMs") || obj.isNull("firstRecordedLevel60ObservedAtMs")) null
        else obj.optLong("firstRecordedLevel60ObservedAtMs", 0L).takeIf { it > 0L },
        firstRecordedLevel60Ambiguous = obj.optBoolean("firstRecordedLevel60Ambiguous", false),
        lastCompleteMemberSlugs = completeSlugs,
        lastCompleteObservedAtMs = if (!obj.has("lastCompleteObservedAtMs") || obj.isNull("lastCompleteObservedAtMs")) null
        else obj.optLong("lastCompleteObservedAtMs", 0L).takeIf { it > 0L },
        members = members,
        events = sortedEvents
    )
}

internal fun encodeGuildChronicleStateJson(state: GuildChronicleState): JSONObject {
    val guildsObj = JSONObject()
    state.guilds.forEach { (key, record) ->
        guildsObj.put(key, encodeGuildChronicleGuildRecordJson(record))
    }
    return JSONObject()
        .put("schemaVersion", state.schemaVersion)
        .put("guilds", guildsObj)
}

internal fun decodeGuildChronicleStateJson(obj: JSONObject?): GuildChronicleState {
    if (obj == null) return GuildChronicleState()
    val guilds = LinkedHashMap<String, GuildChronicleGuildRecord>()
    obj.optJSONObject("guilds")?.let { gObj ->
        gObj.keys().forEach { key ->
            decodeGuildChronicleGuildRecordJson(gObj.optJSONObject(key))?.let { rec ->
                guilds[rec.guildKey] = rec
            }
        }
    }
    return GuildChronicleState(
        schemaVersion = obj.optInt("schemaVersion", GuildChronicleState.CURRENT_SCHEMA_VERSION)
            .coerceAtLeast(GuildChronicleState.CURRENT_SCHEMA_VERSION),
        guilds = guilds
    )
}

internal fun encodeGuildChronicleState(state: GuildChronicleState): String =
    encodeGuildChronicleStateJson(state).toString()

internal fun decodeGuildChronicleState(raw: String?): GuildChronicleState {
    if (raw.isNullOrBlank()) return GuildChronicleState()
    return runCatching { decodeGuildChronicleStateJson(JSONObject(raw)) }
        .getOrDefault(GuildChronicleState())
}
