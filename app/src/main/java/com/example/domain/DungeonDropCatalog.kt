package com.example.domain

/** Dungeon and raid gear from the downloaded item database, before any scoring. */
internal class DungeonDropIndex(
    private val drops: List<Drop>,
    /** Items that only drop from creatures whose place the database doesn't know. */
    val unknownPlaceCount: Int,
    /** True when a loaded database names none of the new Forever dungeons as a source. */
    val isNewDungeonLootMissing: Boolean = false
) {
    /** One item with every creature and chest that drops it in the same [kind] of place. */
    class Drop(val details: UpgradeDbItemDetails, val kind: DropPlaceKind, val sources: List<ItemDropSource>)

    val size: Int get() = drops.size

    /** Builds the scorable items, with stats that suit [style]. */
    fun catalogItems(style: ScoringAttackStyle): List<CatalogItem> = drops.mapNotNull { drop ->
        val details = drop.details
        val stats = details.scoringStatsFor(style)
        val isWand = details.subclass.equals("Wand", ignoreCase = true)
        val isMissingSuffix = !isWand && !details.hasUnscoredEffects &&
            GearDataSafety.isMissingRandomSuffix(quality = if (details.rarity == ItemRarity.UNCOMMON) 2 else 3, stats = stats)
        if (isMissingSuffix) return@mapNotNull null

        val source = bestSource(details.itemId, drop.sources)
        val isWeapon = details.itemClass.equals("Weapon", ignoreCase = true)
        CatalogItem(
            itemId = details.itemId,
            name = details.name,
            slot = details.slot ?: return@mapNotNull null,
            itemLevel = details.itemLevel,
            requiredLevel = details.requiredLevel,
            rarity = details.rarity ?: return@mapNotNull null,
            acquireType = if (drop.kind == DropPlaceKind.RAID) ItemAcquireType.RAID else ItemAcquireType.DUNGEON,
            sourceLocation = DropPlaces.displayName(source.place.orEmpty()),
            bossOrQuestName = source.creatureName,
            suitableClasses = ClassEquipmentRules.classesForMask(details.classMask),
            // The database doesn't say when an item stops being useful, so only the score decides.
            expectedOutscaleLevel = Int.MAX_VALUE,
            stats = stats,
            weaponType = if (isWeapon || details.inventoryType in OFF_HAND_ARMOR_TYPES) {
                WeaponType.fromSubclass(details.subclass, details.inventoryType)
            } else {
                null
            },
            armorType = if (isWeapon) null else ArmorType.fromSubclass(details.subclass),
            weaponSpeedSec = details.weaponSpeedSec,
            isTwoHanded = details.isTwoHanded,
            dropSource = source
        )
    }

    companion object {
        /** Shields and held off-hand items are armor rows that fill a weapon slot. */
        private val OFF_HAND_ARMOR_TYPES = setOf(14, 23)
        private val GEAR_RARITIES = setOf(ItemRarity.UNCOMMON, ItemRarity.RARE, ItemRarity.EPIC, ItemRarity.LEGENDARY)
        private val curatedItemIds: Set<Int> by lazy { ForeverCatalog.gearCatalog.mapTo(HashSet()) { it.itemId } }

        fun build(details: Collection<UpgradeDbItemDetails>): DungeonDropIndex {
            val summaries = details
                .filter { it.sourceSummary.isNotBlank() }
                .map { it to ItemSourceSummaryParser.parse(it.sourceSummary) }
            val placedSourceByCreature = summaries
                .flatMap { (_, summary) -> summary.drops }
                .filter { it.place != null }
                .groupBy { it.creatureName.lowercase() }
                .mapNotNull { (creature, sources) ->
                    sources.distinctBy { DropPlaces.displayName(it.place.orEmpty()).lowercase() }
                        .singleOrNull()
                        ?.let { creature to it }
                }
                .toMap()

            var unknownPlaceCount = 0
            val drops = summaries.mapNotNull { (item, summary) ->
                if (summary.isWorldDrop || (summary.drops.isEmpty() && summary.chests.isEmpty()) || !isSafeGear(item)) {
                    return@mapNotNull null
                }
                val creatures = summary.drops.map { source ->
                    val placed = if (source.place == null) placedSourceByCreature[source.creatureName.lowercase()] else null
                    if (placed == null) source else source.copy(place = placed.place, isRaid = placed.isRaid)
                }
                // A chest without a place stays unplaced: it is neither guessed nor counted as left out.
                val sourcesByKind = (creatures + summary.chests).groupBy { DropPlaces.kindOf(it) }
                val kind = listOf(DropPlaceKind.DUNGEON, DropPlaceKind.RAID).firstOrNull { it in sourcesByKind }
                if (kind == null) {
                    if (creatures.any { DropPlaces.kindOf(it) == DropPlaceKind.UNKNOWN }) unknownPlaceCount++
                    return@mapNotNull null
                }
                Drop(item, kind, sourcesByKind.getValue(kind))
            }
            val hasNewDungeonLoot = summaries.any { (_, summary) ->
                (summary.drops + summary.chests).any { source -> source.place?.let(DropPlaces::isNewDungeon) == true }
            }
            return DungeonDropIndex(drops, unknownPlaceCount, details.isNotEmpty() && !hasNewDungeonLoot)
        }

        private fun isSafeGear(item: UpgradeDbItemDetails): Boolean {
            if (item.itemId in curatedItemIds) return false
            if (item.slot == null || item.rarity !in GEAR_RARITIES) return false
            if (item.unreliableReason != null || !item.hasFixedStatText || item.isEstimatedRandomEnchant) return false
            // A type the class rules don't know can't be checked, so it is left out.
            return when {
                item.itemClass.equals("Weapon", ignoreCase = true) ->
                    WeaponType.fromSubclass(item.subclass, item.inventoryType) != null
                item.itemClass.equals("Armor", ignoreCase = true) -> ArmorType.fromSubclass(item.subclass) != null
                else -> false
            }
        }

        /** Recorded Forever drops win over Classic numbers, then the best chance wins. */
        private fun bestSource(itemId: Int, sources: List<ItemDropSource>): ItemDropSource {
            val recorded = MakeGoldEngine.lookupForeverDropRates(itemId)
                .filter { it.isForeverVerified && it.dropChancePct > 0.0 }
            return sources.map { source ->
                recorded.firstOrNull { it.sourceName.equals(source.creatureName, ignoreCase = true) }?.let {
                    source.copy(
                        dropPct = it.dropChancePct,
                        sampleKills = it.sampleKills.takeIf { kills -> kills > 0 },
                        isForeverVerified = true
                    )
                } ?: source
            }.maxWith(compareBy<ItemDropSource> { it.isForeverVerified }.thenBy { it.dropPct ?: 0.0 })
        }
    }
}

/** Scored database drops for one character, gear and scoring setup. */
internal data class DungeonDropUpgrades(
    val entries: List<GearBrowserEntry>,
    val unknownPlaceCount: Int,
    val isNewDungeonLootMissing: Boolean
)

/** Scores the database drops and keeps the last result, so reopening the Gear tab is instant. */
internal object DungeonDropCatalog {

    /** Everything a result depends on. [scoringInputs] are the values the scorer was built from. */
    data class Key(
        val character: ForeverCharacter,
        val scoringInputs: List<Any?>,
        val currentHit: Double?,
        val databaseRevision: Int,
        val dropRatesRevision: Int
    )

    @Volatile
    private var lastIndex: Pair<Int, DungeonDropIndex>? = null

    @Volatile
    private var lastResult: Pair<Key, DungeonDropUpgrades>? = null

    fun cached(key: Key): DungeonDropUpgrades? = lastResult?.takeIf { it.first == key }?.second

    /** Slow on the first call after a database change, so never call this on the main thread. */
    fun load(
        key: Key,
        scorer: GearScore,
        playIntent: CharacterPlayIntent
    ): DungeonDropUpgrades {
        cached(key)?.let { return it }
        val index = lastIndex?.takeIf { it.first == key.databaseRevision }?.second
            ?: DungeonDropIndex.build(ItemDisplayResolver.allUpgradeDbItemDetails())
                .also { lastIndex = key.databaseRevision to it }
        return score(index, key.character, scorer, key.currentHit, playIntent).also { lastResult = key to it }
    }

    fun score(
        index: DungeonDropIndex,
        character: ForeverCharacter,
        scorer: GearScore,
        currentHit: Double?,
        playIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): DungeonDropUpgrades = DungeonDropUpgrades(
        entries = GearUpgradeBrowser.markSmallGains(
            entries = GearUpgradeBrowser.buildDungeonCatalogEntries(
                character = character,
                scorer = scorer,
                currentHit = currentHit,
                catalog = index.catalogItems(scorer.attackStyle)
            ),
            character = character,
            scorer = scorer,
            currentHit = currentHit,
            playIntent = playIntent
        ),
        unknownPlaceCount = index.unknownPlaceCount,
        isNewDungeonLootMissing = index.isNewDungeonLootMissing
    )
}
