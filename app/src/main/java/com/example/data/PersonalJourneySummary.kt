package com.example.data

import com.example.domain.CharacterProfessionEntry
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
import com.example.domain.formatGoldCompact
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
    val isMaxLevelEndgame: Boolean = false,
    val levelProgressFraction: Float? = null,
    val developingJourneyLabel: String? = null,
    val equipmentChangesCount: Int = 0,
    val confirmedUpgradesCount: Int = 0,
    val professionImprovementEventsCount: Int = 0,
    val professionMilestoneCrossingsCount: Int = 0,
    val masteredProfessions: List<String> = emptyList(),
    val completedAttunementsCount: Int = 0,
    val completedAttunementNames: List<String> = emptyList(),
    val keepsakesUnlockedCount: Int = 0,
    val observedKeepsakesCount: Int = 0,
    val baselineKeepsakesCount: Int = 0,
    val totalVisibleKeepsakeKinds: Int = 0,
    val totalSketchPages: Int = 0,
    val recordedCharacterCount: Int = 0,
    val firstRecordedEpochMs: Long? = null,
    val firstRecordedAdventure: String? = null,
    val calendarDaysTracked: Int? = null,
    val travellingLine: String? = null,
    val compactHighlights: List<String> = emptyList(),
    val expandedDetails: List<PersonalJourneyMetric> = emptyList(),
    val scopeNote: String? = null,
    val activeHeroProgressionNote: String? = null,
    val storyLead: String? = null,
    val earliestObservationLine: String? = null,
    val recentProgressionLine: String? = null,
    val maruReflection: String? = null
) {
    val hasExpandableDetails: Boolean
        get() = !isQuietNewJourney && expandedDetails.isNotEmpty()
}

/**
 * Pure, deterministic derivation of a character's personal journey (or shared Hearth collection)
 * strictly from existing stored baselines, Sketchbook memories, keepsakes, professions, verified
 * Attune progress, and sync snapshots.
 *
 * Guarantees:
 * - Newly imported high-level heroes never appear to have gained levels prior to import.
 * - Baseline equipment/profession snapshots never inflate equipment-change or profession-gain counts.
 * - Level 60 characters receive an adapted endgame summary without an indefinitely-full leveling bar.
 * - Duplicate syncs and restored backups are deduplicated before counting.
 * - Calendar span since first recording never claims to be actual days played.
 */
object PersonalJourneyResolver {

    private const val ONE_DAY_MS: Long = 24L * 60L * 60L * 1000L
    private const val MAX_FOREVER_LEVEL: Int = 60

    fun resolve(
        activeCharacter: ForeverCharacter?,
        filterByActiveHero: Boolean,
        baselines: Map<String, CharacterHearthBaseline> = emptyMap(),
        memories: List<SketchbookMemoryRecord> = emptyList(),
        keepsakes: List<HearthKeepsakeRecord> = emptyList(),
        campfireMemoriesByKey: Map<String, CampfireMemory> = emptyMap(),
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord> = emptyMap(),
        totalVisibleKeepsakeKinds: Int = HearthKeepsakeKind.activeEntries.size,
        nowMs: Long = System.currentTimeMillis(),
        professions: List<CharacterProfessionEntry> = emptyList(),
        attuneSnapshot: AttuneSnapshot? = null,
        attunePackage: AttuneDefinitionPackage? = null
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
                nowMs = nowMs,
                professions = professions,
                attuneSnapshot = attuneSnapshot,
                attunePackage = attunePackage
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
                nowMs = nowMs,
                professions = professions,
                attuneSnapshot = attuneSnapshot,
                attunePackage = attunePackage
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
        nowMs: Long,
        professions: List<CharacterProfessionEntry>,
        attuneSnapshot: AttuneSnapshot?,
        attunePackage: AttuneDefinitionPackage?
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
            .filterNot { NonMilestoneUtilityItems.isUtilitySwap(it) }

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

        // Verified mastered professions (skill >= 300) for this character
        val masteredProfByKey = LinkedHashMap<String, String>()
        professions
            .filter { it.skillLevel >= 300 && it.name.isNotBlank() }
            .forEach { entry ->
                val clean = entry.name.trim()
                masteredProfByKey.putIfAbsent(clean.lowercase(Locale.ROOT), clean)
            }
        baseline?.lastObservedProfessionSkills
            ?.filterValues { it >= 300 }
            ?.keys
            ?.forEach { rawName ->
                val clean = rawName.trim()
                if (clean.isNotEmpty()) {
                    masteredProfByKey.putIfAbsent(clean.lowercase(Locale.ROOT), clean)
                }
            }
        heroKeepsakesByKind.values
            .filter { it.kind.name.endsWith("_300") && !it.professionName.isNullOrBlank() }
            .forEach { rec ->
                val clean = rec.professionName!!.trim()
                masteredProfByKey.putIfAbsent(clean.lowercase(Locale.ROOT), clean)
            }
        val masteredProfessions = masteredProfByKey.values.sorted()

        // Verified completed Attunements via AttuneCampfirePlanner's strict character matcher
        val matchedAttuneToon = if (attuneSnapshot != null && attuneSnapshot.hasUsableData) {
            (AttuneCampfirePlanner.matchCharacter(attuneSnapshot, hero) as? AttuneCharacterMatch.Matched)?.record
        } else {
            null
        }
        val completedAttunementIds = matchedAttuneToon?.attunedPercentages
            ?.filterValues { it >= 100 }
            ?.keys
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            .orEmpty()
        val completedAttunementNames = if (completedAttunementIds.isNotEmpty() && attunePackage != null) {
            attunePackage.allChains
                .filter { it.chainId.trim() in completedAttunementIds }
                .map { it.chainName.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        } else {
            emptyList()
        }
        val completedAttunementsCount = completedAttunementIds.size

        // First reliably recorded level (never assumed to be level 1!)
        val candidateStartLevels = buildList {
            baseline?.firstSeenLevel?.takeIf { it > 0 }?.let(::add)
            levelMemories.mapNotNull { it.oldLevel?.takeIf { lv -> lv > 0 } }.minOrNull()?.let(::add)
            campfireMem?.previous?.level?.takeIf { it > 0 }?.let(::add)
        }
        val firstRecordedLevel = candidateStartLevels.minOrNull()?.coerceAtMost(hero.level) ?: hero.level
        val levelsGained = (hero.level - firstRecordedLevel).coerceAtLeast(0)
        val isMaxLevelEndgame = hero.level >= MAX_FOREVER_LEVEL

        // Earliest reliable recorded observation date for this character
        val candidateTimestamps = buildList {
            baseline?.firstSeenEpochMs?.takeIf { it > 0L }?.let(::add)
            heroMemories.mapNotNull { it.observedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
            heroKeepsakesByKind.values.mapNotNull { it.earnedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
            campfireMem?.observed?.takeIf { it > 0L }?.let(::add)
            savedArmory?.lastSuccessfulImportMs?.takeIf { it > 0L }?.let(::add)
        }
        val firstRecordedEpochMs = candidateTimestamps.minOrNull()
        val firstRecordedAdventure = heroMemories
            .filter { it.observedAtEpochMs > 0L && it.headline.isNotBlank() }
            .minWithOrNull(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
            ?.let { earliest ->
                "${earliest.headline.trim()} · ${HearthCompanion.formatHearthShortDate(earliest.observedAtEpochMs)}"
            }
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
            keepsakesUnlockedCount == 0 &&
            masteredProfessions.isEmpty() &&
            completedAttunementsCount == 0

        val shortName = hero.name.trim().ifBlank { "Hero" }
        val title = "$shortName's Journey"
        val subtitle = "Lv ${hero.level} ${hero.wowClass.displayName}"
        val earliestObsLine = firstRecordedEpochMs?.let { ts ->
            val shortDate = HearthCompanion.formatHearthShortDate(ts)
            "First met at level $firstRecordedLevel · $shortDate"
        }

        if (isQuietNew) {
            val quietLead = when {
                isMaxLevelEndgame ->
                    "Met $shortName at level 60—Maru's keeping the fire warm for endgame pages."
                hero.level >= 40 ->
                    "Met $shortName at level ${hero.level}—Maru's keeping the fire warm for what comes next."
                else ->
                    "Fresh parchment for $shortName's ${hero.wowClass.displayName} chapters."
            }
            return PersonalJourneySummary(
                isAllCharactersMode = false,
                title = title,
                subtitle = subtitle,
                isQuietNewJourney = true,
                quietHeadline = "Our adventure has just begun.",
                quietSubtitle = "Maru is keeping the first pages ready.",
                firstRecordedLevel = firstRecordedLevel,
                currentLevel = hero.level,
                isMaxLevelEndgame = isMaxLevelEndgame,
                totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
                totalSketchPages = heroMemories.size,
                firstRecordedEpochMs = firstRecordedEpochMs,
                firstRecordedAdventure = firstRecordedAdventure,
                calendarDaysTracked = calendarDaysTracked,
                travellingLine = firstRecordedEpochMs?.let {
                    "Since we met · ${HearthCompanion.formatHearthShortDate(it)}"
                },
                storyLead = quietLead,
                earliestObservationLine = earliestObsLine
            )
        }

        val levelLine = if (isMaxLevelEndgame) {
            if (levelsGained > 0) {
                "Level $firstRecordedLevel → 60 (+$levelsGained) · Max level"
            } else {
                "Level 60 · Endgame adventures"
            }
        } else if (levelsGained > 0) {
            "Level $firstRecordedLevel → ${hero.level} (+$levelsGained)"
        } else {
            "Level ${hero.level} (since Maru first met $shortName)"
        }

        val levelProgressFraction = if (isMaxLevelEndgame) {
            null
        } else {
            (hero.level.coerceIn(1, MAX_FOREVER_LEVEL - 1).toFloat() / MAX_FOREVER_LEVEL.toFloat())
        }
        val developingJourneyLabel = if (isMaxLevelEndgame) {
            null
        } else {
            "Journey underway · Lv ${hero.level} of $MAX_FOREVER_LEVEL"
        }

        val compactHighlights = buildList {
            if (isMaxLevelEndgame) {
                if (confirmedUpgradesCount > 0) {
                    add("$confirmedUpgradesCount confirmed gear ${if (confirmedUpgradesCount == 1) "upgrade" else "upgrades"}")
                } else if (gearChanges.isNotEmpty()) {
                    add("${gearChanges.size} equipment ${if (gearChanges.size == 1) "change" else "changes"}")
                }
                if (masteredProfessions.isNotEmpty()) {
                    add("${masteredProfessions.size} ${if (masteredProfessions.size == 1) "profession" else "professions"} mastered")
                } else if (profImprovements.isNotEmpty()) {
                    add("${profImprovements.size} profession ${if (profImprovements.size == 1) "improvement" else "improvements"}")
                }
                if (completedAttunementsCount > 0) {
                    add("$completedAttunementsCount ${if (completedAttunementsCount == 1) "attunement" else "attunements"} completed")
                }
                if (keepsakesUnlockedCount > 0) {
                    val ksWord = if (keepsakesUnlockedCount == 1) "keepsake" else "keepsakes"
                    if (observedKeepsakesCount == 0 && baselineKeepsakesCount > 0) {
                        add("$keepsakesUnlockedCount $ksWord noted on import")
                    } else {
                        add("$keepsakesUnlockedCount $ksWord collected")
                    }
                }
            } else {
                if (gearChanges.isNotEmpty()) {
                    add("${gearChanges.size} equipment ${if (gearChanges.size == 1) "change" else "changes"}")
                }
                if (profImprovements.isNotEmpty()) {
                    add("${profImprovements.size} profession ${if (profImprovements.size == 1) "improvement" else "improvements"}")
                }
                if (completedAttunementsCount > 0) {
                    add("$completedAttunementsCount ${if (completedAttunementsCount == 1) "attunement" else "attunements"} completed")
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
            } else if (isMaxLevelEndgame) {
                add(PersonalJourneyMetric("Character stage", "Level 60 (endgame · met at max level)"))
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
            if (masteredProfessions.isNotEmpty()) {
                add(PersonalJourneyMetric("Mastered professions (300)", masteredProfessions.joinToString(", ")))
            }
            if (profImprovements.isNotEmpty()) {
                val milestoneSuffix = if (profMilestonesCount > 0) {
                    " ($profMilestonesCount ${if (profMilestonesCount == 1) "milestone" else "milestones"})"
                } else {
                    ""
                }
                add(PersonalJourneyMetric("Profession improvement events", "${profImprovements.size}$milestoneSuffix"))
            }
            if (completedAttunementsCount > 0) {
                val attuneDetail = if (completedAttunementNames.isNotEmpty()) {
                    val preview = completedAttunementNames.take(3).joinToString(", ")
                    val suffix = if (completedAttunementNames.size > 3) ", …" else ""
                    "$completedAttunementsCount ($preview$suffix)"
                } else {
                    "$completedAttunementsCount completed"
                }
                add(PersonalJourneyMetric("Verified attunements", attuneDetail))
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
            firstRecordedAdventure?.let { firstAdv ->
                add(PersonalJourneyMetric("First recorded adventure", firstAdv))
            }
            firstRecordedEpochMs?.let { firstMs ->
                add(PersonalJourneyMetric("Since we met", HearthCompanion.formatHearthDate(firstMs)))
            }
        }

        val scopeNote = if (firstRecordedEpochMs != null) {
            "From saved memories since Maru first met $shortName"
        } else {
            "From saved memories"
        }

        val storyLead = buildCharacterStoryLead(
            hero = hero,
            shortName = shortName,
            firstRecordedLevel = firstRecordedLevel,
            levelsGained = levelsGained,
            isMaxLevelEndgame = isMaxLevelEndgame,
            gearChangesCount = gearChanges.size,
            masteredProfessions = masteredProfessions,
            completedAttunementsCount = completedAttunementsCount,
            observedKeepsakesCount = observedKeepsakesCount,
            baselineKeepsakesCount = baselineKeepsakesCount
        )

        val recentProgressionLine = resolveRecentProgressionLine(
            heroMemories = heroMemories,
            observedKeepsakes = heroKeepsakesByKind.values.filterNot { it.isBaselineSighting }
        )

        val maruReflection = resolveGroundedStoryReflection(
            hero = hero,
            shortName = shortName,
            heroMemories = heroMemories,
            observedKeepsakes = heroKeepsakesByKind.values.filterNot { it.isBaselineSighting },
            baseline = baseline,
            nowMs = nowMs
        )

        return PersonalJourneySummary(
            isAllCharactersMode = false,
            title = title,
            subtitle = subtitle,
            isQuietNewJourney = false,
            firstRecordedLevel = firstRecordedLevel,
            currentLevel = hero.level,
            levelsGained = levelsGained,
            levelLine = levelLine,
            isMaxLevelEndgame = isMaxLevelEndgame,
            levelProgressFraction = levelProgressFraction,
            developingJourneyLabel = developingJourneyLabel,
            equipmentChangesCount = gearChanges.size,
            confirmedUpgradesCount = confirmedUpgradesCount,
            professionImprovementEventsCount = profImprovements.size,
            professionMilestoneCrossingsCount = profMilestonesCount,
            masteredProfessions = masteredProfessions,
            completedAttunementsCount = completedAttunementsCount,
            completedAttunementNames = completedAttunementNames,
            keepsakesUnlockedCount = keepsakesUnlockedCount,
            observedKeepsakesCount = observedKeepsakesCount,
            baselineKeepsakesCount = baselineKeepsakesCount,
            totalVisibleKeepsakeKinds = totalVisibleKeepsakeKinds,
            totalSketchPages = heroMemories.size,
            recordedCharacterCount = 1,
            firstRecordedEpochMs = firstRecordedEpochMs,
            firstRecordedAdventure = firstRecordedAdventure,
            calendarDaysTracked = calendarDaysTracked,
            travellingLine = travellingLine,
            compactHighlights = compactHighlights,
            expandedDetails = expandedDetails,
            scopeNote = scopeNote,
            storyLead = storyLead,
            earliestObservationLine = earliestObsLine,
            recentProgressionLine = recentProgressionLine,
            maruReflection = maruReflection
        )
    }

    private fun buildCharacterStoryLead(
        hero: ForeverCharacter,
        shortName: String,
        firstRecordedLevel: Int,
        levelsGained: Int,
        isMaxLevelEndgame: Boolean,
        gearChangesCount: Int,
        masteredProfessions: List<String>,
        completedAttunementsCount: Int,
        observedKeepsakesCount: Int,
        baselineKeepsakesCount: Int
    ): String {
        val classLabel = hero.wowClass.displayName
        val specPrefix = hero.spec.trim().takeIf { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
            ?.let { "$it $classLabel" }
            ?: classLabel
        return when {
            isMaxLevelEndgame && levelsGained > 0 ->
                "From level $firstRecordedLevel all the way to sixty—$shortName's $specPrefix chronicle is well underway."
            isMaxLevelEndgame && (gearChangesCount > 0 || completedAttunementsCount > 0 || masteredProfessions.isNotEmpty()) ->
                "Already sixty when Maru met $shortName—the endgame chapters are filling in nicely."
            isMaxLevelEndgame ->
                "Met $shortName at level 60—ready to sketch what comes next."
            hero.level in 55..59 && (levelsGained > 0 || gearChangesCount > 0 || observedKeepsakesCount > 0) ->
                "Sixty is right around the bend for $shortName, with plenty already inked along the way."
            levelsGained > 0 && hero.level <= 30 ->
                "From level $firstRecordedLevel to ${hero.level}—$shortName's early $specPrefix pages are already taking shape."
            levelsGained > 0 ->
                "Followed $shortName from level $firstRecordedLevel to ${hero.level}, one quiet campfire at a time."
            gearChangesCount > 0 || observedKeepsakesCount > 0 ->
                "Settled in by the fire with $shortName—first chapters already sketched."
            baselineKeepsakesCount > 0 ->
                "Met $shortName at level ${hero.level}—prior milestones noted, with fresh pages ready ahead."
            else ->
                "Keeping a quiet chronicle for $shortName."
        }
    }

    private fun resolveRecentProgressionLine(
        heroMemories: List<SketchbookMemoryRecord>,
        observedKeepsakes: List<HearthKeepsakeRecord>
    ): String? {
        val latestMem = heroMemories
            .filter { it.observedAtEpochMs > 0L && it.headline.isNotBlank() }
            .maxWithOrNull(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
        val latestKs = observedKeepsakes
            .filter { it.earnedAtEpochMs > 0L }
            .maxWithOrNull(compareBy<HearthKeepsakeRecord> { it.earnedAtEpochMs }.thenBy { it.id })
        return when {
            latestMem != null && (latestKs == null || latestMem.observedAtEpochMs >= latestKs.earnedAtEpochMs) ->
                "Recent · ${latestMem.headline.trim()} (${HearthCompanion.formatHearthShortDate(latestMem.observedAtEpochMs)})"
            latestKs != null ->
                "Recent · ${latestKs.title} (${HearthCompanion.formatHearthShortDate(latestKs.earnedAtEpochMs)})"
            else -> null
        }
    }

    private fun resolveGroundedStoryReflection(
        hero: ForeverCharacter,
        shortName: String,
        heroMemories: List<SketchbookMemoryRecord>,
        observedKeepsakes: List<HearthKeepsakeRecord>,
        baseline: CharacterHearthBaseline?,
        nowMs: Long
    ): String? {
        if (heroMemories.isEmpty() && observedKeepsakes.isEmpty()) return null
        val candidates = MaruRemembersEngine.buildCandidates(
            ctx = MaruGreetingContext(
                activeHero = hero,
                hasExistingBaseline = baseline != null,
                sketchbookMemories = heroMemories,
                hearthKeepsakes = observedKeepsakes,
                baseline = baseline,
                nowMs = nowMs,
                visitSeed = "story-intro-${hero.id}"
            ),
            hero = hero
        )
        if (candidates.isEmpty()) return null
        val preferred = candidates.maxWithOrNull(
            compareBy<MaruRemembersEngine.MemoryCandidate> { it.priorityWeight }
                .thenBy { it.isResurfacing }
                .thenBy { it.observedAtEpochMs }
                .thenBy { it.lineId }
        )
        return preferred?.text?.takeIf { it.isNotBlank() && !it.contains("Baseline", ignoreCase = true) }
    }

    private fun resolveAllCharacters(
        activeCharacter: ForeverCharacter?,
        baselines: Map<String, CharacterHearthBaseline>,
        memories: List<SketchbookMemoryRecord>,
        keepsakes: List<HearthKeepsakeRecord>,
        campfireMemoriesByKey: Map<String, CampfireMemory>,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>,
        totalVisibleKeepsakeKinds: Int,
        nowMs: Long,
        professions: List<CharacterProfessionEntry>,
        attuneSnapshot: AttuneSnapshot?,
        attunePackage: AttuneDefinitionPackage?
    ): PersonalJourneySummary {
        val uniqueMemories = memories
            .distinctBy { it.id }
            .filterNot { NonMilestoneUtilityItems.isUtilitySwap(it) }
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
                nowMs = nowMs,
                professions = professions,
                attuneSnapshot = attuneSnapshot,
                attunePackage = attunePackage
            )
        }

        val calendarDaysTracked = firstRecordedEpochMs?.let { firstMs ->
            if (nowMs >= firstMs) {
                (((nowMs - firstMs) / ONE_DAY_MS).toInt() + 1).coerceAtLeast(1)
            } else {
                1
            }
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
                recordedCharacterCount = recordedCharIds.size,
                firstRecordedEpochMs = firstRecordedEpochMs,
                calendarDaysTracked = calendarDaysTracked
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

        val allStoryLead = if (recordedCharIds.size <= 1) {
            "Saved pages and keepsakes gathered around one hearth."
        } else {
            "${recordedCharIds.size} characters sharing one hearth, each on their own trail."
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
            calendarDaysTracked = calendarDaysTracked,
            compactHighlights = compactHighlights,
            expandedDetails = expandedDetails,
            scopeNote = "Shared collection totals are shown separately from individual character progression.",
            activeHeroProgressionNote = activeHeroNote,
            storyLead = allStoryLead,
            earliestObservationLine = firstRecordedEpochMs?.let {
                "Chronicle opened · ${HearthCompanion.formatHearthShortDate(it)}"
            }
        )
    }

    /**
     * Compact one-line header summary for the top of the Story tab, e.g.
     * `"Level 52 → 59 · 19 days together"` or `"2 characters · 19 days together"`.
     */
    fun formatStorySummaryLine(
        summary: PersonalJourneySummary,
        activeCharacter: ForeverCharacter?
    ): String? {
        val timePart = when {
            (summary.calendarDaysTracked ?: 0) >= 2 -> "${summary.calendarDaysTracked} days together"
            summary.firstRecordedEpochMs != null ->
                "Since ${HearthCompanion.formatHearthShortDate(summary.firstRecordedEpochMs)}"
            else -> null
        }
        val parts = if (summary.isAllCharactersMode) {
            val charCount = summary.recordedCharacterCount
            val heroPart = if (charCount > 0) {
                "$charCount ${if (charCount == 1) "character" else "characters"}"
            } else {
                null
            }
            listOfNotNull(heroPart, timePart)
        } else {
            val currentLv = summary.currentLevel ?: activeCharacter?.level
            val firstLv = summary.firstRecordedLevel
            val levelPart = when {
                summary.levelsGained > 0 && firstLv != null && currentLv != null -> "Level $firstLv → $currentLv"
                currentLv != null -> "Level $currentLv"
                else -> null
            }
            listOfNotNull(levelPart, timePart)
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}

enum class CharacterStoryChapterKind(
    val title: String,
    val sortOrder: Int
) {
    WHEN_WE_FIRST_MET("When we first met", 0),
    FINDING_YOUR_FOOTING("Finding your footing", 1),
    LEARNING_A_TRADE("Learning a trade", 2),
    THE_ROAD_TO_SIXTY("The road to sixty", 3),
    BEYOND_SIXTY("Beyond sixty", 4)
}

enum class CharacterStoryMomentKind {
    FIRST_SNAPSHOT,
    PRIOR_ACHIEVEMENTS,
    LEVEL_MILESTONE,
    GEAR_REPLACEMENT,
    LONG_SERVING_GEAR,
    SYNC_GEAR_BUNDLE,
    PROFESSION_MILESTONE,
    KEEPSAKE_EARNED,
    ATTUNEMENT_COMPLETED,
    MEMORY_PAGE
}

data class CharacterStoryEntry(
    val id: String,
    val chapter: CharacterStoryChapterKind,
    val kind: CharacterStoryMomentKind,
    val observedAtEpochMs: Long,
    val dateLabel: String,
    val title: String,
    val subtitle: String,
    val characterId: String? = null,
    val characterName: String? = null,
    val wowClass: WowClass? = null,
    val isMemorableHighlight: Boolean = false,
    val isPriorToFirstMeeting: Boolean = false,
    val maruNote: String? = null,
    val primaryMemoryId: String? = null,
    val groupedMemoryIds: List<String> = emptyList(),
    val primaryGearMemory: SketchbookMemoryRecord? = null,
    val groupedGearMemories: List<SketchbookMemoryRecord> = emptyList(),
    val linkedKeepsake: HearthKeepsakeRecord? = null,
    val professionName: String? = null,
    val attunementNames: List<String> = emptyList(),
    val levelNumber: Int? = null
)

data class CharacterStoryChapter(
    val kind: CharacterStoryChapterKind,
    val title: String,
    val subtitle: String,
    val maruReflection: String? = null,
    val entries: List<CharacterStoryEntry>
)

data class CharacterStoryTimeline(
    val isAllCharactersMode: Boolean,
    val headline: String,
    val introLine: String,
    val maruNote: String? = null,
    val chapters: List<CharacterStoryChapter>,
    val totalEntryCount: Int
) {
    val isEmpty: Boolean
        get() = chapters.isEmpty()
}

internal fun orderStoryChapters(
    chapters: List<CharacterStoryChapter>,
    newestFirst: Boolean
): List<CharacterStoryChapter> {
    if (!newestFirst) return chapters
    return chapters
        .map { chapter ->
            chapter.copy(
                entries = chapter.entries.sortedWith(
                    compareByDescending<CharacterStoryEntry> { it.observedAtEpochMs }
                        .thenByDescending { it.kind.ordinal }
                        .thenByDescending { it.id }
                )
            )
        }
        .sortedWith(
            compareByDescending<CharacterStoryChapter> { chapter ->
                chapter.entries.firstOrNull()?.observedAtEpochMs ?: Long.MIN_VALUE
            }.thenByDescending { it.kind.sortOrder }
        )
}

/**
 * Pure, deterministic chronological character biography builder derived strictly from verified
 * stored baselines, immutable Sketchbook memories, Hearth keepsakes, professions, and verified
 * Attune progress.
 *
 * Guarantees:
 * - Only emits chapters supported by real observations (zero empty sections).
 * - Clearly separates achievements already present at first import from subsequently witnessed progress.
 * - Groups closely-timed gear swaps from the same sync while keeping every individual historical
 *   comparison accessible.
 * - Deduplicates duplicate syncs and re-imports deterministically.
 * - Never invents dates, locations, dungeon runs, acquisition methods, or unrecorded tenure.
 */
object CharacterStoryResolver {

    private const val SYNC_GROUP_WINDOW_MS: Long = 120_000L // 2 minutes
    private const val PROFESSION_SESSION_WINDOW_MS: Long = 6L * 60L * 60L * 1000L // 6 hours
    private const val MAX_BUNDLE_ITEM_TITLE_LEN: Int = 26
    private val SIGNIFICANT_LEVELS = setOf(10, 20, 30, 40, 50, 55, 60)
    private val PROFESSION_TIER_THRESHOLDS = listOf(75, 150, 225, 250, 275, 300)

    internal fun crossedProfessionTierThreshold(oldSkill: Int?, newSkill: Int?): Int? {
        if (newSkill == null || newSkill <= 0) return null
        if (oldSkill != null && oldSkill > 0 && newSkill > oldSkill) {
            return PROFESSION_TIER_THRESHOLDS.lastOrNull { oldSkill < it && newSkill >= it }
        }
        if (oldSkill == null && newSkill in PROFESSION_TIER_THRESHOLDS) {
            return newSkill
        }
        return null
    }

    private fun isNotableProfessionMemory(mem: SketchbookMemoryRecord): Boolean {
        val hasRecipe = !mem.recipeName.isNullOrBlank() || (mem.recipeId ?: 0) > 0
        return (mem.newSkill ?: 0) >= 300 ||
            crossedProfessionTierThreshold(mem.oldSkill, mem.newSkill) != null ||
            mem.isMilestoneCrossing ||
            mem.kind == SketchbookMemoryKind.PROFESSION_MILESTONE ||
            hasRecipe
    }

    private fun formatElapsedSinceLevel(prevLevel: Int, deltaMs: Long): String? {
        if (deltaMs <= 0L) return null
        val hourMs = 3_600_000L
        val dayMs = 24L * hourMs
        return when {
            deltaMs >= dayMs -> {
                val days = deltaMs / dayMs
                "$days ${if (days == 1L) "day" else "days"} since Lv $prevLevel"
            }
            deltaMs >= hourMs -> {
                val hours = deltaMs / hourMs
                "$hours hr since Lv $prevLevel"
            }
            else -> null
        }
    }

    fun resolve(
        activeCharacter: ForeverCharacter?,
        filterByActiveHero: Boolean,
        baselines: Map<String, CharacterHearthBaseline> = emptyMap(),
        memories: List<SketchbookMemoryRecord> = emptyList(),
        keepsakes: List<HearthKeepsakeRecord> = emptyList(),
        campfireMemoriesByKey: Map<String, CampfireMemory> = emptyMap(),
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord> = emptyMap(),
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        attuneSnapshot: AttuneSnapshot? = null,
        attunePackage: AttuneDefinitionPackage? = null,
        nowMs: Long = System.currentTimeMillis()
    ): CharacterStoryTimeline {
        val isIndividual = filterByActiveHero && activeCharacter != null
        val heroKey = activeCharacter?.let { CampfireMemory.key(it) }

        val scopedMemories = deduplicateMemories(
            if (isIndividual && activeCharacter != null) {
                memories.filter {
                    it.characterId == activeCharacter.id ||
                        (it.characterKey.isNotBlank() && it.characterKey == heroKey)
                }
            } else {
                memories
            }
        ).filterNot { NonMilestoneUtilityItems.isUtilitySwap(it) }

        val scopedKeepsakes = deduplicateKeepsakes(
            if (isIndividual && activeCharacter != null) {
                keepsakes.filter { it.characterId == activeCharacter.id }
            } else {
                keepsakes
            }
        )

        val baselineForHero = if (isIndividual && activeCharacter != null) {
            baselines[heroKey] ?: baselines.values.firstOrNull { it.characterId == activeCharacter.id }
        } else {
            null
        }
        val campfireForHero = if (isIndividual && heroKey != null) campfireMemoriesByKey[heroKey] else null
        val savedArmoryForHero = if (isIndividual && activeCharacter != null && heroKey != null) {
            savedArmoryProfiles.values.firstOrNull { rec ->
                rec.characterId == activeCharacter.id ||
                    rec.cachedCharacter?.let { CampfireMemory.key(it) == heroKey } == true
            }
        } else {
            null
        }

        val entriesByChapter = LinkedHashMap<CharacterStoryChapterKind, MutableList<CharacterStoryEntry>>()
        fun addEntry(entry: CharacterStoryEntry) {
            entriesByChapter.getOrPut(entry.chapter) { mutableListOf() }.add(entry)
        }

        // Index verified level timelines per character to route events chronologically without guessing
        val levelMemsByChar = scopedMemories
            .filter { it.kind == SketchbookMemoryKind.LEVEL_UP && (it.newLevel ?: 0) > 0 }
            .groupBy { it.characterId }
            .mapValues { (_, list) -> list.sortedBy { it.observedAtEpochMs } }

        val baselinesByCharId = baselines.values.associateBy { it.characterId }

        fun inferredStageLevelAt(charId: String, timestampMs: Long, gearItemLevel: Int? = null): Int {
            val charLevels = levelMemsByChar[charId].orEmpty()
            val latestPrior = charLevels.lastOrNull { it.observedAtEpochMs <= timestampMs }?.newLevel
            if (latestPrior != null && latestPrior > 0) return latestPrior

            val firstLaterOld = charLevels.firstOrNull { it.observedAtEpochMs > timestampMs }?.oldLevel
            if (firstLaterOld != null && firstLaterOld > 0) return firstLaterOld

            val base = baselinesByCharId[charId]
                ?: if (activeCharacter?.id == charId) baselineForHero else null
            if (base != null && base.firstSeenLevel > 0) return base.firstSeenLevel

            if (activeCharacter?.id == charId && activeCharacter.level > 0) {
                return activeCharacter.level
            }
            if (gearItemLevel != null && gearItemLevel >= 58) return 60
            if (gearItemLevel != null && gearItemLevel >= 40) return 40
            return 20
        }

        fun chapterForStageLevel(stageLevel: Int): CharacterStoryChapterKind = when {
            stageLevel >= 60 -> CharacterStoryChapterKind.BEYOND_SIXTY
            stageLevel >= 40 -> CharacterStoryChapterKind.THE_ROAD_TO_SIXTY
            else -> CharacterStoryChapterKind.FINDING_YOUR_FOOTING
        }

        // 1. "When we first met" — first recorded snapshot + prior achievements noted on import
        if (isIndividual && activeCharacter != null) {
            val shortName = activeCharacter.name.trim().ifBlank { "Hero" }
            val startLevel = buildList {
                baselineForHero?.firstSeenLevel?.takeIf { it > 0 }?.let(::add)
                levelMemsByChar[activeCharacter.id].orEmpty().mapNotNull { it.oldLevel?.takeIf { lv -> lv > 0 } }.minOrNull()?.let(::add)
                campfireForHero?.previous?.level?.takeIf { it > 0 }?.let(::add)
            }.minOrNull()?.coerceAtMost(activeCharacter.level) ?: activeCharacter.level

            val firstTs = buildList {
                baselineForHero?.firstSeenEpochMs?.takeIf { it > 0L }?.let(::add)
                scopedMemories.mapNotNull { it.observedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
                scopedKeepsakes.mapNotNull { it.earnedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
                campfireForHero?.observed?.takeIf { it > 0L }?.let(::add)
                savedArmoryForHero?.lastSuccessfulImportMs?.takeIf { it > 0L }?.let(::add)
            }.minOrNull()

            if (firstTs != null) {
                val specLabel = activeCharacter.spec.trim()
                    .takeIf { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
                    ?.let { "$it ${activeCharacter.wowClass.displayName}" }
                    ?: activeCharacter.wowClass.displayName
                addEntry(
                    CharacterStoryEntry(
                        id = "story_first_met_${activeCharacter.id}",
                        chapter = CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
                        kind = CharacterStoryMomentKind.FIRST_SNAPSHOT,
                        observedAtEpochMs = firstTs,
                        dateLabel = HearthCompanion.formatHearthDate(firstTs),
                        title = "When Maru first met you · level $startLevel",
                        subtitle = specLabel,
                        characterId = activeCharacter.id,
                        characterName = activeCharacter.name,
                        wowClass = activeCharacter.wowClass,
                        isMemorableHighlight = true,
                        maruNote = when {
                            startLevel >= 60 -> "Already seasoned at sixty when you pulled up a stool."
                            startLevel >= 40 -> "Already had some road under those boots when we met."
                            else -> "Opened a fresh page in the Sketchbook for $shortName."
                        }
                    )
                )

                val priorKeepsakes = scopedKeepsakes.filter { it.isBaselineSighting }
                if (priorKeepsakes.isNotEmpty()) {
                    val priorSummary = summarizePriorKeepsakes(priorKeepsakes)
                    val priorTs = priorKeepsakes.minOf { it.earnedAtEpochMs }.coerceAtLeast(firstTs)
                    addEntry(
                        CharacterStoryEntry(
                            id = "story_prior_${activeCharacter.id}",
                            chapter = CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
                            kind = CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS,
                            observedAtEpochMs = priorTs,
                            dateLabel = "Noted ${HearthCompanion.formatHearthShortDate(priorTs)}",
                            title = "Already achieved before we met",
                            subtitle = priorSummary,
                            characterId = activeCharacter.id,
                            characterName = activeCharacter.name,
                            wowClass = activeCharacter.wowClass,
                            isMemorableHighlight = false,
                            isPriorToFirstMeeting = true,
                            linkedKeepsake = priorKeepsakes.maxByOrNull { it.observedValue ?: 0 }
                        )
                    )
                }
            }
        } else {
            // All characters mode: list each character's earliest recorded snapshot cleanly
            val earliestCharIds = buildSet {
                baselines.values.forEach { if (it.characterId.isNotBlank()) add(it.characterId) }
                scopedMemories.forEach { if (it.characterId.isNotBlank()) add(it.characterId) }
                scopedKeepsakes.forEach { if (it.characterId.isNotBlank() && !it.isSharedHearthOwner) add(it.characterId) }
            }
            earliestCharIds.forEach { cid ->
                val base = baselinesByCharId[cid]
                val firstMem = scopedMemories.filter { it.characterId == cid }.minByOrNull { it.observedAtEpochMs }
                val firstKs = scopedKeepsakes.filter { it.characterId == cid }.minByOrNull { it.earnedAtEpochMs }
                val firstTs = listOfNotNull(
                    base?.firstSeenEpochMs?.takeIf { it > 0L },
                    firstMem?.observedAtEpochMs?.takeIf { it > 0L },
                    firstKs?.earnedAtEpochMs?.takeIf { it > 0L }
                ).minOrNull() ?: return@forEach
                val charName = (if (activeCharacter?.id == cid) activeCharacter.name else null)
                    ?: firstMem?.characterName?.takeIf { it.isNotBlank() }
                    ?: firstKs?.characterName?.takeIf { it.isNotBlank() }
                    ?: return@forEach
                val charClass = (if (activeCharacter?.id == cid) activeCharacter.wowClass else null)
                    ?: firstMem?.wowClass
                val startLv = base?.firstSeenLevel?.takeIf { it > 0 }
                    ?: firstMem?.oldLevel?.takeIf { it > 0 }
                    ?: firstKs?.observedValue?.takeIf { it in 1..60 }
                val title = if (startLv != null) {
                    "First met $charName at level $startLv"
                } else {
                    "When Maru first met $charName"
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_first_met_$cid",
                        chapter = CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
                        kind = CharacterStoryMomentKind.FIRST_SNAPSHOT,
                        observedAtEpochMs = firstTs,
                        dateLabel = HearthCompanion.formatHearthDate(firstTs),
                        title = title,
                        subtitle = charClass?.displayName.orEmpty(),
                        characterId = cid,
                        characterName = charName,
                        wowClass = charClass,
                        isMemorableHighlight = true
                    )
                )
            }
        }

        // Track observed keepsakes merged into memories and memory IDs already represented in Story
        val mergedKeepsakeIds = hashSetOf<String>()
        val handledMemoryIds = hashSetOf<String>()
        val observedKeepsakes = scopedKeepsakes.filterNot { it.isBaselineSighting }

        // 2. Level-up memories (merging matching observed level keepsakes to avoid duplicate cards)
        levelMemsByChar.forEach { (charId, charLevels) ->
            var prevObservedLevel: Pair<Int, Long>? = null
            val charBaseline = baselinesByCharId[charId]
                ?: if (activeCharacter?.id == charId) baselineForHero else null

            charLevels
                .filter { (it.newLevel ?: 0) > (it.oldLevel ?: 0) }
                .sortedWith(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.newLevel ?: 0 })
                .forEach { mem ->
                    val newLv = mem.newLevel ?: return@forEach
                    val oldLv = mem.oldLevel ?: return@forEach
                    val isSignificant = mem.isMilestoneCrossing || newLv in SIGNIFICANT_LEVELS
                    val matchingKs = observedKeepsakes.firstOrNull { ks ->
                        ks.characterId == mem.characterId &&
                            levelThresholdForKeepsake(ks.kind) == newLv &&
                            ks.id !in mergedKeepsakeIds
                    }
                    if (matchingKs != null) mergedKeepsakeIds += matchingKs.id

                    val verifiedPrev = prevObservedLevel
                        ?.takeIf { it.second > 0L && it.second < mem.observedAtEpochMs }
                        ?: charBaseline
                            ?.takeIf {
                                it.firstSeenLevel == oldLv &&
                                    it.firstSeenEpochMs > 0L &&
                                    it.firstSeenEpochMs < mem.observedAtEpochMs
                            }
                            ?.let { it.firstSeenLevel to it.firstSeenEpochMs }
                    val elapsedPart = verifiedPrev?.let { (prevLv, prevMs) ->
                        formatElapsedSinceLevel(prevLv, mem.observedAtEpochMs - prevMs)
                    }
                    val approachingSixty = if (newLv in 55..58) {
                        val remaining = 60 - newLv
                        "$remaining levels from 60"
                    } else if (newLv == 59) {
                        "1 level from 60"
                    } else {
                        null
                    }
                    val levelJump = newLv - oldLv
                    val title = when {
                        newLv == 60 -> "Reached level 60"
                        newLv == 59 -> "One step from sixty"
                        newLv == 55 -> "Hit level 55"
                        newLv == 50 -> "Passed level 50"
                        isSignificant -> "Reached level $newLv"
                        levelJump > 1 -> "Jumped to level $newLv"
                        newLv % 3 == 0 -> "Level $newLv"
                        newLv % 3 == 1 -> "Climbed to level $newLv"
                        else -> "Stepped into level $newLv"
                    }
                    val subtitleParts = buildList {
                        when {
                            levelJump > 1 -> add("$oldLv → $newLv")
                            elapsedPart != null && verifiedPrev?.first == oldLv -> add(elapsedPart)
                            elapsedPart != null -> {
                                add("Up from $oldLv")
                                add(elapsedPart)
                            }
                            isSignificant -> add("Level $oldLv → $newLv")
                            else -> add("Up from $oldLv")
                        }
                        if (approachingSixty != null && newLv != 59) add(approachingSixty)
                        matchingKs?.let { add(it.title) }
                    }

                    val shortName = firstWord(mem.characterName)
                    val note = when {
                        newLv == 60 -> "Sixty looked good on $shortName that day."
                        newLv == 59 -> "One last stretch to sixty, $shortName."
                        newLv == 55 -> "Five levels left to sixty."
                        newLv == 50 -> "Fifty looks steady in the book, $shortName."
                        newLv == 40 -> "I still remember that trip to level 40."
                        newLv == 20 -> "Twenty looks cozy by the fire, $shortName. Worth a proper page."
                        newLv == 10 || newLv == 30 -> "Level $newLv earned its own page for $shortName."
                        else -> null
                    }
                    addEntry(
                        CharacterStoryEntry(
                            id = "story_mem_${mem.id}",
                            chapter = chapterForStageLevel(newLv),
                            kind = if (isSignificant) CharacterStoryMomentKind.LEVEL_MILESTONE else CharacterStoryMomentKind.MEMORY_PAGE,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            dateLabel = HearthCompanion.formatHearthDate(mem.observedAtEpochMs),
                            title = title,
                            subtitle = subtitleParts.joinToString(" · "),
                            characterId = mem.characterId,
                            characterName = mem.characterName,
                            wowClass = mem.wowClass,
                            isMemorableHighlight = isSignificant,
                            maruNote = note,
                            primaryMemoryId = mem.id,
                            groupedMemoryIds = listOf(mem.id),
                            linkedKeepsake = matchingKs,
                            levelNumber = newLv
                        )
                    )
                    handledMemoryIds += mem.id
                    if (mem.observedAtEpochMs > 0L) {
                        prevObservedLevel = newLv to mem.observedAtEpochMs
                    }
                }
        }

        // 3. Profession memories -> "Learning a trade"
        //    Surface tier crossings (75/150/225/250/275/300), notable recipes, mastery, and
        //    multi-point sessions (>= MIN_MEANINGFUL_PROF_GAIN). Suppress trivial single-point ticks.
        val profMemories = scopedMemories
            .filter { it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN }
            .sortedWith(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
        val (notableProfMems, routineProfMems) = profMemories.partition(::isNotableProfessionMemory)

        notableProfMems.forEach { lead ->
            val prof = lead.professionName?.takeIf { it.isNotBlank() } ?: "Profession"
            val newSkill = lead.newSkill
            val oldSkill = lead.oldSkill
            val crossedTier = crossedProfessionTierThreshold(oldSkill, newSkill)
            val isMastery = (newSkill ?: 0) >= 300 || crossedTier == 300
            val recipeTitle = lead.recipeName?.trim()?.takeIf { it.isNotBlank() }
            val matchingKs = if (isMastery) {
                observedKeepsakes.firstOrNull { ks ->
                    ks.characterId == lead.characterId &&
                        ks.kind.name.endsWith("_300") &&
                        ks.professionName.equals(prof, ignoreCase = true) &&
                        ks.id !in mergedKeepsakeIds
                }
            } else {
                null
            }
            if (matchingKs != null) mergedKeepsakeIds += matchingKs.id

            val shortName = firstWord(lead.characterName)
            val title = when {
                isMastery -> "Mastered $prof"
                crossedTier != null -> "Reached $prof $crossedTier"
                recipeTitle != null -> "Learned $recipeTitle"
                else -> "$prof milestone"
            }
            val range = when {
                oldSkill != null && newSkill != null -> "$oldSkill → $newSkill"
                newSkill != null -> "$newSkill"
                else -> null
            }
            val subtitle = buildList {
                if (recipeTitle != null && !isMastery && crossedTier == null) add(prof)
                if (recipeTitle != null &&
                    !title.contains(recipeTitle, ignoreCase = true) &&
                    none { it.contains(recipeTitle, ignoreCase = true) }
                ) {
                    add(recipeTitle)
                }
                if (range != null) add(range)
                matchingKs?.let { add(it.title) }
            }.joinToString(" · ")
            val note = when {
                isMastery -> "I still remember when $shortName mastered $prof."
                crossedTier == 275 && newSkill != null && newSkill < 300 ->
                    "${300 - newSkill} points shy of 300 in $prof."
                crossedTier == 250 -> "Past 250 in $prof—getting close to the top."
                crossedTier == 225 -> "Artisan $prof—worth its own margin note."
                crossedTier == 150 -> "Past 150 in $prof; well clear of the beginner bench."
                crossedTier == 75 -> "Off to a real start in $prof."
                recipeTitle != null -> "Tucked $recipeTitle into the $prof notes."
                else -> null
            }
            handledMemoryIds += lead.id
            addEntry(
                CharacterStoryEntry(
                    id = "story_mem_${lead.id}",
                    chapter = CharacterStoryChapterKind.LEARNING_A_TRADE,
                    kind = CharacterStoryMomentKind.PROFESSION_MILESTONE,
                    observedAtEpochMs = lead.observedAtEpochMs,
                    dateLabel = HearthCompanion.formatHearthDate(lead.observedAtEpochMs),
                    title = title,
                    subtitle = subtitle,
                    characterId = lead.characterId,
                    characterName = lead.characterName,
                    wowClass = lead.wowClass,
                    isMemorableHighlight = true,
                    maruNote = note,
                    primaryMemoryId = lead.id,
                    groupedMemoryIds = listOf(lead.id),
                    linkedKeepsake = matchingKs,
                    professionName = prof
                )
            )
        }

        // Group routine profession ticks per character & profession into sessions; drop trivial ticks
        routineProfMems
            .groupBy { it.characterId to (it.professionName?.trim()?.lowercase(Locale.ROOT).orEmpty()) }
            .values
            .forEach { profList ->
                val sorted = profList.sortedWith(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
                val sessions = mutableListOf<MutableList<SketchbookMemoryRecord>>()
                for (mem in sorted) {
                    val current = sessions.lastOrNull()
                    val prev = current?.lastOrNull()
                    if (current != null && prev != null &&
                        kotlin.math.abs(mem.observedAtEpochMs - prev.observedAtEpochMs) <= PROFESSION_SESSION_WINDOW_MS
                    ) {
                        current += mem
                    } else {
                        sessions += mutableListOf(mem)
                    }
                }
                sessions.forEach { run ->
                    val first = run.first()
                    val last = run.last()
                    val firstOld = first.oldSkill
                    val lastNew = last.newSkill
                    val netGain = when {
                        firstOld != null && lastNew != null && lastNew > firstOld -> lastNew - firstOld
                        else -> run.sumOf { m ->
                            val o = m.oldSkill
                            val n = m.newSkill
                            if (o != null && n != null && n > o) n - o else 0
                        }
                    }
                    val prof = first.professionName?.takeIf { it.isNotBlank() } ?: "Profession"
                    val range = when {
                        firstOld != null && lastNew != null && netGain > 0 -> "$firstOld → $lastNew (+$netGain)"
                        firstOld != null && lastNew != null -> "$firstOld → $lastNew"
                        netGain > 0 -> "+$netGain"
                        lastNew != null -> "$lastNew"
                        else -> first.caption.trim()
                    }
                    val subtitle = when {
                        run.size >= 2 && range.isNotBlank() -> "$range · ${run.size} updates"
                        run.size >= 2 -> "${run.size} updates"
                        else -> range
                    }
                    run.forEach { handledMemoryIds += it.id }
                    addEntry(
                        CharacterStoryEntry(
                            id = if (run.size >= 2) "story_prof_group_${first.id}" else "story_mem_${first.id}",
                            chapter = CharacterStoryChapterKind.LEARNING_A_TRADE,
                            kind = CharacterStoryMomentKind.MEMORY_PAGE,
                            observedAtEpochMs = last.observedAtEpochMs,
                            dateLabel = HearthCompanion.formatHearthDate(last.observedAtEpochMs),
                            title = if (run.size >= 2) "$prof session" else "Progress in $prof",
                            subtitle = subtitle,
                            characterId = first.characterId,
                            characterName = first.characterName,
                            wowClass = first.wowClass,
                            isMemorableHighlight = false,
                            primaryMemoryId = last.id,
                            groupedMemoryIds = run.map { it.id },
                            professionName = prof
                        )
                    )
                }
            }

        // 4. Equipment replacements (grouped when from the same sync; highlights long-serving gear!)
        val memoriesByChar = scopedMemories.groupBy { it.characterId }
        val gearMemories = scopedMemories
            .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.incomingItem != null }
            .sortedBy { it.observedAtEpochMs }
        val wandCountByChar = mutableMapOf<String, Int>()
        val gearGroups = groupBySyncWindow(gearMemories) { a, b -> a.characterId == b.characterId }

        gearGroups.forEach { group ->
            group.forEach { handledMemoryIds += it.id }
            val anchor = group.maxWithOrNull(
                compareBy<SketchbookMemoryRecord> {
                    val out = it.outgoingItem
                    if (out != null && MaruRemembersEngine.analyzeEquipmentTenure(
                            it,
                            out,
                            memoriesByChar[it.characterId].orEmpty()
                        ).isMemorableLongServing
                    ) 1 else 0
                }.thenBy { it.scoreDeltaPoints ?: Double.NEGATIVE_INFINITY }
                    .thenBy { it.observedAtEpochMs }
            ) ?: group.first()

            val charMems = memoriesByChar[anchor.characterId].orEmpty()
            val incoming = anchor.incomingItem!!
            val incomingName = ItemDisplayResolver.displayName(incoming, marketItems)
                .ifBlank { incoming.name.ifBlank { "New ${incoming.slot.label}" } }
            val outgoing = anchor.outgoingItem
            val outgoingName = outgoing?.let { ItemDisplayResolver.displayName(it, marketItems) }
                ?.takeIf { it.isNotBlank() && !it.startsWith("Item #") }
            val tenure = if (outgoing != null) {
                MaruRemembersEngine.analyzeEquipmentTenure(anchor, outgoing, charMems)
            } else {
                MaruRemembersEngine.EquipmentTenure(null, 0L, 0, 0, 0)
            }

            val isWandSwap = incoming.slot == GearSlot.RANGED && (
                anchor.wowClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK) ||
                    incomingName.contains("wand", ignoreCase = true)
                )
            if (isWandSwap) {
                wandCountByChar[anchor.characterId] = (wandCountByChar[anchor.characterId] ?: 0) + 1
            }
            val wandOrdinal = wandCountByChar[anchor.characterId] ?: 0

            val stageLevel = inferredStageLevelAt(anchor.characterId, anchor.observedAtEpochMs, incoming.itemLevel)
            val chapter = chapterForStageLevel(stageLevel)
            val shortName = firstWord(anchor.characterName)

            val anchorSlotShort = shortSlotName(incoming, anchor.wowClass, incomingName)
            val maruNote = when {
                outgoingName != null && tenure.isMemorableLongServing -> {
                    val lower = outgoingName.lowercase(Locale.ROOT)
                    when {
                        incoming.slot == GearSlot.FEET ->
                            "Those $outgoingName appeared in quite a few of my sketches."
                        incoming.slot == GearSlot.MAIN_HAND || incoming.slot == GearSlot.OFF_HAND ||
                            lower.contains("axe") || lower.contains("sword") || lower.contains("mace") ->
                            "I was getting rather good at drawing that old $outgoingName."
                        else ->
                            "$outgoingName made it into plenty of sketches before $incomingName."
                    }
                }
                isWandSwap && wandOrdinal >= 2 ->
                    "Another wand, $shortName? I'll need a bigger page."
                incoming.rarity == ItemRarity.LEGENDARY ->
                    "Legendary find—earned its own margin mark."
                incoming.rarity == ItemRarity.EPIC ->
                    "Epic find for the $anchorSlotShort slot."
                else -> null
            }

            if (group.size == 1) {
                val isLongServing = tenure.isMemorableLongServing
                val isEpicOrNotable = isLongServing ||
                    incoming.rarity == ItemRarity.EPIC ||
                    incoming.rarity == ItemRarity.LEGENDARY ||
                    isWandSwap ||
                    incoming.slot == GearSlot.MAIN_HAND ||
                    (anchor.scoreDeltaPoints ?: 0.0) >= 6.0
                val transition = if (outgoingName != null) {
                    "$outgoingName → $incomingName"
                } else {
                    incomingName
                }
                val gearTitle = if (isLongServing && outgoingName != null) {
                    "Replaced $outgoingName"
                } else {
                    naturalGearChangeHeadlineForSlot(incoming.slot, hasOutgoing = outgoingName != null)
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_mem_${anchor.id}",
                        chapter = chapter,
                        kind = if (isLongServing) CharacterStoryMomentKind.LONG_SERVING_GEAR else CharacterStoryMomentKind.GEAR_REPLACEMENT,
                        observedAtEpochMs = anchor.observedAtEpochMs,
                        dateLabel = HearthCompanion.formatHearthDate(anchor.observedAtEpochMs),
                        title = gearTitle,
                        subtitle = transition,
                        characterId = anchor.characterId,
                        characterName = anchor.characterName,
                        wowClass = anchor.wowClass,
                        isMemorableHighlight = isEpicOrNotable,
                        maruNote = maruNote,
                        primaryMemoryId = anchor.id,
                        groupedMemoryIds = listOf(anchor.id),
                        primaryGearMemory = anchor,
                        groupedGearMemories = listOf(anchor)
                    )
                )
            } else {
                val (bundleTitle, bundleSubtitle) = buildSyncGearBundleCopy(
                    group = group,
                    anchor = anchor,
                    anchorName = incomingName,
                    outgoingName = outgoingName,
                    isLongServing = tenure.isMemorableLongServing,
                    marketItems = marketItems
                )
                addEntry(
                    CharacterStoryEntry(
                        id = "story_sync_gear_${anchor.id}",
                        chapter = chapter,
                        kind = CharacterStoryMomentKind.SYNC_GEAR_BUNDLE,
                        observedAtEpochMs = anchor.observedAtEpochMs,
                        dateLabel = HearthCompanion.formatHearthDate(anchor.observedAtEpochMs),
                        title = bundleTitle,
                        subtitle = bundleSubtitle,
                        characterId = anchor.characterId,
                        characterName = anchor.characterName,
                        wowClass = anchor.wowClass,
                        isMemorableHighlight = true,
                        maruNote = maruNote,
                        primaryMemoryId = anchor.id,
                        groupedMemoryIds = group.map { it.id },
                        primaryGearMemory = anchor,
                        groupedGearMemories = group
                    )
                )
            }
        }

        // 5. Remaining observed Hearth keepsakes (not already merged onto a level or profession memory)
        observedKeepsakes
            .filter { it.id !in mergedKeepsakeIds }
            .forEach { ks ->
                val chapter = chapterForObservedKeepsake(ks) { cid, ts -> inferredStageLevelAt(cid, ts) }
                val storyCopy = when (val lv = levelThresholdForKeepsake(ks.kind)) {
                    null -> ks.story.trim().ifBlank { ks.kind.unlockRequirement }
                    else -> if (isIndividual) {
                        "Maru was there for level $lv."
                    } else {
                        "Maru was there when ${ks.characterName.ifBlank { "this hero" }} reached level $lv."
                    }
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_ks_${ks.id}",
                        chapter = chapter,
                        kind = CharacterStoryMomentKind.KEEPSAKE_EARNED,
                        observedAtEpochMs = ks.earnedAtEpochMs,
                        dateLabel = HearthCompanion.formatHearthDate(ks.earnedAtEpochMs),
                        title = ks.title,
                        subtitle = storyCopy,
                        characterId = ks.characterId.takeIf { it.isNotBlank() && !ks.isSharedHearthOwner },
                        characterName = ks.characterName.takeIf { it.isNotBlank() },
                        isMemorableHighlight = true,
                        linkedKeepsake = ks,
                        professionName = ks.professionName
                    )
                )
            }

        // 6. Verified Attunement completions (strictly matched via AttuneCampfirePlanner; never invent dates!)
        if (activeCharacter != null && attuneSnapshot != null && attuneSnapshot.hasUsableData) {
            val matchedToon = (AttuneCampfirePlanner.matchCharacter(attuneSnapshot, activeCharacter) as? AttuneCharacterMatch.Matched)?.record
            val completedIds = matchedToon?.attunedPercentages
                ?.filterValues { it >= 100 }
                ?.keys
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty()
            if (completedIds.isNotEmpty()) {
                val names = if (attunePackage != null) {
                    attunePackage.allChains
                        .filter { it.chainId.trim() in completedIds }
                        .map { it.chainName.trim() }
                        .filter { it.isNotEmpty() }
                        .distinct()
                } else {
                    emptyList()
                }
                val observedTs = matchedToon?.surveyEpochSec
                    ?.takeIf { it > 0L }
                    ?.times(1000L)
                    ?: attuneSnapshot.syncedAtMs.takeIf { it > 0L }
                    ?: nowMs
                val attuneDateLabel = if ((matchedToon?.surveyEpochSec ?: 0L) > 0L || attuneSnapshot.syncedAtMs > 0L) {
                    "Verified via Attune · ${HearthCompanion.formatHearthShortDate(observedTs)}"
                } else {
                    "Verified via Attune"
                }
                val chapter = if (activeCharacter.level >= 60) {
                    CharacterStoryChapterKind.BEYOND_SIXTY
                } else {
                    CharacterStoryChapterKind.THE_ROAD_TO_SIXTY
                }
                val subtitle = if (names.isNotEmpty()) {
                    names.joinToString(" · ")
                } else {
                    "${completedIds.size} verified ${if (completedIds.size == 1) "attunement" else "attunements"} completed."
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_attune_${activeCharacter.id}",
                        chapter = chapter,
                        kind = CharacterStoryMomentKind.ATTUNEMENT_COMPLETED,
                        observedAtEpochMs = observedTs,
                        dateLabel = attuneDateLabel,
                        title = if (completedIds.size == 1) "Attunement ready" else "${completedIds.size} attunements ready",
                        subtitle = subtitle,
                        characterId = activeCharacter.id,
                        characterName = activeCharacter.name,
                        wowClass = activeCharacter.wowClass,
                        isMemorableHighlight = true,
                        attunementNames = names
                    )
                )
            }
        }

        // 7. Remaining memories so every entry previously shown in Pages appears in Story
        scopedMemories
            .filter { it.id !in handledMemoryIds }
            .forEach { mem ->
                val stageLevel = inferredStageLevelAt(mem.characterId, mem.observedAtEpochMs)
                val title: String
                val subtitle: String
                val levelNumber: Int?
                when (mem.kind) {
                    SketchbookMemoryKind.BANK_INSIGHT -> {
                        title = mem.headline.ifBlank { "Sketchbook note" }
                        val recipe = mem.recipeName?.trim()
                        val gain = mem.recipeGainCopper
                        subtitle = buildList {
                            mem.caption.trim().takeIf { it.isNotEmpty() }?.let(::add)
                            if (!recipe.isNullOrBlank() && gain != null) {
                                add("$recipe (+${formatGoldCompact(gain)} vs selling materials)")
                            } else if (!recipe.isNullOrBlank()) {
                                add("Around $recipe")
                            }
                        }.joinToString(" · ")
                        levelNumber = null
                    }
                    SketchbookMemoryKind.FRIEND_PAIRED -> {
                        title = mem.headline.ifBlank { "Sketchbook note" }
                        subtitle = buildList {
                            mem.caption.trim().takeIf { it.isNotEmpty() }?.let(::add)
                            if (mem.characterName.isNotBlank()) {
                                add("Companion pairing for ${mem.characterName}")
                            }
                        }.joinToString(" · ")
                        levelNumber = null
                    }
                    SketchbookMemoryKind.GEAR_CHANGE -> {
                        title = mem.headline.ifBlank { "Equipment note" }
                        subtitle = buildList {
                            mem.caption.trim().takeIf { it.isNotEmpty() }?.let(::add)
                            if (mem.scoreDeltaPoints != null) {
                                val roleLabel = mem.scoreRoleLabel ?: "Saved score"
                                add("$roleLabel: ${"%+.2f pts".format(Locale.US, mem.scoreDeltaPoints)}")
                            }
                            mem.scoringContextLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { contextLabel ->
                                add("Scored with $contextLabel")
                            }
                            if (mem.alternateRoleLabel != null && mem.alternateDeltaPoints != null) {
                                add("${mem.alternateRoleLabel}: ${"%+.2f pts".format(Locale.US, mem.alternateDeltaPoints)}")
                            }
                            if (mem.statBreakdown.isNotEmpty()) {
                                add(
                                    mem.statBreakdown.joinToString(" · ") { (stat, pts) ->
                                        "$stat ${"%+.1f".format(Locale.US, pts)}"
                                    }
                                )
                            }
                        }.joinToString(" · ")
                        levelNumber = null
                    }
                    SketchbookMemoryKind.LEVEL_UP -> {
                        val newLv = mem.newLevel?.takeIf { it > 0 }
                        title = mem.headline.ifBlank { newLv?.let { "Level $it" } ?: "Level note" }
                        subtitle = mem.caption.trim()
                        levelNumber = newLv
                    }
                    SketchbookMemoryKind.PROFESSION_MILESTONE,
                    SketchbookMemoryKind.PROFESSION_GAIN -> {
                        title = mem.headline.ifBlank { "Profession note" }
                        subtitle = mem.caption.trim()
                        levelNumber = null
                    }
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_mem_${mem.id}",
                        chapter = chapterForStageLevel(stageLevel),
                        kind = CharacterStoryMomentKind.MEMORY_PAGE,
                        observedAtEpochMs = mem.observedAtEpochMs,
                        dateLabel = HearthCompanion.formatHearthDate(mem.observedAtEpochMs),
                        title = title,
                        subtitle = subtitle,
                        characterId = mem.characterId,
                        characterName = mem.characterName,
                        wowClass = mem.wowClass,
                        isMemorableHighlight = false,
                        primaryMemoryId = mem.id,
                        groupedMemoryIds = listOf(mem.id),
                        levelNumber = levelNumber
                    )
                )
            }

        // Assemble non-empty chapters in chronological order with chronologically sorted entries
        val shortHeroName = activeCharacter?.name?.trim()?.ifBlank { "Hero" } ?: "Your Hearth"
        val chapters = CharacterStoryChapterKind.entries
            .sortedBy { it.sortOrder }
            .mapNotNull { kind ->
                val rawEntries = entriesByChapter[kind] ?: return@mapNotNull null
                if (rawEntries.isEmpty()) return@mapNotNull null
                val sortedEntries = rawEntries.sortedWith(
                    compareBy<CharacterStoryEntry> { it.observedAtEpochMs }
                        .thenBy { it.kind.ordinal }
                        .thenBy { it.id }
                )
                CharacterStoryChapter(
                    kind = kind,
                    title = kind.title,
                    subtitle = chapterSubtitle(kind, sortedEntries, isIndividual, shortHeroName),
                    maruReflection = chapterReflection(kind, sortedEntries, isIndividual, activeCharacter),
                    entries = sortedEntries
                )
            }

        val totalEntries = chapters.sumOf { it.entries.size }
        val headline = if (isIndividual && activeCharacter != null) {
            "The Story of ${activeCharacter.name}"
        } else {
            "The Shared Hearth Chronicle"
        }
        val introLine = when {
            chapters.isEmpty() ->
                "Fresh parchment waiting by the fire. As you adventure and sync, Maru sketches the chapters automatically."
            isIndividual && activeCharacter != null && activeCharacter.level >= 60 ->
                "From our earliest page to life at sixty—every verified turn of ${activeCharacter.name}'s road."
            isIndividual && activeCharacter != null && activeCharacter.level <= 30 ->
                "Every early step counts. Here is how ${activeCharacter.name}'s ${activeCharacter.wowClass.displayName} story has unfolded so far."
            isIndividual && activeCharacter != null ->
                "Chronological moments from ${activeCharacter.name}'s travels."
            else ->
                "Chronological moments across your Hearth characters, each credited to the hero who lived it."
        }

        return CharacterStoryTimeline(
            isAllCharactersMode = !isIndividual,
            headline = headline,
            introLine = introLine,
            maruNote = chapters.lastOrNull { it.maruReflection != null }?.maruReflection,
            chapters = chapters,
            totalEntryCount = totalEntries
        )
    }

    private fun deduplicateMemories(memories: List<SketchbookMemoryRecord>): List<SketchbookMemoryRecord> {
        val sorted = memories.sortedWith(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
        val byId = LinkedHashMap<String, SketchbookMemoryRecord>()
        val seenSemantic = hashSetOf<String>()
        for (mem in sorted) {
            if (mem.id in byId) continue
            val sig = when (mem.kind) {
                SketchbookMemoryKind.GEAR_CHANGE -> {
                    val inc = mem.incomingItem
                    val out = mem.outgoingItem
                    if (inc != null) {
                        "gear|${mem.characterId}|${mem.observedAtEpochMs}|${inc.slot.name}|${inc.itemId}|${out?.itemId ?: 0}"
                    } else {
                        "gear_raw|${mem.characterId}|${mem.observedAtEpochMs}|${mem.headline}"
                    }
                }
                SketchbookMemoryKind.LEVEL_UP ->
                    "lv|${mem.characterId}|${mem.oldLevel ?: 0}|${mem.newLevel ?: 0}"
                SketchbookMemoryKind.PROFESSION_MILESTONE, SketchbookMemoryKind.PROFESSION_GAIN ->
                    "prof|${mem.characterId}|${mem.professionName?.lowercase(Locale.ROOT).orEmpty()}|${mem.oldSkill ?: 0}|${mem.newSkill ?: 0}"
                else ->
                    "other|${mem.characterId}|${mem.kind.name}|${mem.observedAtEpochMs}|${mem.headline}"
            }
            if (seenSemantic.add(sig)) {
                byId[mem.id] = mem
            }
        }
        return byId.values.toList()
    }

    private fun deduplicateKeepsakes(keepsakes: List<HearthKeepsakeRecord>): List<HearthKeepsakeRecord> {
        val ordered = keepsakes.sortedWith(
            compareByDescending<HearthKeepsakeRecord> { !it.isBaselineSighting }
                .thenBy { it.earnedAtEpochMs }
                .thenBy { it.id }
        )
        val seen = LinkedHashMap<String, HearthKeepsakeRecord>()
        for (ks in ordered) {
            val key = "${ks.characterId}|${ks.kind.name}"
            if (key !in seen) {
                seen[key] = ks
            }
        }
        return seen.values.toList()
    }

    private fun groupBySyncWindow(
        sortedMemories: List<SketchbookMemoryRecord>,
        canGroup: (SketchbookMemoryRecord, SketchbookMemoryRecord) -> Boolean
    ): List<List<SketchbookMemoryRecord>> {
        if (sortedMemories.isEmpty()) return emptyList()
        val groups = mutableListOf<MutableList<SketchbookMemoryRecord>>()
        for (mem in sortedMemories) {
            val current = groups.lastOrNull()
            val prev = current?.lastOrNull()
            if (current != null && prev != null &&
                kotlin.math.abs(mem.observedAtEpochMs - prev.observedAtEpochMs) <= SYNC_GROUP_WINDOW_MS &&
                canGroup(prev, mem)
            ) {
                current += mem
            } else {
                groups += mutableListOf(mem)
            }
        }
        return groups
    }

    private fun levelThresholdForKeepsake(kind: HearthKeepsakeKind): Int? = when (kind) {
        HearthKeepsakeKind.LEVEL_10_SIGNPOST -> 10
        HearthKeepsakeKind.LEVEL_20_SATCHEL -> 20
        HearthKeepsakeKind.LEVEL_30_LANTERN -> 30
        HearthKeepsakeKind.LEVEL_40_BRIDLE -> 40
        HearthKeepsakeKind.LEVEL_50_ASTROLABE -> 50
        HearthKeepsakeKind.LEVEL_55_PENNANT -> 55
        HearthKeepsakeKind.LEVEL_60_CREST -> 60
        else -> null
    }

    private fun chapterForObservedKeepsake(
        ks: HearthKeepsakeRecord,
        stageLevelLookup: (String, Long) -> Int
    ): CharacterStoryChapterKind {
        val lv = levelThresholdForKeepsake(ks.kind)
        if (lv != null) {
            return when {
                lv >= 60 -> CharacterStoryChapterKind.BEYOND_SIXTY
                lv >= 40 -> CharacterStoryChapterKind.THE_ROAD_TO_SIXTY
                else -> CharacterStoryChapterKind.FINDING_YOUR_FOOTING
            }
        }
        if (ks.kind.category == HearthKeepsakeCategory.PROFESSION_MASTERY) {
            return CharacterStoryChapterKind.LEARNING_A_TRADE
        }
        val stage = stageLevelLookup(ks.characterId, ks.earnedAtEpochMs)
        return when {
            stage >= 60 -> CharacterStoryChapterKind.BEYOND_SIXTY
            ks.kind == HearthKeepsakeKind.EPIC_GEAR_TOME || stage >= 40 -> CharacterStoryChapterKind.THE_ROAD_TO_SIXTY
            else -> CharacterStoryChapterKind.FINDING_YOUR_FOOTING
        }
    }

    private fun summarizePriorKeepsakes(priorKeepsakes: List<HearthKeepsakeRecord>): String {
        val levelThresholds = priorKeepsakes.mapNotNull { levelThresholdForKeepsake(it.kind) }.sorted()
        val otherTitles = priorKeepsakes
            .filter { levelThresholdForKeepsake(it.kind) == null }
            .map { it.title }
            .distinct()
        val parts = buildList {
            if (levelThresholds.size >= 2) {
                add("Level ${levelThresholds.first()}–${levelThresholds.last()} milestones")
            } else if (levelThresholds.size == 1) {
                add("Level ${levelThresholds.first()} milestone")
            }
            if (otherTitles.isNotEmpty()) {
                val shown = otherTitles.take(2).joinToString(", ")
                val extra = if (otherTitles.size > 2) " +${otherTitles.size - 2} more" else ""
                add("$shown$extra")
            }
        }
        return if (parts.isNotEmpty()) {
            parts.joinToString(" · ") + "."
        } else {
            "${priorKeepsakes.size} prior milestones noted at first import."
        }
    }

    private fun chapterSubtitle(
        kind: CharacterStoryChapterKind,
        entries: List<CharacterStoryEntry>,
        isIndividual: Boolean,
        shortHeroName: String
    ): String = when (kind) {
        CharacterStoryChapterKind.WHEN_WE_FIRST_MET ->
            if (isIndividual) "Where $shortHeroName's pages first opened"
            else "When each hero first sat down by the fire"
        CharacterStoryChapterKind.FINDING_YOUR_FOOTING ->
            "Early steps, first gear finds, and leveling milestones"
        CharacterStoryChapterKind.LEARNING_A_TRADE ->
            "Skill tiers, benches, and hard-won craft mastery"
        CharacterStoryChapterKind.THE_ROAD_TO_SIXTY ->
            "Long-serving kit and the climb toward sixty"
        CharacterStoryChapterKind.BEYOND_SIXTY ->
            "Level sixty milestones, endgame relics, and verified attunements"
    }

    private fun chapterReflection(
        kind: CharacterStoryChapterKind,
        entries: List<CharacterStoryEntry>,
        isIndividual: Boolean,
        hero: ForeverCharacter?
    ): String? {
        if (!isIndividual || hero == null) return null
        val shortName = firstWord(hero.name)
        return when (kind) {
            CharacterStoryChapterKind.WHEN_WE_FIRST_MET -> null
            CharacterStoryChapterKind.FINDING_YOUR_FOOTING ->
                if (hero.wowClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)) {
                    "Early pages always smell like fresh parchment and wand sparks."
                } else {
                    "Always glad I kept $shortName's early sketches."
                }
            CharacterStoryChapterKind.LEARNING_A_TRADE ->
                if (entries.any { it.title.startsWith("Mastered") }) {
                    "Three hundred on the bench leaves a neat mark in the book."
                } else {
                    "Steady work at the craft bench shows up in the margins."
                }
            CharacterStoryChapterKind.THE_ROAD_TO_SIXTY ->
                if (hero.level in 55..59) {
                    "Almost sixty, $shortName. I'm sharpening a pencil for the big page."
                } else {
                    "This stretch always fills the thickest pages."
                }
            CharacterStoryChapterKind.BEYOND_SIXTY ->
                "Sixty suits $shortName—plenty of room left in the book."
        }
    }

    private fun firstWord(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "Hero" } }

    private fun shortSlotName(
        item: EquippedSlotItem,
        wowClass: WowClass?,
        itemName: String
    ): String {
        val isWand = item.slot == GearSlot.RANGED && (
            wowClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK) ||
                itemName.contains("wand", ignoreCase = true)
            )
        if (isWand) return "wand"
        return when (item.slot) {
            GearSlot.TRINKET1, GearSlot.TRINKET2 -> "trinket"
            GearSlot.FINGER1, GearSlot.FINGER2 -> "ring"
            GearSlot.HEAD -> "helm"
            GearSlot.NECK -> "necklace"
            GearSlot.SHOULDERS -> "shoulders"
            GearSlot.BACK -> "cloak"
            GearSlot.CHEST -> "chest"
            GearSlot.WRIST -> "bracers"
            GearSlot.HANDS -> "gloves"
            GearSlot.WAIST -> "belt"
            GearSlot.LEGS -> "legs"
            GearSlot.FEET -> "boots"
            GearSlot.MAIN_HAND -> "weapon"
            GearSlot.OFF_HAND -> "off-hand"
            GearSlot.RANGED -> "ranged"
        }
    }

    private fun buildSyncGearBundleCopy(
        group: List<SketchbookMemoryRecord>,
        anchor: SketchbookMemoryRecord,
        anchorName: String,
        outgoingName: String?,
        isLongServing: Boolean,
        marketItems: Map<Int, MarketItemSnapshot>
    ): Pair<String, String> {
        val cleanAnchorName = anchorName.trim().takeIf {
            it.isNotBlank() && !it.startsWith("Item #")
        }
        val extraCount = group.size - 1
        if (isLongServing && outgoingName != null) {
            return "Replaced $outgoingName & $extraCount more" to ""
        }

        val anchorItem = anchor.incomingItem
            ?: return "Updated ${group.size} slots" to ""
        val anchorSlot = shortSlotName(anchorItem, anchor.wowClass, cleanAnchorName.orEmpty())

        if (group.size == 2) {
            val other = group.firstOrNull { it.id != anchor.id } ?: group.last()
            val otherItem = other.incomingItem
            val otherName = otherItem?.let { ItemDisplayResolver.displayName(it, marketItems) }.orEmpty()
            val otherSlot = otherItem?.let { shortSlotName(it, other.wowClass, otherName) } ?: "slot"
            val hasAnyOutgoing = group.any { it.outgoingItem != null }

            return if (cleanAnchorName != null && cleanAnchorName.length <= MAX_BUNDLE_ITEM_TITLE_LEN) {
                val title = if (otherSlot == anchorSlot) {
                    "$cleanAnchorName & another $otherSlot"
                } else {
                    "$cleanAnchorName & $otherSlot"
                }
                val slotLine = if (otherSlot == anchorSlot) {
                    "${anchorItem.slot.label} · ${otherItem?.slot?.label ?: otherSlot}"
                } else {
                    "${anchorSlot.replaceFirstChar { it.uppercaseChar() }} · ${otherSlot.replaceFirstChar { it.uppercaseChar() }}"
                }
                title to slotLine
            } else {
                val firstCap = anchorSlot.replaceFirstChar { it.uppercaseChar() }
                val title = when {
                    otherSlot == anchorSlot && hasAnyOutgoing -> "Updated $anchorSlot slots"
                    otherSlot == anchorSlot -> "New $anchorSlot pair"
                    hasAnyOutgoing -> "$firstCap & $otherSlot swap"
                    else -> "New $anchorSlot & $otherSlot"
                }
                title to ""
            }
        }

        val distinctSlots = group.mapNotNull { mem ->
            val inc = mem.incomingItem ?: return@mapNotNull null
            val name = ItemDisplayResolver.displayName(inc, marketItems)
            shortSlotName(inc, mem.wowClass, name)
        }.distinct()

        return if (cleanAnchorName != null && cleanAnchorName.length <= MAX_BUNDLE_ITEM_TITLE_LEN) {
            val slotSummary = distinctSlots.take(3).joinToString(" · ") {
                it.replaceFirstChar { ch -> ch.uppercaseChar() }
            }
            "$cleanAnchorName & $extraCount more" to slotSummary
        } else {
            val title = when {
                distinctSlots.size == 3 && group.size == 3 ->
                    "${distinctSlots[0].replaceFirstChar { it.uppercaseChar() }}, ${distinctSlots[1]} & ${distinctSlots[2]}"
                distinctSlots.size >= 2 ->
                    "${distinctSlots[0].replaceFirstChar { it.uppercaseChar() }}, ${distinctSlots[1]} & ${group.size - 2} more"
                else ->
                    "Updated ${group.size} ${distinctSlots.firstOrNull() ?: "gear"} slots"
            }
            title to ""
        }
    }

    internal fun naturalGearChangeHeadlineForSlot(slot: GearSlot, hasOutgoing: Boolean): String =
        if (hasOutgoing) {
            when (slot) {
                GearSlot.TRINKET1, GearSlot.TRINKET2 -> "A change of trinkets"
                GearSlot.FINGER1, GearSlot.FINGER2 -> "A change of rings"
                GearSlot.HEAD -> "A change of helm"
                GearSlot.NECK -> "A change of necklace"
                GearSlot.SHOULDERS -> "A change of shoulders"
                GearSlot.BACK -> "A change of cloak"
                GearSlot.CHEST -> "A change of chest armor"
                GearSlot.WRIST -> "A change of bracers"
                GearSlot.HANDS -> "A change of gloves"
                GearSlot.WAIST -> "A change of belt"
                GearSlot.LEGS -> "A change of leg armor"
                GearSlot.FEET -> "A change of boots"
                GearSlot.MAIN_HAND -> "A change of weapon"
                GearSlot.OFF_HAND -> "A change of off-hand"
                GearSlot.RANGED -> "A change of ranged gear"
            }
        } else {
            when (slot) {
                GearSlot.TRINKET1, GearSlot.TRINKET2 -> "A new trinket"
                GearSlot.FINGER1, GearSlot.FINGER2 -> "A new ring"
                GearSlot.HEAD -> "A new helm"
                GearSlot.NECK -> "A new necklace"
                GearSlot.SHOULDERS -> "New shoulder armor"
                GearSlot.BACK -> "A new cloak"
                GearSlot.CHEST -> "A new chestpiece"
                GearSlot.WRIST -> "New bracers"
                GearSlot.HANDS -> "New gloves"
                GearSlot.WAIST -> "A new belt"
                GearSlot.LEGS -> "New leg armor"
                GearSlot.FEET -> "New boots"
                GearSlot.MAIN_HAND -> "A new weapon"
                GearSlot.OFF_HAND -> "A new off-hand"
                GearSlot.RANGED -> "New ranged gear"
            }
        }
}
