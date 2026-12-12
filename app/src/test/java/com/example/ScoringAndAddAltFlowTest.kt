package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuctionUpgradeScan
import com.example.data.InMemoryPersonalStore
import com.example.data.LedgerScanStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearScoringProfiles
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ScoringAndAddAltFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class LocalFakeRepo(initialChars: List<ForeverCharacter>, activeId: String?) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
        )
        private val chars = MutableStateFlow(initialChars)
        private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = sims

        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefs.value = UserPreferences(
                "local",
                "local",
                region.code,
                ruleset.apiName,
                faction.name,
                activeCharacterId ?: prefs.value?.activeCharacterId
            )
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            val id = character.id.ifBlank { "local_${chars.value.size + 1}" }
            val saved = character.copy(id = id)
            // Mirror Room/Firestore's updatedAtEpochMs DESC ordering to prove PersonalStore keeps alts on the right
            chars.update { list ->
                (list.filterNot { it.id == id } + saved).sortedByDescending { it.updatedAtEpochMs }
            }
            return Result.success(id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            chars.update { list -> list.filterNot { it.id == characterId } }
            return Result.success(Unit)
        }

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

    private fun drugFreeyth(): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_drug-freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 53,
        averageItemLevel = 50,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        baseStats = CharacterStats(strength = 80.0, agility = 50.0, intellect = 75.0, attackPower = 180.0),
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 13006,
                name = "Mass of McGowan",
                itemLevel = 55,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 35.0)
            )
        )
    )

    @Test
    fun addAltTopBarButtonOpensFreshAddAltFormAndPreservesMainCharacter() {
        val main = drugFreeyth()
        val saved = SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth",
            locale = "de-de",
            characterId = main.id,
            cachedCharacter = main,
            lastSuccessfulImportMs = 1_796_560_000_000L
        )
        val store = InMemoryPersonalStore().apply { saveArmoryProfile(saved) }
        val repo = LocalFakeRepo(listOf(main), main.id)
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(),
            currentUserId = "local",
            personalStore = store,
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }

        // Open compact character selector on top bar and tap Add alt while Drug Freeyth is linked
        composeRule.onNodeWithTag("top_bar_character_selector").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("alt_bar_add_button").assertIsDisplayed().performClick()

        // Should immediately show the fresh Add/Import Alt form at the top with empty URL input
        composeRule.onNodeWithTag("armory_link_input_card").assertIsDisplayed()
        composeRule.onNodeWithText("Add / Import Alt Character").assertIsDisplayed()
        val editableUrl = composeRule.onNodeWithTag("armory_url_input")
            .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals("Add Alt URL input must start empty, not pre-filled with main's URL", "", editableUrl)
        composeRule.onNodeWithTag("add_alt_offline_name_input").performScrollTo().assertIsDisplayed()

        // Create an offline Priest alt without overwriting Drug Freeyth
        composeRule.onNodeWithTag("add_alt_offline_name_input").performTextInput("Lumina")
        composeRule.onNodeWithTag("add_alt_class_priest").performScrollTo().performClick()
        composeRule.onNodeWithTag("add_alt_offline_create_button").performScrollTo().performClick()

        // Active character selector shows Lumina, and opening it lists Drug Freeyth first and Lumina second
        composeRule.onNodeWithTag("top_bar_character_selector").assertIsDisplayed()
        composeRule.onNode(
            hasText("Lumina", substring = true) and hasAnyAncestor(hasTestTag("top_bar_character_selector")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_character_selector").performClick()
        composeRule.onNodeWithTag("alt_pill_${main.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("alt_bar_add_button").assertIsDisplayed()
        // Dismiss dropdown by tapping the active alt row
        composeRule.onNodeWithTag("alt_pill_${vm.uiState.value.characters.last().id}").performClick()

        val orderedAfterAdd = vm.uiState.value.characters
        assertEquals(listOf("Drug Freeyth", "Lumina"), orderedAfterAdd.map { it.name })
        assertEquals(main.id, vm.uiState.value.mainCharacterId)

        // Make Lumina the Main character from Saved Roster star button -> Lumina moves to the far left (index 0)
        val luminaId = orderedAfterAdd.last().id
        composeRule.mainClock.advanceTimeBy(5_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("armory_lazy_column").performScrollToKey("cloud_roster_card")
        composeRule.onNodeWithTag("set_main_char_$luminaId")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("PersonalStore should record Lumina as main", luminaId, store.state.value.mainCharacterId)
        composeRule.waitUntil(2_000L) { vm.uiState.value.mainCharacterId == luminaId }
        assertEquals(listOf("Lumina", "Drug Freeyth"), vm.uiState.value.characters.map { it.name })
        assertEquals(luminaId, vm.uiState.value.mainCharacterId)

        // And switching Main back to Drug Freeyth via Settings sheet works too
        composeRule.onNodeWithTag("open_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_main_char_${main.id}")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("PersonalStore should record Drug Freeyth as main from Settings", main.id, store.state.value.mainCharacterId)
        composeRule.waitUntil(2_000L) { vm.uiState.value.mainCharacterId == main.id }
        assertEquals(listOf("Drug Freeyth", "Lumina"), vm.uiState.value.characters.map { it.name })
        vm.openSettingsSheet(false)
        composeRule.waitForIdle()

        // Opening the selector and tapping Add alt again while ALREADY on Armory re-opens the fresh Add Alt form
        composeRule.onNodeWithTag("top_bar_character_selector").performClick()
        composeRule.onNodeWithTag("alt_bar_add_button").performClick()
        composeRule.onNodeWithTag("armory_link_input_card").assertIsDisplayed()
        composeRule.onNodeWithText("Add / Import Alt Character").assertIsDisplayed()
    }

    @Test
    fun mainCharacterAndAltOrderPersistAcrossAppRestart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_roster_order_${System.nanoTime()}"
        val shaman = drugFreeyth().copy(updatedAtEpochMs = 1_000L)
        val priest = shaman.copy(id = "priest_alt", name = "Lumina", wowClass = WowClass.PRIEST, updatedAtEpochMs = 2_000L)
        val mage = shaman.copy(id = "mage_alt", name = "Frosty", wowClass = WowClass.MAGE, updatedAtEpochMs = 3_000L)

        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        store1.appendCharacterOrder(shaman.id)
        store1.appendCharacterOrder(priest.id, existingOrder = listOf(shaman.id))
        store1.appendCharacterOrder(mage.id, existingOrder = listOf(shaman.id, priest.id))

        // Even when repository returns newest-first (DESC), main stays left and alts stay right
        val descFromDb = listOf(mage, priest, shaman)
        assertEquals(
            listOf(shaman.id, priest.id, mage.id),
            store1.state.value.orderCharacters(descFromDb).map { it.id }
        )

        // Promote Priest to Main and reload from SharedPreferences
        store1.setMainCharacter(priest.id, existingOrder = listOf(shaman.id, priest.id, mage.id))
        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(priest.id, store2.state.value.mainCharacterId)
        assertEquals(
            listOf(priest.id, shaman.id, mage.id),
            store2.state.value.orderCharacters(descFromDb).map { it.id }
        )
    }

    @Test
    fun enhancementProfileAccountsForMaelstromWeaponSlowMainHandAndNoApDoubleCount() {
        val hero = drugFreeyth()
        val config = SimConfig(leveling = true, bossLevelDelta = 0)
        val profile = GearScoringProfiles.resolve(hero, GearScoreRole.PHYSICAL)
        assertEquals("shaman_enhancement", profile.id)
        assertEquals(2, profile.version)
        assertTrue(profile.slowMainHandFactor > 0.0)

        val zeroMaelstrom = GearScore.forCharacter(
            hero, config,
            ranks = mapOf(134216 to 3, 134205 to 2, 134202 to 0),
            talentsAvailable = true
        )
        val oneMaelstrom = GearScore.forCharacter(
            hero, config,
            ranks = mapOf(134216 to 3, 134205 to 2, 134202 to 1),
            talentsAvailable = true
        )
        val fiveMaelstrom = GearScore.forCharacter(
            hero, config,
            ranks = mapOf(134216 to 3, 134205 to 2, 134202 to 5),
            talentsAvailable = true
        )
        val sp0 = zeroMaelstrom.marginalWeights(4.0).first { it.first.equals("Spell damage", ignoreCase = true) }.second
        val sp1 = oneMaelstrom.marginalWeights(4.0).first { it.first.equals("Spell damage", ignoreCase = true) }.second
        val sp5 = fiveMaelstrom.marginalWeights(4.0).first { it.first.equals("Spell damage", ignoreCase = true) }.second
        assertTrue("Rank 1 Maelstrom Weapon should raise Spell Power weight ($sp1 > $sp0)", sp1 > sp0)
        assertTrue("Rank 5 Maelstrom Weapon should raise Spell Power weight above rank 1 ($sp5 > $sp1)", sp5 > sp1)
        assertTrue(
            "Disclosure should mention Maelstrom Weapon rank",
            fiveMaelstrom.talentDisclosure(hero)!!.contains("Maelstrom 5/5")
        )

        // Slow main-hand weapon hit damage bonus lives inside GearScore.compare
        val fastMh = CharacterStats(weaponDps = 35.0)
        val slowMh = CharacterStats(weaponDps = 35.0)
        val mhDiff = fiveMaelstrom.compare(fastMh, slowMh, currentHit = 4.0, slot = GearSlot.MAIN_HAND, oldSpeed = 1.8, newSpeed = 2.9)
        assertNotNull(mhDiff)
        assertTrue(
            "Slower main-hand with same DPS should earn positive Main-hand hit damage points",
            mhDiff!!.any { it.first == "Main-hand hit damage" && it.second > 0.0 }
        )

        // Armory reported/base AP never double-counts in slot comparisons
        val inflatedBaseHero = hero.copy(baseStats = hero.baseStats.copy(attackPower = 999.0))
        val scorerInflated = GearScore.forCharacter(
            inflatedBaseHero, config,
            ranks = mapOf(134216 to 3, 134205 to 2, 134202 to 5),
            talentsAvailable = true
        )
        val deltaA = fiveMaelstrom.compare(CharacterStats(intellect = 10.0), CharacterStats(intellect = 20.0), 4.0)!!.sumOf { it.second }
        val deltaB = scorerInflated.compare(CharacterStats(intellect = 10.0), CharacterStats(intellect = 20.0), 4.0)!!.sumOf { it.second }
        assertEquals("Slot comparison must not depend on baseStats.attackPower", deltaA, deltaB, 1e-6)
    }

    @Test
    fun levelingPriestProfileScoresWandsInSoloModeAndNotInHealingMode() {
        val priest = ForeverCharacter(
            id = "priest_1",
            name = "Lumina",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.PRIEST,
            spec = "Shadow",
            level = 35,
            averageItemLevel = 30,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val config = SimConfig(leveling = true, bossLevelDelta = 0)
        val soloScorer = GearScore.forCharacter(priest, config, ranks = emptyMap(), intent = CharacterPlayIntent.SOLO_DAMAGE)
        val healScorer = GearScore.forCharacter(priest, config, ranks = emptyMap(), intent = CharacterPlayIntent.HEALING)

        assertEquals("priest_solo_leveling", soloScorer.profile.id)
        assertEquals("priest_healing", healScorer.profile.id)
        assertTrue(soloScorer.profile.wandDpsWeight > 0.0)
        assertEquals(0.0, healScorer.profile.wandDpsWeight, 1e-6)
        assertTrue(GearScore.scoringProfileKey(priest, config, CharacterPlayIntent.SOLO_DAMAGE).startsWith("v2|"))

        val oldWand = CharacterStats(weaponDps = 22.0)
        val newWand = CharacterStats(weaponDps = 45.0)
        val soloDelta = soloScorer.compare(oldWand, newWand, currentHit = 0.0, slot = GearSlot.RANGED)!!.sumOf { it.second }
        val healDelta = healScorer.compare(oldWand, newWand, currentHit = 0.0, slot = GearSlot.RANGED)!!.sumOf { it.second }
        assertTrue("Leveling solo Priest should value +23 Wand DPS strongly (got $soloDelta)", soloDelta > 40.0)
        assertEquals("Healing Priest should give 0 pts to pure Wand DPS", 0.0, healDelta, 1e-6)
    }

    @Test
    fun auctionUpgradeScanScoresFixedDpsWandsForPriestAndFlagsRandomSuffixGreens() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        dbFile.delete()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
            db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, quality_name TEXT DEFAULT 'Uncommon',
                    item_level INTEGER, required_level INTEGER,
                    item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER,
                    slot TEXT DEFAULT '', is_unique INTEGER DEFAULT 0, required_reputation TEXT DEFAULT '',
                    strength REAL DEFAULT 0, agility REAL DEFAULT 0, stamina REAL DEFAULT 0,
                    intellect REAL DEFAULT 0, spirit REAL DEFAULT 0, attack_power REAL DEFAULT 0,
                    ranged_attack_power REAL DEFAULT 0, spell_damage REAL DEFAULT 0, spell_power REAL DEFAULT 0,
                    healing REAL DEFAULT 0, mp5 REAL DEFAULT 0, armor REAL DEFAULT 0, bonus_armor REAL DEFAULT 0,
                    hit REAL DEFAULT 0, crit REAL DEFAULT 0, haste REAL DEFAULT 0, dps REAL DEFAULT 0,
                    dps_approx REAL DEFAULT 0, speed REAL DEFAULT 0, estimated REAL DEFAULT 0,
                    hidden REAL DEFAULT 0, junk REAL DEFAULT 0, effects TEXT DEFAULT '',
                    other_stats TEXT DEFAULT '', item_set TEXT DEFAULT '',
                    defense REAL DEFAULT 0, dodge REAL DEFAULT 0, parry REAL DEFAULT 0,
                    block REAL DEFAULT 0, block_value REAL DEFAULT 0, expertise REAL DEFAULT 0,
                    fire_res REAL DEFAULT 0, frost_res REAL DEFAULT 0, nature_res REAL DEFAULT 0,
                    shadow_res REAL DEFAULT 0, arcane_res REAL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO proficiency VALUES ('Priest', 'Wand')")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Priest', 'Cloth', 1)")
            // 1. Equipped lower-DPS wand (id 5069)
            db.execSQL("INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, inventory_type, slot, dps, speed) VALUES (5069, 'Lesser Magic Wand', 2, 13, 5, 'Weapon', 'Wand', 26, 'ranged', 17.5, 1.5)")
            // 2. AH fixed-DPS green wand with zero secondary stats (id 11288: Greater Magic Wand)
            db.execSQL("INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, inventory_type, slot, dps, speed) VALUES (11288, 'Greater Magic Wand', 2, 20, 13, 'Weapon', 'Wand', 26, 'ranged', 31.7, 1.6)")
            // 3. AH random-suffix green cloth chest with zero fixed secondary stats (id 99999)
            db.execSQL("INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, inventory_type, slot, armor) VALUES (99999, 'Abjurer''s Tunic', 2, 32, 27, 'Armor', 'Cloth', 5, 'chest', 48)")
        }

        val pool = "forever.normal.horde.eu"
        val store = LedgerScanStore(context.filesDir)
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 600_000L) / 1000L
        val ahlPayload = buildString {
            appendLine("AHL1|forever/normal/horde/eu|$observedSec|2")
            appendLine("11288:15000:15000:4:::::")
            appendLine("99999:20000:20000:2:::::")
        }
        store.save(pool, ahlPayload, nowMs)

        val priest = ForeverCharacter(
            id = "priest_scan_test",
            name = "Lumina",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.PRIEST,
            spec = "",
            level = 30,
            averageItemLevel = 25,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.RANGED,
                    itemId = 5069,
                    name = "Lesser Magic Wand",
                    itemLevel = 13,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(weaponDps = 17.5)
                )
            )
        )

        val result = AuctionUpgradeScan(context).run(
            character = priest,
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false,
            profile = null,
            intent = CharacterPlayIntent.SOLO_DAMAGE
        )

        assertNotNull(result)
        assertEquals(2, result!!.totalListedEligible)
        assertEquals(1, result.scored)
        assertEquals(1, result.offers.size)
        assertEquals("Greater Magic Wand", result.offers.single().item.name)
        assertTrue("Wand upgrade should have positive points", result.offers.single().metricDelta > 20.0)
        assertEquals(1, result.skipReasons["Random suffix / unfixed stats"])
        assertEquals("Priest · Solo Leveling (Wand + Spell)", result.profileLabel)
    }
}
