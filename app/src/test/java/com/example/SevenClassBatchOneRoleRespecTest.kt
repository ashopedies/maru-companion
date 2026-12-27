package com.example

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.data.ArmoryTalent
import com.example.data.ArmoryTalentTree
import com.example.data.CampfireMemory
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.UpgradeScanResult
import com.example.data.buildUpgradeScoreNotes
import com.example.data.gearScoreFor
import com.example.data.talentFingerprintOf
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import com.example.ui.screens.playIntentSpecHint
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SevenClassBatchOneRoleRespecTest {

    private class BatchOneFakeRepo(
        initialChars: List<ForeverCharacter>,
        activeId: String
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(initialChars)
        private val prefsFlow = MutableStateFlow<UserPreferences?>(UserPreferences(activeCharacterId = activeId))

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefsFlow
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefsFlow.value = UserPreferences(
                defaultRegion = region.code,
                defaultRuleset = ruleset.apiName,
                defaultFaction = faction.name,
                activeCharacterId = activeCharacterId
            )
            return Result.success(Unit)
        }

        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = charsFlow
        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            charsFlow.value = charsFlow.value.filterNot { it.id == character.id } + character
            return Result.success(character.id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            charsFlow.value = charsFlow.value.filterNot { it.id == characterId }
            return Result.success(Unit)
        }

        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flowOf(emptyList())
        override suspend fun saveSimProfile(
            characterId: String,
            label: String,
            fightStyle: FightStyle,
            fightDurationSec: Int,
            buffFlags: List<String>,
            simulatedDps: Double,
            overrideSlot: String?,
            overrideItemId: Int?
        ): Result<Unit> = Result.success(Unit)
    }

    private fun hero(
        id: String,
        wowClass: WowClass,
        spec: String,
        level: Int = 60,
        faction: WowFaction = WowFaction.ALLIANCE,
        items: List<EquippedSlotItem> = emptyList()
    ) = ForeverCharacter(
        id = id,
        name = id,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = faction,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = items
    )

    @Test
    fun paladinPlayIntentOverridesEscapeStoredHolyAndProtectionSpecs() {
        val config = SimConfig(leveling = false, levelingMode = false, bossLevelDelta = 3)
        val holyPaladin = hero("pala_holy", WowClass.PALADIN, spec = "Holy")

        val autoScorer = GearScore.forCharacter(holyPaladin, config, emptyMap(), CharacterPlayIntent.AUTO)
        assertEquals("paladin_holy", autoScorer.profile.id)
        assertEquals(GearScoreRole.HEALER, autoScorer.role)

        val soloScorer = GearScore.forCharacter(holyPaladin, config, emptyMap(), CharacterPlayIntent.SOLO_DAMAGE)
        assertEquals("paladin_retribution", soloScorer.profile.id)
        assertEquals(GearScoreRole.PHYSICAL, soloScorer.role)

        val tankScorer = GearScore.forCharacter(holyPaladin, config, emptyMap(), CharacterPlayIntent.TANK)
        assertEquals("paladin_protection", tankScorer.profile.id)
        assertEquals(GearScoreRole.TANK, tankScorer.role)

        val protPaladin = hero("pala_prot", WowClass.PALADIN, spec = "Protection")
        assertEquals(
            "paladin_retribution",
            GearScore.forCharacter(protPaladin, config, emptyMap(), CharacterPlayIntent.SOLO_DAMAGE).profile.id
        )
        assertEquals(
            "paladin_holy",
            GearScore.forCharacter(protPaladin, config, emptyMap(), CharacterPlayIntent.HEALING).profile.id
        )
    }

    @Test
    fun druidPlayIntentOverridesEscapeStoredRestorationAndBalanceSpecs() {
        val config = SimConfig(leveling = false, levelingMode = false, bossLevelDelta = 3)
        val restoDruid = hero("druid_resto", WowClass.DRUID, spec = "Restoration")

        assertEquals(
            "druid_restoration",
            GearScore.forCharacter(restoDruid, config, emptyMap(), CharacterPlayIntent.AUTO).profile.id
        )
        assertEquals(
            "druid_feral",
            GearScore.forCharacter(restoDruid, config, emptyMap(), CharacterPlayIntent.SOLO_DAMAGE).profile.id
        )
        assertEquals(
            "druid_feral_tank",
            GearScore.forCharacter(restoDruid, config, emptyMap(), CharacterPlayIntent.TANK).profile.id
        )

        val balanceDruid = hero("druid_bal", WowClass.DRUID, spec = "Balance")
        assertEquals(
            "druid_balance",
            GearScore.forCharacter(balanceDruid, config, emptyMap(), CharacterPlayIntent.AUTO).profile.id
        )
        assertEquals(
            "druid_feral_tank",
            GearScore.forCharacter(balanceDruid, config, emptyMap(), CharacterPlayIntent.TANK).profile.id
        )
        assertEquals(
            "druid_restoration",
            GearScore.forCharacter(balanceDruid, config, emptyMap(), CharacterPlayIntent.HEALING).profile.id
        )
    }

    @Test
    fun simEngineHonorsExplicitPlayIntentOverrides() {
        val config = SimConfig(fightStyle = FightStyle.PATCHWERK, bossLevelDelta = 3)
        val holyPaladin = hero("pala_sim", WowClass.PALADIN, spec = "Holy")
        val autoSim = SimEngine.simulate(holyPaladin, config, emptyMap(), intent = CharacterPlayIntent.AUTO)
        val soloSim = SimEngine.simulate(holyPaladin, config, emptyMap(), intent = CharacterPlayIntent.SOLO_DAMAGE)
        val tankSim = SimEngine.simulate(holyPaladin, config, emptyMap(), intent = CharacterPlayIntent.TANK)

        assertEquals("HPS", autoSim.metricUnit)
        assertEquals("DPS", soloSim.metricUnit)
        assertEquals("EHP", tankSim.metricUnit)
        assertTrue(autoSim.dynamicWeights.any { it.shortCode == "Heal" })
        assertTrue(soloSim.dynamicWeights.any { it.shortCode == "Str" || it.shortCode == "AP" })

        val balanceDruid = hero("druid_sim", WowClass.DRUID, spec = "Balance")
        val balAuto = SimEngine.simulate(balanceDruid, config, emptyMap(), intent = CharacterPlayIntent.AUTO)
        val balTank = SimEngine.simulate(balanceDruid, config, emptyMap(), intent = CharacterPlayIntent.TANK)
        val balHeal = SimEngine.simulate(balanceDruid, config, emptyMap(), intent = CharacterPlayIntent.HEALING)
        assertEquals("DPS", balAuto.metricUnit)
        assertEquals("EHP", balTank.metricUnit)
        assertEquals("HPS", balHeal.metricUnit)
    }

    @Test
    fun viewModelPropagatesPlayIntentToSimResultAndInvalidatesAhScanOnTalentOnlyRespec() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            runTest(dispatcher) {
                val paladin = hero("pala_vm", WowClass.PALADIN, spec = "Holy", level = 60)
                val store = InMemoryPersonalStore()
                val baseProfile = SavedArmoryProfileRecord(
                    armoryUrl = "https://example.invalid/armory/pala_vm",
                    locale = "en-gb",
                    characterId = paladin.id,
                    cachedCharacter = paladin,
                    talentTrees = listOf(
                        ArmoryTalentTree(
                            id = "holy",
                            name = "Holy",
                            spent = 31,
                            talents = listOf(ArmoryTalent(id = GearScore.TALENT_CHAMPION_OF_THE_LIGHT, name = "Champion of the Light", rank = 1))
                        )
                    )
                )
                store.saveArmoryProfile(baseProfile)

                val scanCount = AtomicInteger(0)
                val repo = BatchOneFakeRepo(listOf(paladin), activeId = paladin.id)
                val vm = ViewModelProvider(
                    vmStore,
                    object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                            repository = repo,
                            marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                            currentUserId = "local",
                            personalStore = store,
                            autoFetchOnInit = false,
                            upgradeScanRunner = { _, _, _, _, _ ->
                                val n = scanCount.incrementAndGet()
                                UpgradeScanResult(
                                    observed = n.toLong() * 1000L,
                                    scored = n,
                                    positive = 0,
                                    skipReasons = emptyMap(),
                                    offers = emptyList(),
                                    refreshFailed = false
                                )
                            }
                        ) as T
                    }
                )[MaruViewModel::class.java]
                val collectJob = backgroundScope.launch { vm.uiState.collect() }
                runCurrent()

                // Initial AUTO Holy Paladin simulates HPS
                assertEquals("HPS", vm.uiState.value.simResult?.metricUnit)

                // Switching to Solo damage immediately switches SimResult to DPS
                vm.setPlayIntent(paladin.id, CharacterPlayIntent.SOLO_DAMAGE)
                runCurrent()
                assertEquals("DPS", vm.uiState.value.simResult?.metricUnit)

                // First AH scan runs and caches under rank-1 talent fingerprint
                vm.scanAhUpgrades(refresh = false)
                runCurrent()
                assertEquals(1, scanCount.get())

                // Re-scanning with identical talents hits cache
                vm.scanAhUpgrades(refresh = false)
                runCurrent()
                assertEquals(1, scanCount.get())

                // Talent-only respec (rank 1 -> rank 3, same spec name & unchanged gear) must bust cache
                val respeccedProfile = baseProfile.copy(
                    talentTrees = listOf(
                        ArmoryTalentTree(
                            id = "holy",
                            name = "Holy",
                            spent = 33,
                            talents = listOf(ArmoryTalent(id = GearScore.TALENT_CHAMPION_OF_THE_LIGHT, name = "Champion of the Light", rank = 3))
                        )
                    )
                )
                assertNotEquals(talentFingerprintOf(baseProfile), talentFingerprintOf(respeccedProfile))
                store.saveArmoryProfile(respeccedProfile)
                runCurrent()

                vm.scanAhUpgrades(refresh = false)
                runCurrent()
                assertEquals("Talent-only respec must invalidate cached AH upgrade scan", 2, scanCount.get())

                collectJob.cancel()
            }
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun hybridBlankSpecAmbiguityAppliesToPaladinDruidWarriorAndNotPureDps() {
        val blankPaladin = hero("pala_blank", WowClass.PALADIN, spec = "")
        val blankDruid = hero("druid_blank", WowClass.DRUID, spec = "")
        val blankWarrior = hero("war_blank", WowClass.WARRIOR, spec = "")
        val blankMage = hero("mage_blank", WowClass.MAGE, spec = "")
        val blankRogue = hero("rogue_blank", WowClass.ROGUE, spec = "")

        assertTrue(GearScore.isAmbiguousHybridRole(blankPaladin, CharacterPlayIntent.AUTO))
        assertTrue(GearScore.isAmbiguousHybridRole(blankDruid, CharacterPlayIntent.AUTO))
        assertTrue(GearScore.isAmbiguousHybridRole(blankWarrior, CharacterPlayIntent.AUTO))
        assertFalse(GearScore.isAmbiguousHybridRole(blankPaladin, CharacterPlayIntent.SOLO_DAMAGE))
        assertFalse(GearScore.isAmbiguousHybridRole(blankMage, CharacterPlayIntent.AUTO))
        assertFalse(GearScore.isAmbiguousHybridRole(blankRogue, CharacterPlayIntent.AUTO))

        // Known spec clears ambiguity
        assertFalse(GearScore.isAmbiguousHybridRole(blankPaladin.copy(spec = "Retribution"), CharacterPlayIntent.AUTO))
        assertFalse(GearScore.isAmbiguousHybridRole(blankWarrior.copy(spec = "Protection"), CharacterPlayIntent.AUTO))

        // CampfireMemory flags unknown role and evaluates alternate verdict for blank-spec Paladin
        val oldItem = EquippedSlotItem(
            slot = GearSlot.CHEST,
            itemId = 1001,
            name = "Old Chest",
            itemLevel = 45,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 12.0, stamina = 10.0)
        )
        val healingChest = EquippedSlotItem(
            slot = GearSlot.CHEST,
            itemId = 1002,
            name = "Healing Chest",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(healingPower = 35.0, intellect = 15.0, mp5 = 6.0)
        )
        val beforeHero = blankPaladin.copy(equippedItems = listOf(oldItem))
        val afterHero = blankPaladin.copy(equippedItems = listOf(healingChest))
        val memory = CampfireMemory(latest = afterHero, previous = beforeHero, observed = 2_000L)
        val eval = memory.evaluateGearChanges(
            config = SimConfig(bossLevelDelta = 0),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null
        )
        assertNotNull(eval)
        assertTrue(eval!!.unknownRole)
        assertNotNull(eval.alternateVerdict)
        assertTrue(eval.rolesDisagree)

        // Upgrade score notes also flag role ambiguity for blank-spec Paladin
        val scorer = gearScoreFor(beforeHero, SimConfig(), null, CharacterPlayIntent.AUTO)
        val breakdown = scorer.compare(oldItem.stats, healingChest.stats, currentHit = 0.0)!!
        val notes = buildUpgradeScoreNotes(
            character = beforeHero,
            config = SimConfig(),
            saved = null,
            intent = CharacterPlayIntent.AUTO,
            scorer = scorer,
            beforeStats = oldItem.stats,
            afterStats = healingChest.stats,
            breakdown = breakdown
        )
        assertTrue(notes.any { it.startsWith("Role ambiguous") })
    }

    @Test
    fun playIntentSoloDamageChipHintNeverFallsBackToShamanElementalForOtherClasses() {
        assertEquals("Enhancement", playIntentSpecHint(WowClass.SHAMAN, CharacterPlayIntent.SOLO_DAMAGE))
        assertEquals("Shadow", playIntentSpecHint(WowClass.PRIEST, CharacterPlayIntent.SOLO_DAMAGE))
        assertEquals("Arms", playIntentSpecHint(WowClass.WARRIOR, CharacterPlayIntent.SOLO_DAMAGE))
        assertEquals("Retribution", playIntentSpecHint(WowClass.PALADIN, CharacterPlayIntent.SOLO_DAMAGE))
        assertEquals("Feral", playIntentSpecHint(WowClass.DRUID, CharacterPlayIntent.SOLO_DAMAGE))
        assertEquals("Bear", playIntentSpecHint(WowClass.DRUID, CharacterPlayIntent.TANK))
        assertEquals("Protection", playIntentSpecHint(WowClass.WARRIOR, CharacterPlayIntent.TANK))
        assertEquals("Protection", playIntentSpecHint(WowClass.PALADIN, CharacterPlayIntent.TANK))
        assertEquals("Holy", playIntentSpecHint(WowClass.PALADIN, CharacterPlayIntent.HEALING))
        assertEquals("Restoration", playIntentSpecHint(WowClass.DRUID, CharacterPlayIntent.HEALING))
    }
}
