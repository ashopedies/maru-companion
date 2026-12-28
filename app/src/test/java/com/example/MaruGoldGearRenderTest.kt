package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.SavedArmoryProfileRecord
import com.example.data.UpgradeScanResult
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import java.io.File
import java.io.FileOutputStream
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import com.example.data.MaterialVerdictObservation
import com.example.data.mergeMaterialVerdictObservations
import com.example.domain.ForeverCatalog
import com.example.domain.GearScore
import com.example.domain.filterWhatIfSlotCandidates
import com.example.domain.partitionWhatIfSlotCandidates
import com.example.ui.components.countDistinctMaterialCrafts
import com.example.ui.components.resolveAhUpgradeTradeoffObservation
import com.example.ui.components.resolveGoldMaterialsObservation
import com.example.ui.screens.MaterialVerdict
import com.example.ui.screens.rankMaterials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class MaruGoldGearRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleSnap(
        itemId: Int,
        name: String,
        buyout: Long,
        avg: Long = buyout,
        observedAtMs: Long = 1_796_560_000_000L
    ) = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        minBuyoutCopper = buyout,
        marketAvg7dCopper = avg,
        quantity = 12,
        volatilityPct = 5.0,
        pctVsAvg = 0.0,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = observedAtMs,
        sourceLabel = "AHledger"
    )

    private fun fullAlchemyMarketFor(
        hero: ForeverCharacter,
        profile: CharacterProfessionProfile,
        observedAtMs: Long,
        overrides: Map<Int, Long>
    ): Map<Int, MarketItemSnapshot> {
        val base = ForeverCatalog.trackedMarketItems.associate {
            it.itemId to sampleSnap(
                itemId = it.itemId,
                name = it.name,
                buyout = 5_000L,
                avg = 5_000L,
                observedAtMs = observedAtMs
            )
        }.toMutableMap()
        // Ensure every reagent and finished item in hero's eligible recipes has a quote
        val eval = MakeGoldEngine.evaluateCrafts(hero, profile, emptyMap(), WowRegion.EU, WowRuleset.Normal)
        eval.forEach { opp ->
            base.putIfAbsent(
                opp.spec.finishedItemId,
                sampleSnap(opp.spec.finishedItemId, opp.spec.name, 5_000L, observedAtMs = observedAtMs)
            )
            opp.reagents.forEach { r ->
                if (MakeGoldEngine.vendorPriceFor(r.itemId) == null) {
                    base.putIfAbsent(
                        r.itemId,
                        sampleSnap(r.itemId, r.itemName, 5_000L, observedAtMs = observedAtMs)
                    )
                }
            }
        }
        overrides.forEach { (id, price) ->
            val existingName = base[id]?.name ?: "Item #$id"
            base[id] = sampleSnap(id, existingName, price, avg = price, observedAtMs = observedAtMs)
        }
        return base
    }

    private fun drugHero() = ForeverCharacter(
        id = "drug_shaman",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 52,
        averageItemLevel = 47,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 7719,
                name = "Raging Berserker's Helm",
                rarity = ItemRarity.RARE,
                itemLevel = 42,
                stats = CharacterStats(strength = 10.0, stamina = 10.0, critPct = 1.0, armor = 264.0)
            )
        )
    )

    private fun renderOutDir(): File {
        val configured = System.getProperty("maru.render.dir")?.trim().orEmpty()
        val dir = if (configured.isNotEmpty()) File(configured)
        else File(System.getProperty("user.dir"), "build/reports/maru-gold-gear-renders")
        dir.mkdirs()
        return dir
    }

    private fun capturePng(name: String) {
        composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        val decor: View = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width.coerceAtLeast(1), decor.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val decorLoc = IntArray(2)
        decor.getLocationOnScreen(decorLoc)
        val windowViews = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.view.inspector.WindowInspector.getGlobalWindowViews()
            } else {
                listOf(decor)
            }
        }.getOrDefault(listOf(decor)).ifEmpty { listOf(decor) }
        windowViews.filter { it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }.forEach { root ->
            val loc = IntArray(2)
            root.getLocationOnScreen(loc)
            canvas.save()
            canvas.translate((loc[0] - decorLoc[0]).toFloat(), (loc[1] - decorLoc[1]).toFloat())
            root.draw(canvas)
            canvas.restore()
        }
        FileOutputStream(File(renderOutDir(), name)).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
    }

    @Test
    fun gold_materials_dedups_shared_craft_verdict_and_gates_scan_flip_on_two_scans() {
        val drug = drugHero()
        // Shared recipe: Wintersbite (3819) & Firebloom (4625) both feed Potion of Elemental Purging (250954) at +83s 40c
        val market = mapOf(
            3819 to sampleSnap(3819, "Wintersbite", 2_000L),
            4625 to sampleSnap(4625, "Firebloom", 1_500L),
            250954 to sampleSnap(250954, "Potion of Elemental Purging", 16_674L)
        )
        val profProfile = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(4625 to 1, 3819 to 1)
        )
        val craftOpps = MakeGoldEngine.evaluateCrafts(
            character = drug,
            profile = profProfile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val eligible = craftOpps.filter { it.markedGain != null }
        val decisions = rankMaterials(
            ids = setOf(4625, 3819),
            eligible = eligible,
            book = emptyList(),
            profile = profProfile
        )
        assertEquals(2, decisions.size)
        assertEquals(1, countDistinctMaterialCrafts(decisions))

        val sharedObs = resolveGoldMaterialsObservation(
            decisions = decisions,
            verdictMemory = emptyMap(),
            characterId = drug.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE
        )
        assertNotNull(sharedObs)
        assertTrue(sharedObs!!.message.contains("Firebloom"))
        assertTrue(sharedObs.message.contains("Wintersbite"))
        assertTrue(sharedObs.message.contains("1 craft verdict"))

        // Single scan of Dreamfoil (priced high raw relative to outputs -> SELL verdict) must NEVER fabricate a flip observation
        val dreamfoilProfile = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(13463 to 1)
        )
        val dreamfoilMarket = fullAlchemyMarketFor(
            hero = drug,
            profile = dreamfoilProfile,
            observedAtMs = 1_796_560_000_000L,
            overrides = mapOf(
                13463 to 20_000L, // expensive Dreamfoil raw -> all crafts negative at 5s outputs
                13465 to 9_000L,
                13454 to 20_000L
            )
        )
        val scan1Crafts = MakeGoldEngine.evaluateCrafts(drug, dreamfoilProfile, dreamfoilMarket, WowRegion.EU, WowRuleset.Normal)
        val scan1Decisions = rankMaterials(setOf(13463), scan1Crafts, emptyList(), dreamfoilProfile)
        assertEquals(MaterialVerdict.SELL, scan1Decisions.first().verdict)

        val scan1Key = MaterialVerdictObservation.key(drug.id, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13463)
        val memoryAfterScan1 = mergeMaterialVerdictObservations(
            current = emptyMap(),
            incoming = mapOf(
                scan1Key to MaterialVerdictObservation(
                    verdictName = MaterialVerdict.SELL.name,
                    bestRecipeId = 13454,
                    bestRecipeName = "Greater Arcane Elixir",
                    observedAtEpochMs = 1_796_560_000_000L
                )
            )
        )
        assertNull(memoryAfterScan1[scan1Key]?.previousVerdictName)
        assertNull(
            resolveGoldMaterialsObservation(
                decisions = scan1Decisions,
                verdictMemory = memoryAfterScan1,
                characterId = drug.id,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE
            )
        )

        // Second comparable scan shifts Dreamfoil SELL -> KEEP -> verified flip observation surfaces
        val scan2Market = dreamfoilMarket + (13454 to sampleSnap(13454, "Greater Arcane Elixir", 110_000L, observedAtMs = 1_796_563_600_000L))
        val scan2Crafts = MakeGoldEngine.evaluateCrafts(drug, dreamfoilProfile, scan2Market, WowRegion.EU, WowRuleset.Normal)
        val scan2Decisions = rankMaterials(setOf(13463), scan2Crafts, emptyList(), dreamfoilProfile)
        assertEquals(MaterialVerdict.KEEP, scan2Decisions.first().verdict)

        val memoryAfterScan2 = mergeMaterialVerdictObservations(
            current = memoryAfterScan1,
            incoming = mapOf(
                scan1Key to MaterialVerdictObservation(
                    verdictName = MaterialVerdict.KEEP.name,
                    bestRecipeId = 13454,
                    bestRecipeName = "Greater Arcane Elixir",
                    observedAtEpochMs = 1_796_563_600_000L
                )
            )
        )
        val flipObs = resolveGoldMaterialsObservation(
            decisions = scan2Decisions,
            verdictMemory = memoryAfterScan2,
            characterId = drug.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE
        )
        assertNotNull(flipObs)
        assertTrue(flipObs!!.message.contains("Dreamfoil switched from sell raw to craft"))
    }

    @Test
    fun materialVerdictMemory_fromAhledger_isResetInsteadOfReportedAsUmbralFlip() {
        val drug = drugHero()
        val profile = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(13463 to 1)
        )
        val umbralScanMs = 1_796_563_600_000L
        val market = fullAlchemyMarketFor(
            hero = drug,
            profile = profile,
            observedAtMs = umbralScanMs,
            overrides = mapOf(13463 to 11_800L, 13465 to 9_000L, 13454 to 110_000L)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(drug, profile, market, WowRegion.EU, WowRuleset.Normal)
        val key = MaterialVerdictObservation.key(drug.id, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13463)
        // Saved before price sources were recorded, so it came from AHledger.
        val store = com.example.data.InMemoryPersonalStore(
            com.example.data.PersonalLocalState(
                materialVerdictMemory = mapOf(
                    key to MaterialVerdictObservation(
                        verdictName = MaterialVerdict.SELL.name,
                        observedAtEpochMs = umbralScanMs - 3_600_000L
                    )
                )
            )
        )
        var memory by mutableStateOf(store.state.value.materialVerdictMemory)
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = drug,
                        characters = listOf(drug),
                        makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS),
                        craftGoldOpportunities = crafts,
                        activeProfessionProfile = profile,
                        marketItems = market,
                        marketLastSyncedMs = umbralScanMs,
                        materialVerdictMemory = memory,
                        marketSourceId = com.example.domain.MarketPriceSourceId.UMBRAL
                    ),
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {},
                    onRecordMaterialVerdicts = {
                        store.recordMaterialVerdictObservations(it)
                        memory = store.state.value.materialVerdictMemory
                    }
                )
            }
        }
        composeRule.waitUntil(10_000L) {
            memory[key]?.verdictName == MaterialVerdict.KEEP.name
        }
        composeRule.waitForIdle()
        assertNull(memory[key]?.previousVerdictName)
        assertTrue(
            composeRule.onAllNodes(hasText("switched from sell raw to craft", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun whatif_filters_negative_and_hit_unknown_before_limit_and_ah_tradeoff_respects_threshold() {
        val wita = ForeverCharacter(
            id = "wita_priest",
            name = "Wita Pargur",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.PRIEST,
            spec = "Shadow",
            level = 58,
            averageItemLevel = 55,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.HEAD,
                    itemId = 18727,
                    name = "Crimson Felt Hat",
                    rarity = ItemRarity.RARE,
                    itemLevel = 54,
                    stats = CharacterStats(intellect = 14.0, stamina = 14.0, spirit = 10.0, spellPower = 30.0)
                )
            )
        )
        val shadowScorer = GearScore.forCharacter(wita, SimConfig(FightStyle.PATCHWERK), ranks = emptyMap(), intent = CharacterPlayIntent.SOLO_DAMAGE)
        val syntheticCatalog = listOf(
            CatalogItem(
                itemId = 9101, name = "Shadowmaster Hood", slot = GearSlot.HEAD,
                itemLevel = 58, requiredLevel = 58, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme",
                bossOrQuestName = "Boss", suitableClasses = setOf(WowClass.PRIEST), expectedOutscaleLevel = 60,
                stats = CharacterStats(intellect = 20.0, spellPower = 48.0)
            ),
            CatalogItem(
                itemId = 9102, name = "Hit-Dependent Cowl", slot = GearSlot.HEAD,
                itemLevel = 57, requiredLevel = 57, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scholomance",
                bossOrQuestName = "Boss", suitableClasses = setOf(WowClass.PRIEST), expectedOutscaleLevel = 60,
                stats = CharacterStats(intellect = 15.0, spellPower = 35.0, hitPct = 2.0)
            ),
            CatalogItem(
                itemId = 9103, name = "Downgrade Cap", slot = GearSlot.HEAD,
                itemLevel = 52, requiredLevel = 52, rarity = ItemRarity.UNCOMMON,
                acquireType = ItemAcquireType.QUEST, sourceLocation = "Quest",
                bossOrQuestName = "Quest", suitableClasses = setOf(WowClass.PRIEST), expectedOutscaleLevel = 58,
                stats = CharacterStats(intellect = 6.0, spellPower = 5.0)
            ),
            CatalogItem(
                itemId = 9104, name = "Soon Raid Crown", slot = GearSlot.HEAD,
                itemLevel = 60, requiredLevel = 60, rarity = ItemRarity.EPIC,
                acquireType = ItemAcquireType.RAID, sourceLocation = "Molten Core",
                bossOrQuestName = "Ragnaros", suitableClasses = setOf(WowClass.PRIEST), expectedOutscaleLevel = 60,
                stats = CharacterStats(intellect = 28.0, spellPower = 60.0)
            )
        )
        // With null currentHit, Hit-Dependent Cowl returns explanation == null, Downgrade Cap is negative, Soon Raid Crown is isSoon -> only Shadowmaster Hood stays recommended
        val raw = filterWhatIfSlotCandidates(
            character = wita,
            slot = GearSlot.HEAD,
            scorer = shadowScorer,
            currentHit = null,
            maxSoonLevels = 2,
            lowLevelBuffer = 12,
            catalog = syntheticCatalog
        )
        val partitioned = partitionWhatIfSlotCandidates(raw, limit = 8)
        assertEquals(listOf(9101), partitioned.recommended.map { it.item.itemId })
        assertEquals(setOf(9102, 9103, 9104), partitioned.otherItems.map { it.item.itemId }.toSet())
        partitioned.recommended.forEach { entry ->
            assertTrue("Recommended items must not be Soon", !entry.isSoon)
            assertNotNull("Recommended items must have verified positive explanation", entry.explanation)
            assertTrue(entry.explanation!!.totalDeltaPoints >= 0.05)
        }

        // AH trade-off card suppressed when highest pts/gold is also highest point gain
        val cheapBest = CatalogItem(
            itemId = 9001, name = "Budget Ring", slot = GearSlot.FINGER1,
            itemLevel = 56, requiredLevel = 51, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "", suitableClasses = setOf(WowClass.PRIEST), expectedOutscaleLevel = 60,
            stats = CharacterStats(intellect = 10.0, spellPower = 18.0)
        )
        val weakerExpensive = CatalogItem(
            itemId = 9002, name = "Pricey Ring", slot = GearSlot.FINGER2,
            itemLevel = 54, requiredLevel = 50, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "", suitableClasses = setOf(WowClass.PRIEST), expectedOutscaleLevel = 60,
            stats = CharacterStats(intellect = 4.0, spirit = 4.0)
        )
        val singleWinnerOffers = listOf(
            UpgradeCandidateResult(cheapBest, "Empty", 25.0, 5.0, "pts", "", 50_000L, 2_000L),
            UpgradeCandidateResult(weakerExpensive, "Empty", 8.0, 2.0, "pts", "", 200_000L, 25_000L)
        )
        assertNull(resolveAhUpgradeTradeoffObservation(singleWinnerOffers, shadowScorer, emptyMap(), currentHit = null))
    }

    @Test
    fun render_after_baselines_and_verify_interactions_gold_and_gear() {
        val prefix = System.getProperty("maru.render.prefix")?.trim().takeUnless { it.isNullOrEmpty() } ?: "after"
        val drug = drugHero()
        val marketShared = mapOf(
            3819 to sampleSnap(3819, "Wintersbite", 2_000L),
            4625 to sampleSnap(4625, "Firebloom", 1_500L),
            13463 to sampleSnap(13463, "Dreamfoil", 11_800L),
            250954 to sampleSnap(250954, "Potion of Elemental Purging", 16_674L),
            13465 to sampleSnap(13465, "Mountain Silversage", 9_000L),
            13454 to sampleSnap(13454, "Greater Arcane Elixir", 42_000L),
            13464 to sampleSnap(13464, "Golden Sansam", 4_000L),
            20002 to sampleSnap(20002, "Greater Dreamless Sleep Potion", 20_000L)
        )
        val profProfile = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(4625 to 1, 3819 to 1, 13463 to 1)
        )
        val helmOffer = CatalogItem(
            itemId = 13006, name = "Mass of McGowan", slot = GearSlot.MAIN_HAND,
            itemLevel = 57, requiredLevel = 52, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 41.2)
        )
        val ringOffer = CatalogItem(
            itemId = 1447, name = "Ring of Saviors", slot = GearSlot.FINGER1,
            itemLevel = 56, requiredLevel = 51, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 61,
            stats = CharacterStats(strength = 8.0, agility = 8.0, stamina = 12.0)
        )
        val upgradeOffers = listOf(
            UpgradeCandidateResult(
                item = ringOffer,
                currentItemName = "Empty Finger 1 slot",
                metricDelta = 14.6,
                pctGain = 5.0,
                metricUnit = "pts",
                longevityLabel = "+8.00 Strength\n+4.80 Agility",
                ahPriceCopper = 40_000L,
                copperPerDps = 2_740L
            ),
            UpgradeCandidateResult(
                item = helmOffer,
                currentItemName = "Empty Main Hand slot",
                metricDelta = 201.3,
                pctGain = 40.0,
                metricUnit = "pts",
                longevityLabel = "+189.52 Weapon DPS",
                ahPriceCopper = 1_200_000L,
                copperPerDps = 5_960L
            )
        )
        val ahMarket = marketShared + mapOf(
            ringOffer.itemId to sampleSnap(ringOffer.itemId, ringOffer.name, 40_000L, 48_000L),
            helmOffer.itemId to sampleSnap(helmOffer.itemId, helmOffer.name, 1_200_000L, 1_250_000L)
        )
        val scan = UpgradeScanResult(
            observed = 1_796_560_000_000L,
            scored = 12,
            positive = 2,
            skipReasons = emptyMap(),
            offers = upgradeOffers,
            refreshFailed = false,
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val simResult = SimEngine.simulate(drug, SimConfig(FightStyle.PATCHWERK), ahMarket)

        var screenMode by mutableIntStateOf(0) // 0=Gold Shared, 1=Gold Flip, 2=Gold Quiet, 3=Gear Streamlined
        var gearConfig by mutableStateOf(SimConfig(FightStyle.PATCHWERK, levelingMode = drug.level < 60, leveling = drug.level < 60))
        val goldListState = LazyListState()
        val simListState = LazyListState()
        val gearDownrankRows = SimEngine.computeDownrankTable(drug, drug.baseStats)
        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS))

        val quietProfile = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(13463 to 1)
        )
        val quietMarket = fullAlchemyMarketFor(
            hero = drug,
            profile = quietProfile,
            observedAtMs = 1_796_563_600_000L,
            overrides = mapOf(
                13463 to 11_800L,
                13465 to 9_000L,
                13454 to 110_000L
            )
        )
        val flipKey = MaterialVerdictObservation.key(drug.id, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13463)
        val flipMemory = mapOf(
            flipKey to MaterialVerdictObservation(
                verdictName = MaterialVerdict.KEEP.name,
                bestRecipeId = 13454,
                bestRecipeName = "Greater Arcane Elixir",
                markedGainCopper = 4_500L,
                observedAtEpochMs = 1_796_563_600_000L,
                previousVerdictName = MaterialVerdict.SELL.name,
                previousObservedAtEpochMs = 1_796_560_000_000L,
                sourceId = com.example.domain.MarketPriceSourceId.UMBRAL
            )
        )

        composeRule.setContent {
            val activeMarket = when (screenMode) {
                2 -> quietMarket
                1 -> quietMarket
                else -> ahMarket
            }
            val activeProfile = if (screenMode == 1 || screenMode == 2) quietProfile else profProfile
            val activeCrafts = MakeGoldEngine.evaluateCrafts(drug, activeProfile, activeMarket, WowRegion.EU, WowRuleset.Normal)
            val activeMemory = if (screenMode == 1) flipMemory else emptyMap()

            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        if (screenMode in 0..2) {
                            MakeGoldScreen(
                                uiState = MaruUiState(
                                    activeCharacter = drug,
                                    characters = listOf(drug),
                                    makeGoldFilter = filterState,
                                    craftGoldOpportunities = activeCrafts,
                                    activeProfessionProfile = activeProfile,
                                    marketItems = activeMarket,
                                    marketLastSyncedMs = 1_796_563_600_000L,
                                    materialVerdictMemory = activeMemory
                                ),
                                listState = goldListState,
                                onUpdateFilter = { r -> filterState = r(filterState) },
                                onRefreshMarket = {},
                                onSaveProfessions = { _, _, _, _ -> },
                                onPinFarm = {},
                                onPinCraft = {},
                                onUnpinPlan = {},
                                onOpenArmory = {}
                            )
                        } else {
                            SimScreen(
                                uiState = MaruUiState(
                                    activeCharacter = drug,
                                    characters = listOf(drug),
                                    simConfig = gearConfig,
                                    simResult = simResult,
                                    downrankRows = gearDownrankRows,
                                    ahUpgradeScan = scan,
                                    marketItems = ahMarket,
                                    savedArmoryProfile = SavedArmoryProfileRecord(
                                        armoryUrl = "https://example.com",
                                        locale = "en_us",
                                        characterId = drug.id,
                                        cachedCharacter = drug
                                    )
                                ),
                                listState = simListState,
                                onSetLeveling = { lvl ->
                                    gearConfig = gearConfig.copy(
                                        leveling = lvl,
                                        levelingMode = lvl,
                                        bossLevelDelta = if (lvl) 0 else 3
                                    )
                                },
                                onOpenArmory = {},
                                onScanAhUpgrades = {}
                            )
                        }
                    }
                }
            }
        }

        // 1. Gold - My Materials (Shared Firebloom + Wintersbite observation, zero repeated "Why?" pills)
        screenMode = 0
        composeRule.waitForIdle()
        composeRule.waitUntil(10_000L) {
            composeRule.onAllNodes(
                hasTestTag("gold_single_maru_observation"),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("material_row_4625"))
        composeRule.onNodeWithTag("gold_single_maru_observation").assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag("gold_empty_maru_check"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        capturePng("${prefix}_gold_materials_360dp.png")

        // 2. Gold - My Materials (Dreamfoil 2-scan flip observation + 1-tap sheet preserves scroll position)
        screenMode = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("material_row_13463"))
        composeRule.onNodeWithTag("gold_single_maru_observation").assertIsDisplayed()
        capturePng("${prefix}_gold_materials_flip_360dp.png")
        val scrollIndexBefore = goldListState.firstVisibleItemIndex
        val scrollOffsetBefore = goldListState.firstVisibleItemScrollOffset
        composeRule.onNodeWithTag("material_row_13463").performClick()
        composeRule.onNodeWithTag("item_sheet_recipe_context", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_recipe_math_13454", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        capturePng("${prefix}_gold_dreamfoil_sheet_360dp.png")
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertEquals(scrollIndexBefore, goldListState.firstVisibleItemIndex)
        assertEquals(scrollOffsetBefore, goldListState.firstVisibleItemScrollOffset)

        // 3. Gold - Quiet state when nothing cross-item/cross-scan adds value
        screenMode = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("material_row_13463"))
        assertTrue(composeRule.onAllNodes(hasTestTag("gold_single_maru_observation"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        capturePng("${prefix}_gold_materials_quiet_360dp.png")

        // 4. Gear - Streamlined 5-section layout: Cap-Aware Summary + Leveling/Endgame Toggle + AH Upgrades + Stat Weights + Downrank Helper
        screenMode = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_mode_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("gear_cap_summary").assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasText("Damage priority", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasText("What-If Slot Preview", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasText("Talent path reference", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasText("Encounter & Buffs", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // Toggle Endgame -> Weights & Upgrades reflect Endgame mode immediately
        composeRule.onNodeWithTag("gear_mode_endgame").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_weights_card"))
        composeRule.onNodeWithTag("gear_weights_card").assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("downrank_section"))
        composeRule.onNodeWithTag("downrank_section").assertIsDisplayed()

        // 5. Gear - AH upgrades (single-item top Maru callout, clean AHledger alignment, +pts delta badges, 1-tap comparison sheet)
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_top_maru_callout"))
        composeRule.onNodeWithTag("gear_top_maru_callout", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_single_maru_observation"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_${ringOffer.itemId}"))
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_maru_why_${ringOffer.itemId}"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_compare_${ringOffer.itemId}"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(
            "Relative percentage should be moved out of collapsed AH Gear cards into expanded details",
            composeRule.onAllNodes(hasTestTag("gear_gain_pct_${ringOffer.itemId}"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onAllNodes(
            hasText("+14.6 pts") and hasAnyAncestor(hasTestTag("gear_delta_pts_${ringOffer.itemId}")),
            useUnmergedTree = true
        ).onFirst().assertIsDisplayed()
        capturePng("${prefix}_gear_ah_upgrades_360dp.png")

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_${helmOffer.itemId}"))
        assertTrue(
            "Relative percentage should be moved out of collapsed AH Gear cards into expanded details",
            composeRule.onAllNodes(hasTestTag("gear_gain_pct_${helmOffer.itemId}"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onAllNodes(
            hasText("+201.3 pts") and hasAnyAncestor(hasTestTag("gear_delta_pts_${helmOffer.itemId}")),
            useUnmergedTree = true
        ).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("gear_upgrade_card_${helmOffer.itemId}").performClick()
        composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_score_headline", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_score_breakdown", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_main_reason", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_raw_stat_deltas", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("compare_weighted_contributions", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        capturePng("${prefix}_gear_compare_sheet_360dp.png")
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performScrollTo().performClick()
    }
}

