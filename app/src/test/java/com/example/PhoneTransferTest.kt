package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryHttpResponse
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildLedger
import com.example.data.GuildMilestone
import com.example.data.GuildMilestoneKind
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.decodeFollowedGuildRecordJson
import com.example.data.encodeFollowedGuildRecord
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.data.local.LocalCharacterEntity
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MaruLocalDatabase
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldPlanKind
import com.example.domain.ItemRarity
import com.example.domain.PinnedGoldPlan
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PhoneTransferTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun openFileDb(name: String): MaruLocalDatabase =
        Room.databaseBuilder(context, MaruLocalDatabase::class.java, name)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()

    @Test
    fun phoneTransfer_roundTrip_importTwice_andRestart() = runBlocking {
        val t0 = 1_775_100_000_000L
        val sourceDbName = "src.db"
        val targetDbName = "dst.db"
        val sourcePrefs = "src_prefs"
        val targetPrefs = "dst_prefs"

        val sourceDb = openFileDb(sourceDbName)
        val sourceRepo = LocalWorkspaceRepository(sourceDb.maruLocalDao(), clockMillis = { t0 })
        val sourceStore = SharedPreferencesPersonalStore(context, sourcePrefs)

        val priest = ForeverCharacter(
            id = "char_eu_mirael",
            name = "Mirael",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            wowClass = WowClass.PRIEST,
            spec = "Discipline",
            level = 24,
            averageItemLevel = 23,
            sourceType = CharacterSourceType.WOWSIMS_IMPORT,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.RANGED,
                    itemId = 11288,
                    name = "Greater Magic Wand",
                    itemLevel = 18,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(weaponDps = 17.5)
                )
            ),
            updatedAtEpochMs = t0
        )
        val shaman = ForeverCharacter(
            id = "char_eu_drug",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 52,
            averageItemLevel = 49,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 13006,
                    name = "Mass of McGowan",
                    itemLevel = 58,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 36.2)
                )
            ),
            updatedAtEpochMs = t0 + 1_000L
        )

        // Populate Phone A
        sourceRepo.saveCharacter(priest).getOrThrow()
        sourceRepo.saveCharacter(shaman).getOrThrow()
        sourceRepo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.ALLIANCE, priest.id).getOrThrow()
        sourceRepo.saveSimProfile(shaman.id, "Raid Enh", FightStyle.PATCHWERK, 180, listOf("WF"), 412.5, null, null).getOrThrow()

        sourceStore.setMainCharacter(shaman.id, listOf(shaman.id, priest.id))
        sourceStore.setPlayIntent(priest.id, CharacterPlayIntent.HEALING)
        sourceStore.setPlayIntent(shaman.id, CharacterPlayIntent.SOLO_DAMAGE)
        sourceStore.ignoreCampfireFind(shaman.id, 13006)
        sourceStore.ignoreCampfireFind(shaman.id, 11726)
        sourceStore.updateAppearance {
            it.copy(useClassColor = true, matchMaruClassLook = true, darkTheme = false, showResetTimers = false)
        }
        sourceStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = shaman.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 275)),
                knownRecipeIds = setOf(13446),
                ownedMaterials = mapOf(13464 to 6)
            )
        )
        sourceStore.pinGoldPlan(
            PinnedGoldPlan(
                id = "pin_alchemy_1",
                characterId = shaman.id,
                characterName = shaman.name,
                kind = GoldPlanKind.CRAFT,
                title = "Major Healing Potion",
                subtitle = "Alchemy",
                targetItemId = 13446,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                summaryLine = "+1g 20s",
                calculationBreakdown = "Craft vs AH",
                sourceLabel = "AH",
                observedAtEpochMs = t0,
                pinnedAtEpochMs = t0
            )
        )
        sourceStore.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/character/eu/forever/drug-freeyth",
                locale = "en-gb",
                characterId = shaman.id,
                cachedCharacter = shaman,
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = t0 + 2_000L
            )
        )
        sourceStore.saveCampfireSync(
            CampfireMemory.key(shaman),
            CampfireSync(
                gear = shaman,
                marketTime = t0,
                margins = mapOf("craft:13446" to 12_000L),
                lines = listOf("Checked EU PvE market"),
                checked = t0 + 3_000L,
                gearObserved = t0 + 2_000L,
                hasNewResult = false,
                destinationKind = CampfireDestinationKind.NONE
            )
        )

        val guildSnap = GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 4,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 0, "Guild Master")
            ),
            observedAtEpochMs = t0 + 4_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence")
        )
        val guildBaseline = GuildLedger.recordSync(null, guildSnap)
        val guildQuietSecondSync = GuildLedger.recordSync(guildBaseline, guildSnap.copy(observedAtEpochMs = t0 + 8_000L))
        assertEquals(2, guildQuietSecondSync.syncCount)
        assertTrue(guildQuietSecondSync.lastMilestones.isEmpty())
        sourceStore.saveFollowedGuild(guildQuietSecondSync)

        // Export JSON via ViewModel on Phone A
        val sourceVm = MaruViewModel(
            repository = sourceRepo,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = sourceStore,
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            clockMillis = { t0 + 10_000L }
        )
        val exportedJson = sourceVm.buildPhoneTransferBundleJson().getOrThrow()
        assertTrue(exportedJson.contains(PhoneTransferCodec.FORMAT_ID))
        assertTrue(exportedJson.contains("People Centered Violence"))

        // Clean Phone B
        val targetDb = openFileDb(targetDbName)
        val targetRepo = LocalWorkspaceRepository(targetDb.maruLocalDao(), clockMillis = { t0 + 20_000L })
        val targetStore = SharedPreferencesPersonalStore(context, targetPrefs)
        val targetVm = MaruViewModel(
            repository = targetRepo,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = targetStore,
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            clockMillis = { t0 + 20_000L }
        )

        // Import #1
        val msg1 = targetVm.importPhoneTransferBundleJsonSuspend(exportedJson).getOrThrow()
        assertTrue("First import should report restored heroes: $msg1", msg1.contains("2 heroes"))
        assertTrue("First import should report restored guild: $msg1", msg1.contains("1 guild"))

        // Import #2 (exact same file again!)
        val msg2 = targetVm.importPhoneTransferBundleJsonSuspend(exportedJson).getOrThrow()
        assertTrue("Second identical import should report 0 duplicates: $msg2", msg2.contains("0 duplicates"))

        // Simulate full cold app restart on Phone B (close DB & recreate Room + SharedPreferencesPersonalStore)
        targetDb.close()
        val restartedDb = openFileDb(targetDbName)
        val restartedRepo = LocalWorkspaceRepository(restartedDb.maruLocalDao(), clockMillis = { t0 + 30_000L })
        val restartedStore = SharedPreferencesPersonalStore(context, targetPrefs)

        val snapAfterRestart = restartedRepo.exportLocalSnapshot()
        val personalAfterRestart = restartedStore.state.value

        // Zero duplicates across Room tables
        assertEquals(2, snapAfterRestart.characters.size)
        assertEquals(1, snapAfterRestart.simProfiles.size)

        // Exact roster order & main character preserved
        val ordered = personalAfterRestart.orderCharacters(snapAfterRestart.characters)
        assertEquals(listOf(shaman.id, priest.id), ordered.map { it.id })
        assertEquals(shaman.id, personalAfterRestart.mainCharacterId)

        // Roles & per-character ignores preserved without bleed
        assertEquals(CharacterPlayIntent.HEALING, personalAfterRestart.playIntentFor(priest.id))
        assertEquals(CharacterPlayIntent.SOLO_DAMAGE, personalAfterRestart.playIntentFor(shaman.id))
        assertEquals(setOf(13006, 11726), personalAfterRestart.ignoredFindsFor(shaman.id))
        assertTrue(personalAfterRestart.ignoredFindsFor(priest.id).isEmpty())

        // Followed guild preserved with exact syncCount=2 and ZERO false milestones
        assertEquals(1, personalAfterRestart.followedGuilds.size)
        val restoredGuild = personalAfterRestart.followedGuilds[guildSnap.guildKey]
        assertNotNull(restoredGuild)
        assertEquals("People Centered Violence", restoredGuild!!.name)
        assertEquals(2, restoredGuild.syncCount)
        assertTrue(restoredGuild.lastMilestones.isEmpty())
        assertEquals(4, restoredGuild.latest?.memberCount)

        // Meaningful history preserved with ZERO false accomplishments
        val restoredMem = personalAfterRestart.campfire[CampfireMemory.key(shaman)]
        assertNotNull(restoredMem)
        assertTrue("Restored baseline memory should not fabricate gear changes", restoredMem!!.changes.isEmpty())
        val restoredSync = personalAfterRestart.syncs[CampfireMemory.key(shaman)]
        assertNotNull(restoredSync)
        assertFalse(restoredSync!!.hasNewResult)

        // Professions, pins, appearance (including showResetTimers=false) preserved
        assertEquals(1, personalAfterRestart.pinnedPlans.size)
        assertEquals(275, personalAfterRestart.professionProfiles[shaman.id]?.professions?.first()?.skillLevel)
        assertTrue(personalAfterRestart.appearance.useClassColor)
        assertTrue(personalAfterRestart.appearance.matchMaruClassLook)
        assertFalse(personalAfterRestart.appearance.darkTheme)
        assertFalse(personalAfterRestart.appearance.showResetTimers)

        sourceDb.close()
        restartedDb.close()
    }

    @Test
    fun invalidOrForeignJson_isRejectedCleanlyWithoutCorruptingState() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = LocalWorkspaceRepository(db.maruLocalDao())
        val store = SharedPreferencesPersonalStore(context, "transfer_invalid_${System.nanoTime()}")
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        val badJsonResult = vm.importPhoneTransferBundleJsonSuspend("{not valid json")
        assertTrue(badJsonResult.isFailure)

        val foreignJsonResult = vm.importPhoneTransferBundleJsonSuspend("""{"format":"other_app","schemaVersion":1}""")
        assertTrue(foreignJsonResult.isFailure)
        assertTrue(foreignJsonResult.exceptionOrNull()?.message.orEmpty().contains("not a Maru transfer file"))

        val futureVersionResult = vm.importPhoneTransferBundleJsonSuspend(
            """{"format":"maru_phone_transfer","schemaVersion":999}"""
        )
        assertTrue(futureVersionResult.isFailure)
        assertTrue(futureVersionResult.exceptionOrNull()?.message.orEmpty().contains("Unsupported"))

        db.close()
    }

    @Test
    fun witaWandUpgrade_phoneTransferRoundTrip_doesNotReplayMilestone_andDetectsNextWand() = runTest {
        val mainDispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val sourceDbName = "wita_src_${System.nanoTime()}.db"
        val targetDbName = "wita_dst_${System.nanoTime()}.db"
        val sourceDb = openFileDb(sourceDbName)
        val targetDb = openFileDb(targetDbName)
        val vmStore = androidx.lifecycle.ViewModelStore()
        try {
            var nowMs = 1_796_560_000_000L
            val witaUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/wita-pargur"
            val oldWand = EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 11288,
                name = "Greater Magic Wand",
                itemLevel = 18,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(weaponDps = 17.5)
            )
            val midWand = EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 5246,
                name = "Excavation Rod",
                itemLevel = 26,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(intellect = 4.0, spirit = 5.0, weaponDps = 27.9)
            )
            val thirdWand = EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 7001,
                name = "Gravestone Scepter",
                itemLevel = 34,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(intellect = 6.0, spirit = 6.0, spellPower = 7.0, weaponDps = 32.1)
            )
            val witaBaseline = ForeverCharacter(
                id = "wita_pargur",
                name = "Wita Pargur",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.PRIEST,
                spec = "Shadow",
                level = 24,
                averageItemLevel = 23,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY,
                equippedItems = listOf(oldWand),
                updatedAtEpochMs = nowMs
            )

            fun witaArmoryHtml(wand: EquippedSlotItem, epochMs: Long): String {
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
                        "surname": "Pargur",
                        "level": 24,
                        "class": {"enum": "PRIEST", "id": 5, "name": "Priest", "slug": "priest"},
                        "race": {"enum": "UNDEAD", "name": "Undead"},
                        "faction": {"enum": "HORDE", "name": "Horde"},
                        "region": "eu",
                        "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
                        "lastUpdatedTimestamp": {"epoch": $epochMs},
                        "specs": [{"id":"shadow","name":"Shadow","spentPoints":15}],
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
                val state = vm.uiState.value
                assertTrue((state.sessionSummary?.checked ?: 0L) >= expectedCheckedMs)
                assertTrue(state.syncingKeys.isEmpty())
            }

            // 1. Establish Wita's original wand as her baseline on Phone A
            val sourceRepo = LocalWorkspaceRepository(sourceDb.maruLocalDao(), clockMillis = { nowMs })
            val sourceStore = SharedPreferencesPersonalStore(context, "wita_src_prefs_${System.nanoTime()}")
            sourceRepo.saveCharacter(witaBaseline).getOrThrow()
            sourceRepo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, witaBaseline.id).getOrThrow()
            sourceStore.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = witaUrl,
                    locale = "en-gb",
                    characterId = witaBaseline.id,
                    cachedCharacter = null,
                    lastSuccessfulImportMs = null
                )
            )

            var armoryHtml = witaArmoryHtml(oldWand, nowMs)
            val sourceVm = MaruViewModel(
                repository = sourceRepo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = mainDispatcher),
                personalStore = sourceStore,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = mainDispatcher) {
                    Result.success(ArmoryHttpResponse(200, armoryHtml))
                },
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("sourceVm", sourceVm)
            val sourceCollectJob = backgroundScope.launch(mainDispatcher) { sourceVm.uiState.collect() }
            advanceUntilIdle()
            assertEquals(witaBaseline.id, sourceVm.uiState.value.activeCharacter?.id)

            syncAndAwait(sourceVm, nowMs)

            val afterBaseline = sourceVm.uiState.value
            assertNotNull(afterBaseline.sessionSummary)
            assertFalse(afterBaseline.sessionSummary!!.hasNewResult)
            assertTrue(afterBaseline.campfireMemory?.resolvedChanges().orEmpty().isEmpty())
            assertEquals(0, afterBaseline.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })

            // 2. Sync a replacement wand (Excavation Rod) and verify the app recognizes one change
            nowMs += 60_000L
            armoryHtml = witaArmoryHtml(midWand, nowMs)
            syncAndAwait(sourceVm, nowMs)

            val afterFirstUpgrade = sourceVm.uiState.value
            assertTrue("Expected replacement wand to trigger new result", afterFirstUpgrade.sessionSummary?.hasNewResult == true)
            val firstChanges = afterFirstUpgrade.campfireMemory?.resolvedChanges().orEmpty()
            assertEquals(1, firstChanges.size)
            assertEquals(midWand.itemId, firstChanges.single().incoming.itemId)
            assertEquals(oldWand.itemId, firstChanges.single().outgoing?.itemId)
            val sourceGearMemories = afterFirstUpgrade.sketchbookMemories.filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE }
            assertEquals(1, sourceGearMemories.size)

            // 3. Export her state, restore it into a fresh local workspace (Phone B), and sync the identical loadout again
            nowMs += 60_000L
            val exportedJson = sourceVm.buildPhoneTransferBundleJson().getOrThrow()

            val targetRepo = LocalWorkspaceRepository(targetDb.maruLocalDao(), clockMillis = { nowMs })
            val targetStore = SharedPreferencesPersonalStore(context, "wita_dst_prefs_${System.nanoTime()}")
            var targetArmoryHtml = witaArmoryHtml(midWand, nowMs)
            val targetVm = MaruViewModel(
                repository = targetRepo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = mainDispatcher),
                personalStore = targetStore,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = mainDispatcher) {
                    Result.success(ArmoryHttpResponse(200, targetArmoryHtml))
                },
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("targetVm", targetVm)
            val targetCollectJob = backgroundScope.launch(mainDispatcher) { targetVm.uiState.collect() }

            targetVm.importPhoneTransferBundleJsonSuspend(exportedJson).getOrThrow()
            advanceUntilIdle()
            assertEquals(witaBaseline.id, targetVm.uiState.value.activeCharacter?.id)

            nowMs += 60_000L
            targetArmoryHtml = witaArmoryHtml(midWand, nowMs)
            syncAndAwait(targetVm, nowMs)

            // 4. Verify the unchanged sync creates zero new milestones; import the same backup a second time and verify unchanged
            val afterTargetSameSync = targetVm.uiState.value
            assertFalse("Unchanged sync after restore must not celebrate", afterTargetSameSync.sessionSummary?.hasNewResult ?: true)
            assertEquals("No changes since last sync", afterTargetSameSync.sessionSummary?.lines?.firstOrNull())
            assertTrue(afterTargetSameSync.campfireMemory?.resolvedChanges().orEmpty().isEmpty())
            assertEquals(1, afterTargetSameSync.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })

            val targetArrivalQuiet = HearthCompanion.evaluateArrival(
                activeHero = afterTargetSameSync.activeCharacter,
                gearMemory = afterTargetSameSync.campfireMemory,
                summary = afterTargetSameSync.sessionSummary,
                baseline = afterTargetSameSync.characterHearthBaselines[CampfireMemory.key(witaBaseline)],
                perItemEvaluations = emptyList(),
                levelGain = null,
                recentMemories = afterTargetSameSync.sketchbookMemories,
                keepsakes = afterTargetSameSync.hearthKeepsakes.values.toList(),
                acknowledgedArrivalKeys = afterTargetSameSync.acknowledgedArrivalKeys,
                marketItems = emptyMap(),
                lastAppOpenEpochMs = afterTargetSameSync.lastAppOpenEpochMs,
                nowMs = nowMs
            )
            assertEquals(HearthArrivalKind.QUIET_SLEEP, targetArrivalQuiet.kind)

            val reimportMsg = targetVm.importPhoneTransferBundleJsonSuspend(exportedJson).getOrThrow()
            assertTrue("Second identical import should report 0 duplicates: $reimportMsg", reimportMsg.contains("0 duplicates"))

            val afterSecondImport = targetVm.uiState.value
            assertFalse(afterSecondImport.sessionSummary?.hasNewResult ?: true)
            assertTrue(afterSecondImport.campfireMemory?.resolvedChanges().orEmpty().isEmpty())
            assertEquals(1, afterSecondImport.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })

            // 5. Equip a genuinely different wand (Gravestone Scepter) and verify exactly one new change
            nowMs += 60_000L
            targetArmoryHtml = witaArmoryHtml(thirdWand, nowMs)
            syncAndAwait(targetVm, nowMs)

            val afterThirdWand = targetVm.uiState.value
            assertTrue("New wand after restore must still be celebrated", afterThirdWand.sessionSummary?.hasNewResult == true)
            val thirdChanges = afterThirdWand.campfireMemory?.resolvedChanges().orEmpty()
            assertEquals(1, thirdChanges.size)
            assertEquals(thirdWand.itemId, thirdChanges.single().incoming.itemId)
            assertEquals(midWand.itemId, thirdChanges.single().outgoing?.itemId)
            assertEquals(2, afterThirdWand.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })

            val thirdEvals = afterThirdWand.campfireMemory!!.evaluateEachChange(
                config = afterThirdWand.simConfig,
                intent = afterThirdWand.activePlayIntent,
                savedProfile = afterThirdWand.savedArmoryProfile
            )
            val thirdArrival = HearthCompanion.evaluateArrival(
                activeHero = afterThirdWand.activeCharacter,
                gearMemory = afterThirdWand.campfireMemory,
                summary = afterThirdWand.sessionSummary,
                baseline = afterThirdWand.characterHearthBaselines[CampfireMemory.key(witaBaseline)],
                perItemEvaluations = thirdEvals,
                levelGain = null,
                recentMemories = afterThirdWand.sketchbookMemories,
                keepsakes = afterThirdWand.hearthKeepsakes.values.toList(),
                acknowledgedArrivalKeys = afterThirdWand.acknowledgedArrivalKeys,
                marketItems = emptyMap(),
                lastAppOpenEpochMs = afterThirdWand.lastAppOpenEpochMs,
                nowMs = nowMs
            )
            assertEquals(HearthArrivalKind.CONFIRMED_GEAR, thirdArrival.kind)
            assertEquals(thirdWand.itemId, thirdArrival.gearChange?.incoming?.itemId)

            sourceCollectJob.cancel()
            targetCollectJob.cancel()
        } finally {
            vmStore.clear()
            sourceDb.close()
            targetDb.close()
            context.deleteDatabase(sourceDbName)
            context.deleteDatabase(targetDbName)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun guild_milestonesObservedAt_roundTrips_and_decodes_legacy_json() {
        val observedAt = 1_796_500_000_000L
        val record = FollowedGuildRecord(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            followedAtEpochMs = observedAt - 10_000L,
            lastCheckedAtEpochMs = observedAt + 5_000L,
            syncCount = 3,
            lastMilestones = listOf(
                GuildMilestone(
                    kind = GuildMilestoneKind.LEVEL_UP,
                    headline = "Drug Freeyth reached Lv 53",
                    detail = "52 -> 53",
                    characterSlug = "drug-freeyth"
                )
            ),
            lastMilestonesObservedAtEpochMs = observedAt
        )

        val encoded = encodeFollowedGuildRecord(record)
        val roundTripped = decodeFollowedGuildRecordJson(encoded)
        assertNotNull(roundTripped)
        assertEquals(observedAt, roundTripped!!.lastMilestonesObservedAtEpochMs)
        assertEquals(1, roundTripped.lastMilestones.size)

        // Legacy backup without lastMilestonesObservedAtEpochMs falls back to lastCheckedAtEpochMs
        encoded.remove("lastMilestonesObservedAtEpochMs")
        val legacyDecoded = decodeFollowedGuildRecordJson(encoded)
        assertNotNull(legacyDecoded)
        assertEquals(observedAt + 5_000L, legacyDecoded!!.lastMilestonesObservedAtEpochMs)
        assertEquals(1, legacyDecoded.lastMilestones.size)
    }

    @Test
    fun legacyWatchlistKeyInTransferJson_isIgnoredCleanlyWithoutCrashing() {
        val legacyJson = """
            {
              "format": "${PhoneTransferCodec.FORMAT_ID}",
              "schemaVersion": 1,
              "exportedAtEpochMs": 1775100000000,
              "characters": [
                {
                  "id": "char_eu_drug",
                  "name": "Drug Freeyth",
                  "region": "EU",
                  "ruleset": "Normal",
                  "faction": "HORDE",
                  "wowClass": "SHAMAN",
                  "spec": "Enhancement",
                  "level": 52,
                  "averageItemLevel": 49,
                  "sourceType": "BLIZZARD_ARMORY"
                }
              ],
              "simProfiles": [],
              "watchlist": [
                {
                  "id": "item_13468",
                  "itemId": 13468,
                  "itemName": "Black Lotus",
                  "region": "EU",
                  "ruleset": "Normal",
                  "category": "Trade Goods",
                  "targetPriceCopper": 420000,
                  "lastSeenPriceCopper": 400000
                }
              ],
              "personalState": {}
            }
        """.trimIndent()

        val decoded = PhoneTransferCodec.decodeBundle(legacyJson).getOrThrow()
        assertEquals(1, decoded.characters.size)
        assertEquals("Drug Freeyth", decoded.characters.single().name)
        assertTrue(decoded.simProfiles.isEmpty())
    }

    @Test
    fun defensiveStatsAndWeaponSpeed_roundTripInRepoAndTransferCodec_andLegacyDataLoads() = runBlocking {
        val t0 = 1_775_100_000_000L
        val tank = ForeverCharacter(
            id = "char_eu_tank",
            name = "Bulwark",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            wowClass = WowClass.WARRIOR,
            spec = "Protection",
            level = 60,
            averageItemLevel = 66,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 19019,
                    name = "Thunderfury, Blessed Blade of the Windseeker",
                    itemLevel = 80,
                    rarity = ItemRarity.LEGENDARY,
                    stats = CharacterStats(
                        agility = 5.0,
                        stamina = 8.0,
                        weaponDps = 53.9,
                        defense = 7.0,
                        dodgePct = 1.5,
                        parryPct = 2.0
                    ),
                    weaponSpeedSec = 1.9
                ),
                EquippedSlotItem(
                    slot = GearSlot.OFF_HAND,
                    itemId = 19349,
                    name = "Elementium Reinforced Bulwark",
                    itemLevel = 77,
                    rarity = ItemRarity.EPIC,
                    stats = CharacterStats(
                        stamina = 22.0,
                        armor = 2893.0,
                        defense = 7.0,
                        blockPct = 2.0,
                        blockValue = 45.0
                    ),
                    weaponSpeedSec = null
                )
            ),
            baseStats = CharacterStats(
                strength = 140.0,
                stamina = 260.0,
                armor = 6400.0,
                defense = 395.0,
                dodgePct = 11.2,
                parryPct = 12.4,
                blockPct = 15.8,
                blockValue = 138.0
            ),
            updatedAtEpochMs = t0
        )

        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { t0 })
            repo.saveCharacter(tank).getOrThrow()

            val fromRepo = repo.exportLocalSnapshot().characters.single { it.id == tank.id }
            assertEquals(395.0, fromRepo.baseStats.defense, 1e-6)
            assertEquals(11.2, fromRepo.baseStats.dodgePct, 1e-6)
            assertEquals(12.4, fromRepo.baseStats.parryPct, 1e-6)
            assertEquals(15.8, fromRepo.baseStats.blockPct, 1e-6)
            assertEquals(138.0, fromRepo.baseStats.blockValue, 1e-6)

            val repoMh = fromRepo.equippedItems.first { it.slot == GearSlot.MAIN_HAND }
            assertEquals(1.9, repoMh.weaponSpeedSec ?: 0.0, 1e-6)
            assertEquals(7.0, repoMh.stats.defense, 1e-6)
            assertEquals(1.5, repoMh.stats.dodgePct, 1e-6)
            assertEquals(2.0, repoMh.stats.parryPct, 1e-6)

            val repoOh = fromRepo.equippedItems.first { it.slot == GearSlot.OFF_HAND }
            assertNull(repoOh.weaponSpeedSec)
            assertEquals(7.0, repoOh.stats.defense, 1e-6)
            assertEquals(2.0, repoOh.stats.blockPct, 1e-6)
            assertEquals(45.0, repoOh.stats.blockValue, 1e-6)

            val bundleJson = PhoneTransferCodec.encodeBundle(
                MaruTransferBundle(
                    exportedAtEpochMs = t0,
                    preferences = null,
                    characters = listOf(fromRepo),
                    simProfiles = emptyList(),
                    personalState = PersonalLocalState()
                )
            )
            val fromTransfer = PhoneTransferCodec.decodeBundle(bundleJson).getOrThrow().characters.single()
            assertEquals(395.0, fromTransfer.baseStats.defense, 1e-6)
            assertEquals(11.2, fromTransfer.baseStats.dodgePct, 1e-6)
            assertEquals(12.4, fromTransfer.baseStats.parryPct, 1e-6)
            assertEquals(15.8, fromTransfer.baseStats.blockPct, 1e-6)
            assertEquals(138.0, fromTransfer.baseStats.blockValue, 1e-6)

            val transferMh = fromTransfer.equippedItems.first { it.slot == GearSlot.MAIN_HAND }
            assertEquals(1.9, transferMh.weaponSpeedSec ?: 0.0, 1e-6)
            assertEquals(7.0, transferMh.stats.defense, 1e-6)
            assertEquals(1.5, transferMh.stats.dodgePct, 1e-6)
            assertEquals(2.0, transferMh.stats.parryPct, 1e-6)

            val transferOh = fromTransfer.equippedItems.first { it.slot == GearSlot.OFF_HAND }
            assertNull(transferOh.weaponSpeedSec)
            assertEquals(2.0, transferOh.stats.blockPct, 1e-6)
            assertEquals(45.0, transferOh.stats.blockValue, 1e-6)

            // Legacy saved Room row without the new keys still loads cleanly
            db.maruLocalDao().upsertCharacter(
                LocalCharacterEntity(
                    id = "char_legacy_room",
                    name = "OldGuard",
                    region = "EU",
                    ruleset = "Normal",
                    faction = "HORDE",
                    wowClass = "WARRIOR",
                    spec = "Protection",
                    level = 60,
                    averageItemLevel = 60,
                    sourceType = "WOWSIMS_IMPORT",
                    renderUrl = null,
                    talentsSummary = null,
                    equippedSlotsJson = """[{"slot":"MAIN_HAND","itemId":13006,"name":"Mass of McGowan","itemLevel":58,"rarity":"RARE","stats":{"strength":10.0,"weaponDps":36.2}}]""",
                    baseStatsJson = """{"strength":120.0,"stamina":180.0,"armor":4200.0}""",
                    updatedAtEpochMs = t0 - 1_000L
                )
            )
            val legacyRepoChar = repo.exportLocalSnapshot().characters.single { it.id == "char_legacy_room" }
            assertEquals(120.0, legacyRepoChar.baseStats.strength, 1e-6)
            assertEquals(0.0, legacyRepoChar.baseStats.defense, 1e-6)
            assertEquals(0.0, legacyRepoChar.baseStats.dodgePct, 1e-6)
            assertEquals(0.0, legacyRepoChar.baseStats.parryPct, 1e-6)
            assertEquals(0.0, legacyRepoChar.baseStats.blockPct, 1e-6)
            assertEquals(0.0, legacyRepoChar.baseStats.blockValue, 1e-6)
            assertNull(legacyRepoChar.equippedItems.single().weaponSpeedSec)

            // Legacy transfer JSON without the new keys still loads cleanly
            val legacyTransferJson = """
                {
                  "format": "${PhoneTransferCodec.FORMAT_ID}",
                  "schemaVersion": 4,
                  "exportedAtEpochMs": $t0,
                  "characters": [
                    {
                      "id": "char_legacy_transfer",
                      "name": "OldShield",
                      "region": "EU",
                      "ruleset": "Normal",
                      "faction": "ALLIANCE",
                      "wowClass": "PALADIN",
                      "spec": "Protection",
                      "level": 60,
                      "averageItemLevel": 58,
                      "sourceType": "BLIZZARD_ARMORY",
                      "equippedItems": [
                        {
                          "slot": "MAIN_HAND",
                          "itemId": 13006,
                          "name": "Mass of McGowan",
                          "itemLevel": 58,
                          "rarity": "RARE",
                          "stats": { "strength": 10.0, "weaponDps": 36.2 }
                        }
                      ],
                      "baseStats": { "stamina": 190.0, "armor": 5100.0 }
                    }
                  ],
                  "simProfiles": [],
                  "personalState": {}
                }
            """.trimIndent()
            val legacyTransferChar = PhoneTransferCodec.decodeBundle(legacyTransferJson).getOrThrow().characters.single()
            assertEquals(190.0, legacyTransferChar.baseStats.stamina, 1e-6)
            assertEquals(0.0, legacyTransferChar.baseStats.defense, 1e-6)
            assertEquals(0.0, legacyTransferChar.baseStats.dodgePct, 1e-6)
            assertEquals(0.0, legacyTransferChar.baseStats.parryPct, 1e-6)
            assertEquals(0.0, legacyTransferChar.baseStats.blockPct, 1e-6)
            assertEquals(0.0, legacyTransferChar.baseStats.blockValue, 1e-6)
            assertNull(legacyTransferChar.equippedItems.single().weaponSpeedSec)
        } finally {
            db.close()
        }
    }
}
