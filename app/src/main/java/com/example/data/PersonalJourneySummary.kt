package com.example.data

import com.example.domain.ForeverCharacter
import java.util.Locale

data class PersonalJourneyMetric(
    val label: String,
    val valueText: String
)

data class PersonalJourneySummary(
    val isAllCharactersMode: Boolean,
    val title: String,
    val subtitle: String?,
    val isQuietNewJourney: Boolean,
    val quietHeadline: String? = null,
    val quietSubtitle: String? = null,
    val firstRecordedLevel: Int? = null,
    val currentLevel: Int? = null,
    val levelsGained: Int = 0,
    val levelLine: String? = null,
    val equipmentChangesCount: Int = 0,
    val confirmedUpgradesCount: Int = 0,
    val professionImprovementEventsCount: Int = 0,
    val professionMilestoneCrossingsCount: Int = 0,
    val keepsakesUnlockedCount: Int = 0,
    val observedKeepsakesCount: Int = 0,
    val baselineKeepsakesCount: Int = 0,
    val totalVisibleKeepsakeKinds: Int = 0,
    val totalSketchPages: Int = 0,
    val recordedCharacterCount: Int = 0,
    val firstRecordedEpochMs: Long? = null,
    val calendarDaysTracked: Int? = null,
    val travellingLine: String? = null,
    val compactHighlights: List<String> = emptyList(),
    val expandedDetails: List<PersonalJourneyMetric> = emptyList(),
    val scopeNote: String? = null,
    val activeHeroProgressionNote: String? = null
) {
    val hasExpandableDetails: Boolean
        get() = !isQuietNewJourney && expandedDetails.isNotEmpty()
}

/**
 * Pure, deterministic derivation of a character's personal journey (or shared Hearth collection)
 * strictly from existing stored baselines, Sketchbook memories, keepsakes, and sync snapshots.
 *
 * Guarantees:
 * - Newly imported high-level heroes never appear to have gained levels prior to import.
 * - Baseline equipment/profession snapshots never inflate equipment-change or profession-gain counts.
 * - Duplicate syncs and restored backups are deduplicated before counting.
 * - Calendar span since first recording never claims to be actual days played.
 */
object PersonalJourneyResolver {

    private const val ONE_DAY_MS: Long = 24L * 60L * 60L * 1000L

    fun resolve(
        activeCharacter: ForeverCharacter?,
        filterByActiveHero: Boolean,
        baselines: Map<String, CharacterHearthBaseline> = emptyMap(),
        memories: List<SketchbookMemoryRecord> = emptyList(),
        keepsakes: List<HearthKeepsakeRecord> = emptyList(),
        campfireMemoriesByKey: Map<String, CampfireMemory> = emptyMap(),
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord> = emptyMap(),
        totalVisibleKeepsakeKinds: Int = HearthKeepsakeKind.activeEntries.size,
        nowMs: Long = System.currentTimeMillis()
    ): PersonalJourneySummary {
        val isIndividualMode = filterByActiveHero && activeCharacter != null
        return if (isIndividualMode && activeCharacter != null) {
            resolveForCharacter(
                hero = activeCharacter,
                baselines = baselines,
                memories = memories,
                keepsakes = keepsakes,
                campfireMemoriesByKey = campfireMemoriesByKey,
                savedArmoryProfiles = savedArmoryProfiles,
                totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
                nowMs = nowMs
            )
        } else {
            resolveAllCharacters(
                activeCharacter = activeCharacter,
                baselines = baselines,
                memories = memories,
                keepsakes = keepsakes,
                campfireMemoriesByKey = campfireMemoriesByKey,
                savedArmoryProfiles = savedArmoryProfiles,
                totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
                nowMs = nowMs
            )
        }
    }

    private fun resolveForCharacter(
        hero: ForeverCharacter,
        baselines: Map<String, CharacterHearthBaseline>,
        memories: List<SketchbookMemoryRecord>,
        keepsakes: List<HearthKeepsakeRecord>,
        campfireMemoriesByKey: Map<String, CampfireMemory>,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>,
        totalVisibleKeepsakeKinds: Int,
        nowMs: Long
    ): PersonalJourneySummary {
        val charKey = CampfireMemory.key(hero)
        val baseline = baselines[charKey]
            ?: baselines.values.firstOrNull { it.characterId == hero.id }
        val campfireMem = campfireMemoriesByKey[charKey]
        val savedArmory = savedArmoryProfiles.values.firstOrNull { rec ->
            rec.characterId == hero.id ||
                rec.cachedCharacter?.let { CampfireMemory.key(it) == charKey } == true
        }

        val heroMemories = memories
            .filter { it.characterId == hero.id || (it.characterKey.isNotBlank() && it.characterKey == charKey) }
            .distinctBy { it.id }

        // Deduplicate gear changes against repeated syncs / backup restoration by (id) and semantic swap signature
        val gearChanges = heroMemories
            .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.incomingItem != null }
            .distinctBy { mem ->
                val incoming = mem.incomingItem!!
                val outgoingId = mem.outgoingItem?.itemId ?: 0
                "${mem.observedAtEpochMs}|${incoming.slot.name}|${incoming.itemId}|$outgoingId"
            }
        val confirmedUpgradesCount = gearChanges.count { (it.scoreDeltaPoints ?: 0.0) > 0.05 }

        // Deduplicate profession improvements by (profession, oldSkill, newSkill)
        val profImprovements = heroMemories
            .filter {
                (it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN) &&
                    !it.professionName.isNullOrBlank() &&
                    (it.newSkill ?: 0) > (it.oldSkill ?: 0)
            }
            .distinctBy { mem ->
                "${mem.professionName!!.lowercase(Locale.ROOT)}|${mem.oldSkill ?: 0}|${mem.newSkill ?: 0}"
            }
        val profMilestonesCount = profImprovements.count { it.isMilestoneCrossing }

        // Deduplicate level-up memories
        val levelMemories = heroMemories
            .filter { it.kind == SketchbookMemoryKind.LEVEL_UP && (it.newLevel ?: 0) > (it.oldLevel ?: 0) }
            .distinctBy { "${it.oldLevel ?: 0}->${it.newLevel ?: 0}" }

        // Distinct keepsakes strictly owned by this character (observed beats baseline)
        val heroKeepsakesByKind = LinkedHashMap<HearthKeepsakeKind, HearthKeepsakeRecord>()
        keepsakes
            .filter { it.characterId == hero.id }
            .sortedWith(
                compareByDescending<HearthKeepsakeRecord> { !it.isBaselineSighting }
                    .thenBy { it.earnedAtEpochMs }
                    .thenBy { it.id }
            )
            .forEach { rec ->
                if (rec.kind !in heroKeepsakesByKind) {
                    heroKeepsakesByKind[rec.kind] = rec
                }
            }
        val keepsakesUnlockedCount = heroKeepsakesByKind.size
        val observedKeepsakesCount = heroKeepsakesByKind.values.count { !it.isBaselineSighting }
        val baselineKeepsakesCount = heroKeepsakesByKind.values.count { it.isBaselineSighting }

        // First reliably recorded level (never assumed to be level 1!)
        val candidateStartLevels = buildList {
            baseline?.firstSeenLevel?.takeIf { it > 0 }?.let(::add)
            levelMemories.mapNotNull { it.oldLevel?.takeIf { lv -> lv > 0 } }.minOrNull()?.let(::add)
            campfireMem?.previous?.level?.takeIf { it > 0 }?.let(::add)
        }
        val firstRecordedLevel = candidateStartLevels.minOrNull()?.coerceAtMost(hero.level) ?: hero.level
        val levelsGained = (hero.level - firstRecordedLevel).coerceAtLeast(0)

        // Earliest reliable recorded observation date for this character
        val candidateTimestamps = buildList {
            baseline?.firstSeenEpochMs?.takeIf { it > 0L }?.let(::add)
            heroMemories.mapNotNull { it.observedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
            heroKeepsakesByKind.values.mapNotNull { it.earnedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
            campfireMem?.observed?.takeIf { it > 0L }?.let(::add)
            savedArmory?.lastSuccessfulImportMs?.takeIf { it > 0L }?.let(::add)
        }
        val firstRecordedEpochMs = candidateTimestamps.minOrNull()
        val calendarDaysTracked = firstRecordedEpochMs?.let { firstMs ->
            if (nowMs >= firstMs) {
                (((nowMs - firstMs) / ONE_DAY_MS).toInt() + 1).coerceAtLeast(1)
            } else {
                1
            }
        }

        val isQuietNew = levelsGained == 0 &&
            gearChanges.isEmpty() &&
            profImprovements.isEmpty() &&
            keepsakesUnlockedCount == 0

        val shortName = hero.name.trim().ifBlank { "Hero" }
        val title = "$shortName's Journey"
        val subtitle = "Lv ${hero.level} ${hero.wowClass.displayName}"

        if (isQuietNew) {
            return PersonalJourneySummary(
                isAllCharactersMode = false,
                title = title,
                subtitle = subtitle,
                isQuietNewJourney = true,
                quietHeadline = "Our adventure has just begun.",
                quietSubtitle = "Maru is keeping the first pages ready.",
                firstRecordedLevel = firstRecordedLevel,
                currentLevel = hero.level,
                totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
                totalSketchPages = heroMemories.size,
                firstRecordedEpochMs = firstRecordedEpochMs,
                calendarDaysTracked = calendarDaysTracked,
                travellingLine = firstRecordedEpochMs?.let {
                    "First met ${HearthCompanion.formatHearthShortDate(it)}"
                }
            )
        }

        val levelLine = if (levelsGained > 0) {
            "Level $firstRecordedLevel → ${hero.level} (+$levelsGained)"
        } else {
            "Level ${hero.level} (since Maru first met $shortName)"
        }

        val compactHighlights = buildList {
            if (gearChanges.isNotEmpty()) {
                add("${gearChanges.size} equipment ${if (gearChanges.size == 1) "change" else "changes"}")
            }
            if (profImprovements.isNotEmpty()) {
                add("${profImprovements.size} profession ${if (profImprovements.size == 1) "improvement" else "improvements"}")
            }
            if (keepsakesUnlockedCount > 0) {
                val ksWord = if (keepsakesUnlockedCount == 1) "keepsake" else "keepsakes"
                if (observedKeepsakesCount == 0 && baselineKeepsakesCount > 0) {
                    add("$keepsakesUnlockedCount $ksWord noted on import")
                } else {
                    add("$keepsakesUnlockedCount $ksWord collected")
                }
            }
        }

        val travellingLine = when {
            calendarDaysTracked != null && calendarDaysTracked >= 2 ->
                "Travelling together for $calendarDaysTracked days"
            firstRecordedEpochMs != null ->
                "Since Maru first met $shortName · ${HearthCompanion.formatHearthShortDate(firstRecordedEpochMs)}"
            else -> null
        }

        val expandedDetails = buildList {
            if (levelsGained > 0) {
                add(PersonalJourneyMetric("Levels gained with Maru", "+$levelsGained (Lv $firstRecordedLevel → ${hero.level})"))
            } else {
                add(PersonalJourneyMetric("Recorded level", "Lv ${hero.level} (no level-ups recorded yet)"))
            }
            if (gearChanges.isNotEmpty()) {
                val upgradeSuffix = if (confirmedUpgradesCount > 0) {
                    " ($confirmedUpgradesCount confirmed ${if (confirmedUpgradesCount == 1) "upgrade" else "upgrades"})"
                } else {
                    ""
                }
                add(PersonalJourneyMetric("Recorded equipment changes", "${gearChanges.size}$upgradeSuffix"))
            }
            if (profImprovements.isNotEmpty()) {
                val milestoneSuffix = if (profMilestonesCount > 0) {
                    " ($profMilestonesCount ${if (profMilestonesCount == 1) "milestone" else "milestones"})"
                } else {
                    ""
                }
                add(PersonalJourneyMetric("Profession improvement events", "${profImprovements.size}$milestoneSuffix"))
            }
            if (keepsakesUnlockedCount > 0) {
                val ksDetail = when {
                    observedKeepsakesCount > 0 && baselineKeepsakesCount > 0 ->
                        "$keepsakesUnlockedCount ($observedKeepsakesCount witnessed · $baselineKeepsakesCount prior)"
                    observedKeepsakesCount > 0 ->
                        "$observedKeepsakesCount witnessed"
                    else ->
                        "$baselineKeepsakesCount noted on first import"
                }
                add(PersonalJourneyMetric("Hearth keepsakes", ksDetail))
            }
            firstRecordedEpochMs?.let { firstMs ->
                add(PersonalJourneyMetric("First recorded", HearthCompanion.formatHearthDate(firstMs)))
            }
        }

        val scopeNote = if (firstRecordedEpochMs != null) {
            "From saved memories since Maru first met $shortName"
        } else {
            "From saved memories"
        }

        return PersonalJourneySummary(
            isAllCharactersMode = false,
            title = title,
            subtitle = subtitle,
            isQuietNewJourney = false,
            firstRecordedLevel = firstRecordedLevel,
            currentLevel = hero.level,
            levelsGained = levelsGained,
            levelLine = levelLine,
            equipmentChangesCount = gearChanges.size,
            confirmedUpgradesCount = confirmedUpgradesCount,
            professionImprovementEventsCount = profImprovements.size,
            professionMilestoneCrossingsCount = profMilestonesCount,
            keepsakesUnlockedCount = keepsakesUnlockedCount,
            observedKeepsakesCount = observedKeepsakesCount,
            baselineKeepsakesCount = baselineKeepsakesCount,
            totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
            totalSketchPages = heroMemories.size,
            recordedCharacterCount = 1,
            firstRecordedEpochMs = firstRecordedEpochMs,
            calendarDaysTracked = calendarDaysTracked,
            travellingLine = travellingLine,
            compactHighlights = compactHighlights,
            expandedDetails = expandedDetails,
            scopeNote = scopeNote
        )
    }

    private fun resolveAllCharacters(
        activeCharacter: ForeverCharacter?,
        baselines: Map<String, CharacterHearthBaseline>,
        memories: List<SketchbookMemoryRecord>,
        keepsakes: List<HearthKeepsakeRecord>,
        campfireMemoriesByKey: Map<String, CampfireMemory>,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>,
        totalVisibleKeepsakeKinds: Int,
        nowMs: Long
    ): PersonalJourneySummary {
        val uniqueMemories = memories.distinctBy { it.id }
        val uniqueKeepsakesByKind = LinkedHashMap<HearthKeepsakeKind, HearthKeepsakeRecord>()
        keepsakes
            .sortedWith(
                compareByDescending<HearthKeepsakeRecord> { !it.isBaselineSighting }
                    .thenBy { it.earnedAtEpochMs }
                    .thenBy { it.id }
            )
            .forEach { rec ->
                if (rec.kind !in uniqueKeepsakesByKind) {
                    uniqueKeepsakesByKind[rec.kind] = rec
                }
            }
        val recordedCharIds = buildSet {
            baselines.values.mapNotNull { it.characterId.takeIf { id -> id.isNotBlank() } }.forEach(::add)
            uniqueMemories.mapNotNull { it.characterId.takeIf { id -> id.isNotBlank() } }.forEach(::add)
            keepsakes.mapNotNull { it.characterId.takeIf { id -> id.isNotBlank() } }.forEach(::add)
            activeCharacter?.id?.takeIf { it.isNotBlank() }?.let(::add)
        }
        val firstRecordedEpochMs = buildList {
            baselines.values.mapNotNull { it.firstSeenEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
            uniqueMemories.mapNotNull { it.observedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
            keepsakes.mapNotNull { it.earnedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
        }.minOrNull()

        val activeHeroSummary = activeCharacter?.let { hero ->
            resolveForCharacter(
                hero = hero,
                baselines = baselines,
                memories = memories,
                keepsakes = keepsakes,
                campfireMemoriesByKey = campfireMemoriesByKey,
                savedArmoryProfiles = savedArmoryProfiles,
                totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
                nowMs = nowMs
            )
        }

        val isQuietEmpty = uniqueMemories.isEmpty() && uniqueKeepsakesByKind.isEmpty()
        if (isQuietEmpty) {
            return PersonalJourneySummary(
                isAllCharactersMode = true,
                title = "All characters",
                subtitle = "Shared Hearth collection",
                isQuietNewJourney = true,
                quietHeadline = "Our adventure has just begun.",
                quietSubtitle = "Maru is keeping the first pages ready.",
                totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
                recordedCharacterCount = recordedCharIds.size
            )
        }

        val uniqueCount = uniqueKeepsakesByKind.size
        val heroWord = if (recordedCharIds.size == 1) "character" else "characters"
        val compactHighlights = buildList {
            add("$uniqueCount unique keepsake${if (uniqueCount == 1) "" else "s"} across ${recordedCharIds.size.coerceAtLeast(1)} $heroWord")
            if (uniqueMemories.isNotEmpty()) {
                add("${uniqueMemories.size} saved ${if (uniqueMemories.size == 1) "memory" else "memories"}")
            }
        }
        val activeHeroNote = activeHeroSummary?.let { hs ->
            val prog = hs.levelLine ?: "Lv ${hs.currentLevel ?: activeCharacter.level}"
            "Active character · ${activeCharacter.name}: $prog"
        }

        val expandedDetails = buildList {
            add(PersonalJourneyMetric("Shared unique keepsakes", "$uniqueCount / $totalVisibleKeepsakeKinds"))
            add(PersonalJourneyMetric("Total logged keepsakes", "${keepsakes.distinctBy { it.id }.size}"))
            add(PersonalJourneyMetric("Saved Sketchbook pages", "${uniqueMemories.size}"))
            activeHeroSummary?.let { hs ->
                val name = activeCharacter.name
                add(PersonalJourneyMetric("$name's personal progress", hs.levelLine ?: "Lv ${hs.currentLevel}"))
            }
            firstRecordedEpochMs?.let { firstMs ->
                add(PersonalJourneyMetric("Chronicle started", HearthCompanion.formatHearthDate(firstMs)))
            }
        }

        return PersonalJourneySummary(
            isAllCharactersMode = true,
            title = "All characters",
            subtitle = "Shared Hearth collection",
            isQuietNewJourney = false,
            keepsakesUnlockedCount = uniqueCount,
            observedKeepsakesCount = uniqueKeepsakesByKind.values.count { !it.isBaselineSighting },
            baselineKeepsakesCount = uniqueKeepsakesByKind.values.count { it.isBaselineSighting },
            totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
            totalSketchPages = uniqueMemories.size,
            recordedCharacterCount = recordedCharIds.size,
            firstRecordedEpochMs = firstRecordedEpochMs,
            compactHighlights = compactHighlights,
            expandedDetails = expandedDetails,
            scopeNote = "Shared collection totals are shown separately from individual character progression.",
            activeHeroProgressionNote = activeHeroNote
        )
    }
}
