package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.domain.*
import com.example.ui.GuildmateInspectionState
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.GuildmateReadOnlySheetContent
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focused acceptance suite verifying:
 * 1) Shared mixed-language item resolution & offline persistence (ID 270081 Geläuterter Ring / Purified Ring)
 *    + German spec/class normalization without breaking scores or proper character/guild names.
 * 2) Guild first-visit ("Who's near my level?"), subsequent checks (level-ups, Lv 60, rank changes
 *    with null rankName), partial-roster protection, and read-only guildmate inspection.
 * 3) Shaman Enhancement live talent/AP scaling trace & Priest wand Solo vs Healing consistency in `pts`.
 * 4) Paired-slot ring/trinket matching (`[A,B]->[B,C]`, `[A,B]->[B,A]`, `[A,A]->[A,C]`),
 *    `Full -> Partial -> Full+1` baseline preservation, per-item multi-slot scoring (no combined points),
 *    and in-flight character-switch refresh isolation.
 *
 * NOTE: Unit tests use deterministic fixtures (clearly separated from live Blizzard checks).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ItemLocalizationGuildAndPairedSlotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetResolver() {
        ItemDisplayResolver.clearDynamicCachesForTest()
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun drugFreeythGermanFixture(
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.FINGER1,
                itemId = 270081,
                name = "Geläuterter Ring",
                itemLevel = 52,
                rarity = ItemRarity.RARE,
                enchantName = "Minor Speed",
                stats = CharacterStats(stamina = 6.0, intellect = 8.0, spirit = 5.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.FINGER2,
                itemId = 275044,
                name = "Blutsportband",
                itemLevel = 50,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(agility = 7.0, stamina = 7.0, attackPower = 14.0)
            )
        ),
        spec: String = "Verstärkung"
    ): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = spec,
        level = 52,
        averageItemLevel = 50,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        baseStats = CharacterStats(
            strength = 92.0,
            agility = 96.0,
            stamina = 152.0,
            intellect = 184.0,
            spirit = 104.0,
            attackPower = 534.0,
            spellPower = 132.0
        ),
        equippedItems = equipped
    )

    private fun syntheticPriest(
        spec: String = "Shadow",
        level: Int = 34,
        wand: EquippedSlotItem = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 11288,
            name = "Greater Magic Wand",
            itemLevel = 18,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(weaponDps = 17.5)
        )
    ): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_synthetic_priest",
        name = "Mirael Fixture",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = spec,
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(wand)
    )

    private fun makeRing(id: Int, name: String, slot: GearSlot, ap: Double, agi: Double = 0.0) =
        EquippedSlotItem(
            slot = slot,
            itemId = id,
            name = name,
            itemLevel = 52,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(attackPower = ap, agility = agi, stamina = 5.0)
        )

    private fun makeFullGearSet(ring1: EquippedSlotItem, ring2: EquippedSlotItem): List<EquippedSlotItem> = listOf(
        EquippedSlotItem(GearSlot.HEAD, 1001, "Wolfshead Helm", 45, ItemRarity.RARE, stats = CharacterStats(spirit = 10.0)),
        EquippedSlotItem(GearSlot.NECK, 1002, "Mark of Fordring", 56, ItemRarity.RARE, stats = CharacterStats(attackPower = 26.0)),
        EquippedSlotItem(GearSlot.SHOULDERS, 1003, "Truestrike Shoulders", 61, ItemRarity.RARE, stats = CharacterStats(attackPower = 24.0, hitPct = 2.0)),
        EquippedSlotItem(GearSlot.BACK, 1004, "Cape of the Black Baron", 63, ItemRarity.RARE, stats = CharacterStats(agility = 15.0, attackPower = 20.0)),
        EquippedSlotItem(GearSlot.CHEST, 1005, "Savage Gladiator Chain", 57, ItemRarity.EPIC, stats = CharacterStats(strength = 13.0, agility = 14.0)),
        EquippedSlotItem(GearSlot.WRIST, 1006, "Slashclaw Bracers", 54, ItemRarity.RARE, stats = CharacterStats(agility = 7.0, stamina = 7.0)),
        EquippedSlotItem(GearSlot.HANDS, 1007, "Devilsaur Gauntlets", 58, ItemRarity.RARE, stats = CharacterStats(stamina = 9.0, attackPower = 28.0)),
        EquippedSlotItem(GearSlot.WAIST, 1008, "Omokk's Girth Restrainer", 58, ItemRarity.RARE, stats = CharacterStats(strength = 15.0, stamina = 9.0)),
        ring1,
        ring2
    )

    private fun syntheticArmoryHtml(
        name: String,
        surname: String,
        classEnum: String,
        level: Int,
        itemId: Int,
        itemName: String,
        slotType: String = "FINGER1"
    ): String = """
        <html><body>
        <script id="character-profile-mount-initial-state">
        var characterProfileInitialState = {
          "character": {
            "name": "$name",
            "surname": "$surname",
            "level": $level,
            "class": {"enum": "$classEnum", "id": 7, "name": "$classEnum", "slug": "${classEnum.lowercase()}"},
            "race": {"enum": "ORC", "name": "Orc"},
            "faction": {"enum": "HORDE", "name": "Horde"},
            "guild": {"name": "People Centered Violence"},
            "region": "eu",
            "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
            "lastUpdatedTimestamp": {"epoch": 1765000000000},
            "specs": [],
            "gear": {
              "leftFinger": {
                "id": $itemId,
                "slot": {"type": "$slotType"},
                "quality": {"type": "RARE"},
                "name": "$itemName",
                "stats": [{"type":{"type":"INTELLECT"},"value":8}]
              }
            }
          }
        };
        </script>
        </body></html>
    """.trimIndent()

    // =========================================================================
    // 1. MIXED-LANGUAGE ITEM RESOLUTION, PERSISTENCE & GERMAN SPEC NORMALIZATION
    // =========================================================================

    @Test
    fun mixedLanguageItemId270081ResolvesToPurifiedRingPreservesOriginalEnchantAndOfflineCache() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("maru_personal_store_v1", Context.MODE_PRIVATE).edit().clear().commit()

        val store1 = SharedPreferencesPersonalStore(ctx)
        // Register verified /en-us/ Armory name for Forever ID 270081
        store1.saveVerifiedEnglishItemNames(mapOf(270081 to "Purified Ring", 275044 to "Bloodsport Band"))

        val heroDe = drugFreeythGermanFixture()
        val ringDe = heroDe.equippedItems.first { it.itemId == 270081 }

        val resolved = ItemDisplayResolver.resolve(
            itemId = ringDe.itemId,
            rawName = ringDe.name,
            sourceLocale = "de-de"
        )
        assertEquals("Purified Ring", resolved.displayName)
        assertEquals("Geläuterter Ring", resolved.originalImportedName)
        assertTrue(resolved.resolvedFromEnglishCatalog)
        assertEquals("Imported as Geläuterter Ring (de-de)", resolved.importedSubtitle)

        // Original item fields (imported name, enchant, stats) are completely preserved
        assertEquals("Geläuterter Ring", ringDe.name)
        assertEquals("Minor Speed", ringDe.enchantName)
        assertEquals(8.0, ringDe.stats.intellect, 0.001)

        // Scoring is identical whether imported in German or English
        val heroEn = heroDe.copy(
            spec = "Enhancement",
            equippedItems = heroDe.equippedItems.map {
                if (it.itemId == 270081) it.copy(name = "Purified Ring") else it
            }
        )
        val candidateRing = CatalogItem(
            itemId = 19140,
            name = "Ring of Saviors",
            slot = GearSlot.FINGER1,
            itemLevel = 55,
            requiredLevel = 50,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 58,
            stats = CharacterStats(stamina = 10.0, agility = 10.0, attackPower = 18.0)
        )
        val scorerDe = GearScore.forCharacter(heroDe, SimConfig(), emptyMap())
        val scorerEn = GearScore.forCharacter(heroEn, SimConfig(), emptyMap())
        val swapDe = scorerDe.explainSwap(ringDe.stats, candidateRing.stats, currentHit = 0.0, slot = GearSlot.FINGER1)!!
        val swapEn = scorerEn.explainSwap(ringDe.stats, candidateRing.stats, currentHit = 0.0, slot = GearSlot.FINGER1)!!
        assertEquals(swapEn.totalDeltaPoints, swapDe.totalDeltaPoints, 0.0001)

        // Shared item sheet shows consistent English "Replaces Purified Ring"
        val offer = UpgradeCandidateResult(
            item = candidateRing,
            currentItemName = "Geläuterter Ring",
            metricDelta = swapDe.totalDeltaPoints,
            pctGain = 5.0,
            metricUnit = "pts",
            longevityLabel = "Lasts to lvl 58",
            ahPriceCopper = 120_000L,
            copperPerDps = 20_000L
        )
        val sheetData = buildUpgradeOfferSheetData(
            offer = offer,
            character = heroDe,
            marketPoolLabel = "EU Normal Horde",
            observedAtEpochMs = 1_700_000_000_000L,
            profileLabel = "Enhancement",
            isOfflineOrCached = true
        )
        assertEquals("Ring of Saviors", sheetData.baseItem.name)
        assertEquals("Purified Ring", sheetData.swapComparison?.replacedName)

        // Offline restart: clear in-memory cache and re-instantiate SharedPreferencesPersonalStore
        ItemDisplayResolver.clearDynamicCachesForTest()
        assertEquals("Geläuterter Ring", ItemDisplayResolver.displayName(ringDe))
        val store2 = SharedPreferencesPersonalStore(ctx)
        assertEquals("Purified Ring", store2.state.value.verifiedEnglishItemNames[270081])
        assertEquals("Purified Ring", ItemDisplayResolver.displayName(ringDe))

        // Unknown ID without verified English name falls back cleanly to original German name
        val unknownDe = EquippedSlotItem(
            slot = GearSlot.NECK,
            itemId = 999888,
            name = "Unbekanntes Amulett",
            itemLevel = 50,
            rarity = ItemRarity.UNCOMMON
        )
        assertEquals("Unbekanntes Amulett", ItemDisplayResolver.displayName(unknownDe))

        // Proper character name remains untouched
        assertEquals("Drug Freeyth", heroDe.name)
    }

    @Test
    fun randomSuffixPreservedAndFixedNamesUnbrokenAndGermanSpecsNormalized() {
        // Fixed names with "of" must NEVER be misclassified as random suffixes
        assertNull(ItemDisplayResolver.extractLocalizedRandomSuffix("Ring of Saviors", "Ring of Saviors"))
        assertNull(ItemDisplayResolver.extractLocalizedRandomSuffix("Rune of the Guard Captain", "Rune of the Guard Captain"))

        // Localized German random suffix on known English base preserves suffix cleanly
        ItemDisplayResolver.registerEnglishNames(mapOf(424242 to "Ivory Wand"))
        val resolvedSuffix = ItemDisplayResolver.resolve(
            itemId = 424242,
            rawName = "Elfenbeinzauberstab der Heilung",
            sourceLocale = "de-de"
        )
        assertTrue(
            "Expected English base 'Ivory Wand' with preserved suffix, got ${resolvedSuffix.displayName}",
            resolvedSuffix.displayName.startsWith("Ivory Wand") &&
                (resolvedSuffix.displayName.contains("der Heilung") || resolvedSuffix.displayName.contains("of Healing"))
        )
        assertEquals("Imported as Elfenbeinzauberstab der Heilung (de-de)", resolvedSuffix.importedSubtitle)

        // German specs & classes normalize identically to English without rescan
        assertEquals("Enhancement", ItemDisplayResolver.canonicalSpecName("Verstärkung"))
        assertEquals("Elemental", ItemDisplayResolver.canonicalSpecName("Elementarkampf"))
        assertEquals("Restoration", ItemDisplayResolver.canonicalSpecName("Wiederherstellung"))
        assertEquals("Shadow", ItemDisplayResolver.canonicalSpecName("Schatten"))
        assertEquals("Holy", ItemDisplayResolver.canonicalSpecName("Heilig"))
        assertEquals("Discipline", ItemDisplayResolver.canonicalSpecName("Disziplin"))
        assertEquals(WowClass.SHAMAN, ItemDisplayResolver.canonicalWowClass("Schamane"))
        assertEquals(WowClass.PRIEST, ItemDisplayResolver.canonicalWowClass("Priester"))

        val priestDeHoly = syntheticPriest(spec = "Heilig")
        val priestEnHoly = syntheticPriest(spec = "Holy")
        assertEquals(
            GearScore.resolveRoles(priestEnHoly),
            GearScore.resolveRoles(priestDeHoly)
        )
        assertEquals("HPS", SimEngine.resolveMetricUnit(priestDeHoly))
    }

    // =========================================================================
    // 2. GUILD FIRST VISIT, SUBSEQUENT DIFFS, PARTIAL SAFETY & READ-ONLY SHEET
    // =========================================================================

    @Test
    fun guildFirstVisitShowsNearbyLevelExcludingSelfPartialDisclosureAndOnlineCaveat() {
        val hero = drugFreeythGermanFixture()
        val now = 1_750_000_000_000L
        val partialBaseline = GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 12,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 0, null),
                GuildRosterMemberSnapshot("korga-axe", "Korga Axe", 51, WowClass.WARRIOR, 1, null),
                GuildRosterMemberSnapshot("vesper-light", "Vesper Light", 54, WowClass.PRIEST, 1, null),
                GuildRosterMemberSnapshot("tiny-alt", "Tiny Alt", 14, WowClass.MAGE, 2, null)
            ),
            observedAtEpochMs = now - 15 * 60_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = false
        )
        val record = GuildLedger.recordSync(null, partialBaseline)
        val (nearby, withinWindow) = GuildLedger.membersNearLevel(
            snapshot = partialBaseline,
            activeLevel = hero.level,
            activeCharacterName = hero.name,
            activeCharacterSlug = "drug-freeyth"
        )
        assertTrue(withinWindow)
        assertEquals(listOf("Korga Axe", "Vesper Light"), nearby.map { it.name })
        assertTrue("Active character must be excluded from nearby list", nearby.none { it.normalizedSlug == "drug-freeyth" })

        var inspectedClicked: GuildRosterMemberSnapshot? = null
        val verifiedProfile = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
            locale = "en-us",
            characterId = hero.id,
            cachedCharacter = hero,
            guildName = record.name
        )
        val uiState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            savedArmoryProfile = verifiedProfile,
            followedGuilds = listOf(record)
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true, useClassColor = false, activeClass = WowClass.SHAMAN) {
                com.example.ui.screens.GuildScreen(
                    uiState = uiState,
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = true,
                    onNearLevelOnlyChange = {},
                    onBack = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { m, _, _ -> inspectedClicked = m },
                    onOpenArmory = {},
                    nowMs = now
                )
            }
        }

        composeRule.onNodeWithTag("guild_partial_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_near_level_filter_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_roster_member_korga-axe").performClick()
        assertEquals("korga-axe", inspectedClicked?.normalizedSlug)
        composeRule.onNode(hasScrollAction()).performScrollToKey("guild_footer_note")
        composeRule.onNodeWithTag("guild_online_caveat").assertIsDisplayed()
    }

    @Test
    fun guildDiffDetectsRankChangeWithNullRankNameAndPartialSyncNeverFakesDepartures() {
        val key = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence")
        val url = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence")
        val full1 = GuildSnapshot(
            guildKey = key,
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 4,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 1, null),
                GuildRosterMemberSnapshot("korga-axe", "Korga Axe", 59, WowClass.WARRIOR, 1, null),
                GuildRosterMemberSnapshot("vesper-light", "Vesper Light", 50, WowClass.PRIEST, 1, null),
                GuildRosterMemberSnapshot("zul-totem", "Zul Totem", 60, WowClass.SHAMAN, 0, null)
            ),
            observedAtEpochMs = 1_000_000L,
            guildUrl = url,
            isComplete = true
        )
        val rec1 = GuildLedger.recordSync(null, full1)
        assertTrue(rec1.lastMilestones.isEmpty())

        // Partial sync (2 of 4 returned) must NOT fabricate LEFT departures or clobber complete baseline
        val partial = full1.copy(
            members = full1.members.take(2),
            observedAtEpochMs = 1_500_000L,
            isComplete = false
        )
        val recAfterPartial = GuildLedger.recordSync(rec1, partial)
        assertTrue(
            "Partial roster sync must not emit fake departures, got ${recAfterPartial.lastMilestones}",
            recAfterPartial.lastMilestones.none { it.kind == GuildMilestoneKind.LEFT }
        )
        assertEquals(
            "Complete roster baseline should be preserved over partial snapshot",
            4,
            recAfterPartial.latest?.members?.size
        )

        // Full second sync: Korga hits 60 + Drug Freeyth promoted from rank 1 -> rank 0 (rankName still null!)
        val full2 = full1.copy(
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 53, WowClass.SHAMAN, 0, null),
                GuildRosterMemberSnapshot("korga-axe", "Korga Axe", 60, WowClass.WARRIOR, 1, null),
                GuildRosterMemberSnapshot("vesper-light", "Vesper Light", 50, WowClass.PRIEST, 1, null),
                GuildRosterMemberSnapshot("zul-totem", "Zul Totem", 60, WowClass.SHAMAN, 0, null)
            ),
            observedAtEpochMs = 2_000_000L,
            isComplete = true
        )
        val rec2 = GuildLedger.recordSync(recAfterPartial, full2)
        val kinds = rec2.lastMilestones.map { it.kind }
        assertTrue("Expected HIT_MAX_LEVEL for Korga Axe", GuildMilestoneKind.HIT_MAX_LEVEL in kinds)
        assertTrue("Expected LEVEL_UP for Drug Freeyth", GuildMilestoneKind.LEVEL_UP in kinds)
        assertTrue("Expected RANK_CHANGE even when rankName is null", GuildMilestoneKind.RANK_CHANGE in kinds)
        val rankMilestone = rec2.lastMilestones.first { it.kind == GuildMilestoneKind.RANK_CHANGE }
        assertTrue(rankMilestone.headline.contains("Rank 1") || rankMilestone.detail.contains("Rank 1"))
    }

    @Test
    fun readOnlyGuildmateInspectionPreservesRosterRoleAndMarketUntilExplicitAdd() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("maru_personal_store_v1", Context.MODE_PRIVATE).edit().clear().commit()
            val store = SharedPreferencesPersonalStore(ctx)
            val hero = drugFreeythGermanFixture()
            val repo = LocalFakeRepo(listOf(hero), hero.id)
            val guildmateUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/vesper-light"
            val guildmateChar = syntheticPriest(spec = "Holy", level = 54).copy(
                id = "armory_eu_vesper_light",
                name = "Vesper Light"
            )
            val fakeArmory = ForeverArmoryLinkClient(
                htmlFetcher = { _ ->
                    Result.success(
                        ArmoryHttpResponse(
                            statusCode = 200,
                            body = syntheticArmoryHtml("Vesper", "Light", "PRIEST", 54, 11288, "Greater Magic Wand", "RANGED")
                        )
                    )
                }
            )
            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(),
                ledger = null,
                currentUserId = "local",
                personalStore = store,
                armoryLinkClient = fakeArmory,
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            val collector = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            val beforeChars = vm.uiState.value.characters
            val beforeActive = vm.uiState.value.activeCharacter
            val beforeIntent = vm.uiState.value.activePlayIntent
            val beforeRegion = vm.uiState.value.region

            val member = GuildRosterMemberSnapshot(
                characterSlug = "vesper-light",
                name = "Vesper Light",
                level = 54,
                wowClass = WowClass.PRIEST,
                rankId = 1,
                rankName = null,
                armoryUrl = guildmateUrl
            )
            vm.inspectGuildmate(member, "People Centered Violence", WowRegion.EU)
            runCurrent()

            val inspected = vm.uiState.value.inspectedGuildmate
            assertNotNull("Expected inspectedGuildmate sheet state", inspected)
            assertEquals("Vesper Light", inspected?.member?.name)
            // Roster, active character, play intent, and market MUST remain completely untouched
            assertEquals(beforeChars.map { it.id }, vm.uiState.value.characters.map { it.id })
            assertEquals(beforeActive?.id, vm.uiState.value.activeCharacter?.id)
            assertEquals(beforeIntent, vm.uiState.value.activePlayIntent)
            assertEquals(beforeRegion, vm.uiState.value.region)

            // Dismissing keeps everything untouched
            vm.dismissGuildmateInspection()
            runCurrent()
            assertNull(vm.uiState.value.inspectedGuildmate)
            assertEquals(1, vm.uiState.value.characters.size)
            assertEquals("Drug Freeyth", vm.uiState.value.activeCharacter?.name)

            // Verify read-only sheet UI renders explicit banner and button
            var addClicked = false
            composeRule.setContent {
                MaruTheme(darkTheme = true, useClassColor = false, activeClass = WowClass.SHAMAN) {
                    GuildmateReadOnlySheetContent(
                        state = GuildmateInspectionState(
                            member = member,
                            guildName = "People Centered Violence",
                            region = WowRegion.EU,
                            isLoading = false,
                            preview = ArmoryProfilePreview(
                                armoryUrl = guildmateUrl,
                                locale = "en-us",
                                character = guildmateChar,
                                localizedClassName = "Priest",
                                raceName = "Undead",
                                guildName = "People Centered Violence",
                                professions = emptyList(),
                                reportedStats = ArmoryReportedStats(),
                                missingFields = emptyList(),
                                blizzardLastUpdatedIso = null,
                                fetchedAtEpochMs = 1_750_000_000_000L
                            )
                        ),
                        marketItems = emptyMap(),
                        alreadySavedAsCharacter = false,
                        onAddAsMyCharacter = { addClicked = true },
                        onDismiss = {}
                    )
                }
            }
            composeRule.onNodeWithTag("guildmate_readonly_badge").assertIsDisplayed()
            composeRule.onNodeWithTag("guildmate_add_as_character_button").performClick()
            assertTrue(addClicked)

            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // =========================================================================
    // 3. SHAMAN ENHANCEMENT TALENT/AP TRACE & PRIEST WAND SOLO VS HEALING
    // =========================================================================

    @Test
    fun shamanEnhancementMentalDexterityRanksScaleMonotonicallyWithoutDoubleCountingSheetAp() {
        val hero = drugFreeythGermanFixture()
        val cfg = SimConfig()

        val s0 = GearScore.forCharacter(
            hero = hero,
            config = cfg,
            ranks = mapOf(
                GearScore.TALENT_MENTAL_DEXTERITY to 0,
                GearScore.TALENT_MENTAL_QUICKNESS to 0,
                GearScore.TALENT_MAELSTROM_WEAPON to 0
            ),
            talentsAvailable = true
        )
        val sPartial = GearScore.forCharacter(
            hero = hero,
            config = cfg,
            ranks = mapOf(
                GearScore.TALENT_MENTAL_DEXTERITY to 2,
                GearScore.TALENT_MENTAL_QUICKNESS to 1,
                GearScore.TALENT_MAELSTROM_WEAPON to 0
            ),
            talentsAvailable = true
        )
        val sLiveDrugFreeyth = GearScore.forCharacter(
            hero = hero,
            config = cfg,
            ranks = mapOf(
                GearScore.TALENT_MENTAL_DEXTERITY to 3,
                GearScore.TALENT_MENTAL_QUICKNESS to 2,
                GearScore.TALENT_MAELSTROM_WEAPON to 1
            ),
            talentsAvailable = true
        )
        val sUnavailable = GearScore.forCharacter(
            hero = hero,
            config = cfg,
            ranks = emptyMap(),
            talentsAvailable = false
        )

        fun intWeight(gs: GearScore): Double =
            gs.marginalWeights(currentHit = 0.0).first { it.first == "Intellect" }.second

        assertTrue("Confirmed 0/3 (${intWeight(s0)}) < partial 2/3 (${intWeight(sPartial)})", intWeight(s0) < intWeight(sPartial))
        assertTrue("Partial 2/3 (${intWeight(sPartial)}) < full 3/3 (${intWeight(sLiveDrugFreeyth)})", intWeight(sPartial) < intWeight(sLiveDrugFreeyth))
        assertNotEquals(
            "Confirmed 0/3 disclosure must differ from unavailable talents disclosure",
            s0.talentDisclosure(hero),
            sUnavailable.talentDisclosure(hero)
        )
        assertTrue(sLiveDrugFreeyth.talentDisclosure(hero)!!.contains("Mental Dexterity 3/3"))
        assertTrue(sLiveDrugFreeyth.talentDisclosure(hero)!!.contains("Maelstrom 1/5"))

        // Pure +10 Intellect ring swap: delta must reflect ONLY the item delta, NOT Armory sheet AP (534)
        val oldRingStats = hero.equippedItems.first { it.slot == GearSlot.FINGER1 }.stats
        val newRingStats = oldRingStats.copy(intellect = oldRingStats.intellect + 10.0)
        val heroHigherSheetAp = hero.copy(baseStats = hero.baseStats.copy(attackPower = 999.0))
        val sHigherAp = GearScore.forCharacter(
            hero = heroHigherSheetAp,
            config = cfg,
            ranks = mapOf(
                GearScore.TALENT_MENTAL_DEXTERITY to 3,
                GearScore.TALENT_MENTAL_QUICKNESS to 2,
                GearScore.TALENT_MAELSTROM_WEAPON to 1
            ),
            talentsAvailable = true
        )
        val swap1 = sLiveDrugFreeyth.explainSwap(oldRingStats, newRingStats, currentHit = 0.0, slot = GearSlot.FINGER1)!!
        val swap2 = sHigherAp.explainSwap(oldRingStats, newRingStats, currentHit = 0.0, slot = GearSlot.FINGER1)!!
        assertEquals("Sheet AP must not double-count or skew item swap delta", swap1.totalDeltaPoints, swap2.totalDeltaPoints, 0.0001)
        assertTrue("Expected positive pts for +10 Int on 3/3 Mental Dexterity", swap1.totalDeltaPoints > 0.0)
    }

    @Test
    fun priestWandSoloVsHealingDisagreesAppropriatelyAndUsesPtsUnitEverywhere() {
        val priestSolo = syntheticPriest(spec = "Shadow")
        val priestHeal = syntheticPriest(spec = "Holy")
        val oldWand = priestSolo.equippedItems.first()
        val betterWand = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 5246,
            name = "Excavation Rod",
            itemLevel = 26,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(weaponDps = 27.9)
        )

        val soloScorer = GearScore.forCharacter(priestSolo, SimConfig(), emptyMap(), CharacterPlayIntent.SOLO_DAMAGE)
        val healScorer = GearScore.forCharacter(priestHeal, SimConfig(), emptyMap(), CharacterPlayIntent.HEALING)
        assertTrue("Solo Priest must value wand DPS > 0", soloScorer.profile.wandDpsWeight > 0.0)
        assertEquals("Healing Priest must ignore wand DPS", 0.0, healScorer.profile.wandDpsWeight, 0.0001)

        val soloSwap = soloScorer.explainSwap(oldWand.stats, betterWand.stats, currentHit = 0.0, slot = GearSlot.RANGED)!!
        val healSwap = healScorer.explainSwap(oldWand.stats, betterWand.stats, currentHit = 0.0, slot = GearSlot.RANGED)!!
        assertTrue("Solo Priest wand upgrade must be strongly positive in pts", soloSwap.totalDeltaPoints > 10.0)
        assertEquals("Healing Priest pure-wand-DPS swap must be 0.0 pts", 0.0, healSwap.totalDeltaPoints, 0.0001)
        assertNotNull("Healing Priest swap must explicitly report ignored Wand DPS", healSwap.ignoredWandDpsDelta)
        assertTrue(healSwap.summaryLine.contains("ignored", ignoreCase = true))

        // CampfireMemory & GearScore agree on pts (never mislabeled DPS)
        val afterWand = priestSolo.copy(equippedItems = listOf(betterWand))
        val mem = CampfireMemory(latest = afterWand, previous = priestSolo, observed = 1_750_000_000_000L)
        val eval = mem.evaluateSingleChange(
            change = ResolvedGearChange(incoming = betterWand, outgoing = oldWand),
            config = SimConfig(),
            intent = CharacterPlayIntent.SOLO_DAMAGE
        )
        assertEquals(soloSwap.totalDeltaPoints, eval.primaryVerdict.deltaPoints!!, 0.001)
    }

    // =========================================================================
    // 4. PAIRED-SLOT MATCHING, MULTI-ITEM ISOLATION & IN-FLIGHT SWITCH SAFETY
    // =========================================================================

    @Test
    fun pairedSlotRingMatchingHandlesSwapOrderReorderDuplicatesAndPartialSync() {
        val ringA = makeRing(101, "Ring A", GearSlot.FINGER1, ap = 10.0)
        val ringB = makeRing(102, "Ring B", GearSlot.FINGER2, ap = 20.0)
        val ringC = makeRing(103, "Ring C", GearSlot.FINGER2, ap = 36.0)

        val baseHero = drugFreeythGermanFixture(equipped = makeFullGearSet(ringA, ringB))
        val scorer = GearScore.forCharacter(baseHero, SimConfig(), emptyMap())
        val expectedCA = scorer.explainSwap(ringA.stats, ringC.stats, currentHit = 0.0, slot = GearSlot.FINGER1)!!.totalDeltaPoints

        // Case 1a: [A, B] -> [B, C] (B moved to FINGER1, C in FINGER2) => C replaces A (NOT B!)
        val afterBC = baseHero.copy(
            equippedItems = makeFullGearSet(ringB.copy(slot = GearSlot.FINGER1), ringC.copy(slot = GearSlot.FINGER2))
        )
        val memBC = CampfireMemory(latest = afterBC, previous = baseHero, observed = 2L)
        val changesBC = memBC.resolvedChanges()
        assertEquals(1, changesBC.size)
        assertEquals(103, changesBC.first().incoming.itemId)
        assertEquals(101, changesBC.first().outgoing?.itemId)
        assertEquals(expectedCA, memBC.evaluateGearChanges(SimConfig())!!.primaryVerdict.deltaPoints!!, 0.001)

        // Case 1b: [A, B] -> [C, B] (C in FINGER1, B stays in FINGER2) => C replaces A
        val afterCB = baseHero.copy(
            equippedItems = makeFullGearSet(ringC.copy(slot = GearSlot.FINGER1), ringB.copy(slot = GearSlot.FINGER2))
        )
        val memCB = CampfireMemory(latest = afterCB, previous = baseHero, observed = 2L)
        val changesCB = memCB.resolvedChanges()
        assertEquals(1, changesCB.size)
        assertEquals(103, changesCB.first().incoming.itemId)
        assertEquals(101, changesCB.first().outgoing?.itemId)
        assertEquals(expectedCA, memCB.evaluateGearChanges(SimConfig())!!.primaryVerdict.deltaPoints!!, 0.001)

        // Case 2: [A, B] -> [B, A] (pure reorder) => 0 changes, 0 milestones
        val afterBA = baseHero.copy(
            equippedItems = makeFullGearSet(ringB.copy(slot = GearSlot.FINGER1), ringA.copy(slot = GearSlot.FINGER2))
        )
        val memBA = CampfireMemory(latest = afterBA, previous = baseHero, observed = 2L)
        assertTrue("Reordering [A, B] -> [B, A] must emit 0 changes", memBA.resolvedChanges().isEmpty())
        assertTrue("Reordering [A, B] -> [B, A] must emit 0 changes list", memBA.changes.isEmpty())

        // Case 3: [A, A] -> [A, C] (duplicate count preservation) => 1 change (C replacing A)
        val dupHero = baseHero.copy(
            equippedItems = makeFullGearSet(ringA.copy(slot = GearSlot.FINGER1), ringA.copy(slot = GearSlot.FINGER2))
        )
        val afterAC = baseHero.copy(
            equippedItems = makeFullGearSet(ringA.copy(slot = GearSlot.FINGER1), ringC.copy(slot = GearSlot.FINGER2))
        )
        val changesAC = CampfireMemory(latest = afterAC, previous = dupHero, observed = 2L).resolvedChanges()
        assertEquals(1, changesAC.size)
        assertEquals(103, changesAC.first().incoming.itemId)
        assertEquals(101, changesAC.first().outgoing?.itemId)

        // Case 4: Full (10 slots) -> Partial (2 slots) -> Full+1 (10 slots with C replacing A)
        val partialHero = baseHero.copy(equippedItems = listOf(ringA, ringB))
        assertTrue(isPartialEquipmentSnapshot(baseHero, partialHero))
        val url = "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth"
        val map1 = emptyMap<String, CampfireMemory>().observe(
            SavedArmoryProfileRecord(url, "de-de", baseHero.id, baseHero, lastSuccessfulImportMs = 1_000L)
        )
        val map2 = map1.observe(
            SavedArmoryProfileRecord(url, "de-de", partialHero.id, partialHero, lastSuccessfulImportMs = 2_000L)
        )
        val key = CampfireMemory.key(baseHero)
        assertEquals("Partial snapshot must not replace reliable baseline", 10, map2[key]!!.latest.equippedItems.size)
        val map3 = map2.observe(
            SavedArmoryProfileRecord(url, "de-de", afterBC.id, afterBC, lastSuccessfulImportMs = 3_000L)
        )
        val finalChanges = map3[key]!!.resolvedChanges()
        assertEquals(1, finalChanges.size)
        assertEquals(103, finalChanges.first().incoming.itemId)
        assertEquals(101, finalChanges.first().outgoing?.itemId)
    }

    @Test
    fun multiItemSyncScoresEachItemIndependentlyWithoutCombinedPoints() {
        val ringA = makeRing(101, "Ring A", GearSlot.FINGER1, ap = 10.0)
        val ringB = makeRing(102, "Ring B", GearSlot.FINGER2, ap = 20.0)
        val ringC = makeRing(103, "Ring C", GearSlot.FINGER2, ap = 34.0)
        val betterChest = EquippedSlotItem(
            slot = GearSlot.CHEST,
            itemId = 2005,
            name = "Cadaverous Armor",
            itemLevel = 61,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 18.0, agility = 18.0, attackPower = 60.0)
        )

        val before = drugFreeythGermanFixture(equipped = makeFullGearSet(ringA, ringB))
        val after = before.copy(
            equippedItems = makeFullGearSet(
                ringB.copy(slot = GearSlot.FINGER1),
                ringC.copy(slot = GearSlot.FINGER2)
            ).map { if (it.slot == GearSlot.CHEST) betterChest else it }
        )

        val mem = CampfireMemory(latest = after, previous = before, observed = 1_750_000_000_000L)
        val each = mem.evaluateEachChange(SimConfig())
        assertEquals(2, each.size)

        val ringEval = each.first { it.first.incoming.itemId == 103 }
        val chestEval = each.first { it.first.incoming.itemId == 2005 }
        val combined = mem.evaluateGearChanges(SimConfig())!!

        val ringDelta = ringEval.second.primaryVerdict.deltaPoints!!
        val chestDelta = chestEval.second.primaryVerdict.deltaPoints!!
        val combinedDelta = combined.primaryVerdict.deltaPoints!!

        assertEquals(101, ringEval.first.outgoing?.itemId)
        assertEquals(1005, chestEval.first.outgoing?.itemId)
        assertTrue(
            "Single ring delta ($ringDelta) must be strictly less than combined ($combinedDelta)",
            ringDelta < combinedDelta - 1.0
        )
        assertEquals(combinedDelta, ringDelta + chestDelta, 0.01)

        // Verify CampfireScreen renders per-item delta for Ring C and NOT combined delta
        val uiState = MaruUiState(
            activeCharacter = after,
            characters = listOf(after),
            campfireMemory = mem
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true, useClassColor = false, activeClass = WowClass.SHAMAN) {
                CampfireScreen(
                    uiState = uiState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    nowMs = 1_750_000_060_000L
                )
            }
        }
        composeRule.onNodeWithText("Replaced Ring A", substring = true).assertIsDisplayed()
        val combinedText = "+${"%.1f".format(combinedDelta)} pts"
        assertTrue(
            "Single-item card must never display combined multi-item points ($combinedText)",
            composeRule.onAllNodesWithText(combinedText, substring = true).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun inFlightShamanRefreshAfterSwitchingToPriestDoesNotHijackActiveCharacter() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            ctx.getSharedPreferences("maru_personal_store_v1", Context.MODE_PRIVATE).edit().clear().commit()
            val store = SharedPreferencesPersonalStore(ctx)

            val shaman = drugFreeythGermanFixture()
            val priest = syntheticPriest(spec = "Holy", level = 44)
            val shamanUrl = "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth"
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = shamanUrl,
                    locale = "de-de",
                    characterId = shaman.id,
                    cachedCharacter = shaman,
                    lastSuccessfulImportMs = 1_700_000_000_000L
                )
            )
            val repo = LocalFakeRepo(listOf(shaman, priest), shaman.id)

            val gate = CompletableDeferred<Result<ArmoryHttpResponse>>()
            val fakeArmory = ForeverArmoryLinkClient(
                ioDispatcher = dispatcher,
                htmlFetcher = { _ -> gate.await() }
            )

            val vmStore = androidx.lifecycle.ViewModelStore()
            try {
                val vm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                    ledger = null,
                    currentUserId = "local",
                    personalStore = store,
                    armoryLinkClient = fakeArmory,
                    tickIntervalMs = 0L,
                    autoFetchOnInit = false
                )
                vmStore.put("vm", vm)
                val collector = backgroundScope.launch { vm.uiState.collect() }
                runCurrent()
                assertEquals(shaman.id, vm.uiState.value.activeCharacter?.id)

                // Start in-flight refresh for Shaman (active at launch time)
                vm.refreshSavedArmoryProfile()
                runCurrent()

                // Switch to Priest while Shaman refresh is still in flight
                vm.selectCharacter(priest.id)
                vm.setPlayIntent(priest.id, CharacterPlayIntent.HEALING)
                runCurrent()
                assertEquals(priest.id, vm.uiState.value.activeCharacter?.id)
                assertEquals(CharacterPlayIntent.HEALING, vm.uiState.value.activePlayIntent)

                // Now complete Shaman refresh with Lv 53 update
                gate.complete(
                    Result.success(
                        ArmoryHttpResponse(
                            statusCode = 200,
                            body = syntheticArmoryHtml("Drug", "Freeyth", "SHAMAN", 53, 270081, "Geläuterter Ring")
                        )
                    )
                )
                advanceUntilIdle()
                runCurrent()

                // Priest MUST remain active with Priest's Healing role, while Shaman updated quietly in background
                assertNull("Unexpected refresh error: ${vm.uiState.value.armoryRefreshError}", vm.uiState.value.armoryRefreshError)
                assertEquals(priest.id, vm.uiState.value.activeCharacter?.id)
                assertEquals(CharacterPlayIntent.HEALING, vm.uiState.value.activePlayIntent)
                val updatedShaman = vm.uiState.value.characters.first { it.id == shaman.id }
                assertEquals(53, updatedShaman.level)

                collector.cancel()
            } finally {
                vmStore.clear()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // -------------------------------------------------------------------------
    // Minimal In-Memory Test Double
    // -------------------------------------------------------------------------

    private class LocalFakeRepo(
        characters: List<ForeverCharacter>,
        activeId: String?
    ) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
        )
        private val chars = MutableStateFlow(characters)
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
            prefs.value = UserPreferences("local", "local", region.code, ruleset.apiName, faction.name, activeCharacterId)
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            chars.value = chars.value.filterNot { it.id == character.id } + character
            return Result.success(character.id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            chars.value = chars.value.filterNot { it.id == characterId }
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
}
