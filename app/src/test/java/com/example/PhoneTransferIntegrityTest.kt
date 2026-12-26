package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryHttpResponse
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttunePrerequisiteMode
import com.example.data.AttuneSkipReasonBucket
import com.example.data.AttuneSnapshot
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepRefType
import com.example.data.AttuneToonRecord
import com.example.data.CachedGuildMemberProfile
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CloudBackupMetadata
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildCharacterPairing
import com.example.data.GuildLedger
import com.example.data.GuildMemberPlanningNote
import com.example.data.GuildMilestone
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.JournalatorCharacterStats
import com.example.data.JournalatorItemMilestone
import com.example.data.JournalatorStatsSnapshot
import com.example.data.LinkedLuaFile
import com.example.data.MaruTransferBundle
import com.example.data.MaterialVerdictObservation
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.mergeAttuneSnapshotsIdempotent
import com.example.data.mergePersonalStateIdempotent
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SavedVariablesFormat
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyndicatorCharacterSnapshot
import com.example.data.TransferMarketHistory
import com.example.data.TransferMarketLatestQuote
import com.example.data.TransferMarketObservation
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MarketPriceObservationInput
import com.example.data.local.MaruLocalDatabase
import com.example.data.local.RoomMarketHistoryStore
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.MaruFontChoice
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseScalingRules
import com.example.domain.PoiseWeightPackage
import com.example.domain.PriceMeasure
import com.example.domain.ScannedProfessionRecipes
import com.example.domain.ScannedRecipeReagent
import com.example.domain.ScannedTradeSkillRecipe
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import com.example.ui.components.LinkedLuaFilesCard
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * End-to-end data integrity & backward-compatibility regression suite for offline Phone Transfer.
 * Uses real Room file databases, real SharedPreferencesPersonalStore, and production serialization
 * with representative characters Drug Freeyth (lvl 57 Horde Shaman) and Wita (lvl 20 Horde Priest).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneTransferIntegrityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun openFileDb(name: String): MaruLocalDatabase =
        Room.databaseBuilder(context, MaruLocalDatabase::class.java, name)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()

    private fun offlineMarketClient(): SaddlebagAndNewsClient {
        val failingHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Offline") }
            .build()
        return SaddlebagAndNewsClient(httpClient = failingHttp)
    }

    private fun drugFreeyth(t: Long, id: String = "char_eu_drug", level: Int = 57): ForeverCharacter =
        ForeverCharacter(
            id = id,
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = level,
            averageItemLevel = 58,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            talentsSummary = "0/36/12",
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 12784,
                    name = "Arcanite Reaper",
                    itemLevel = 63,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(strength = 13.0, stamina = 13.0, attackPower = 62.0, weaponDps = 53.9)
                ),
                EquippedSlotItem(
                    slot = GearSlot.HEAD,
                    itemId = 16667,
                    name = "Coif of Elements",
                    itemLevel = 60,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(stamina = 15.0, intellect = 15.0, spirit = 9.0, armor = 289.0)
                )
            ),
            baseStats = CharacterStats(strength = 110.0, agility = 88.0, stamina = 195.0, intellect = 160.0),
            updatedAtEpochMs = t
        )

    private fun wita(
        t: Long,
        id: String = "char_eu_wita",
        level: Int = 20,
        wandItemId: Int = 11288,
        wandName: String = "Greater Magic Wand",
        wandDps: Double = 17.5
    ): ForeverCharacter = ForeverCharacter(
        id = id,
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Discipline",
        level = level,
        averageItemLevel = 21,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        talentsSummary = "11/0/0",
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = wandItemId,
                name = wandName,
                itemLevel = if (wandItemId == 11288) 18 else 29,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(weaponDps = wandDps)
            ),
            EquippedSlotItem(
                slot = GearSlot.CHEST,
                itemId = 6324,
                name = "Robes of Arugal",
                itemLevel = 29,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(stamina = 5.0, intellect = 9.0, spirit = 10.0)
            )
        ),
        baseStats = CharacterStats(intellect = 68.0, spirit = 74.0, stamina = 46.0),
        updatedAtEpochMs = t
    )

    private fun sampleAttunePackage(importedAtMs: Long): AttuneDefinitionPackage {
        val brdChain = AttuneChainDefinition(
            chainId = "brd_mc",
            chainName = "Molten Core",
            minLevel = 55,
            maxLevel = 60,
            recommendedMinLevel = 55,
            recommendedMaxLevel = 60,
            factionGate = WowFaction.HORDE,
            verifiedSource = "Attune-Forever-16001-52",
            groupName = "Raids",
            steps = listOf(
                AttuneStepDefinition(
                    stepKey = "brd_mc_1",
                    questTitle = "Attunement to the Core",
                    actionSummary = "Speak with Lothos Riftwaker outside Blackrock Depths",
                    minLevel = 55,
                    questId = 7848,
                    giverHint = "Lothos Riftwaker",
                    factionGate = WowFaction.HORDE,
                    stepKind = AttuneStepKind.PICK_UP,
                    refType = AttuneStepRefType.QUEST,
                    refId = 7848,
                    zoneName = "Blackrock Mountain",
                    directions = "Enter Blackrock Mountain from Searing Gorge and talk to Lothos near the chain."
                ),
                AttuneStepDefinition(
                    stepKey = "brd_mc_2",
                    questTitle = "Core Fragment",
                    actionSummary = "Loot a Core Fragment near the Molten Core portal inside BRD",
                    minLevel = 55,
                    questId = 7848,
                    prerequisiteStepKeys = listOf("brd_mc_1"),
                    stepKind = AttuneStepKind.ITEM,
                    refType = AttuneStepRefType.ITEM,
                    refId = 18987,
                    zoneName = "Blackrock Depths",
                    directions = "Fight past Fineous Darkvire and grab the glowing Core Fragment by the portal."
                )
            )
        )
        val sfkDungeon = AttuneChainDefinition(
            chainId = "sfk_horde",
            chainName = "Shadowfang Keep",
            minLevel = 18,
            maxLevel = 26,
            recommendedMinLevel = 22,
            recommendedMaxLevel = 26,
            factionGate = WowFaction.HORDE,
            verifiedSource = "Attune-Forever-16001-52",
            groupName = "Dungeons",
            steps = listOf(
                AttuneStepDefinition(
                    stepKey = "sfk_1",
                    questTitle = "Arugal Must Die",
                    actionSummary = "Collect the Head of Arugal in Shadowfang Keep",
                    minLevel = 18,
                    questId = 1014,
                    giverHint = "Dalar Dawnweaver",
                    factionGate = WowFaction.HORDE,
                    stepKind = AttuneStepKind.QUEST,
                    refType = AttuneStepRefType.QUEST,
                    refId = 1014,
                    zoneName = "Silverpine Forest",
                    directions = "Pick up from Dalar Dawnweaver in The Sepulcher before heading south to SFK."
                )
            )
        )
        val shamanTotem = AttuneChainDefinition(
            chainId = "shaman_water_totem",
            chainName = "Call of Water",
            minLevel = 20,
            maxLevel = 60,
            factionGate = WowFaction.HORDE,
            classGate = WowClass.SHAMAN,
            allowedClasses = setOf(WowClass.SHAMAN),
            verifiedSource = "Attune-Forever-16001-52",
            groupName = "Class Quests",
            steps = listOf(
                AttuneStepDefinition(
                    stepKey = "water_1",
                    questTitle = "Call of Water",
                    actionSummary = "Visit Islen Waterseer on the Ratchet coast",
                    minLevel = 20,
                    questId = 1528,
                    giverHint = "Islen Waterseer",
                    factionGate = WowFaction.HORDE,
                    classGate = WowClass.SHAMAN,
                    allowedClasses = setOf(WowClass.SHAMAN),
                    stepKind = AttuneStepKind.INTERACT,
                    refType = AttuneStepRefType.NPC,
                    refId = 5892,
                    zoneName = "The Barrens",
                    directions = "Walk south from Ratchet to the small hut overlooking the bay."
                )
            )
        )
        return AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("11503"),
            author = "Cixi",
            sourceFileName = "Attune-16001-52.zip",
            importedAtMs = importedAtMs,
            contentHash = "sha256_attune_test_hash_v1",
            chain = brdChain,
            warnings = listOf("Skipped 2 reputation-gated chains"),
            chains = listOf(brdChain, sfkDungeon, shamanTotem),
            skippedChainBreakdown = listOf(
                AttuneSkipReasonBucket(
                    reasonLabel = "Reputation requirements",
                    count = 2,
                    sampleChains = listOf("Hydraxian Waterlords", "Timbermaw Hold")
                )
            )
        )
    }

    private fun sampleAttuneSnapshot(syncedAtMs: Long): AttuneSnapshot = AttuneSnapshot(
        addonVersion = "16001-52",
        websiteUrl = "https://www.curseforge.com/wow/addons/attune",
        syncedAtMs = syncedAtMs,
        toons = listOf(
            AttuneToonRecord(
                tableKey = "Drug Freeyth-EU-Normal",
                name = "Drug Freeyth",
                guild = "People Centered Violence",
                wowClass = WowClass.SHAMAN,
                rawClass = "SHAMAN",
                level = 57,
                faction = WowFaction.HORDE,
                rawFaction = "Horde",
                race = "Tauren",
                realm = "EU-Normal",
                region = WowRegion.EU,
                ownerRaw = 1,
                surveyEpochSec = syncedAtMs / 1000L,
                addonVersion = "16001-52",
                attunedPercentages = mapOf("brd_mc" to 50),
                doneSteps = setOf("brd_mc_1"),
                nextSteps = setOf("brd_mc_2"),
                skippedChains = emptySet()
            ),
            AttuneToonRecord(
                tableKey = "Wita-EU-Normal",
                name = "Wita",
                guild = "People Centered Violence",
                wowClass = WowClass.PRIEST,
                rawClass = "PRIEST",
                level = 20,
                faction = WowFaction.HORDE,
                rawFaction = "Horde",
                race = "Undead",
                realm = "EU-Normal",
                region = WowRegion.EU,
                ownerRaw = 1,
                surveyEpochSec = syncedAtMs / 1000L,
                addonVersion = "16001-52",
                attunedPercentages = mapOf("sfk_horde" to 0),
                doneSteps = emptySet(),
                nextSteps = setOf("sfk_1"),
                skippedChains = emptySet()
            )
        )
    )

    private fun samplePoisePackage(importedAtMs: Long): PoiseWeightPackage = PoiseWeightPackage(
        addonVersion = "2.4.1",
        interfaceVersion = "11503",
        author = "PoiseAuthor",
        defaultsRevision = 14,
        importedAtMs = importedAtMs,
        sourceFileName = "Poise-2.4.1.zip",
        tocFileOrder = listOf("Defaults.lua", "Scales.lua"),
        scalesByClass = mapOf(
            WowClass.SHAMAN to listOf(
                PoiseScaleDefinition(
                    wowClass = WowClass.SHAMAN,
                    key = "shaman_enh_2h",
                    name = "Enhancement 2H",
                    tab = 2,
                    leveling = false,
                    weights = mapOf(
                        "ITEM_MOD_STRENGTH_SHORT" to 2.2,
                        "ITEM_MOD_AGILITY_SHORT" to 1.6,
                        "ITEM_MOD_STAMINA_SHORT" to 0.7,
                        "ITEM_MOD_ATTACK_POWER_SHORT" to 1.0,
                        "ITEM_MOD_INTELLECT_SHORT" to 0.4
                    )
                )
            ),
            WowClass.PRIEST to listOf(
                PoiseScaleDefinition(
                    wowClass = WowClass.PRIEST,
                    key = "priest_disc_lvl",
                    name = "Discipline Leveling",
                    tab = 1,
                    leveling = true,
                    spell = true,
                    weights = mapOf(
                        "ITEM_MOD_SPIRIT_SHORT" to 2.5,
                        "ITEM_MOD_INTELLECT_SHORT" to 1.8,
                        "ITEM_MOD_STAMINA_SHORT" to 0.9,
                        "ITEM_MOD_SPELL_POWER_SHORT" to 1.4
                    )
                )
            )
        ),
        scalingRules = PoiseScalingRules(),
        contentHash = "poise_hash_v241"
    )

    /**
     * Scenarios 1, 2, 3, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 19:
     * Full end-to-end export -> restore into fresh workspace -> restart -> reimport without duplicates,
     * verifying characters, Sketchbook memories, Hearth keepsakes (confirmed vs baseline), seen/unseen,
     * Attune definitions & dungeon ranges & per-character skipped chains, Poise scoring equivalence,
     * Room market price history with original timestamps & market isolation, exact + presence-only mats,
     * material verdicts, Syndicator/Journalator snapshots, and honest SAF relink hints without leaking URIs.
     */
    @Test
    fun fullWorkspaceTransfer_roundTrip_restart_andReimport_preservesAllPersonalDataAndPrivacy() = runBlocking {
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val tExport = 1_776_000_000_000L
        val tRestore = tExport + 3 * dayMs // restored 3 days later on new phone
        val tHist1 = tExport - 12 * dayMs
        val tHist2 = tExport - 5 * dayMs
        val tHist3 = tExport - 1 * dayMs

        val srcDb = openFileDb("it_src.db")
        val dstDb = openFileDb("it_dst.db")
        val srcPrefs = "it_src_prefs_${System.nanoTime()}"
        val dstPrefs = "it_dst_prefs_${System.nanoTime()}"

        val srcRepo = LocalWorkspaceRepository(srcDb.maruLocalDao(), clockMillis = { tExport })
        val srcHistory = RoomMarketHistoryStore(srcDb.maruLocalDao())
        val srcStore = SharedPreferencesPersonalStore(context, srcPrefs)

        val drug = drugFreeyth(tExport - 10_000L)
        val witaChar = wita(tExport - 20_000L)
        val drugKey = CampfireMemory.key(drug)
        val witaKey = CampfireMemory.key(witaChar)

        srcRepo.saveCharacter(drug).getOrThrow()
        srcRepo.saveCharacter(witaChar).getOrThrow()
        srcRepo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, drug.id).getOrThrow()
        srcRepo.saveSimProfile(
            characterId = drug.id,
            label = "Enhancement Pre-Raid",
            fightStyle = FightStyle.PATCHWERK,
            fightDurationSec = 180,
            buffFlags = listOf("Windfury", "Battle Shout"),
            simulatedDps = 412.5,
            overrideSlot = null,
            overrideItemId = null
        ).getOrThrow()

        // Appearance, roles, order, main, ignores, skipped Attune chains (character-specific!)
        srcStore.updateAppearance {
            AppearanceSettings(
                useClassColor = true,
                matchMaruClassLook = true,
                darkTheme = false,
                showResetTimers = false,
                fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED
            )
        }
        srcStore.setEnchantReminders(false)
        srcStore.setMainCharacter(drug.id, listOf(drug.id, witaChar.id))
        srcStore.setPlayIntent(drug.id, CharacterPlayIntent.SOLO_DAMAGE)
        srcStore.setPlayIntent(witaChar.id, CharacterPlayIntent.HEALING)
        srcStore.ignoreCampfireFind(drug.id, 19019)
        srcStore.skipAttuneChain(drug.id, "shaman_water_totem") // Drug skips Call of Water; Wita skips nothing

        // Professions: exact material quantities on Drug Freeyth + legacy presence-only marker on Wita + scanned recipes
        srcStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = drug.id,
                professions = listOf(
                    CharacterProfessionEntry("Alchemy", 285),
                    CharacterProfessionEntry("Herbalism", 300)
                ),
                knownRecipeIds = setOf(13444, 13446),
                ownedMaterials = mapOf(13464 to 18, 13465 to 9),
                scannedRecipes = mapOf(
                    "Alchemy" to ScannedProfessionRecipes(
                        profession = "Alchemy",
                        skill = 285,
                        maxSkill = 300,
                        scannedAtEpochSec = (tExport - 30_000L) / 1000L,
                        learnedCount = 1,
                        unlearnedCount = 0,
                        entries = listOf(
                            ScannedTradeSkillRecipe(
                                name = "Major Mana Potion",
                                learned = true,
                                difficulty = "optimal",
                                craftedItemId = 13444,
                                minMade = 1,
                                maxMade = 1,
                                reagents = listOf(
                                    ScannedRecipeReagent(id = 13463, name = "Dreamfoil", count = 3),
                                    ScannedRecipeReagent(id = 13467, name = "Icecap", count = 2)
                                )
                            )
                        )
                    )
                ),
                presentMaterialIds = emptySet()
            )
        )
        srcStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = witaChar.id,
                professions = listOf(
                    CharacterProfessionEntry("Tailoring", 125),
                    CharacterProfessionEntry("Enchanting", 110)
                ),
                knownRecipeIds = setOf(2589),
                ownedMaterials = mapOf(2589 to 24),
                presentMaterialIds = setOf(2592) // Legacy presence-only Wool Cloth marker
            )
        )

        // Material verdict history
        val verdictKey = MaterialVerdictObservation.key(drug.id, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13464)
        srcStore.recordMaterialVerdictObservations(
            mapOf(
                verdictKey to MaterialVerdictObservation(
                    verdictName = "KEEP",
                    bestRecipeId = 13444,
                    bestRecipeName = "Major Mana Potion",
                    markedGainCopper = 42_000L,
                    observedAtEpochMs = tExport - 40_000L
                )
            )
        )

        // Hearth baselines, Sketchbook memories (character-specific), Keepsakes (confirmed vs baseline), seen/unseen
        val drugBaseline = CharacterHearthBaseline(
            characterKey = drugKey,
            characterId = drug.id,
            firstSeenEpochMs = tExport - 20 * dayMs,
            firstSeenLevel = 52,
            lastObservedLevel = 57,
            firstSeenProfessionSkills = mapOf("Alchemy" to 225, "Herbalism" to 270),
            lastObservedProfessionSkills = mapOf("Alchemy" to 285, "Herbalism" to 300),
            lastBankImportHash = "bank_drug_v1",
            lastBankObservedEpochMs = tExport - 3_600_000L
        )
        val witaBaseline = CharacterHearthBaseline(
            characterKey = witaKey,
            characterId = witaChar.id,
            firstSeenEpochMs = tExport - 10 * dayMs,
            firstSeenLevel = 16,
            lastObservedLevel = 20,
            firstSeenProfessionSkills = mapOf("Tailoring" to 75),
            lastObservedProfessionSkills = mapOf("Tailoring" to 125)
        )
        val drugMemory = SketchbookMemoryRecord(
            id = "mem_drug_reaper",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = WowClass.SHAMAN,
            observedAtEpochMs = tExport - 4 * dayMs,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Equipped Arcanite Reaper",
            caption = "Swapped in a massive 2H axe upgrade.",
            incomingItem = drug.equippedItems.first(),
            scoreRoleLabel = "Enhancement",
            scoreDeltaPoints = 28.4
        )
        val witaMemory = SketchbookMemoryRecord(
            id = "mem_wita_lvl20",
            characterId = witaChar.id,
            characterKey = witaKey,
            characterName = witaChar.name,
            wowClass = WowClass.PRIEST,
            observedAtEpochMs = tExport - 2 * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Reached level 20",
            caption = "Wita hit level 20 in Silverpine.",
            oldLevel = 19,
            newLevel = 20,
            isMilestoneCrossing = true
        )
        val confirmedKeepsake = HearthKeepsakeRecord(
            id = HearthCompanion.keepsakeId(HearthKeepsakeKind.LEVEL_20_SATCHEL, witaKey),
            kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
            title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
            story = "Witnessed Wita cross level 20.",
            characterId = witaChar.id,
            characterName = witaChar.name,
            observedValue = 20,
            earnedAtEpochMs = tExport - 2 * dayMs,
            isBaselineSighting = false
        )
        val herbKind = HearthKeepsakeKind.forProfession("Herbalism")!!
        val baselineKeepsake = HearthKeepsakeRecord(
            id = HearthCompanion.keepsakeId(herbKind, drugKey),
            kind = herbKind,
            title = herbKind.defaultTitle,
            story = "First saw Drug Freeyth at Herbalism 300/300.",
            characterId = drug.id,
            characterName = drug.name,
            professionName = "Herbalism",
            observedValue = 300,
            earnedAtEpochMs = tExport - 15 * dayMs,
            isBaselineSighting = true
        )
        srcStore.saveCharacterHearthBaseline(drugBaseline)
        srcStore.saveCharacterHearthBaseline(witaBaseline)
        srcStore.recordSketchbookMemories(listOf(drugMemory, witaMemory))
        srcStore.recordHearthKeepsakes(listOf(baselineKeepsake, confirmedKeepsake))
        srcStore.acknowledgeHearthArrival("level|$witaKey|20")
        srcStore.markAppOpened(tExport - 5_000L)

        // Attune package + snapshot
        val attunePkg = sampleAttunePackage(tExport - 5 * dayMs)
        val attuneSnap = sampleAttuneSnapshot(tExport - 1 * dayMs)
        srcStore.saveAttunePackage(attunePkg)
        srcStore.saveAttuneSnapshot(attuneSnap)

        // Poise package + per-character selections
        val poisePkg = samplePoisePackage(tExport - 6 * dayMs)
        srcStore.savePoisePackage(poisePkg)
        srcStore.setCharacterPoiseSelection(drug.id, CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "shaman_enh_2h"))
        srcStore.setCharacterPoiseSelection(witaChar.id, CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "priest_disc_lvl"))

        // Compute pre-transfer Poise gear scores & offline Attune recommendations
        val simCfg = SimConfig(fightStyle = FightStyle.PATCHWERK, bossLevelDelta = 0)
        val preDrugScore = GearScore.forRole(
            hero = drug,
            config = simCfg,
            role = GearScoreRole.PHYSICAL,
            ranks = emptyMap(),
            poisePackage = poisePkg,
            poiseSelection = srcStore.state.value.poiseSelectionFor(drug.id)
        )
        val preWitaScore = GearScore.forRole(
            hero = witaChar,
            config = simCfg,
            role = GearScoreRole.HEALER,
            ranks = emptyMap(),
            poisePackage = poisePkg,
            poiseSelection = srcStore.state.value.poiseSelectionFor(witaChar.id)
        )
        val preDrugReaperPts = preDrugScore.scoreItem(drug.equippedItems.first().stats)
        val preWitaRobePts = preWitaScore.scoreItem(witaChar.equippedItems[1].stats)
        val preDrugAttuneEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = attuneSnap,
            character = drug,
            chains = attunePkg.allChains,
            nowMs = tExport,
            locallySkippedChainIds = srcStore.state.value.skippedAttuneChainsFor(drug.id)
        )
        val preWitaAttuneEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = attuneSnap,
            character = witaChar,
            chains = attunePkg.allChains,
            nowMs = tExport,
            locallySkippedChainIds = srcStore.state.value.skippedAttuneChainsFor(witaChar.id)
        )

        // Syndicator + Journalator snapshots + device-local SAF linked files + device-local cloudBackup UID (must NOT leak!)
        srcStore.saveSyndicatorSnapshot(
            SyndicatorCharacterSnapshot(
                characterId = drug.id,
                bagsByItemId = mapOf(13464 to 12),
                bankByItemId = mapOf(13464 to 6, 13465 to 9),
                mailByItemId = mapOf(13444 to 4),
                moneyCopper = 1_245_000L,
                syncedAtMs = tExport - 3_600_000L,
                observedItemNames = listOf("Golden Sansam", "Mountain Silversage")
            )
        )
        srcStore.saveJournalatorStatsSnapshot(
            JournalatorStatsSnapshot(
                totalGrossSoldCopper = 4_850_000L,
                totalUnitsSold = 142L,
                totalSpentCopper = 1_120_000L,
                totalUnitsBought = 65L,
                distinctTrackedItems = 28,
                realmBuckets = listOf("EU-Normal"),
                biggestSingleSale = JournalatorItemMilestone(
                    itemKey = "12784",
                    itemId = 12784,
                    itemName = "Arcanite Reaper",
                    copperValue = 1_800_000L,
                    unitCount = 1L,
                    successes = 1L,
                    failures = 0L
                ),
                syncedAtMs = tExport - 7_200_000L,
                characterStats = listOf(
                    JournalatorCharacterStats(
                        characterKey = "Drug Freeyth-EU-Normal",
                        characterName = "Drug Freeyth",
                        realm = "EU-Normal",
                        wowClass = WowClass.SHAMAN,
                        totalGrossSoldCopper = 4_850_000L,
                        totalUnitsSold = 142L
                    )
                )
            )
        )
        srcStore.saveLinkedLuaFiles(
            listOf(
                LinkedLuaFile(
                    uriString = "content://com.android.externalstorage.documents/document/primary%3ADownload%2FSyndicator.lua",
                    displayName = "Syndicator.lua",
                    detectedKind = SavedVariablesFormat.SYNDICATOR.displayName,
                    lastSyncedAtMs = tExport - 3_600_000L
                ),
                LinkedLuaFile(
                    uriString = "content://com.android.externalstorage.documents/document/primary%3ADownload%2FAttune.lua",
                    displayName = "Attune.lua",
                    detectedKind = SavedVariablesFormat.ATTUNE.displayName,
                    lastSyncedAtMs = tExport - 1 * dayMs
                ),
                LinkedLuaFile(
                    uriString = "content://com.android.externalstorage.documents/document/primary%3ADownload%2FTrainerSpells.lua",
                    displayName = "TrainerSpells.lua",
                    detectedKind = SavedVariablesFormat.TRAINER_SPELLS.displayName,
                    lastSyncedAtMs = tExport - 30_000L
                ),
                LinkedLuaFile(
                    uriString = "content://com.android.externalstorage.documents/document/primary%3ADownload%2FJournalator_Statistics.lua",
                    displayName = "Journalator_Statistics.lua",
                    detectedKind = SavedVariablesFormat.JOURNALATOR_STATISTICS.displayName,
                    lastSyncedAtMs = tExport - 7_200_000L
                )
            )
        )
        srcStore.updateCloudBackupMetadata {
            CloudBackupMetadata(
                lastBackupEpochMs = tExport - 1_000L,
                lastMigratedUid = "secret_google_uid_do_not_export",
                pendingMigrationUid = "pending_uid_secret"
            )
        }

        // Room market price history across TWO isolated markets with distinct historical timestamps
        srcHistory.recordSnapshotAndPrune(
            marketKey = "EU|Normal|HORDE",
            marketLabel = "EU • Normal • Horde",
            snapshotKey = "eu_snap_1",
            observations = listOf(
                MarketPriceObservationInput(itemId = 13444, observedAtEpochMs = tHist1, unitPriceCopper = 42_000L, listedQuantity = 18),
                MarketPriceObservationInput(itemId = 13464, observedAtEpochMs = tHist1, unitPriceCopper = 8_500L, listedQuantity = 40)
            ),
            retentionNowMs = tExport
        )
        srcHistory.recordSnapshotAndPrune(
            marketKey = "EU|Normal|HORDE",
            marketLabel = "EU • Normal • Horde",
            snapshotKey = "eu_snap_2",
            observations = listOf(
                MarketPriceObservationInput(itemId = 13444, observedAtEpochMs = tHist2, unitPriceCopper = 45_500L, listedQuantity = 12)
            ),
            retentionNowMs = tExport
        )
        srcHistory.recordSnapshotAndPrune(
            marketKey = "EU|Normal|HORDE",
            marketLabel = "EU • Normal • Horde",
            snapshotKey = "eu_snap_3",
            observations = listOf(
                MarketPriceObservationInput(itemId = 13444, observedAtEpochMs = tHist3, unitPriceCopper = 49_000L, listedQuantity = 9)
            ),
            retentionNowMs = tExport
        )
        srcHistory.recordSnapshotAndPrune(
            marketKey = "US|PvP|ALLIANCE",
            marketLabel = "US • PvP • Alliance",
            snapshotKey = "us_snap_1",
            observations = listOf(
                MarketPriceObservationInput(itemId = 13444, observedAtEpochMs = tHist2, unitPriceCopper = 71_000L, listedQuantity = 5)
            ),
            retentionNowMs = tExport
        )

        // Export from source phone
        val srcVm = MaruViewModel(
            repository = srcRepo,
            marketClient = offlineMarketClient(),
            personalStore = srcStore,
            marketHistoryStore = srcHistory,
            clockMillis = { tExport },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val exportedJson = srcVm.buildPhoneTransferBundleJson().getOrThrow()

        // Privacy assertions: no SAF URIs, no Google UIDs, no raw paths
        assertFalse("Export must never contain SAF content:// URIs", exportedJson.contains("content://"))
        assertFalse("Export must never contain Firebase/Google UIDs", exportedJson.contains("secret_google_uid_do_not_export"))
        assertFalse("Export must never contain pending migration UIDs", exportedJson.contains("pending_uid_secret"))

        // Import onto a completely fresh target phone 3 days later
        val dstRepo = LocalWorkspaceRepository(dstDb.maruLocalDao(), clockMillis = { tRestore })
        val dstHistory = RoomMarketHistoryStore(dstDb.maruLocalDao())
        val dstStore = SharedPreferencesPersonalStore(context, dstPrefs)
        val dstVm = MaruViewModel(
            repository = dstRepo,
            marketClient = offlineMarketClient(),
            personalStore = dstStore,
            marketHistoryStore = dstHistory,
            clockMillis = { tRestore },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        val firstMsg = dstVm.importPhoneTransferBundleJsonSuspend(exportedJson).getOrThrow()
        assertTrue("First restore should mention 2 heroes: $firstMsg", firstMsg.contains("2 heroes"))
        assertTrue("First restore should mention Sketchbook memories: $firstMsg", firstMsg.contains("2 Sketchbook memories"))
        assertTrue("First restore should mention Hearth keepsakes: $firstMsg", firstMsg.contains("2 Hearth keepsakes"))
        assertTrue("First restore should mention Attune chains: $firstMsg", firstMsg.contains("3 Attune chains"))
        assertTrue("First restore should mention price history days: $firstMsg", firstMsg.contains("3 days of price history"))
        assertTrue("First restore should mention relink count: $firstMsg", firstMsg.contains("4 linked addon files need reconnecting"))

        // Scenario 3: Re-import identical backup -> 0 duplicates added across Room + SharedPreferences
        val secondMsg = dstVm.importPhoneTransferBundleJsonSuspend(exportedJson).getOrThrow()
        assertTrue("Re-import must report 0 duplicates: $secondMsg", secondMsg.contains("0 duplicates"))
        assertEquals(2, dstRepo.observeCharacters("local").first().size)
        assertEquals(2, dstStore.state.value.sketchbookMemories.size)
        assertEquals(2, dstStore.state.value.hearthKeepsakes.size)
        assertEquals(5, dstDb.maruLocalDao().countAllMarketObservations())

        // Scenario 2: Simulate full app restart (close DBs, open fresh DB + SharedPreferencesPersonalStore)
        srcDb.close()
        dstDb.close()

        val restartedDb = openFileDb("it_dst.db")
        val restartedRepo = LocalWorkspaceRepository(restartedDb.maruLocalDao(), clockMillis = { tRestore + 10_000L })
        val restartedHistory = RoomMarketHistoryStore(restartedDb.maruLocalDao())
        val restartedStore = SharedPreferencesPersonalStore(context, dstPrefs)
        val state = restartedStore.state.value

        // Characters & preferences
        val chars = restartedRepo.observeCharacters("local").first().associateBy { it.id }
        assertEquals(2, chars.size)
        assertEquals("Drug Freeyth", chars[drug.id]?.name)
        assertEquals(57, chars[drug.id]?.level)
        assertEquals("Wita", chars[witaChar.id]?.name)
        assertEquals(20, chars[witaChar.id]?.level)
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, state.appearance.fontChoice)
        assertFalse(state.appearance.darkTheme)
        assertFalse(state.enchantReminders)

        // Scenario 6, 7, 8: Sketchbook character ownership, keepsake confirmed vs baseline & dates, seen/unseen
        val restoredDrugMem = state.sketchbookMemories.firstOrNull { it.id == "mem_drug_reaper" }
        val restoredWitaMem = state.sketchbookMemories.firstOrNull { it.id == "mem_wita_lvl20" }
        assertEquals(drug.id, restoredDrugMem?.characterId)
        assertEquals(witaChar.id, restoredWitaMem?.characterId)
        val restoredConfirmedKs = state.hearthKeepsakes[confirmedKeepsake.id]
        val restoredBaselineKs = state.hearthKeepsakes[baselineKeepsake.id]
        assertNotNull(restoredConfirmedKs)
        assertFalse("Confirmed keepsake must stay confirmed", restoredConfirmedKs!!.isBaselineSighting)
        assertEquals(confirmedKeepsake.earnedAtEpochMs, restoredConfirmedKs.earnedAtEpochMs)
        assertNotNull(restoredBaselineKs)
        assertTrue("Baseline sighting must stay baseline", restoredBaselineKs!!.isBaselineSighting)
        assertEquals(baselineKeepsake.earnedAtEpochMs, restoredBaselineKs.earnedAtEpochMs)
        assertTrue("Seen arrival key must stay acknowledged", "level|$witaKey|20" in state.acknowledgedArrivalKeys)
        assertFalse("Unseen arrival key must stay unseen", "gear|$drugKey|99999" in state.acknowledgedArrivalKeys)

        // Scenario 9, 10, 11: Attune package + snapshot + dungeon level ranges + per-character skipped chains
        val restoredPkg = state.attunePackage
        val restoredSnap = state.attuneSnapshot
        assertNotNull("Attune definition package must survive restart", restoredPkg)
        assertNotNull("Attune snapshot must survive restart", restoredSnap)
        assertEquals("16001-52", restoredPkg!!.addonVersion)
        assertEquals("sha256_attune_test_hash_v1", restoredPkg.contentHash)
        assertEquals(3, restoredPkg.chainCount)
        assertEquals(1, restoredPkg.skippedChainBreakdown.size)
        val sfkRestored = restoredPkg.allChains.first { it.chainId == "sfk_horde" }
        assertEquals(22, sfkRestored.recommendedMinLevel)
        assertEquals(26, sfkRestored.recommendedMaxLevel)
        assertEquals(26, sfkRestored.maxLevel)
        val resolvedRange = AttuneCampfirePlanner.resolveChainLevelInfo(sfkRestored, sfkRestored.steps)
        assertEquals(18, resolvedRange.effectiveMinLevel)
        assertEquals(26, resolvedRange.effectiveMaxLevel)
        assertFalse("Explicit recommended range should bypass hardcoded dungeon fallback", resolvedRange.isKnownClassicLevelingDungeon)
        assertEquals(setOf("shaman_water_totem"), state.skippedAttuneChainsFor(drug.id))
        assertTrue(state.skippedAttuneChainsFor(witaChar.id).isEmpty())

        val postDrugAttuneEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = restoredSnap,
            character = chars[drug.id],
            chains = restoredPkg.allChains,
            nowMs = tExport,
            locallySkippedChainIds = state.skippedAttuneChainsFor(drug.id)
        )
        val postWitaAttuneEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = restoredSnap,
            character = chars[witaChar.id],
            chains = restoredPkg.allChains,
            nowMs = tExport,
            locallySkippedChainIds = state.skippedAttuneChainsFor(witaChar.id)
        )
        assertEquals(preDrugAttuneEval, postDrugAttuneEval)
        assertEquals(preWitaAttuneEval, postWitaAttuneEval)
        assertTrue(postDrugAttuneEval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        assertEquals("brd_mc", (postDrugAttuneEval as AttuneCampfireEvaluation.VerifiedStepAvailable).chain.chainId)

        // Scenario 12: Poise selections & identical gear scoring before and after restore
        assertNotNull("Poise package must survive restart", state.poisePackage)
        assertEquals("shaman_enh_2h", state.poiseSelectionFor(drug.id).selectedScaleKey)
        assertEquals("priest_disc_lvl", state.poiseSelectionFor(witaChar.id).selectedScaleKey)
        val postDrugScore = GearScore.forRole(
            hero = chars[drug.id]!!,
            config = simCfg,
            role = GearScoreRole.PHYSICAL,
            ranks = emptyMap(),
            poisePackage = state.poisePackage,
            poiseSelection = state.poiseSelectionFor(drug.id)
        )
        val postWitaScore = GearScore.forRole(
            hero = chars[witaChar.id]!!,
            config = simCfg,
            role = GearScoreRole.HEALER,
            ranks = emptyMap(),
            poisePackage = state.poisePackage,
            poiseSelection = state.poiseSelectionFor(witaChar.id)
        )
        assertEquals(preDrugReaperPts, postDrugScore.scoreItem(chars[drug.id]!!.equippedItems.first().stats), 0.0001)
        assertEquals(preWitaRobePts, postWitaScore.scoreItem(chars[witaChar.id]!!.equippedItems[1].stats), 0.0001)

        // Scenario 13 & 14: Room market price history without duplicates, original timestamps, isolated markets
        val euItem = restartedHistory.loadItemHistory("EU|Normal|HORDE", 13444, PriceMeasure.LOWEST_UNIT_BUYOUT)
        val usItem = restartedHistory.loadItemHistory("US|PvP|ALLIANCE", 13444, PriceMeasure.LOWEST_UNIT_BUYOUT)
        assertNotNull(euItem)
        assertNotNull(usItem)
        assertEquals(listOf(tHist1, tHist2, tHist3), euItem!!.observations.map { it.observedAtEpochMs })
        assertEquals(listOf(42_000L, 45_500L, 49_000L), euItem.observations.map { it.unitPriceCopper })
        assertEquals(tHist3, euItem.latestQuote?.observedAtEpochMs)
        assertTrue("Historical timestamp must remain older than restore time", euItem.latestQuote!!.observedAtEpochMs < tRestore)
        assertEquals(listOf(tHist2), usItem!!.observations.map { it.observedAtEpochMs })
        assertEquals(listOf(71_000L), usItem.observations.map { it.unitPriceCopper })

        // Scenario 15: Exact quantities vs legacy presence-only material knowledge + scanned recipes + verdicts
        val drugProf = state.professionProfiles[drug.id]
        val witaProf = state.professionProfiles[witaChar.id]
        assertEquals(mapOf(13464 to 18, 13465 to 9), drugProf?.ownedMaterials)
        assertEquals(1, drugProf?.scannedRecipes?.get("Alchemy")?.learnedCount)
        assertEquals(mapOf(2589 to 24), witaProf?.ownedMaterials)
        assertEquals(setOf(2592), witaProf?.presentMaterialIds)
        assertEquals("KEEP", state.materialVerdictMemory[verdictKey]?.verdictName)

        // Syndicator + Journalator + Scenario 19: Honest relink handling (no bogus URIs, snapshots preserved)
        assertEquals(1_245_000L, state.syndicatorSnapshots[drug.id]?.moneyCopper)
        assertEquals(4_850_000L, state.journalatorStatsSnapshot?.totalGrossSoldCopper)
        assertTrue("Transferred SAF URIs must never be fabricated on receiving phone", state.linkedLuaFiles.isEmpty())
        assertEquals(4, state.unresolvedLuaRelinkHints().size)
        assertNull("Device-specific cloudBackup UID must not be imported", state.cloudBackup.lastMigratedUid)

        // Linking a replacement file clears only its hint while preserving snapshots
        restartedStore.upsertLinkedLuaFiles(
            listOf(
                LinkedLuaFile(
                    uriString = "content://newphone/Syndicator.lua",
                    displayName = "Syndicator.lua",
                    detectedKind = SavedVariablesFormat.SYNDICATOR.displayName
                )
            )
        )
        assertEquals(3, restartedStore.state.value.unresolvedLuaRelinkHints().size)
        assertEquals(1_245_000L, restartedStore.state.value.syndicatorSnapshots[drug.id]?.moneyCopper)

        // Verify compact relink banner in Settings UI with Sync all now disabled when no files are linked
        composeRule.setContent {
            MaruTheme {
                LinkedLuaFilesCard(
                    linkedFiles = emptyList(),
                    isSyncing = false,
                    lastSyncSummary = null,
                    onLinkFiles = {},
                    onSyncAllNow = {},
                    onRemoveFile = {},
                    relinkHints = state.unresolvedLuaRelinkHints()
                )
            }
        }
        composeRule.onNodeWithTag("linked_lua_relink_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("linked_lua_sync_all_button").assertIsNotEnabled()
        composeRule.onNodeWithText("4 source files need reconnecting", substring = true).assertIsDisplayed()

        restartedDb.close()
    }

    /**
     * Scenarios 4 & 5:
     * - Older v1 backup lacking newer fields (fontChoice, Attune, Poise, Syndicator, Journalator, marketHistory)
     *   imports cleanly without overwriting local settings or wiping local addon snapshots.
     * - Importing an older backup never overwrites newer local character progress, higher profession skills,
     *   newer bank material quantities, newer guild event keys, or newer market quotes.
     * - Characters with the same name but different class/faction/region are NEVER merged together;
     *   same character with a different ID IS remapped so its personal history is not orphaned.
     */
    @Test
    fun legacyBackupAndNewerLocalData_preservesNewerLocalState_andRemapsMatchingHeroWithoutNameOnlyCollision() = runBlocking {
        val tOld = 1_774_000_000_000L
        val tNew = 1_776_500_000_000L

        val db = openFileDb("it_merge.db")
        val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { tNew })
        val history = RoomMarketHistoryStore(db.maruLocalDao())
        val store = SharedPreferencesPersonalStore(context, "it_merge_prefs_${System.nanoTime()}")

        // Local phone already has newer Drug Freeyth (lvl 58, Alchemy 295, 25 Golden Sansam), newer market quote,
        // Barlow font, Attune/Poise packages, and a newer guild event ack.
        val localDrug = drugFreeyth(t = tNew, id = "local_drug_id", level = 58)
        val localDrugKey = CampfireMemory.key(localDrug)
        repo.saveCharacter(localDrug).getOrThrow()
        repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, localDrug.id).getOrThrow()

        store.updateAppearance {
            AppearanceSettings(
                useClassColor = true,
                matchMaruClassLook = false,
                darkTheme = false,
                showResetTimers = false,
                fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED
            )
        }
        store.setEnchantReminders(false)
        store.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = localDrug.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 295)),
                knownRecipeIds = setOf(13444),
                ownedMaterials = mapOf(13464 to 25)
            )
        )
        store.saveCharacterHearthBaseline(
            CharacterHearthBaseline(
                characterKey = localDrugKey,
                characterId = localDrug.id,
                firstSeenEpochMs = tOld,
                firstSeenLevel = 55,
                lastObservedLevel = 58,
                lastBankObservedEpochMs = tNew
            )
        )
        store.saveAttunePackage(sampleAttunePackage(tNew))
        store.savePoisePackage(samplePoisePackage(tNew))
        store.markGuildEventSeen("eu|people-centered-violence|$tNew|newer_sig")

        history.recordSnapshotAndPrune(
            marketKey = "EU|Normal|HORDE",
            marketLabel = "EU • Normal • Horde",
            snapshotKey = "local_fresh",
            observations = listOf(
                MarketPriceObservationInput(itemId = 13444, observedAtEpochMs = tNew, unitPriceCopper = 55_000L, listedQuantity = 7)
            ),
            retentionNowMs = tNew
        )

        val vm = MaruViewModel(
            repository = repo,
            marketClient = offlineMarketClient(),
            personalStore = store,
            marketHistoryStore = history,
            clockMillis = { tNew },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        // 1. Import an older v1 backup JSON missing appearance.fontChoice, marketRadar, Attune, Poise, marketHistory
        val legacyV1Json = """
            {
              "format": "maru_phone_transfer",
              "schemaVersion": 1,
              "exportedAtEpochMs": $tOld,
              "characters": [
                {
                  "id": "old_drug_id",
                  "name": "Drug Freeyth",
                  "region": "EU",
                  "ruleset": "Normal",
                  "faction": "HORDE",
                  "wowClass": "SHAMAN",
                  "spec": "Enhancement",
                  "level": 56,
                  "averageItemLevel": 55,
                  "sourceType": "BLIZZARD_ARMORY",
                  "equippedItems": [],
                  "updatedAtEpochMs": $tOld
                },
                {
                  "id": "other_drug_priest",
                  "name": "Drug Freeyth",
                  "region": "EU",
                  "ruleset": "Normal",
                  "faction": "HORDE",
                  "wowClass": "PRIEST",
                  "spec": "Shadow",
                  "level": 34,
                  "averageItemLevel": 33,
                  "sourceType": "WOWSIMS_IMPORT",
                  "equippedItems": [],
                  "updatedAtEpochMs": $tOld
                }
              ],
              "simProfiles": [],
              "personalState": {
                "lastSeenGuildEventKey": "eu|people-centered-violence|$tOld|older_sig",
                "professionProfiles": [
                  {
                    "characterId": "old_drug_id",
                    "professions": [{"name": "Alchemy", "skill": 260}, {"name": "Cooking", "skill": 210}],
                    "knownRecipeIds": [13444, 13446],
                    "ownedMaterials": {"13464": 5, "13465": 4}
                  }
                ],
                "sketchbookMemories": [
                  {
                    "id": "mem_old_remapped",
                    "characterId": "old_drug_id",
                    "characterKey": "old_drug_id|EU|Normal|HORDE|drug freeyth",
                    "characterName": "Drug Freeyth",
                    "wowClass": "SHAMAN",
                    "observedAtEpochMs": $tOld,
                    "kind": "LEVEL_UP",
                    "headline": "Reached level 56",
                    "caption": "Dinged 56 in Western Plaguelands."
                  }
                ]
              }
            }
        """.trimIndent()

        vm.importPhoneTransferBundleJsonSuspend(legacyV1Json).getOrThrow()

        val allChars = repo.observeCharacters("local").first()
        // Same-name Priest must NOT merge into the Shaman (2 characters total, not 1!)
        assertEquals(2, allChars.size)
        val shaman = allChars.first { it.wowClass == WowClass.SHAMAN }
        val priest = allChars.first { it.wowClass == WowClass.PRIEST }
        assertEquals("local_drug_id", shaman.id)
        assertEquals("Newer local level must be preserved", 58, shaman.level)
        assertEquals("other_drug_priest", priest.id)
        assertEquals(34, priest.level)

        val merged = store.state.value
        // Older v1 missing appearance/enchantReminders must preserve local Barlow font, light theme, enchantReminders=false
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, merged.appearance.fontChoice)
        assertFalse(merged.appearance.darkTheme)
        assertFalse(merged.enchantReminders)
        // Older v1 missing Attune/Poise must NOT wipe existing local packages
        assertNotNull(merged.attunePackage)
        assertNotNull(merged.poisePackage)
        // Older guild event key must NOT regress newer local acknowledgement
        assertEquals("eu|people-centered-violence|$tNew|newer_sig", merged.lastSeenGuildEventKey)

        // Remapped personal data: old_drug_id's professions & sketchbook memory attached cleanly to local_drug_id!
        val prof = merged.professionProfiles["local_drug_id"]
        assertNotNull(prof)
        assertNull("Old incoming ID should not create an orphaned profession profile", merged.professionProfiles["old_drug_id"])
        assertEquals("Alchemy skill must stay at higher local 295", 295, prof!!.professions.first { it.name == "Alchemy" }.skillLevel)
        assertEquals("Missing profession Cooking from backup should be unioned", 210, prof.professions.first { it.name == "Cooking" }.skillLevel)
        assertEquals("Newer local Golden Sansam qty 25 must win over older 5", 25, prof.ownedMaterials[13464])
        assertEquals("Backup-only Mountain Silversage qty 4 should be added", 4, prof.ownedMaterials[13465])
        assertEquals(setOf(13444, 13446), prof.knownRecipeIds)
        val remappedMem = merged.sketchbookMemories.firstOrNull { it.id == "mem_old_remapped" }
        assertNotNull(remappedMem)
        assertEquals("local_drug_id", remappedMem!!.characterId)
        assertTrue(remappedMem.characterKey.startsWith("local_drug_id|"))

        // Older market quote must NOT overwrite newer local quote
        val olderQuoteBundle = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = tOld,
                preferences = null,
                characters = emptyList(),
                simProfiles = emptyList(),
                personalState = store.state.value,
                marketHistory = TransferMarketHistory(
                    observations = listOf(
                        TransferMarketObservation(
                            marketKey = "EU|Normal|HORDE",
                            itemId = 13444,
                            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT.id,
                            observedAtEpochMs = tOld,
                            snapshotKey = "old_snap",
                            unitPriceCopper = 30_000L,
                            listedQuantity = 20
                        )
                    ),
                    latestQuotes = listOf(
                        TransferMarketLatestQuote(
                            marketKey = "EU|Normal|HORDE",
                            itemId = 13444,
                            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT.id,
                            marketLabel = "EU • Normal • Horde",
                            observedAtEpochMs = tOld,
                            snapshotKey = "old_snap",
                            unitPriceCopper = 30_000L,
                            listedQuantity = 20
                        )
                    )
                )
            )
        )
        vm.importPhoneTransferBundleJsonSuspend(olderQuoteBundle).getOrThrow()
        val itemHist = history.loadItemHistory("EU|Normal|HORDE", 13444, PriceMeasure.LOWEST_UNIT_BUYOUT)!!
        assertEquals("Newer local latest quote must win", tNew, itemHist.latestQuote?.observedAtEpochMs)
        assertEquals(55_000L, itemHist.latestQuote?.unitPriceCopper)
        assertEquals("Older historical observation should still merge into chart history", 2, itemHist.observations.size)

        db.close()
    }

    /**
     * Scenarios 16, 17, 18:
     * - Unchanged character restored -> subsequent unchanged Armory sync replays ZERO milestones/level-ups/upgrades.
     * - Guild info restored -> unchanged guild sync replays ZERO acknowledged guild celebrations.
     * - Genuinely new event after restore (Wita equips Gravestone Scepter & levels 20 -> 21) IS detected and
     *   celebrated once, and NOT replayed on a subsequent unchanged sync.
     */
    @Test
    fun restoredCharacterAndGuild_noFalseReplays_andGenuineNewEventDetectedOnce() = runTest(testDispatcher) {
        var nowMs = 1_776_100_000_000L
        val srcDbName = "it_evt_src_${System.nanoTime()}.db"
        val dstDbName = "it_evt_dst_${System.nanoTime()}.db"
        val srcDb = openFileDb(srcDbName)
        val dstDb = openFileDb(dstDbName)
        val vmStore = ViewModelStore()
        try {
            val witaUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/wita"
            val oldWand = EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 11288,
                name = "Greater Magic Wand",
                itemLevel = 18,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(intellect = 2.0, spirit = 2.0)
            )
            val newWand = EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 7001,
                name = "Gravestone Scepter",
                itemLevel = 29,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(intellect = 5.0, spirit = 5.0, spellPower = 6.0)
            )
            val witaV1 = wita(t = nowMs, id = "char_eu_wita", level = 20).copy(equippedItems = listOf(oldWand))

            fun witaArmoryHtml(level: Int, wand: EquippedSlotItem, epochMs: Long): String {
                val statsJson = buildList {
                    if (wand.stats.intellect > 0) add("""{"type":{"type":"INTELLECT"},"value":${wand.stats.intellect.toInt()}}""")
                    if (wand.stats.spirit > 0) add("""{"type":{"type":"SPIRIT"},"value":${wand.stats.spirit.toInt()}}""")
                    if (wand.stats.spellPower > 0) add("""{"type":{"type":"SPELL_POWER"},"value":${wand.stats.spellPower.toInt()}}""")
                }.joinToString(",")
                return """
                    <html><body>
                    <script id="character-profile-mount-initial-state">
                    var characterProfileInitialState = {
                      "character": {
                        "name": "Wita",
                        "level": $level,
                        "class": {"enum": "PRIEST", "id": 5, "name": "Priest", "slug": "priest"},
                        "race": {"enum": "UNDEAD", "name": "Undead"},
                        "faction": {"enum": "HORDE", "name": "Horde"},
                        "region": "eu",
                        "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
                        "lastUpdatedTimestamp": {"epoch": $epochMs},
                        "specs": [{"id":"discipline","name":"Discipline","spentPoints":11}],
                        "gear": {
                          "ranged": {
                            "id": ${wand.itemId},
                            "slot": {"type": "RANGED"},
                            "quality": {"type": "${wand.rarity.name}"},
                            "name": "${wand.name}",
                            "stats": [$statsJson]
                          }
                        }
                      }
                    };
                    </script>
                    </body></html>
                """.trimIndent()
            }

            fun syncAndAwait(vm: MaruViewModel, expectedCheckedMs: Long) {
                vm.syncAndCompare()
                advanceUntilIdle()
                val st = vm.uiState.value
                assertTrue((st.sessionSummary?.checked ?: 0L) >= expectedCheckedMs)
                assertTrue(st.syncingKeys.isEmpty())
            }

            val srcRepo = LocalWorkspaceRepository(srcDb.maruLocalDao(), clockMillis = { nowMs })
            val srcStore = SharedPreferencesPersonalStore(context, "it_evt_src_${System.nanoTime()}")
            srcRepo.saveCharacter(witaV1).getOrThrow()
            srcRepo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, witaV1.id).getOrThrow()
            srcStore.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = witaUrl,
                    locale = "en-gb",
                    characterId = witaV1.id,
                    cachedCharacter = null,
                    lastSuccessfulImportMs = null
                )
            )

            // Guild with an already-acknowledged milestone
            val guildKey = "eu|people-centered-violence"
            val rosterV1 = GuildSnapshot(
                guildKey = guildKey,
                slug = "people-centered-violence",
                name = "People Centered Violence",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                memberCount = 2,
                members = listOf(
                    GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 57, WowClass.SHAMAN, 0, "GM"),
                    GuildRosterMemberSnapshot("wita", "Wita", 20, WowClass.PRIEST, 1, "Officer")
                ),
                observedAtEpochMs = nowMs,
                guildUrl = "https://www.wow-forever.com/en/armory/eu/guild/people-centered-violence",
                isComplete = true,
                checkedMemberCount = 2
            )
            val guildMilestone = GuildMilestone(
                kind = GuildMilestoneKind.LEVEL_UP,
                headline = "Drug Freeyth hit 57",
                detail = "56 -> 57",
                characterSlug = "drug-freeyth",
                memberName = "Drug Freeyth",
                fromLevel = 56,
                toLevel = 57,
                detectedAtMillis = nowMs - 60_000L
            )
            val followedGuild = FollowedGuildRecord(
                guildKey = guildKey,
                slug = "people-centered-violence",
                name = "People Centered Violence",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                guildUrl = rosterV1.guildUrl,
                followedAtEpochMs = nowMs - 86_400_000L,
                baseline = rosterV1,
                latest = rosterV1,
                lastCompleteSnapshot = rosterV1,
                lastCheckedAtEpochMs = nowMs,
                syncCount = 3,
                lastMilestones = listOf(guildMilestone),
                lastMilestonesObservedAtEpochMs = nowMs - 60_000L
            )
            srcStore.saveFollowedGuild(followedGuild)
            val ackedGuildEventKey = GuildLedger.latestGuildEventKey(followedGuild, nowMs)!!
            srcStore.markGuildEventSeen(ackedGuildEventKey)
            srcStore.saveGuildMemberPlanningNote(
                GuildMemberPlanningNote(
                    memberKey = GuildPlanning.memberKey(WowRegion.EU, "drug-freeyth"),
                    updatedAtEpochMs = nowMs
                )
            )
            srcStore.saveGuildCharacterPairing(
                GuildCharacterPairing(
                    guildKey = guildKey,
                    activeCharacterId = witaV1.id,
                    partnerMemberSlug = "drug-freeyth",
                    nextPlayNote = "Run SFK together",
                    updatedAtEpochMs = nowMs
                )
            )
            srcStore.saveCachedGuildMemberProfile(
                CachedGuildMemberProfile(
                    memberKey = GuildPlanning.memberKey(WowRegion.EU, "drug-freeyth"),
                    characterSlug = "drug-freeyth",
                    region = WowRegion.EU,
                    name = "Drug Freeyth",
                    level = 57,
                    wowClass = WowClass.SHAMAN,
                    lastCheckedAtEpochMs = nowMs
                )
            )

            val srcArmoryHtml = witaArmoryHtml(20, oldWand, nowMs)
            val srcVm = MaruViewModel(
                repository = srcRepo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = testDispatcher),
                personalStore = srcStore,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = testDispatcher) {
                    Result.success(ArmoryHttpResponse(200, srcArmoryHtml))
                },
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("srcVm", srcVm)
            val srcJob = backgroundScope.launch(testDispatcher) { srcVm.uiState.collect() }
            advanceUntilIdle()
            syncAndAwait(srcVm, nowMs)

            // Export from source phone
            nowMs += 60_000L
            val exported = srcVm.buildPhoneTransferBundleJson().getOrThrow()

            // Restore onto target phone
            val dstRepo = LocalWorkspaceRepository(dstDb.maruLocalDao(), clockMillis = { nowMs })
            val dstStore = SharedPreferencesPersonalStore(context, "it_evt_dst_${System.nanoTime()}")
            var dstArmoryHtml = witaArmoryHtml(20, oldWand, nowMs)
            val dstVm = MaruViewModel(
                repository = dstRepo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = testDispatcher),
                personalStore = dstStore,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = testDispatcher) {
                    Result.success(ArmoryHttpResponse(200, dstArmoryHtml))
                },
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("dstVm", dstVm)
            val dstJob = backgroundScope.launch(testDispatcher) { dstVm.uiState.collect() }

            dstVm.importPhoneTransferBundleJsonSuspend(exported).getOrThrow()
            advanceUntilIdle()

            // Scenario 17: Guild data & acknowledged celebration restored; unchanged guild sync emits 0 new milestones
            val restoredGuild = dstStore.state.value.followedGuilds[guildKey]!!
            assertEquals(ackedGuildEventKey, dstStore.state.value.lastSeenGuildEventKey)
            assertEquals(GuildLedger.latestGuildEventKey(restoredGuild, nowMs), dstStore.state.value.lastSeenGuildEventKey)
            assertEquals("Run SFK together", dstStore.state.value.guildPairings[GuildPlanning.pairingKey(guildKey, witaV1.id)]?.nextPlayNote)
            val unchangedGuildRecord = GuildLedger.recordSync(restoredGuild, rosterV1.copy(observedAtEpochMs = nowMs))
            assertEquals(
                "Unchanged guild sync must preserve the exact prior milestones without replaying",
                restoredGuild.lastMilestones,
                unchangedGuildRecord.lastMilestones
            )
            assertEquals(ackedGuildEventKey, GuildLedger.latestGuildEventKey(unchangedGuildRecord, nowMs))

            // Scenario 16: Unchanged character sync after restore -> 0 false gear or level milestones
            nowMs += 60_000L
            dstArmoryHtml = witaArmoryHtml(20, oldWand, nowMs)
            syncAndAwait(dstVm, nowMs)
            val afterQuiet = dstVm.uiState.value
            assertFalse("Unchanged restored hero must not celebrate", afterQuiet.sessionSummary?.hasNewResult ?: true)
            assertTrue("Unchanged restored hero must have 0 gear changes", afterQuiet.campfireMemory?.resolvedChanges().orEmpty().isEmpty())
            assertEquals(0, afterQuiet.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })
            val quietArrival = HearthCompanion.evaluateArrival(
                activeHero = afterQuiet.activeCharacter,
                gearMemory = afterQuiet.campfireMemory,
                summary = afterQuiet.sessionSummary,
                baseline = afterQuiet.characterHearthBaselines[CampfireMemory.key(witaV1)],
                perItemEvaluations = emptyList(),
                levelGain = null,
                recentMemories = afterQuiet.sketchbookMemories,
                keepsakes = afterQuiet.hearthKeepsakes.values.toList(),
                acknowledgedArrivalKeys = afterQuiet.acknowledgedArrivalKeys,
                marketItems = emptyMap(),
                lastAppOpenEpochMs = afterQuiet.lastAppOpenEpochMs,
                nowMs = nowMs
            )
            assertEquals(HearthArrivalKind.QUIET_SLEEP, quietArrival.kind)

            // Scenario 18: Genuine new event after restore (lvl 20 -> 21 & wand upgrade) IS detected once!
            nowMs += 60_000L
            dstArmoryHtml = witaArmoryHtml(21, newWand, nowMs)
            syncAndAwait(dstVm, nowMs)
            val afterUpgrade = dstVm.uiState.value
            assertTrue("Genuine post-restore upgrade must trigger new result", afterUpgrade.sessionSummary?.hasNewResult == true)
            assertEquals(listOf(newWand.itemId), afterUpgrade.campfireMemory?.resolvedChanges().orEmpty().map { it.incoming.itemId })
            assertEquals(1, afterUpgrade.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })
            assertEquals(1, afterUpgrade.sketchbookMemories.count { it.kind == SketchbookMemoryKind.LEVEL_UP && it.newLevel == 21 })

            // Repeat unchanged sync -> already-celebrated event does NOT replay!
            nowMs += 60_000L
            dstArmoryHtml = witaArmoryHtml(21, newWand, nowMs)
            syncAndAwait(dstVm, nowMs)
            val afterSecondQuiet = dstVm.uiState.value
            assertFalse("Already-celebrated event must not replay", afterSecondQuiet.sessionSummary?.hasNewResult ?: true)
            assertEquals(1, afterSecondQuiet.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })
            assertEquals(1, afterSecondQuiet.sketchbookMemories.count { it.kind == SketchbookMemoryKind.LEVEL_UP && it.newLevel == 21 })

            srcJob.cancel()
            dstJob.cancel()
        } finally {
            vmStore.clear()
            srcDb.close()
            dstDb.close()
            context.deleteDatabase(srcDbName)
            context.deleteDatabase(dstDbName)
        }
    }

    /**
     * Scenario 20:
     * Malformed, truncated, foreign-format, unsupported future version, and oversized backups are
     * rejected safely without damaging any existing local data (characters, memories, Attune, market history).
     */
    @Test
    fun malformedTruncatedUnsupportedAndOversizedBackups_failSafelyWithoutDamagingLocalData() = runBlocking {
        val t0 = 1_776_200_000_000L
        val db = openFileDb("it_bad.db")
        val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { t0 })
        val history = RoomMarketHistoryStore(db.maruLocalDao())
        val store = SharedPreferencesPersonalStore(context, "it_bad_prefs_${System.nanoTime()}")

        val drug = drugFreeyth(t0)
        repo.saveCharacter(drug).getOrThrow()
        store.saveAttunePackage(sampleAttunePackage(t0))
        history.recordSnapshotAndPrune(
            marketKey = "EU|Normal|HORDE",
            marketLabel = "EU • Normal • Horde",
            snapshotKey = "keep_me",
            observations = listOf(MarketPriceObservationInput(13444, t0 - 1_000L, 48_000L, 10)),
            retentionNowMs = t0
        )

        val vm = MaruViewModel(
            repository = repo,
            marketClient = offlineMarketClient(),
            personalStore = store,
            marketHistoryStore = history,
            clockMillis = { t0 },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val validExport = vm.buildPhoneTransferBundleJson().getOrThrow()
        val truncatedJson = validExport.substring(0, validExport.length / 2)

        val badPayloads = listOf(
            "" to "empty",
            "{broken json" to "malformed",
            truncatedJson to "truncated",
            """{"format":"not_maru","schemaVersion":3}""" to "foreign format",
            """{"format":"maru_phone_transfer","schemaVersion":999}""" to "unsupported future version"
        )
        badPayloads.forEach { (payload, label) ->
            val res = vm.importPhoneTransferBundleJsonSuspend(payload)
            assertTrue("Expected failure for $label payload", res.isFailure)
        }

        // Oversized payload check via decodeBundle directly
        val hugePayload = buildString(PhoneTransferCodec.MAX_IMPORT_BYTES + 64) {
            append("""{"format":"maru_phone_transfer","schemaVersion":3,"pad":"""")
            repeat(PhoneTransferCodec.MAX_IMPORT_BYTES) { append('a') }
            append("\"}")
        }
        val hugeRes = PhoneTransferCodec.decodeBundle(hugePayload)
        assertTrue("Oversized payload must fail safely", hugeRes.isFailure)
        assertTrue(hugeRes.exceptionOrNull()?.message.orEmpty().contains("too large", ignoreCase = true))

        // Verify local state is 100% intact
        assertEquals(1, repo.observeCharacters("local").first().size)
        assertEquals("Drug Freeyth", repo.observeCharacters("local").first().first().name)
        assertNotNull(store.state.value.attunePackage)
        assertEquals(1, db.maruLocalDao().countAllMarketObservations())

        db.close()
    }

    /**
     * Measures realistic backup payload size (bytes) before (v2 scope, pretty-printed) vs after
     * (v3 scope, compact with full Attune/Poise/Syndicator/Journalator/verdicts + realistic 14-day
     * Room auction price history) and reports per-section size contributors.
     */
    @Test
    fun backupSizeMeasurement_realisticFixture_staysWellWithinSafetyCap() = runBlocking {
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val t0 = 1_776_300_000_000L
        val db = openFileDb("it_size.db")
        val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { t0 })
        val history = RoomMarketHistoryStore(db.maruLocalDao())
        val store = SharedPreferencesPersonalStore(context, "it_size_prefs_${System.nanoTime()}")

        val drug = drugFreeyth(t0)
        val witaChar = wita(t0)
        repo.saveCharacter(drug).getOrThrow()
        repo.saveCharacter(witaChar).getOrThrow()
        repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, drug.id).getOrThrow()

        // Realistic 68-chain Attune package (matching full Forever Attune dataset scale)
        val attuneChains = (1..68).map { idx ->
            AttuneChainDefinition(
                chainId = "chain_$idx",
                chainName = "Attunement Chain $idx",
                minLevel = (15 + (idx % 45)),
                maxLevel = (20 + (idx % 40)).coerceAtMost(60),
                recommendedMinLevel = (18 + (idx % 40)),
                recommendedMaxLevel = (24 + (idx % 36)).coerceAtMost(60),
                factionGate = WowFaction.HORDE,
                verifiedSource = "Attune-16001-52",
                groupName = if (idx <= 48) "Dungeons" else "Raids",
                steps = (1..6).map { s ->
                    AttuneStepDefinition(
                        stepKey = "c${idx}_s$s",
                        questTitle = "Quest Step $s of Chain $idx",
                        actionSummary = "Complete objective $s in zone $idx",
                        minLevel = 15 + (idx % 45),
                        questId = 1000 + idx * 10 + s,
                        giverHint = "NPC Giver $idx-$s",
                        prerequisiteStepKeys = if (s > 1) listOf("c${idx}_s${s - 1}") else emptyList(),
                        stepKind = AttuneStepKind.QUEST,
                        refType = AttuneStepRefType.QUEST,
                        refId = 1000 + idx * 10 + s,
                        zoneName = "Classic Zone $idx",
                        directions = "Travel to Classic Zone $idx and speak with NPC Giver $idx-$s."
                    )
                }
            )
        }
        store.saveAttunePackage(
            AttuneDefinitionPackage(
                addonVersion = "16001-52",
                interfaceVersions = listOf("11503"),
                sourceFileName = "Attune.zip",
                importedAtMs = t0,
                contentHash = "hash_68_chains",
                chain = attuneChains.first(),
                chains = attuneChains
            )
        )
        store.saveAttuneSnapshot(sampleAttuneSnapshot(t0))
        store.savePoisePackage(samplePoisePackage(t0))
        store.setCharacterPoiseSelection(drug.id, CharacterPoiseSelection(true, "shaman_enh_2h"))
        store.saveSyndicatorSnapshot(
            SyndicatorCharacterSnapshot(
                characterId = drug.id,
                bagsByItemId = (1..40).associate { (10_000 + it) to (it % 20 + 1) },
                bankByItemId = (41..120).associate { (10_000 + it) to (it % 20 + 1) },
                moneyCopper = 2_400_000L,
                syncedAtMs = t0
            )
        )
        store.saveJournalatorStatsSnapshot(
            JournalatorStatsSnapshot(
                totalGrossSoldCopper = 12_500_000L,
                totalUnitsSold = 510L,
                distinctTrackedItems = 85,
                realmBuckets = listOf("EU-Normal"),
                syncedAtMs = t0
            )
        )

        // Realistic 14 days × 2 scans/day × 250 tracked market items = 7,000 observations
        for (day in 0 until 14) {
            for (scan in 0 until 2) {
                val ts = t0 - (14 - day) * dayMs + scan * TimeUnit.HOURS.toMillis(12)
                val obs = (1..250).map { i ->
                    MarketPriceObservationInput(
                        itemId = 10_000 + i,
                        observedAtEpochMs = ts,
                        unitPriceCopper = (5_000L + i * 250L + day * 100L),
                        listedQuantity = (5 + (i + day) % 40)
                    )
                }
                history.recordSnapshotAndPrune(
                    marketKey = "EU|Normal|HORDE",
                    marketLabel = "EU • Normal • Horde",
                    snapshotKey = "d${day}_s${scan}",
                    observations = obs,
                    retentionNowMs = t0
                )
            }
        }

        val vm = MaruViewModel(
            repository = repo,
            marketClient = offlineMarketClient(),
            personalStore = store,
            marketHistoryStore = history,
            clockMillis = { t0 },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val v3Json = vm.buildPhoneTransferBundleJson().getOrThrow()
        val v3Bytes = v3Json.toByteArray(Charsets.UTF_8).size

        // Measure per-section byte sizes from the real encoded v3 JSON
        val root = JSONObject(v3Json)
        val personalObj = root.getJSONObject("personalState")
        val sectionSizes = linkedMapOf(
            "characters" to root.getJSONArray("characters").toString().toByteArray(Charsets.UTF_8).size,
            "marketHistory_7000obs_14d" to root.getJSONObject("marketHistory").toString().toByteArray(Charsets.UTF_8).size,
            "attunePackage_68chains" to personalObj.getJSONObject("attunePackage").toString().toByteArray(Charsets.UTF_8).size,
            "attuneSnapshot" to personalObj.getJSONObject("attuneSnapshot").toString().toByteArray(Charsets.UTF_8).size,
            "poisePackage" to personalObj.getJSONObject("poisePackage").toString().toByteArray(Charsets.UTF_8).size,
            "syndicatorSnapshots" to personalObj.getJSONObject("syndicatorSnapshots").toString().toByteArray(Charsets.UTF_8).size,
            "journalatorStatsSnapshot" to personalObj.getJSONObject("journalatorStatsSnapshot").toString().toByteArray(Charsets.UTF_8).size
        )

        // Compare against v2 scope (pretty-printed without the new addon/market sections)
        val v2Root = JSONObject(v3Json)
        v2Root.remove("marketHistory")
        val v2Personal = v2Root.getJSONObject("personalState")
        listOf(
            "attunePackage",
            "attuneSnapshot",
            "poisePackage",
            "poiseSelectionsByCharId",
            "syndicatorSnapshots",
            "journalatorStatsSnapshot",
            "materialVerdictMemory",
            "linkedLuaRelinkHints"
        ).forEach { v2Personal.remove(it) }
        val v2BytesPretty = v2Root.toString(2).toByteArray(Charsets.UTF_8).size

        println(
            "TRANSFER_SIZE_BENCHMARK v2PrettyBytes=$v2BytesPretty v3CompactBytes=$v3Bytes " +
                sectionSizes.entries.joinToString(" ") { "${it.key}=${it.value}" }
        )

        assertTrue("Realistic v3 backup must stay well under 32 MB cap (actual=$v3Bytes)", v3Bytes < 2 * 1024 * 1024)
        assertTrue("Decode of realistic v3 backup must succeed", PhoneTransferCodec.decodeBundle(v3Json).isSuccess)

        db.close()
    }

    private fun attuneToon(
        name: String,
        wowClass: WowClass = WowClass.SHAMAN,
        faction: WowFaction = WowFaction.HORDE,
        realm: String? = "EU-Normal",
        region: WowRegion? = WowRegion.EU,
        tableKey: String = if (realm != null) "$name-$realm" else name,
        ownerRaw: Int? = 1,
        level: Int = 57,
        surveyEpochSec: Long,
        doneSteps: Set<String> = emptySet(),
        nextSteps: Set<String> = emptySet(),
        skippedChains: Set<String> = emptySet(),
        attunedPercentages: Map<String, Int> = emptyMap(),
        addonVersion: String = "16001-52"
    ): AttuneToonRecord = AttuneToonRecord(
        tableKey = tableKey,
        name = name,
        guild = "People Centered Violence",
        wowClass = wowClass,
        rawClass = wowClass.name,
        level = level,
        faction = faction,
        rawFaction = if (faction == WowFaction.HORDE) "Horde" else "Alliance",
        race = if (wowClass == WowClass.PRIEST) "Undead" else "Tauren",
        realm = realm,
        region = region,
        ownerRaw = ownerRaw,
        surveyEpochSec = surveyEpochSec,
        addonVersion = addonVersion,
        attunedPercentages = attunedPercentages,
        doneSteps = doneSteps,
        nextSteps = nextSteps,
        skippedChains = skippedChains
    )

    @Test
    fun attuneMerge_twoLocalPlusOneNewerIncoming_preservesOtherCharacterAndUpdatesMatch() {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(6)) / 1000L
        val t2Sec = (nowMs - TimeUnit.HOURS.toMillis(2)) / 1000L

        val localDrug = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            surveyEpochSec = t1Sec,
            doneSteps = setOf("60-5"),
            nextSteps = setOf("60-10"),
            attunedPercentages = mapOf("60" to 25)
        )
        val localWita = attuneToon(
            name = "Wita",
            wowClass = WowClass.PRIEST,
            level = 24,
            surveyEpochSec = t1Sec,
            doneSteps = setOf("10-1", "10-2"),
            nextSteps = setOf("10-3"),
            skippedChains = setOf("99"),
            attunedPercentages = mapOf("10" to 40)
        )
        val incomingDrug = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            surveyEpochSec = t2Sec,
            doneSteps = setOf("60-5", "60-10"),
            nextSteps = setOf("60-40"),
            attunedPercentages = mapOf("60" to 60)
        )

        val current = PersonalLocalState(
            attuneSnapshot = AttuneSnapshot(
                addonVersion = "16001-51",
                websiteUrl = "https://example.com/attune",
                toons = listOf(localDrug, localWita),
                syncedAtMs = t1Sec * 1000L
            )
        )
        val incoming = PersonalLocalState(
            attuneSnapshot = AttuneSnapshot(
                addonVersion = "16001-52",
                websiteUrl = "https://example.com/attune",
                toons = listOf(incomingDrug),
                syncedAtMs = t2Sec * 1000L
            )
        )

        val merged = mergePersonalStateIdempotent(current, incoming, referenceNowMs = nowMs)
        val snap = merged.attuneSnapshot!!
        assertEquals(2, snap.toons.size)
        assertEquals(incomingDrug, snap.toons.first { it.name == "Drug Freeyth" })
        assertEquals(localWita, snap.toons.first { it.name == "Wita" })
        assertEquals("16001-52", snap.addonVersion)
        assertEquals(t2Sec * 1000L, snap.syncedAtMs)

        // Repeated merge is strictly idempotent
        val mergedTwice = mergePersonalStateIdempotent(merged, incoming, referenceNowMs = nowMs)
        assertEquals(snap, mergedTwice.attuneSnapshot)
    }

    @Test
    fun attuneMerge_oneLocalPlusTwoIncoming_keepsBothCharacters() {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(5)) / 1000L
        val t2Sec = (nowMs - TimeUnit.HOURS.toMillis(1)) / 1000L

        val localDrug = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            surveyEpochSec = t1Sec,
            doneSteps = setOf("60-5"),
            attunedPercentages = mapOf("60" to 25)
        )
        val incDrug = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            surveyEpochSec = t2Sec,
            doneSteps = setOf("60-5", "60-10"),
            attunedPercentages = mapOf("60" to 50)
        )
        val incWita = attuneToon(
            name = "Wita",
            wowClass = WowClass.PRIEST,
            level = 20,
            surveyEpochSec = t2Sec,
            doneSteps = setOf("10-1"),
            attunedPercentages = mapOf("10" to 20)
        )

        val merged = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", null, listOf(localDrug), t1Sec * 1000L),
            incoming = AttuneSnapshot("16001-52", null, listOf(incDrug, incWita), t2Sec * 1000L),
            referenceNowMs = nowMs
        )!!
        assertEquals(2, merged.toons.size)
        assertEquals(incDrug, merged.toons.first { it.name == "Drug Freeyth" })
        assertEquals(incWita, merged.toons.first { it.name == "Wita" })
    }

    @Test
    fun attuneMerge_olderCharacterSurveyInsideNewerSnapshot_doesNotOverwriteNewerLocalSurvey() {
        val nowMs = 1_776_300_000_000L
        val olderSurveySec = (nowMs - TimeUnit.HOURS.toMillis(8)) / 1000L
        val newerSurveySec = (nowMs - TimeUnit.HOURS.toMillis(2)) / 1000L
        val olderSnapshotMs = nowMs - TimeUnit.HOURS.toMillis(2)
        val newerSnapshotMs = nowMs - TimeUnit.MINUTES.toMillis(15)

        val localNewerDrug = attuneToon(
            name = "Drug Freeyth",
            surveyEpochSec = newerSurveySec,
            doneSteps = setOf("60-5", "60-10", "60-40"),
            attunedPercentages = mapOf("60" to 100)
        )
        val incomingOlderDrug = attuneToon(
            name = "Drug Freeyth",
            surveyEpochSec = olderSurveySec,
            doneSteps = setOf("60-5"),
            attunedPercentages = mapOf("60" to 25)
        )

        val merged = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", null, listOf(localNewerDrug), olderSnapshotMs),
            incoming = AttuneSnapshot("16001-52", null, listOf(incomingOlderDrug), newerSnapshotMs),
            referenceNowMs = nowMs
        )!!
        assertEquals(1, merged.toons.size)
        assertEquals(localNewerDrug, merged.toons.single())
        assertEquals(newerSurveySec, merged.toons.single().surveyEpochSec)
        assertEquals(newerSnapshotMs, merged.syncedAtMs)
    }

    @Test
    fun attuneMerge_conflictingIdentitiesAndOwnershipFlags_staySeparate() {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(4)) / 1000L
        val t2Sec = (nowMs - TimeUnit.HOURS.toMillis(1)) / 1000L

        val ownedShamanEu = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            faction = WowFaction.HORDE,
            realm = "EU-Normal",
            region = WowRegion.EU,
            ownerRaw = 1,
            surveyEpochSec = t1Sec,
            doneSteps = setOf("a")
        )
        val guildmateSameName = ownedShamanEu.copy(ownerRaw = 0, surveyEpochSec = t2Sec, doneSteps = setOf("g"))
        val unknownOwnerSameName = ownedShamanEu.copy(ownerRaw = null, surveyEpochSec = t2Sec, doneSteps = setOf("u"))
        val priestSameName = ownedShamanEu.copy(wowClass = WowClass.PRIEST, surveyEpochSec = t2Sec, doneSteps = setOf("p"))
        val usSameName = ownedShamanEu.copy(
            tableKey = "Drug Freeyth-US-Normal",
            realm = "US-Normal",
            region = WowRegion.US,
            surveyEpochSec = t2Sec,
            doneSteps = setOf("us")
        )
        val allianceSameName = ownedShamanEu.copy(
            faction = WowFaction.ALLIANCE,
            rawFaction = "Alliance",
            surveyEpochSec = t2Sec,
            doneSteps = setOf("al")
        )

        val current = AttuneSnapshot("16001-52", null, listOf(ownedShamanEu), t1Sec * 1000L)
        val incoming = AttuneSnapshot(
            "16001-52",
            null,
            listOf(guildmateSameName, unknownOwnerSameName, priestSameName, usSameName, allianceSameName),
            t2Sec * 1000L
        )

        val merged = mergeAttuneSnapshotsIdempotent(current, incoming, referenceNowMs = nowMs)!!
        assertEquals(6, merged.toons.size)
        assertTrue(merged.toons.contains(ownedShamanEu))
        assertTrue(merged.toons.contains(guildmateSameName))
        assertTrue(merged.toons.contains(unknownOwnerSameName))
        assertTrue(merged.toons.contains(priestSameName))
        assertTrue(merged.toons.contains(usSameName))
        assertTrue(merged.toons.contains(allianceSameName))

        // Re-importing the exact same snapshot does not duplicate any entry
        val mergedTwice = mergeAttuneSnapshotsIdempotent(merged, incoming, referenceNowMs = nowMs)!!
        assertEquals(merged, mergedTwice)
    }

    @Test
    fun attuneMerge_ambiguousCompatibleEntries_areNotOverwrittenAndStayIdempotent() {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(3)) / 1000L
        val t2Sec = (nowMs - TimeUnit.HOURS.toMillis(1)) / 1000L

        val eu = attuneToon(name = "Drug Freeyth", realm = "EU-Normal", region = WowRegion.EU, surveyEpochSec = t1Sec, doneSteps = setOf("eu"))
        val us = attuneToon(name = "Drug Freeyth", realm = "US-Normal", region = WowRegion.US, surveyEpochSec = t1Sec, doneSteps = setOf("us"))
        val ambiguousIncoming = attuneToon(name = "Drug Freeyth", realm = null, region = null, tableKey = "Drug Freeyth", surveyEpochSec = t2Sec, doneSteps = setOf("amb"))

        val merged = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", null, listOf(eu, us), t1Sec * 1000L),
            incoming = AttuneSnapshot("16001-52", null, listOf(ambiguousIncoming), t2Sec * 1000L),
            referenceNowMs = nowMs
        )!!
        assertEquals(3, merged.toons.size)
        assertTrue(merged.toons.contains(eu))
        assertTrue(merged.toons.contains(us))
        assertTrue(merged.toons.contains(ambiguousIncoming))

        val mergedTwice = mergeAttuneSnapshotsIdempotent(
            merged,
            AttuneSnapshot("16001-52", null, listOf(ambiguousIncoming), t2Sec * 1000L),
            referenceNowMs = nowMs
        )!!
        assertEquals(merged, mergedTwice)
    }

    @Test
    fun attuneMerge_missingInvalidAndFutureSurveyTimestamps_handledConservatively() {
        val nowMs = 1_776_300_000_000L
        val reliableSec = (nowMs - TimeUnit.HOURS.toMillis(2)) / 1000L
        val futureSec = (nowMs + AttuneCampfirePlanner.MAX_FUTURE_SURVEY_SKEW_MS + 60_000L) / 1000L
        val futureSnapshotMs = nowMs + AttuneCampfirePlanner.MAX_FUTURE_SURVEY_SKEW_MS + 120_000L

        val reliable = attuneToon(name = "Drug Freeyth", surveyEpochSec = reliableSec, doneSteps = setOf("ok"))
        val future = attuneToon(name = "Drug Freeyth", surveyEpochSec = futureSec, doneSteps = setOf("future"))
        val missing = attuneToon(name = "Drug Freeyth", surveyEpochSec = 0L, doneSteps = setOf("missing"))
        val negative = attuneToon(name = "Drug Freeyth", surveyEpochSec = -42L, doneSteps = setOf("neg"))
        val overflow = attuneToon(name = "Drug Freeyth", surveyEpochSec = Long.MAX_VALUE, doneSteps = setOf("overflow"))

        // Reliable local beats future incoming (and reliable snapshot syncedAtMs beats future syncedAtMs)
        val keptOverFuture = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", null, listOf(reliable), nowMs - 10_000L),
            incoming = AttuneSnapshot("16001-53", null, listOf(future), futureSnapshotMs),
            referenceNowMs = nowMs
        )!!
        assertEquals(reliable, keptOverFuture.toons.single())
        assertEquals(nowMs - 10_000L, keptOverFuture.syncedAtMs)
        assertEquals("16001-52", keptOverFuture.addonVersion)

        // Reliable incoming replaces missing, negative, or overflow local
        listOf(missing, negative, overflow).forEach { badLocal ->
            val replaced = mergeAttuneSnapshotsIdempotent(
                current = AttuneSnapshot("16001-52", null, listOf(badLocal), nowMs - 20_000L),
                incoming = AttuneSnapshot("16001-52", null, listOf(reliable), nowMs - 5_000L),
                referenceNowMs = nowMs
            )!!
            assertEquals(reliable, replaced.toons.single())
        }

        // Neither reliable -> conservatively keeps local record
        val bothUnreliable = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", null, listOf(missing), nowMs - 20_000L),
            incoming = AttuneSnapshot("16001-52", null, listOf(future), futureSnapshotMs),
            referenceNowMs = nowMs
        )!!
        assertEquals(missing, bothUnreliable.toons.single())
    }

    @Test
    fun attuneMerge_legitimateProgressCorrection_replacesWholeRecordWithoutUnion() {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(4)) / 1000L
        val t2Sec = (nowMs - TimeUnit.HOURS.toMillis(1)) / 1000L

        val oldRecord = attuneToon(
            name = "Drug Freeyth",
            surveyEpochSec = t1Sec,
            doneSteps = setOf("60-5", "60-10", "60-40"),
            nextSteps = emptySet(),
            skippedChains = setOf("42"),
            attunedPercentages = mapOf("60" to 100)
        )
        val correctedRecord = attuneToon(
            name = "Drug Freeyth",
            surveyEpochSec = t2Sec,
            doneSteps = setOf("60-5"),
            nextSteps = setOf("60-10"),
            skippedChains = emptySet(),
            attunedPercentages = mapOf("60" to 25)
        )

        val merged = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", null, listOf(oldRecord), t1Sec * 1000L),
            incoming = AttuneSnapshot("16001-52", null, listOf(correctedRecord), t2Sec * 1000L),
            referenceNowMs = nowMs
        )!!
        val winner = merged.toons.single()
        assertEquals(setOf("60-5"), winner.doneSteps)
        assertEquals(setOf("60-10"), winner.nextSteps)
        assertTrue(winner.skippedChains.isEmpty())
        assertEquals(mapOf("60" to 25), winner.attunedPercentages)
    }

    @Test
    fun attuneMerge_emptyIncomingToons_preservesExistingLocalProgress() {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(2)) / 1000L
        val wita = attuneToon(name = "Wita", wowClass = WowClass.PRIEST, surveyEpochSec = t1Sec, doneSteps = setOf("10-1"))

        val merged = mergeAttuneSnapshotsIdempotent(
            current = AttuneSnapshot("16001-52", "https://example.com", listOf(wita), t1Sec * 1000L),
            incoming = AttuneSnapshot("16001-53", "https://example.com", emptyList(), nowMs),
            referenceNowMs = nowMs
        )!!
        assertEquals(listOf(wita), merged.toons)
        assertEquals("16001-52", merged.addonVersion)
    }

    @Test
    fun attuneMerge_exportRestoreRestartAndUnchangedReimport_preservesBothCharsAndNaxxPackageWithoutFalseProgression() = runBlocking {
        val nowMs = 1_776_300_000_000L
        val t1Sec = (nowMs - TimeUnit.HOURS.toMillis(6)) / 1000L
        val t2Sec = (nowMs - TimeUnit.HOURS.toMillis(1)) / 1000L

        val naxxChain = AttuneChainDefinition(
            chainId = "naxx",
            chainName = "Naxxramas Attunement",
            minLevel = 55,
            factionGate = null,
            verifiedSource = "Attune-16001-52",
            groupName = "Raids",
            steps = listOf(
                AttuneStepDefinition(
                    stepKey = "naxx_honored",
                    questTitle = "Argent Dawn Honored",
                    actionSummary = "Reach Honored",
                    minLevel = 55,
                    stepKind = AttuneStepKind.REP
                ),
                AttuneStepDefinition(
                    stepKey = "naxx_revered",
                    questTitle = "Argent Dawn Revered",
                    actionSummary = "Reach Revered",
                    minLevel = 55,
                    stepKind = AttuneStepKind.REP
                ),
                AttuneStepDefinition(
                    stepKey = "naxx_done",
                    questTitle = "The Dread Citadel",
                    actionSummary = "Enter Naxxramas",
                    minLevel = 55,
                    prerequisiteStepKeys = listOf("naxx_honored", "naxx_revered"),
                    prerequisiteMode = AttunePrerequisiteMode.ANY,
                    stepKind = AttuneStepKind.QUEST
                )
            )
        )
        val naxxPkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("11503"),
            sourceFileName = "Attune.zip",
            importedAtMs = t1Sec * 1000L,
            contentHash = "naxx_hash_v1",
            chain = naxxChain,
            chains = listOf(naxxChain)
        )

        val drugChar = drugFreeyth(nowMs, level = 60)
        val witaChar = wita(nowMs, level = 24)

        // Source phone: newer backup containing Drug Freeyth ONLY
        val srcDb = openFileDb("it_attune_src.db")
        val srcRepo = LocalWorkspaceRepository(srcDb.maruLocalDao(), clockMillis = { nowMs })
        val srcStore = SharedPreferencesPersonalStore(context, "it_attune_src_prefs_${System.nanoTime()}")
        srcRepo.saveCharacter(drugChar).getOrThrow()
        srcRepo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, drugChar.id).getOrThrow()
        srcStore.saveAttunePackage(naxxPkg)
        val incomingDrug = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            level = 60,
            surveyEpochSec = t2Sec,
            doneSteps = setOf("naxx_honored"),
            attunedPercentages = mapOf("naxx" to 50)
        )
        srcStore.saveAttuneSnapshot(
            AttuneSnapshot("16001-52", "https://www.curseforge.com/wow/addons/attune", listOf(incomingDrug), t2Sec * 1000L)
        )
        val srcVm = MaruViewModel(
            repository = srcRepo,
            marketClient = offlineMarketClient(),
            personalStore = srcStore,
            clockMillis = { nowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val backupJson = srcVm.buildPhoneTransferBundleJson().getOrThrow()

        // Destination phone: already has BOTH Drug Freeyth (older) and Wita (with skipped chain)
        val dstPrefsName = "it_attune_dst_prefs_${System.nanoTime()}"
        val dstDbName = "it_attune_dst.db"
        val dstDb = openFileDb(dstDbName)
        val dstRepo = LocalWorkspaceRepository(dstDb.maruLocalDao(), clockMillis = { nowMs })
        val dstStore = SharedPreferencesPersonalStore(context, dstPrefsName)
        dstRepo.saveCharacter(drugChar).getOrThrow()
        dstRepo.saveCharacter(witaChar).getOrThrow()
        dstRepo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, drugChar.id).getOrThrow()
        val localDrug = attuneToon(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            level = 60,
            surveyEpochSec = t1Sec,
            doneSteps = emptySet(),
            attunedPercentages = mapOf("naxx" to 0)
        )
        val localWita = attuneToon(
            name = "Wita",
            wowClass = WowClass.PRIEST,
            level = 24,
            surveyEpochSec = t1Sec,
            doneSteps = setOf("sfk_1"),
            skippedChains = setOf("sfk_bonus"),
            attunedPercentages = mapOf("sfk_horde" to 35)
        )
        dstStore.saveAttuneSnapshot(
            AttuneSnapshot("16001-51", "https://www.curseforge.com/wow/addons/attune", listOf(localDrug, localWita), t1Sec * 1000L)
        )
        val dstVm = MaruViewModel(
            repository = dstRepo,
            marketClient = offlineMarketClient(),
            personalStore = dstStore,
            clockMillis = { nowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        val firstImportMsg = dstVm.importPhoneTransferBundleJsonSuspend(backupJson).getOrThrow()
        assertFalse("First import should apply updates: $firstImportMsg", firstImportMsg.startsWith("Already up to date"))

        val memoriesAfterFirst = dstStore.state.value.sketchbookMemories
        val keepsakesAfterFirst = dstStore.state.value.hearthKeepsakes
        val campfireAfterFirst = dstStore.state.value.campfire

        // Re-importing the exact same backup must be a complete no-op with zero false progression
        val secondImportMsg = dstVm.importPhoneTransferBundleJsonSuspend(backupJson).getOrThrow()
        assertTrue("Second import should report no duplicates: $secondImportMsg", secondImportMsg.startsWith("Already up to date"))
        assertEquals(memoriesAfterFirst, dstStore.state.value.sketchbookMemories)
        assertEquals(keepsakesAfterFirst, dstStore.state.value.hearthKeepsakes)
        assertEquals(campfireAfterFirst, dstStore.state.value.campfire)

        // Simulate full app restart with fresh SharedPreferencesPersonalStore + Room handle
        dstDb.close()
        val reopenedDb = openFileDb(dstDbName)
        val reopenedStore = SharedPreferencesPersonalStore(context, dstPrefsName)
        val reopenedSnap = reopenedStore.state.value.attuneSnapshot!!
        assertEquals(2, reopenedSnap.toons.size)
        assertEquals(incomingDrug, reopenedSnap.toons.first { it.name == "Drug Freeyth" })
        assertEquals(localWita, reopenedSnap.toons.first { it.name == "Wita" })
        assertEquals(setOf("sfk_bonus"), reopenedSnap.toons.first { it.name == "Wita" }.skippedChains)
        assertEquals(t1Sec, reopenedSnap.toons.first { it.name == "Wita" }.surveyEpochSec)
        assertEquals(t2Sec, reopenedSnap.toons.first { it.name == "Drug Freeyth" }.surveyEpochSec)

        // Naxxramas alternative prerequisite (ANY) survives transfer + restart
        val reopenedPkg = reopenedStore.state.value.attunePackage!!
        assertEquals("16001-52", reopenedPkg.addonVersion)
        val reopenedNaxx = reopenedPkg.chains.first { it.chainId == "naxx" }
        assertEquals(
            AttunePrerequisiteMode.ANY,
            reopenedNaxx.steps.first { it.stepKey == "naxx_done" }.prerequisiteMode
        )

        val eval = AttuneCampfirePlanner.evaluate(
            snapshot = reopenedSnap,
            character = drugChar,
            chainDefinition = reopenedNaxx,
            nowMs = nowMs
        )
        assertTrue("Expected VerifiedStepAvailable after naxx_honored OR-branch, got $eval", eval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val verified = eval as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals("naxx_done", verified.nextStep.stepKey)

        srcDb.close()
        reopenedDb.close()
    }
}
