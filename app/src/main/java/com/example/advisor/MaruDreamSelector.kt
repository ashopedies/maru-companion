package com.example.advisor

import com.example.data.CampfireMemory
import com.example.data.NonMilestoneUtilityItems
import com.example.data.SketchbookMemoryKind
import com.example.data.gearScoreFor
import com.example.data.matchingScoreProfile
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearComparisonVerdict
import com.example.domain.GearScore
import com.example.domain.GearUpgradeBrowser
import com.example.domain.ItemAcquireType
import com.example.ui.MaruUiState

/**
 * Local, deterministic selector for Maru's sleeping dreams.
 *
 * Loot dreams:
 * - Uses existing upgrade logic ([GearUpgradeBrowser.buildDungeonCatalogEntries] + [GearUpgradeBrowser.assessOffer])
 *   and local catalog/drop data.
 * - Real dungeon drops ONLY ([ItemAcquireType.DUNGEON], non-quest, non-world-drop, non-raid, non-AH).
 * - Usable now or within [MAX_SOON_LEVELS] (2) levels.
 * - Genuine positive upgrade for the active character's class, spec, and current gear.
 * - Excludes items recently dreamed within the multi-day cooldown ([LOOT_DREAM_COOLDOWN_MS]).
 * - If nothing qualifies, returns null so the caller falls back to a normal dream.
 *
 * Verified memory snippet:
 * - Strictly scoped to the active character's own Sketchbook / keepsake / long-serving gear records.
 * - Never reads Guild Chronicle, guild rosters, or guildmate names.
 * - Skips temporary utility swaps ([NonMilestoneUtilityItems]).
 */
object MaruDreamSelector {

    const val MAX_SOON_LEVELS = 2
    const val LOOT_DREAM_COOLDOWN_MS: Long = 5L * 24L * 60L * 60L * 1000L
    private const val TOP_CANDIDATE_POOL = 4

    fun selectLootCandidate(
        uiState: MaruUiState,
        recentlyDreamedItemIds: Set<Int> = emptySet(),
        selectionSeed: Long = 0L,
        catalog: List<CatalogItem> = ForeverCatalog.gearCatalog
    ): MaruDreamLootSuggestion? {
        val hero = uiState.activeCharacter ?: return null
        val saved = matchingScoreProfile(hero, uiState.savedArmoryProfile)
        val scorer = gearScoreFor(
            character = hero,
            config = uiState.simConfig,
            saved = saved,
            intent = uiState.activePlayIntent,
            poisePackage = uiState.poisePackage,
            poiseSelection = uiState.activePoiseSelection
        )
        return selectLootCandidate(
            character = hero,
            scorer = scorer,
            currentHit = saved?.reportedStats?.hitPct,
            playIntent = uiState.activePlayIntent,
            recentlyDreamedItemIds = recentlyDreamedItemIds,
            selectionSeed = selectionSeed,
            catalog = catalog
        )
    }

    internal fun selectLootCandidate(
        character: ForeverCharacter,
        scorer: GearScore,
        currentHit: Double? = null,
        playIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        recentlyDreamedItemIds: Set<Int> = emptySet(),
        selectionSeed: Long = 0L,
        catalog: List<CatalogItem> = ForeverCatalog.gearCatalog
    ): MaruDreamLootSuggestion? {
        val eligible = findEligibleLootCandidates(
            character = character,
            scorer = scorer,
            currentHit = currentHit,
            playIntent = playIntent,
            recentlyDreamedItemIds = recentlyDreamedItemIds,
            catalog = catalog
        )
        if (eligible.isEmpty()) return null
        val pool = eligible.take(TOP_CANDIDATE_POOL)
        val index = ((selectionSeed % pool.size) + pool.size).toInt() % pool.size
        return pool[index]
    }

    internal fun findEligibleLootCandidates(
        character: ForeverCharacter,
        scorer: GearScore,
        currentHit: Double? = null,
        playIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        recentlyDreamedItemIds: Set<Int> = emptySet(),
        catalog: List<CatalogItem> = ForeverCatalog.gearCatalog
    ): List<MaruDreamLootSuggestion> {
        val equippedBySlot = character.equippedItems.associateBy { it.slot }
        val rawEntries = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = character,
            scorer = scorer,
            currentHit = currentHit,
            maxSoonLevels = MAX_SOON_LEVELS,
            excludeItemIds = recentlyDreamedItemIds,
            catalog = catalog
        )

        return rawEntries
            .asSequence()
            .filter { entry ->
                val item = entry.offer.item
                item.acquireType == ItemAcquireType.DUNGEON &&
                    !item.outdoorQuest &&
                    !item.dungeonQuest &&
                    item.requiredLevel <= character.level + MAX_SOON_LEVELS &&
                    isRealDungeonLocation(item.sourceLocation) &&
                    GearUpgradeBrowser.isPositiveUpgrade(entry.displayedDelta, entry.gainPercent)
            }
            .mapNotNull { entry ->
                val item = entry.offer.item
                val assessment = GearUpgradeBrowser.assessOffer(
                    offer = entry.offer,
                    scorer = scorer,
                    equipped = equippedBySlot[item.slot],
                    currentHit = currentHit,
                    equippedBySlot = equippedBySlot,
                    character = character,
                    playIntent = playIntent
                )
                val isQualifyingVerdict = assessment.canTrustScore && (
                    assessment.verdict == GearComparisonVerdict.UPGRADE ||
                        assessment.verdict == GearComparisonVerdict.SMALL_GAIN
                    )
                if (!isQualifyingVerdict) return@mapNotNull null

                val dropMeta = entry.dropMeta ?: GearUpgradeBrowser.resolveDropMeta(item)
                val dungeonName = dropMeta?.location?.trim()?.takeIf { isRealDungeonLocation(it) }
                    ?: item.sourceLocation.trim()
                if (!isRealDungeonLocation(dungeonName)) return@mapNotNull null

                val bossName = dropMeta?.bossOrQuest?.trim().orEmpty()
                    .ifBlank { item.bossOrQuestName.trim() }
                val isClassicEstimate = dropMeta?.isForeverVerified != true

                entry to MaruDreamLootSuggestion(
                    offer = entry.offer,
                    itemId = item.itemId,
                    itemName = item.name.trim(),
                    dungeonName = dungeonName,
                    bossName = bossName,
                    isClassicEstimate = isClassicEstimate
                )
            }
            .sortedWith(
                compareByDescending<Pair<com.example.domain.GearBrowserEntry, MaruDreamLootSuggestion>> {
                    it.first.displayedDelta
                }
                    .thenByDescending { it.first.gainPercent }
                    .thenBy { it.second.itemId }
            )
            .map { it.second }
            .toList()
    }

    /**
     * Picks one short verified memory for the active character only (never guild events or guildmate names).
     * Returns null when the active character has no personal memory worth twisting into a dream.
     */
    fun extractActiveCharacterMemorySnippet(
        uiState: MaruUiState,
        selectionSeed: Long = 0L
    ): String? {
        val hero = uiState.activeCharacter ?: return null
        val heroKey = CampfireMemory.key(hero)
        val candidates = mutableListOf<String>()

        uiState.sketchbookMemories
            .asSequence()
            .filter { it.characterId == hero.id }
            .filterNot { NonMilestoneUtilityItems.isUtilitySwap(it) }
            .filter { it.kind != SketchbookMemoryKind.FRIEND_PAIRED }
            .sortedByDescending { it.observedAtEpochMs }
            .take(5)
            .forEach { mem ->
                val detail = when (mem.kind) {
                    SketchbookMemoryKind.GEAR_CHANGE -> {
                        val incoming = mem.incomingItem?.name?.trim().orEmpty()
                        val outgoing = mem.outgoingItem?.name?.trim().orEmpty()
                        when {
                            incoming.isNotBlank() && outgoing.isNotBlank() ->
                                "Swapped $outgoing for $incoming"
                            incoming.isNotBlank() ->
                                "Started wearing $incoming"
                            else -> mem.headline.trim()
                        }
                    }
                    SketchbookMemoryKind.LEVEL_UP ->
                        mem.newLevel?.let { "Reached level $it" } ?: mem.headline.trim()
                    SketchbookMemoryKind.PROFESSION_MILESTONE,
                    SketchbookMemoryKind.PROFESSION_GAIN -> {
                        val prof = mem.professionName?.trim().orEmpty()
                        val skill = mem.newSkill
                        if (prof.isNotBlank() && skill != null) "$prof reached $skill" else mem.headline.trim()
                    }
                    SketchbookMemoryKind.BANK_INSIGHT ->
                        mem.headline.trim()
                    SketchbookMemoryKind.FRIEND_PAIRED ->
                        ""
                }
                if (detail.isNotBlank()) candidates.add(detail)
            }

        uiState.hearthKeepsakes.values
            .asSequence()
            .filter { it.characterId == hero.id && !it.isSharedHearthOwner }
            .sortedByDescending { it.earnedAtEpochMs }
            .take(3)
            .forEach { ks ->
                val title = ks.title.trim()
                if (title.isNotBlank()) candidates.add("Keepsake: $title")
            }

        val equippedItemIds = hero.equippedItems.mapTo(mutableSetOf()) { it.itemId }
        uiState.equipmentTenure.values
            .asSequence()
            .filter { it.characterKey == heroKey || it.characterId == hero.id }
            .filter { it.isSignificantRetirement || (it.isLongServingActive && it.itemId in equippedItemIds) }
            .filterNot { NonMilestoneUtilityItems.isUtilityItem(it.itemId, it.itemName) }
            .sortedByDescending { it.confirmedReplacedAtEpochMs ?: it.lastObservedEpochMs }
            .take(3)
            .forEach { rec ->
                val name = rec.itemName.trim()
                if (name.isNotBlank()) {
                    val line = if (rec.isSignificantRetirement) {
                        "Retired long-worn $name"
                    } else {
                        "Still wearing long-serving $name"
                    }
                    candidates.add(line)
                }
            }

        val distinct = candidates.distinct()
        if (distinct.isEmpty()) return null
        val index = ((selectionSeed % distinct.size) + distinct.size).toInt() % distinct.size
        return MaruDreamPrompt.sanitizeFragment(distinct[index], MaruDreamPrompt.MAX_MEMORY_SNIPPET_CHARS)
    }

    private fun isRealDungeonLocation(location: String): Boolean {
        val trimmed = location.trim()
        if (trimmed.isBlank()) return false
        val lower = trimmed.lowercase()
        if ("world drop" in lower || "auction" in lower || "crafted" in lower || "raid" in lower || "quest" in lower) {
            return false
        }
        return true
    }
}
