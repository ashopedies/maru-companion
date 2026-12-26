package com.example.data

import com.example.domain.CharacterProfessionEntry
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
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
            .filter {
                it.observedAtEpochMs > 0L &&
                    it.headline.isNotBlank() &&
                    CharacterStoryResolver.isStoryEligibleMemory(it)
            }
            .maxWithOrNull(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
        val latestKs = observedKeepsakes
            .filter { it.earnedAtEpochMs > 0L && CharacterStoryResolver.isStoryEligibleKeepsake(it) }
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
                nowMs = nowMs,
                professions = professions,
                attuneSnapshot = attuneSnapshot,
                attunePackage = attunePackage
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
    UNCERTAIN_MILESTONE,
    LEVEL_MILESTONE,
    GEAR_REPLACEMENT,
    LONG_SERVING_GEAR,
    SYNC_GEAR_BUNDLE,
    PROFESSION_MILESTONE,
    KEEPSAKE_EARNED,
    ATTUNEMENT_COMPLETED,
    MEMORY_PAGE
}

enum class KeepsakeHistoryOrigin {
    PRIOR_TO_FIRST_MEETING,
    WITNESSED,
    DISCOVERED_LATER_UNCERTAIN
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
    val isUncertainDate: Boolean = false,
    val maruNote: String? = null,
    val primaryMemoryId: String? = null,
    val groupedMemoryIds: List<String> = emptyList(),
    val primaryGearMemory: SketchbookMemoryRecord? = null,
    val groupedGearMemories: List<SketchbookMemoryRecord> = emptyList(),
    val linkedKeepsake: HearthKeepsakeRecord? = null,
    val professionName: String? = null,
    val attunementNames: List<String> = emptyList()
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

/**
 * Pure, deterministic chronological character biography builder derived strictly from verified
 * stored baselines, immutable Sketchbook memories, character-relevant Hearth keepsakes,
 * professions, and verified Attune progress.
 *
 * Guarantees:
 * - Curates meaningful character milestones while excluding routine vault/reagent scans,
 *   pairing notices, AH/market ticks, technical app habits, and trivial +1/+2 profession ticks
 *   (all underlying records remain intact in the full Sketchbook archive).
 * - Separates achievements demonstrably present at first meeting from witnessed progress and
 *   late-discovered milestones whose exact completion date is unknown.
 * - Keeps chapters and entries chronologically coherent without backwards date jumps.
 * - Groups closely-timed gear swaps into concise expandable sessions with every historical
 *   comparison preserved.
 * - Deduplicates duplicate syncs and re-imports deterministically.
 */
object CharacterStoryResolver {

    private const val SYNC_GROUP_WINDOW_MS: Long = 120_000L // 2 minutes
    private const val BASELINE_GRACE_WINDOW_MS: Long = 24L * 60L * 60L * 1000L // 24 hours
    private const val MIN_MEANINGFUL_PROF_GAIN: Int = 10
    private const val MIN_STEADY_PROF_SESSIONS: Int = 3
    private const val MIN_STEADY_PROF_GAIN: Int = 5
    private val SIGNIFICANT_LEVELS = setOf(10, 20, 30, 40, 50, 55, 60)
    private val PROFESSION_TIER_THRESHOLDS = listOf(75, 150, 225, 300)
    private val SECONDARY_PROFESSIONS = setOf("Cooking", "Fishing", "First Aid")

    /**
     * Story biography memory filter: retains leveling, gear, and profession events while excluding
     * routine vault/reagent scans (`BANK_INSIGHT`) and companion pairing logs (`FRIEND_PAIRED`).
     * Excluded memories remain untouched in the full Sketchbook archive ("All pages").
     */
    fun isStoryEligibleMemory(mem: SketchbookMemoryRecord): Boolean = when (mem.kind) {
        SketchbookMemoryKind.GEAR_CHANGE,
        SketchbookMemoryKind.LEVEL_UP,
        SketchbookMemoryKind.PROFESSION_MILESTONE,
        SketchbookMemoryKind.PROFESSION_GAIN -> true
        SketchbookMemoryKind.BANK_INSIGHT,
        SketchbookMemoryKind.FRIEND_PAIRED -> false
    }

    /**
     * Story biography keepsake filter: retains character-defining level, epic gear, and profession
     * tier/mastery relics while excluding technical app syncs/streaks (`HABITS_SYNCS`), market/AH
     * observations (`ECONOMY_AH`), recipe scan counts, and craft-margin verdicts.
     */
    fun isStoryEligibleKeepsake(ks: HearthKeepsakeRecord): Boolean {
        if (ks.isSharedHearthOwner) return false
        return when (ks.kind.category) {
            HearthKeepsakeCategory.LEVEL_MILESTONES,
            HearthKeepsakeCategory.EPIC_GEAR -> true
            HearthKeepsakeCategory.PROFESSION_MASTERY ->
                ks.kind != HearthKeepsakeKind.CRAFT_TRACKER_FIRST &&
                    ks.kind != HearthKeepsakeKind.RECIPE_COLLECTOR_10
            HearthKeepsakeCategory.ECONOMY_AH,
            HearthKeepsakeCategory.HABITS_SYNCS -> false
        }
    }

    /**
     * Classifies a keepsake honestly against the character's earliest known meeting:
     * - [KeepsakeHistoryOrigin.WITNESSED]: directly observed crossing the milestone.
     * - [KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING]: demonstrably already earned when Maru first
     *   met the character (e.g., level 10–50 when first met at level 52).
     * - [KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN]: recorded as a baseline sighting later
     *   for a threshold above the character's first-met level/skill (e.g., level 55 noted on Dec 10
     *   for a character first met at level 52 on Dec 9), so its exact completion date is unknown.
     */
    fun classifyKeepsakeHistory(
        ks: HearthKeepsakeRecord,
        firstMetLevel: Int?,
        firstMetEpochMs: Long?,
        baseline: CharacterHearthBaseline?
    ): KeepsakeHistoryOrigin {
        if (!ks.isBaselineSighting) return KeepsakeHistoryOrigin.WITNESSED

        val levelThreshold = levelThresholdForKeepsake(ks.kind)
        if (levelThreshold != null) {
            return if (firstMetLevel != null && levelThreshold > firstMetLevel) {
                KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN
            } else {
                KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
            }
        }

        if (ks.kind.category == HearthKeepsakeCategory.PROFESSION_MASTERY) {
            val firstSkills = baseline?.firstSeenProfessionSkills.orEmpty()
            if (firstSkills.isNotEmpty()) {
                val metAtFirstSight = when (ks.kind) {
                    HearthKeepsakeKind.PROF_SKILL_150 -> firstSkills.values.any { it >= 150 }
                    HearthKeepsakeKind.PROF_SKILL_225 -> firstSkills.values.any { it >= 225 }
                    HearthKeepsakeKind.PROF_DUAL_300 -> firstSkills.count { (name, sk) ->
                        name !in SECONDARY_PROFESSIONS && sk >= 300
                    } >= 2
                    else -> {
                        val targetProf = ks.professionName ?: ks.kind.professionCanonicalName
                        if (targetProf != null) {
                            firstSkills.entries
                                .firstOrNull { it.key.equals(targetProf, ignoreCase = true) }
                                ?.let { it.value >= 300 }
                        } else {
                            null
                        }
                    }
                }
                if (metAtFirstSight != null) {
                    return if (metAtFirstSight) {
                        KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
                    } else {
                        KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN
                    }
                }
            }
            if (firstMetEpochMs != null && ks.earnedAtEpochMs > firstMetEpochMs + BASELINE_GRACE_WINDOW_MS) {
                return KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN
            }
            return KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
        }

        if (ks.kind == HearthKeepsakeKind.EPIC_GEAR_TOME) {
            if (firstMetEpochMs != null && ks.earnedAtEpochMs > firstMetEpochMs + BASELINE_GRACE_WINDOW_MS) {
                return KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN
            }
            return KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
        }

        return KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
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

        val rawScopedMemories = deduplicateMemories(
            if (isIndividual && activeCharacter != null) {
                memories.filter {
                    it.characterId == activeCharacter.id ||
                        (it.characterKey.isNotBlank() && it.characterKey == heroKey)
                }
            } else {
                memories
            }
        )
        // Curate Story strictly to character biography memories (routine vault/pairing stay in All pages)
        val scopedMemories = rawScopedMemories.filter(::isStoryEligibleMemory)

        val scopedKeepsakes = deduplicateKeepsakes(
            if (isIndividual && activeCharacter != null) {
                keepsakes.filter { it.characterId == activeCharacter.id }
            } else {
                keepsakes
            }
        ).filter(::isStoryEligibleKeepsake)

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
        val firstMetLevelByCharId = mutableMapOf<String, Int>()
        val firstMetEpochByCharId = mutableMapOf<String, Long>()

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

        // 1. "When we first met" — earliest verified meeting + demonstrably prior achievements ONLY
        if (isIndividual && activeCharacter != null) {
            val shortName = activeCharacter.name.trim().ifBlank { "Hero" }
            val startLevel = buildList {
                baselineForHero?.firstSeenLevel?.takeIf { it > 0 }?.let(::add)
                levelMemsByChar[activeCharacter.id].orEmpty().mapNotNull { it.oldLevel?.takeIf { lv -> lv > 0 } }.minOrNull()?.let(::add)
                campfireForHero?.previous?.level?.takeIf { it > 0 }?.let(::add)
            }.minOrNull()?.coerceAtMost(activeCharacter.level) ?: activeCharacter.level

            val firstTs = buildList {
                baselineForHero?.firstSeenEpochMs?.takeIf { it > 0L }?.let(::add)
                rawScopedMemories.mapNotNull { it.observedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
                scopedKeepsakes.mapNotNull { it.earnedAtEpochMs.takeIf { ts -> ts > 0L } }.minOrNull()?.let(::add)
                campfireForHero?.observed?.takeIf { it > 0L }?.let(::add)
                savedArmoryForHero?.lastSuccessfulImportMs?.takeIf { it > 0L }?.let(::add)
            }.minOrNull()

            firstMetLevelByCharId[activeCharacter.id] = startLevel
            if (firstTs != null) {
                firstMetEpochByCharId[activeCharacter.id] = firstTs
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
                        title = "First met $shortName at level $startLevel",
                        subtitle = specLabel,
                        characterId = activeCharacter.id,
                        characterName = activeCharacter.name,
                        wowClass = activeCharacter.wowClass,
                        isMemorableHighlight = true,
                        maruNote = when {
                            startLevel >= 60 -> "Already seasoned at sixty when you pulled up a stool."
                            startLevel >= 40 -> "Already had some road under those boots when we met."
                            else -> "Opened a fresh page for $shortName."
                        }
                    )
                )

                val demonstrablyPrior = scopedKeepsakes.filter { ks ->
                    classifyKeepsakeHistory(ks, startLevel, firstTs, baselineForHero) ==
                        KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
                }
                if (demonstrablyPrior.isNotEmpty()) {
                    val priorSummary = summarizePriorKeepsakes(demonstrablyPrior)
                    addEntry(
                        CharacterStoryEntry(
                            id = "story_prior_${activeCharacter.id}",
                            chapter = CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
                            kind = CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS,
                            observedAtEpochMs = firstTs,
                            dateLabel = "Noted ${HearthCompanion.formatHearthShortDate(firstTs)}",
                            title = "Already achieved before we met",
                            subtitle = priorSummary,
                            characterId = activeCharacter.id,
                            characterName = activeCharacter.name,
                            wowClass = activeCharacter.wowClass,
                            isMemorableHighlight = false,
                            isPriorToFirstMeeting = true,
                            linkedKeepsake = demonstrablyPrior.maxByOrNull { levelThresholdForKeepsake(it.kind) ?: it.observedValue ?: 0 }
                        )
                    )
                }
            }
        } else {
            // All characters mode: list each character's earliest meeting cleanly
            val earliestCharIds = buildSet {
                baselines.values.forEach { if (it.characterId.isNotBlank()) add(it.characterId) }
                rawScopedMemories.forEach { if (it.characterId.isNotBlank()) add(it.characterId) }
                scopedKeepsakes.forEach { if (it.characterId.isNotBlank()) add(it.characterId) }
            }
            earliestCharIds.forEach { cid ->
                val base = baselinesByCharId[cid]
                val firstMem = rawScopedMemories.filter { it.characterId == cid }.minByOrNull { it.observedAtEpochMs }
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
                val startLv = listOfNotNull(
                    base?.firstSeenLevel?.takeIf { it > 0 },
                    levelMemsByChar[cid].orEmpty().mapNotNull { it.oldLevel?.takeIf { lv -> lv > 0 } }.minOrNull(),
                    firstKs?.observedValue?.takeIf { it in 1..60 && levelThresholdForKeepsake(firstKs.kind) != null }
                ).minOrNull()
                if (startLv != null) firstMetLevelByCharId[cid] = startLv
                firstMetEpochByCharId[cid] = firstTs
                val title = if (startLv != null) {
                    "First met $charName at level $startLv"
                } else {
                    "First met $charName"
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_first_met_$cid",
                        chapter = CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
                        kind = CharacterStoryMomentKind.FIRST_SNAPSHOT,
                        observedAtEpochMs = firstTs,
                        dateLabel = HearthCompanion.formatHearthDate(firstTs),
                        title = title,
                        subtitle = charClass?.displayName ?: "",
                        characterId = cid,
                        characterName = charName,
                        wowClass = charClass,
                        isMemorableHighlight = true
                    )
                )
            }
        }

        // Track keepsakes already merged onto witnessed level or profession memories
        val mergedKeepsakeIds = hashSetOf<String>()
        val keepsakeOriginById = scopedKeepsakes.associate { ks ->
            val cid = ks.characterId
            val base = baselinesByCharId[cid] ?: if (activeCharacter?.id == cid) baselineForHero else null
            ks.id to classifyKeepsakeHistory(
                ks = ks,
                firstMetLevel = firstMetLevelByCharId[cid],
                firstMetEpochMs = firstMetEpochByCharId[cid],
                baseline = base
            )
        }
        val nonPriorKeepsakes = scopedKeepsakes.filter {
            keepsakeOriginById[it.id] != KeepsakeHistoryOrigin.PRIOR_TO_FIRST_MEETING
        }

        // 2. Level-up memories (group same-sync non-milestone steps; merge matching level keepsakes)
        val levelMemories = scopedMemories
            .filter { it.kind == SketchbookMemoryKind.LEVEL_UP && (it.newLevel ?: 0) > (it.oldLevel ?: 0) }
            .sortedBy { it.observedAtEpochMs }
        val groupedLevelRuns = groupBySyncWindow(levelMemories) { a, b ->
            val aNew = a.newLevel ?: 0
            val bNew = b.newLevel ?: 0
            a.characterId == b.characterId &&
                !a.isMilestoneCrossing &&
                !b.isMilestoneCrossing &&
                aNew !in SIGNIFICANT_LEVELS &&
                bNew !in SIGNIFICANT_LEVELS &&
                chapterForStageLevel(aNew) == chapterForStageLevel(bNew)
        }
        groupedLevelRuns.forEach { run ->
            val firstMem = run.first()
            val lastMem = run.last()
            val oldLv = firstMem.oldLevel ?: return@forEach
            val newLv = lastMem.newLevel ?: return@forEach
            val isSignificant = run.any { it.isMilestoneCrossing } || newLv in SIGNIFICANT_LEVELS
            val matchingKs = nonPriorKeepsakes.firstOrNull { ks ->
                val threshold = levelThresholdForKeepsake(ks.kind)
                ks.characterId == lastMem.characterId &&
                    threshold != null &&
                    oldLv < threshold &&
                    newLv >= threshold &&
                    ks.id !in mergedKeepsakeIds
            }
            if (matchingKs != null) mergedKeepsakeIds += matchingKs.id

            val shortName = firstWord(lastMem.characterName)
            val note = when {
                newLv == 60 -> "Sixty looked good on $shortName that day."
                newLv == 40 -> "I still remember that trip to level 40."
                newLv == 20 -> "Twenty looks cozy by the fire, $shortName. Worth a proper page."
                newLv == 10 || newLv == 30 -> "Level $newLv earned its own page for $shortName."
                else -> null
            }
            addEntry(
                CharacterStoryEntry(
                    id = "story_mem_${lastMem.id}",
                    chapter = chapterForStageLevel(newLv),
                    kind = if (isSignificant) CharacterStoryMomentKind.LEVEL_MILESTONE else CharacterStoryMomentKind.MEMORY_PAGE,
                    observedAtEpochMs = lastMem.observedAtEpochMs,
                    dateLabel = HearthCompanion.formatHearthDate(lastMem.observedAtEpochMs),
                    title = if (isSignificant) "Reached level $newLv" else "Climbed from $oldLv to $newLv",
                    subtitle = matchingKs?.let { "Level $oldLv → $newLv · ${it.title}." }
                        ?: "Level $oldLv → $newLv.",
                    characterId = lastMem.characterId,
                    characterName = lastMem.characterName,
                    wowClass = lastMem.wowClass,
                    isMemorableHighlight = isSignificant,
                    maruNote = note,
                    primaryMemoryId = lastMem.id,
                    groupedMemoryIds = run.map { it.id },
                    linkedKeepsake = matchingKs
                )
            )
        }

        // 3. Profession memories — interleave chronologically in active stage chapter;
        //    keep genuine milestones/mastery & meaningful cumulative runs, omit trivial ticks (e.g. Fishing 266 -> 267).
        val profMemoriesByCharAndName = scopedMemories
            .filter { it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN }
            .sortedBy { it.observedAtEpochMs }
            .groupBy { mem ->
                val canonical = GuildPlanning.canonicalProfessionName(mem.professionName.orEmpty())
                    .ifBlank { mem.professionName?.trim().orEmpty().ifBlank { "Profession" } }
                mem.characterId to canonical
            }

        profMemoriesByCharAndName.forEach { (keyPair, list) ->
            val (_, prof) = keyPair
            val minorBuffer = mutableListOf<SketchbookMemoryRecord>()
            var minorBufferChapter: CharacterStoryChapterKind? = null

            fun flushMinorBuffer() {
                if (minorBuffer.isEmpty()) return
                val first = minorBuffer.first()
                val last = minorBuffer.last()
                val startSkill = first.oldSkill
                val endSkill = last.newSkill
                val totalGain = if (startSkill != null && endSkill != null) {
                    (endSkill - startSkill).coerceAtLeast(0)
                } else {
                    0
                }
                val isMeaningful = totalGain >= MIN_MEANINGFUL_PROF_GAIN ||
                    (minorBuffer.size >= MIN_STEADY_PROF_SESSIONS && totalGain >= MIN_STEADY_PROF_GAIN)
                if (isMeaningful) {
                    val chapter = minorBufferChapter
                        ?: chapterForStageLevel(inferredStageLevelAt(last.characterId, last.observedAtEpochMs))
                    val title = if (startSkill != null && endSkill != null) {
                        "$prof $startSkill → $endSkill"
                    } else {
                        "Steady work in $prof"
                    }
                    val subtitle = if (minorBuffer.size > 1) {
                        "Up $totalGain points across ${minorBuffer.size} sessions."
                    } else {
                        "Up $totalGain points."
                    }
                    addEntry(
                        CharacterStoryEntry(
                            id = "story_prof_run_${last.id}",
                            chapter = chapter,
                            kind = CharacterStoryMomentKind.PROFESSION_MILESTONE,
                            observedAtEpochMs = last.observedAtEpochMs,
                            dateLabel = HearthCompanion.formatHearthDate(last.observedAtEpochMs),
                            title = title,
                            subtitle = subtitle,
                            characterId = last.characterId,
                            characterName = last.characterName,
                            wowClass = last.wowClass,
                            isMemorableHighlight = totalGain >= 25,
                            primaryMemoryId = last.id,
                            groupedMemoryIds = minorBuffer.map { it.id },
                            professionName = prof
                        )
                    )
                }
                minorBuffer.clear()
                minorBufferChapter = null
            }

            list.forEach { mem ->
                val oldSkill = mem.oldSkill
                val newSkill = mem.newSkill
                val crossedTier = oldSkill != null && newSkill != null &&
                    PROFESSION_TIER_THRESHOLDS.any { tier -> oldSkill < tier && newSkill >= tier }
                val isMastery = (newSkill ?: 0) >= 300
                val isMilestone = isMastery || mem.isMilestoneCrossing || crossedTier
                val stageChapter = chapterForStageLevel(inferredStageLevelAt(mem.characterId, mem.observedAtEpochMs))

                if (isMilestone) {
                    flushMinorBuffer()
                    val matchingKs = if (isMastery) {
                        nonPriorKeepsakes.firstOrNull { ks ->
                            ks.characterId == mem.characterId &&
                                ks.kind.name.endsWith("_300") &&
                                (ks.professionName ?: ks.kind.professionCanonicalName).equals(prof, ignoreCase = true) &&
                                ks.id !in mergedKeepsakeIds
                        }
                    } else {
                        null
                    }
                    if (matchingKs != null) mergedKeepsakeIds += matchingKs.id

                    val shortName = firstWord(mem.characterName)
                    val title = when {
                        isMastery -> "Mastered $prof (300)"
                        newSkill != null -> "$prof reached $newSkill"
                        else -> mem.headline.ifBlank { "$prof milestone" }
                    }
                    val subtitle = when {
                        oldSkill != null && newSkill != null && matchingKs != null ->
                            "$prof $oldSkill → $newSkill · ${matchingKs.title}."
                        oldSkill != null && newSkill != null ->
                            "$prof $oldSkill → $newSkill."
                        else -> mem.caption.ifBlank { prof }
                    }
                    addEntry(
                        CharacterStoryEntry(
                            id = "story_mem_${mem.id}",
                            chapter = stageChapter,
                            kind = CharacterStoryMomentKind.PROFESSION_MILESTONE,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            dateLabel = HearthCompanion.formatHearthDate(mem.observedAtEpochMs),
                            title = title,
                            subtitle = subtitle,
                            characterId = mem.characterId,
                            characterName = mem.characterName,
                            wowClass = mem.wowClass,
                            isMemorableHighlight = true,
                            maruNote = if (isMastery) "I still remember when $shortName mastered $prof." else null,
                            primaryMemoryId = mem.id,
                            groupedMemoryIds = listOf(mem.id),
                            linkedKeepsake = matchingKs,
                            professionName = prof
                        )
                    )
                } else {
                    if (minorBufferChapter != null && minorBufferChapter != stageChapter) {
                        flushMinorBuffer()
                    }
                    minorBufferChapter = stageChapter
                    minorBuffer += mem
                }
            }
            flushMinorBuffer()
        }

        // 4. Equipment replacements (grouped when from the same sync; concise non-repetitive copy!)
        val memoriesByChar = scopedMemories.groupBy { it.characterId }
        val gearMemories = scopedMemories
            .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.incomingItem != null }
            .sortedBy { it.observedAtEpochMs }
        val wandCountByChar = mutableMapOf<String, Int>()
        val gearGroups = groupBySyncWindow(gearMemories) { a, b -> a.characterId == b.characterId }

        gearGroups.forEach { group ->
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
                    "Equipped in ${incoming.slot.label}"
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_mem_${anchor.id}",
                        chapter = chapter,
                        kind = if (isLongServing) CharacterStoryMomentKind.LONG_SERVING_GEAR else CharacterStoryMomentKind.GEAR_REPLACEMENT,
                        observedAtEpochMs = anchor.observedAtEpochMs,
                        dateLabel = HearthCompanion.formatHearthDate(anchor.observedAtEpochMs),
                        title = if (isLongServing && outgoingName != null) {
                            "Retired $outgoingName for $incomingName"
                        } else {
                            "Equipped $incomingName"
                        },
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
                val orderedGroup = group.sortedWith(
                    compareByDescending<SketchbookMemoryRecord> { it.id == anchor.id }
                        .thenByDescending { it.scoreDeltaPoints ?: Double.NEGATIVE_INFINITY }
                        .thenBy { it.observedAtEpochMs }
                )
                val previewNames = orderedGroup.take(2).mapNotNull { m ->
                    m.incomingItem?.let { ItemDisplayResolver.displayName(it, marketItems).ifBlank { it.name } }
                }
                val extraCount = (orderedGroup.size - previewNames.size).coerceAtLeast(0)
                val previewSubtitle = if (extraCount > 0) {
                    "${previewNames.joinToString(", ")} +$extraCount more"
                } else {
                    previewNames.joinToString(" & ")
                }
                val bundleHeading = when (orderedGroup.size) {
                    2 -> "Two pieces swapped"
                    3 -> "Three pieces swapped"
                    else -> "Fresh kit across ${orderedGroup.size} slots"
                }
                val bundleNote = maruNote ?: if (orderedGroup.size >= 4) {
                    "Hard to keep my pencil up when half the outfit changes at once."
                } else {
                    null
                }
                addEntry(
                    CharacterStoryEntry(
                        id = "story_sync_gear_${anchor.id}",
                        chapter = chapter,
                        kind = CharacterStoryMomentKind.SYNC_GEAR_BUNDLE,
                        observedAtEpochMs = anchor.observedAtEpochMs,
                        dateLabel = HearthCompanion.formatHearthDate(anchor.observedAtEpochMs),
                        title = bundleHeading,
                        subtitle = previewSubtitle,
                        characterId = anchor.characterId,
                        characterName = anchor.characterName,
                        wowClass = anchor.wowClass,
                        isMemorableHighlight = true,
                        maruNote = bundleNote,
                        primaryMemoryId = anchor.id,
                        groupedMemoryIds = orderedGroup.map { it.id },
                        primaryGearMemory = anchor,
                        groupedGearMemories = orderedGroup
                    )
                )
            }
        }

        // 5. Remaining character-relevant keepsakes:
        //    - WITNESSED (not already merged onto a level/profession memory)
        //    - DISCOVERED_LATER_UNCERTAIN (late baseline sightings whose exact achievement date is unknown)
        nonPriorKeepsakes
            .filter { it.id !in mergedKeepsakeIds }
            .forEach { ks ->
                val origin = keepsakeOriginById[ks.id] ?: KeepsakeHistoryOrigin.WITNESSED
                val chapter = chapterForKeepsakeChronological(ks) { cid, ts -> inferredStageLevelAt(cid, ts) }
                if (origin == KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN) {
                    val levelThreshold = levelThresholdForKeepsake(ks.kind)
                    val title: String
                    val subtitle: String
                    when {
                        levelThreshold != null -> {
                            title = "Passed level $levelThreshold"
                            val seenLv = ks.observedValue
                            subtitle = if (seenLv != null && seenLv > levelThreshold) {
                                "First spotted at level $seenLv—missed the ding itself."
                            } else {
                                "First spotted at level $levelThreshold—missed the exact moment."
                            }
                        }
                        ks.kind.category == HearthKeepsakeCategory.PROFESSION_MASTERY -> {
                            val prof = ks.professionName ?: ks.kind.professionCanonicalName ?: "Profession"
                            val skill = ks.observedValue
                            title = when (ks.kind) {
                                HearthKeepsakeKind.PROF_SKILL_150 -> "$prof passed 150"
                                HearthKeepsakeKind.PROF_SKILL_225 -> "$prof passed 225"
                                HearthKeepsakeKind.PROF_DUAL_300 -> "Two professions at 300"
                                else -> "$prof at 300"
                            }
                            subtitle = if (skill != null) {
                                "Spotted at $prof $skill/300—missed the exact craft."
                            } else {
                                "Spotted already completed—missed the exact craft."
                            }
                        }
                        ks.kind == HearthKeepsakeKind.EPIC_GEAR_TOME -> {
                            title = "Wearing Epic gear"
                            subtitle = "Spotted in purple gear—missed the exact swap."
                        }
                        else -> {
                            title = ks.title
                            subtitle = "Noted later—exact date unknown."
                        }
                    }
                    addEntry(
                        CharacterStoryEntry(
                            id = "story_ks_${ks.id}",
                            chapter = chapter,
                            kind = CharacterStoryMomentKind.UNCERTAIN_MILESTONE,
                            observedAtEpochMs = ks.earnedAtEpochMs,
                            dateLabel = "Noted ${HearthCompanion.formatHearthShortDate(ks.earnedAtEpochMs)}",
                            title = title,
                            subtitle = subtitle,
                            characterId = ks.characterId.takeIf { it.isNotBlank() },
                            characterName = ks.characterName.takeIf { it.isNotBlank() },
                            isMemorableHighlight = false,
                            isPriorToFirstMeeting = false,
                            isUncertainDate = true,
                            linkedKeepsake = ks,
                            professionName = ks.professionName ?: ks.kind.professionCanonicalName
                        )
                    )
                } else {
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
                            characterId = ks.characterId.takeIf { it.isNotBlank() },
                            characterName = ks.characterName.takeIf { it.isNotBlank() },
                            isMemorableHighlight = true,
                            linkedKeepsake = ks,
                            professionName = ks.professionName ?: ks.kind.professionCanonicalName
                        )
                    )
                }
            }

        // 6. Verified Attunement completions (strictly matched via AttuneCampfirePlanner; never invent raid dates!)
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
                    "Noted via Attune · ${HearthCompanion.formatHearthShortDate(observedTs)}"
                } else {
                    "Noted via Attune"
                }
                val chapter = if (activeCharacter.level >= 60) {
                    CharacterStoryChapterKind.BEYOND_SIXTY
                } else {
                    CharacterStoryChapterKind.THE_ROAD_TO_SIXTY
                }
                val subtitle = if (names.isNotEmpty()) {
                    names.joinToString(" · ")
                } else {
                    "${completedIds.size} ${if (completedIds.size == 1) "attunement" else "attunements"} complete."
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

        // Assemble non-empty chapters in chronological order.
        // If a progression stage consists solely of profession moments (e.g., a character focused on crafting),
        // present that chapter naturally as "Learning a trade" without breaking chronological order.
        val shortHeroName = activeCharacter?.name?.trim()?.ifBlank { "Hero" } ?: "Your Hearth"
        val stageOrder = listOf(
            CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
            CharacterStoryChapterKind.FINDING_YOUR_FOOTING,
            CharacterStoryChapterKind.THE_ROAD_TO_SIXTY,
            CharacterStoryChapterKind.BEYOND_SIXTY
        )
        val rawChapters = mutableListOf<Pair<CharacterStoryChapterKind, List<CharacterStoryEntry>>>()
        for (stageKind in stageOrder) {
            val rawEntries = entriesByChapter[stageKind] ?: continue
            if (rawEntries.isEmpty()) continue
            val sortedEntries = rawEntries.sortedWith(
                compareBy<CharacterStoryEntry> { it.observedAtEpochMs }
                    .thenBy { it.kind.ordinal }
                    .thenBy { it.id }
            )
            val isPureProfessionStage = stageKind != CharacterStoryChapterKind.WHEN_WE_FIRST_MET &&
                sortedEntries.all { entry ->
                    entry.kind == CharacterStoryMomentKind.PROFESSION_MILESTONE ||
                        entry.linkedKeepsake?.kind?.category == HearthKeepsakeCategory.PROFESSION_MASTERY
                }
            val effectiveKind = if (isPureProfessionStage) {
                CharacterStoryChapterKind.LEARNING_A_TRADE
            } else {
                stageKind
            }
            if (effectiveKind == CharacterStoryChapterKind.LEARNING_A_TRADE &&
                rawChapters.lastOrNull()?.first == CharacterStoryChapterKind.LEARNING_A_TRADE
            ) {
                val prev = rawChapters.removeAt(rawChapters.lastIndex)
                val merged = (prev.second + sortedEntries)
                    .map { it.copy(chapter = CharacterStoryChapterKind.LEARNING_A_TRADE) }
                    .sortedWith(compareBy<CharacterStoryEntry> { it.observedAtEpochMs }.thenBy { it.kind.ordinal }.thenBy { it.id })
                rawChapters += CharacterStoryChapterKind.LEARNING_A_TRADE to merged
            } else if (effectiveKind == CharacterStoryChapterKind.LEARNING_A_TRADE &&
                rawChapters.any { it.first == CharacterStoryChapterKind.LEARNING_A_TRADE }
            ) {
                // Keep stageKind to avoid duplicate chapter keys while preserving strict chronology
                rawChapters += stageKind to sortedEntries
            } else {
                val relabeled = if (effectiveKind != stageKind) {
                    sortedEntries.map { it.copy(chapter = effectiveKind) }
                } else {
                    sortedEntries
                }
                rawChapters += effectiveKind to relabeled
            }
        }

        val chapters = rawChapters.map { (kind, sortedEntries) ->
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
                "Blank pages by the fire. Maru will fill them in as your travels unfold."
            isIndividual && activeCharacter != null && activeCharacter.level >= 60 ->
                "From our first page together to life at sixty."
            isIndividual && activeCharacter != null && activeCharacter.level <= 30 ->
                "Every early step earns its ink—here is ${activeCharacter.name}'s story so far."
            isIndividual && activeCharacter != null ->
                "${activeCharacter.name}'s road so far, sketched page by page."
            else ->
                "Pages from everyone around the hearth, kept in order."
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

    private fun chapterForKeepsakeChronological(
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
            "${priorKeepsakes.size} milestones already in hand."
        }
    }

    private fun chapterSubtitle(
        kind: CharacterStoryChapterKind,
        entries: List<CharacterStoryEntry>,
        isIndividual: Boolean,
        shortHeroName: String
    ): String = when (kind) {
        CharacterStoryChapterKind.WHEN_WE_FIRST_MET ->
            if (isIndividual) "Where $shortHeroName's pages opened"
            else "When each hero pulled up a stool"
        CharacterStoryChapterKind.FINDING_YOUR_FOOTING ->
            "Early steps, new kit, and first milestones"
        CharacterStoryChapterKind.LEARNING_A_TRADE ->
            "Steady hours at the craft bench"
        CharacterStoryChapterKind.THE_ROAD_TO_SIXTY ->
            "Tougher roads and the climb toward sixty"
        CharacterStoryChapterKind.BEYOND_SIXTY ->
            "Life at sixty, relics, and raid readiness"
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
                if (entries.size < 2) null
                else if (hero.wowClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)) {
                    "Early pages always smell like fresh parchment and wand sparks."
                } else {
                    "Always glad I kept $shortName's early sketches."
                }
            CharacterStoryChapterKind.LEARNING_A_TRADE ->
                if (entries.any { it.title.startsWith("Mastered") }) {
                    "Three hundred on the bench leaves a neat mark in the book."
                } else if (entries.size >= 2) {
                    "Steady work at the craft bench shows up in the margins."
                } else {
                    null
                }
            CharacterStoryChapterKind.THE_ROAD_TO_SIXTY ->
                if (hero.level in 55..59) {
                    "Almost sixty, $shortName. I'm sharpening a pencil for the big page."
                } else if (entries.size >= 2) {
                    "This stretch always fills the thickest pages."
                } else {
                    null
                }
            CharacterStoryChapterKind.BEYOND_SIXTY ->
                "Sixty suits $shortName—plenty of room left in the book."
        }
    }

    private fun firstWord(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "Hero" } }
}
