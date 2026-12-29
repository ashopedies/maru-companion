package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.data.ArmoryFetchFailureReason
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.ArmoryProfilePreview
import com.example.data.ArmoryReportedStats
import com.example.data.ArmoryTalent
import com.example.data.ArmoryTalentTree
import com.example.data.CachedGuildMemberProfile
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildCharacterPairing
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildMemberOwner
import com.example.data.GuildMemberPlanningNote
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanning
import com.example.data.GuildPlanningRole
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.PhoneTransferCodec
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.TransferPreferences
import com.example.data.mergePersonalStateIdempotent
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import kotlinx.coroutines.flow.update
import com.example.ui.GuildmateInspectionState
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.GuildmateReadOnlySheetContent
import com.example.ui.screens.GuildScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GuildTwoPlayerHubTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val fixedNowMs = 1_760_000_000_000L

    private class FakeRepo(
        characters: List<ForeverCharacter>,
        activeId: String
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(characters)
        private val prefsFlow = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
        )
        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefsFlow
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = charsFlow
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flowOf(emptyList())
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefsFlow.value = UserPreferences(
                "local",
                "local",
                region.code,
                ruleset.apiName,
                faction.name,
                activeCharacterId ?: prefsFlow.value?.activeCharacterId
            )
            return Result.success(Unit)
        }
        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            val id = character.id.ifBlank { "char_${charsFlow.value.size + 1}" }
            charsFlow.update { list -> list.filterNot { it.id == id } + character.copy(id = id) }
            return Result.success(id)
        }
        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            charsFlow.update { list -> list.filterNot { it.id == characterId } }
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

    private fun drugHero() = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 46,
        averageItemLevel = 42,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun witaHero() = ForeverCharacter(
        id = "armory_eu_wita_pargur",
        name = "Wita Pargur",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 38,
        averageItemLevel = 35,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun drugSavedProfile() = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
        locale = "en-us",
        characterId = drugHero().id,
        cachedCharacter = drugHero(),
        guildName = "People Centered Violence",
        professions = listOf(
            ArmoryProfessionSnapshot("Alchemy", 225, 300, isPrimary = true),
            ArmoryProfessionSnapshot("Herbalism", 240, 300, isPrimary = true),
            ArmoryProfessionSnapshot("Cooking", 190, 225, isPrimary = false)
        ),
        talentTrees = listOf(
            ArmoryTalentTree("elemental-combat", "Elemental Combat", 0, emptyList()),
            ArmoryTalentTree("enhancement", "Enhancement", 31, listOf(ArmoryTalent(1, "Flurry", 5))),
            ArmoryTalentTree("restoration", "Restoration", 6, emptyList())
        ),
        blizzardLastUpdatedIso = "2026-10-12T18:30:00Z",
        lastSuccessfulImportMs = fixedNowMs - 10 * 60_000L
    )

    private fun witaSavedProfile() = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita-pargur"),
        locale = "en-us",
        characterId = witaHero().id,
        cachedCharacter = witaHero(),
        guildName = "People Centered Violence",
        professions = listOf(
            ArmoryProfessionSnapshot("Alchemy", 140, 225, isPrimary = true),
            ArmoryProfessionSnapshot("Tailoring", 175, 0, isPrimary = true), // Skill known, max omitted -> "175"
            ArmoryProfessionSnapshot("First Aid", 210, 225, isPrimary = false)
        ),
        talentTrees = listOf(
            ArmoryTalentTree("discipline", "Discipline", 5, emptyList()),
            ArmoryTalentTree("holy", "Holy", 0, emptyList()),
            ArmoryTalentTree("shadow", "Shadow", 24, emptyList())
        ),
        blizzardLastUpdatedIso = "2026-10-12T17:00:00Z",
        lastSuccessfulImportMs = fixedNowMs - 20 * 60_000L
    )

    private fun peopleCenteredViolenceGuild(): FollowedGuildRecord {
        val guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence")
        val members = listOf(
            GuildRosterMemberSnapshot(
                characterSlug = "drug-freeyth",
                name = "Drug Freeyth",
                level = 46,
                wowClass = WowClass.SHAMAN,
                rankId = 0,
                rankName = "Guild Master",
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "wita-pargur",
                name = "Wita Pargur",
                level = 38,
                wowClass = WowClass.PRIEST,
                rankId = 1,
                rankName = "Officer",
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita-pargur")
            ),
            // Friend's German-locale Restoration Shaman
            GuildRosterMemberSnapshot(
                characterSlug = "kora-heilt",
                name = "Kora Heilt",
                level = 45,
                wowClass = WowClass.SHAMAN,
                rankId = 1,
                rankName = "Officer",
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "kora-heilt")
            ),
            // Friend's Priest with unknown spec (no public Armory profile yet -> partial 3 of 4 coverage)
            GuildRosterMemberSnapshot(
                characterSlug = "tali-novice",
                name = "Tali Novice",
                level = 24,
                wowClass = WowClass.PRIEST,
                rankId = 2,
                rankName = "Member",
                armoryUrl = null
            )
        )
        val snap = GuildSnapshot(
            guildKey = guildKey,
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = members.size,
            members = members,
            observedAtEpochMs = fixedNowMs - 5 * 60_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = true,
            checkedMemberCount = members.size
        )
        return FollowedGuildRecord(
            guildKey = guildKey,
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = snap.guildUrl,
            followedAtEpochMs = fixedNowMs - 60 * 60_000L,
            baseline = snap,
            latest = snap,
            previous = snap,
            lastCompleteSnapshot = snap,
            lastCheckedAtEpochMs = fixedNowMs - 5 * 60_000L,
            syncCount = 2
        )
    }

    private fun koraGermanCachedProfile() = CachedGuildMemberProfile(
        memberKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt"),
        characterSlug = "kora-heilt",
        region = WowRegion.EU,
        name = "Kora Heilt",
        level = 45,
        wowClass = WowClass.SHAMAN,
        verifiedSpec = "Wiederherstellung", // German spec -> resolves to "Restoration" -> inferred Healer!
        isSpecAmbiguous = false,
        talentsSummary = "Wiederherstellung (0/5/31)",
        talentTrees = listOf(
            ArmoryTalentTree("elemental-combat", "Elementarkampf", 0, emptyList()),
            ArmoryTalentTree("enhancement", "Verstärkung", 5, emptyList()),
            ArmoryTalentTree("restoration", "Wiederherstellung", 31, emptyList())
        ),
        professions = listOf(
            ArmoryProfessionSnapshot("Alchemie", 0, 0, isPrimary = true), // Name only -> "Skill unknown"
            ArmoryProfessionSnapshot("Kräuterkunde", 215, 225, isPrimary = true),
            ArmoryProfessionSnapshot("Angeln", 150, 0, isPrimary = false) // Skill only -> "150"
        ),
        blizzardLastUpdatedIso = "2026-10-12T16:15:00Z",
        lastCheckedAtEpochMs = fixedNowMs - 8 * 60_000L,
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "kora-heilt"),
        locale = "de-de"
    )

    @Test
    fun spec_resolution_german_ambiguous_hybrid_and_unknown_priest_rules() {
        // 1. German localized spec resolves to canonical English & unambiguous Healer suggestion
        val germanResto = GuildPlanning.resolveSpecState(
            wowClass = WowClass.SHAMAN,
            rawSpec = "Wiederherstellung",
            talentTrees = listOf(
                ArmoryTalentTree("elemental-combat", "Elementarkampf", 0, emptyList()),
                ArmoryTalentTree("enhancement", "Verstärkung", 5, emptyList()),
                ArmoryTalentTree("restoration", "Wiederherstellung", 31, emptyList())
            )
        )
        assertEquals("Restoration", germanResto.canonicalSpec)
        assertFalse(germanResto.isAmbiguous)
        assertEquals(GuildPlanningRole.HEALER, germanResto.inferredRole)

        // 2. Tied or close hybrid split keeps ambiguity visible and refuses to infer a single role
        val tiedSplit = GuildPlanning.resolveSpecState(
            wowClass = WowClass.PRIEST,
            rawSpec = null,
            talentTrees = listOf(
                ArmoryTalentTree("discipline", "Discipline", 20, emptyList()),
                ArmoryTalentTree("holy", "Holy", 20, emptyList()),
                ArmoryTalentTree("shadow", "Shadow", 0, emptyList())
            )
        )
        assertNull(tiedSplit.canonicalSpec)
        assertTrue(tiedSplit.isAmbiguous)
        assertNull(tiedSplit.inferredRole)

        val closeHybrid = GuildPlanning.resolveSpecState(
            wowClass = WowClass.DRUID,
            rawSpec = null,
            talentTrees = listOf(
                ArmoryTalentTree("balance", "Balance", 0, emptyList()),
                ArmoryTalentTree("feral", "Wilder Kampf", 21, emptyList()),
                ArmoryTalentTree("restoration", "Wiederherstellung", 20, emptyList())
            )
        )
        assertNull(closeHybrid.canonicalSpec)
        assertTrue(closeHybrid.isAmbiguous)
        assertNull(closeHybrid.inferredRole)

        // 3. Discipline Priest & Feral Druid never over-infer a single role
        assertNull(GuildPlanning.inferUnambiguousRole(WowClass.PRIEST, "Discipline"))
        assertNull(GuildPlanning.inferUnambiguousRole(WowClass.DRUID, "Feral"))

        // 4. Class alone (Priest with unknown spec) never infers Healer
        val unknownPriest = GuildPlanning.resolveSpecState(WowClass.PRIEST, null, emptyList())
        assertNull(unknownPriest.canonicalSpec)
        assertNull(unknownPriest.inferredRole)
    }

    @Test
    fun profession_directory_formatting_sorting_secondary_inclusion_and_partial_coverage() {
        val guild = peopleCenteredViolenceGuild()
        val drugKey = GuildPlanning.memberKey(WowRegion.EU, "drug-freeyth")
        val witaKey = GuildPlanning.memberKey(WowRegion.EU, "wita-pargur")
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")

        val resolved = GuildPlanning.resolveGuildMembers(
            guild = guild,
            activeCharacterId = drugHero().id,
            activeCharacterName = drugHero().name,
            activeCharacterSlug = "drug-freeyth",
            savedArmoryProfiles = mapOf(
                drugHero().id to drugSavedProfile(),
                witaHero().id to witaSavedProfile()
            ),
            professionProfiles = emptyMap(),
            cachedMemberProfiles = mapOf(koraKey to koraGermanCachedProfile()),
            planningNotes = mapOf(
                drugKey to GuildMemberPlanningNote(drugKey, owner = GuildMemberOwner.MINE, usualRole = GuildPlanningRole.DAMAGE),
                witaKey to GuildMemberPlanningNote(witaKey, owner = GuildMemberOwner.MINE, usualRole = null, secondaryRole = GuildPlanningRole.HEALER),
                koraKey to GuildMemberPlanningNote(koraKey, owner = GuildMemberOwner.FRIEND)
            )
        )

        // Verify Wita's hybrid wording: "Shadow Priest · Also heals" with local-note provenance
        val wita = resolved.first { it.member.normalizedSlug == "wita-pargur" }
        assertEquals("Shadow Priest · Also heals", wita.compactSpecAndRoleLine)
        assertEquals("Your note", wita.roleProvenanceLabel)

        // Verify Tali (Priest with unknown spec): "Priest · Role unknown"
        val tali = resolved.first { it.member.normalizedSlug == "tali-novice" }
        assertEquals("Priest · Role unknown", tali.compactSpecAndRoleLine)
        assertNull(tali.inferredRole)

        // Verify Healer role filter separates Recorded (Wita) vs Spec-inferred (Kora) and counts unknown (Tali)
        val healerFilter = GuildPlanning.filterByRole(resolved, GuildPlanningRole.HEALER)
        assertEquals(listOf("wita-pargur"), healerFilter.recordedMatches.map { it.member.normalizedSlug })
        assertEquals(listOf("kora-heilt"), healerFilter.specInferredMatches.map { it.member.normalizedSlug })
        assertEquals(1, healerFilter.unknownRoleCount)

        // Verify Tank role filter is empty and reports unknownRoleCount = 1
        val tankFilter = GuildPlanning.filterByRole(resolved, GuildPlanningRole.TANK)
        assertTrue(tankFilter.isEmpty)
        assertEquals(1, tankFilter.unknownRoleCount)

        // Verify Profession Directory:
        // - Partial coverage (3 of 4 profiles) -> "Highest known skill"
        // - Alchemy groups Drug (225/300), Wita (140/225), Kora (German Alchemie -> Skill unknown) in skill order!
        // - Tailoring formats skill-only as "175" (not "175/175")
        // - Secondary professions Cooking, First Aid, Fishing are ALL present!
        val dir = GuildPlanning.buildProfessionDirectory(resolved)
        assertTrue(dir.isPartialCoverage)
        assertEquals("Highest known skill", dir.highestSkillLabel)
        assertEquals("3 of 4 profiles", dir.coverageLabel)
        assertEquals(listOf("tali-novice"), dir.missingProfileMembers.map { it.member.normalizedSlug })

        val alchemy = dir.groups.first { it.canonicalName == "Alchemy" }
        assertEquals(listOf("Drug Freeyth", "Wita Pargur", "Kora Heilt"), alchemy.holders.map { it.resolvedMember.member.name })
        assertEquals(listOf("225/300", "140/225", "Skill unknown"), alchemy.holders.map { it.formattedSkill })

        val tailoring = dir.groups.first { it.canonicalName == "Tailoring" }
        assertEquals("175", tailoring.topHolder.formattedSkill)

        val secondaryNames = dir.groups.filterNot { it.isPrimary }.map { it.canonicalName }.toSet()
        assertEquals(setOf("Cooking", "First Aid", "Fishing"), secondaryNames)
    }

    @Test
    fun parseProfessions_preserves_missing_maxSkillPoints_as_zero_and_parseSpecs_marks_tie_hybrid() {
        val html = """
            <html><head><script id="character-profile-mount-initial-state">var characterProfileInitialState = {
              "character":{
                "name":"Kora","surname":"Heilt","level":45,"region":"EU",
                "class":{"enum":"SHAMAN","name":"Schamane"},
                "faction":{"enum":"HORDE"},
                "ruleset":{"name":"Normal"},
                "specs":[
                  {"id":"elemental-combat","name":"Elementarkampf","spentPoints":20,"talents":[]},
                  {"id":"restoration","name":"Wiederherstellung","spentPoints":20,"talents":[]}
                ],
                "professions":{
                  "primaries":[
                    {"name":"Alchemie","tiers":[{"skillPoints":185,"maxSkillPoints":0}]},
                    {"name":"Kräuterkunde","tiers":[]}
                  ],
                  "secondaries":[
                    {"name":"Kochkunst","tiers":[{"skillPoints":120,"maxSkillPoints":150}]}
                  ]
                }
              }
            };</script></head><body></body></html>
        """.trimIndent()
        val client = ForeverArmoryLinkClient(htmlFetcher = { Result.success(com.example.data.ArmoryHttpResponse(200, html)) })
        val result = kotlinx.coroutines.runBlocking {
            client.fetchCharacterPreview(GuildLedger.canonicalCharacterUrl(WowRegion.EU, "kora-heilt", locale = "de-de"))
        }
        assertTrue(result is ArmoryFetchResult.Success)
        val preview = (result as ArmoryFetchResult.Success).preview
        assertEquals("Hybrid", preview.character.spec)
        val alch = preview.professions.first { it.name == "Alchemie" }
        assertEquals(185, alch.skillPoints)
        assertEquals(0, alch.maxSkillPoints)
        assertEquals("185", GuildPlanning.formatProfessionSkill(alch.skillPoints, alch.maxSkillPoints))
        val herb = preview.professions.first { it.name == "Kräuterkunde" }
        assertEquals("Skill unknown", GuildPlanning.formatProfessionSkill(herb.skillPoints, herb.maxSkillPoints))
        val cook = preview.professions.first { it.name == "Kochkunst" }
        assertEquals("120/150", GuildPlanning.formatProfessionSkill(cook.skillPoints, cook.maxSkillPoints))
    }

    @Test
    fun failed_refresh_preserves_verified_profile_and_guild_role_never_changes_gear_scoring() {
        val drug = drugHero()
        val wita = witaHero()
        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(drugSavedProfile())
        store.saveArmoryProfile(witaSavedProfile())
        store.saveFollowedGuild(peopleCenteredViolenceGuild())
        // Explicitly set Drug's Gear playIntent to SOLO_DAMAGE
        store.setPlayIntent(drug.id, CharacterPlayIntent.SOLO_DAMAGE)
        // Disable Cooking & First Aid in personal leveling reminders -> Guild must still show them!
        store.setLevelingSelection(drug.id, setOf("alchemy"))

        // Pre-seed Kora with a successful observation from 8 hours ago (stale -> eligible for refresh)
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")
        val initialKora = koraGermanCachedProfile().copy(
            lastCheckedAtEpochMs = fixedNowMs - 8L * 60L * 60L * 1000L
        )
        store.saveCachedGuildMemberProfile(initialKora)

        var fetchCount = 0
        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { fixedNowMs },
            autoFetchOnInit = false,
            guildProfileFetcher = { url ->
                fetchCount++
                ArmoryFetchResult.Failure(
                    reason = ArmoryFetchFailureReason.HTTP_ERROR,
                    userMessage = "Armory temporarily unavailable.",
                    technicalDetail = "HTTP 503 for $url",
                    canonicalUrl = url
                )
            }
        )

        // 1. Trigger bounded profile refresh -> fails for Kora, skips Tali (no URL) & Drug/Wita (fresh own profiles)
        vm.refreshGuildMemberProfiles(peopleCenteredViolenceGuild().guildKey)
        composeRule.waitForIdle()
        assertEquals("Only stale guildmate Kora should be fetched; own fresh profiles and null-URL Tali skipped", 1, fetchCount)
        val preservedKora = store.state.value.cachedGuildMemberProfiles[koraKey]
        assertNotNull(preservedKora)
        assertEquals("Wiederherstellung", preservedKora!!.verifiedSpec)
        assertEquals(3, preservedKora.professions.size)
        assertEquals(initialKora.lastCheckedAtEpochMs, preservedKora.lastCheckedAtEpochMs)

        // 2. Mark Drug and Kora as Healer in Guild planning notes -> NEVER mutates Gear playIntents!
        vm.setGuildMemberPlanningNote(
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            owner = GuildMemberOwner.MINE,
            usualRole = GuildPlanningRole.HEALER,
            secondaryRole = null
        )
        vm.setGuildMemberPlanningNote(
            region = WowRegion.EU,
            characterSlug = "kora-heilt",
            owner = GuildMemberOwner.FRIEND,
            usualRole = GuildPlanningRole.HEALER,
            secondaryRole = GuildPlanningRole.DAMAGE
        )
        assertEquals(CharacterPlayIntent.SOLO_DAMAGE, store.state.value.playIntentFor(drug.id))
        assertEquals(CharacterPlayIntent.AUTO, store.state.value.playIntentFor(wita.id))
    }

    @Test
    fun portable_backup_round_trip_preserves_pairings_owners_notes_roles_and_cached_profiles() {
        val drug = drugHero()
        val wita = witaHero()
        val guild = peopleCenteredViolenceGuild()
        val store = SharedPreferencesPersonalStore(
            composeRule.activity,
            prefsName = "guild_two_player_backup_test_${System.nanoTime()}"
        )
        store.saveFollowedGuild(guild)
        store.saveCachedGuildMemberProfile(koraGermanCachedProfile())
        val witaKey = GuildPlanning.memberKey(WowRegion.EU, "wita-pargur")
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")
        store.saveGuildMemberPlanningNote(
            GuildMemberPlanningNote(witaKey, owner = GuildMemberOwner.MINE, usualRole = null, secondaryRole = GuildPlanningRole.HEALER, updatedAtEpochMs = fixedNowMs)
        )
        store.saveGuildMemberPlanningNote(
            GuildMemberPlanningNote(koraKey, owner = GuildMemberOwner.FRIEND, usualRole = GuildPlanningRole.HEALER, updatedAtEpochMs = fixedNowMs)
        )
        store.saveGuildCharacterPairing(
            GuildCharacterPairing(guild.guildKey, drug.id, "kora-heilt", "Maraudon run — bring Dreamfoil", updatedAtEpochMs = fixedNowMs)
        )
        store.saveGuildCharacterPairing(
            GuildCharacterPairing(guild.guildKey, wita.id, "tali-novice", "SM Cathedral quest chain", updatedAtEpochMs = fixedNowMs)
        )

        // Export portable backup JSON and decode into fresh state
        val exportedJson = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = fixedNowMs,
                preferences = TransferPreferences("EU", "Normal", "HORDE", drug.id, fixedNowMs),
                characters = listOf(drug, wita),
                simProfiles = emptyList(),
                personalState = store.state.value
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(exportedJson).getOrThrow()
        val merged = mergePersonalStateIdempotent(
            current = com.example.data.PersonalLocalState(),
            incoming = decoded.personalState
        )

        assertEquals(GuildMemberOwner.MINE, merged.guildMemberPlanningNotes[witaKey]?.owner)
        assertEquals(GuildPlanningRole.HEALER, merged.guildMemberPlanningNotes[witaKey]?.secondaryRole)
        assertEquals(GuildMemberOwner.FRIEND, merged.guildMemberPlanningNotes[koraKey]?.owner)
        assertEquals(
            "kora-heilt",
            merged.guildPairings[GuildPlanning.pairingKey(guild.guildKey, drug.id)]?.partnerMemberSlug
        )
        assertEquals(
            "Maraudon run — bring Dreamfoil",
            merged.guildPairings[GuildPlanning.pairingKey(guild.guildKey, drug.id)]?.nextPlayNote
        )
        assertEquals(
            "tali-novice",
            merged.guildPairings[GuildPlanning.pairingKey(guild.guildKey, wita.id)]?.partnerMemberSlug
        )
        assertEquals(
            "Wiederherstellung",
            merged.cachedGuildMemberProfiles[koraKey]?.verifiedSpec
        )
    }

    @Test
    fun two_player_phone_journey_answer_healer_and_alchemy_switch_drug_to_wita_offline() {
        val drug = drugHero()
        val wita = witaHero()
        val guild = peopleCenteredViolenceGuild()
        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(drugSavedProfile())
        store.saveArmoryProfile(witaSavedProfile())
        store.saveFollowedGuild(guild)
        store.saveCachedGuildMemberProfile(koraGermanCachedProfile())

        val drugKey = GuildPlanning.memberKey(WowRegion.EU, "drug-freeyth")
        val witaKey = GuildPlanning.memberKey(WowRegion.EU, "wita-pargur")
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")
        store.saveGuildMemberPlanningNote(
            GuildMemberPlanningNote(drugKey, owner = GuildMemberOwner.MINE, usualRole = GuildPlanningRole.DAMAGE, updatedAtEpochMs = fixedNowMs)
        )
        store.saveGuildMemberPlanningNote(
            GuildMemberPlanningNote(witaKey, owner = GuildMemberOwner.MINE, usualRole = null, secondaryRole = GuildPlanningRole.HEALER, updatedAtEpochMs = fixedNowMs)
        )
        store.saveGuildMemberPlanningNote(
            GuildMemberPlanningNote(koraKey, owner = GuildMemberOwner.FRIEND, usualRole = null, secondaryRole = null, updatedAtEpochMs = fixedNowMs)
        )
        store.saveGuildCharacterPairing(
            GuildCharacterPairing(guild.guildKey, drug.id, "kora-heilt", "Run Maraudon — share Healing Potions", fixedNowMs)
        )
        store.saveGuildCharacterPairing(
            GuildCharacterPairing(guild.guildKey, wita.id, "tali-novice", "Scarlet Monastery Cathedral", fixedNowMs)
        )

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { fixedNowMs },
            autoFetchOnInit = false,
            guildProfileFetcher = { ArmoryFetchResult.Failure(ArmoryFetchFailureReason.NETWORK_ERROR, "Offline", "offline", it) }
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }
        composeRule.waitForIdle()

        // 1. Tap 4th bottom tab "Guild" -> lands directly on Guild as Drug Freeyth without switching characters
        composeRule.onNodeWithTag("nav_tab_guild").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)
        assertEquals(drug.id, vm.uiState.value.activeCharacter?.id)

        // 2. Selected pair row shows Drug & Kora Heilt with zero "Next time we play" note UI
        composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Kora Heilt")
        composeRule.onAllNodesWithTag("guild_next_play_note_display").assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_next_play_note_edit_btn").assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_next_play_note_input").assertCountEquals(0)
        composeRule.onAllNodesWithText("Next time we play", substring = true).assertCountEquals(0)

        // 3. Answer "Who has our highest known Alchemy skill?" without switching characters
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onNodeWithTag("guild_professions_coverage").assertTextContains("Highest known skill · 3 of 4 profiles")
        composeRule.onNodeWithTag("guild_prof_skill_alchemy", useUnmergedTree = true).assertTextContains("225/300")
        composeRule.onNodeWithTag("guild_prof_row_alchemy").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_prof_holder_alchemy_drug-freeyth").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guild_prof_holder_alchemy_wita-pargur").performScrollTo().assertIsDisplayed()

        // 4. Answer "Who usually heals?" -> Healer filter shows Recorded (Wita) vs Spec-inferred (Kora)
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_role_filter_healer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_role_recorded_header").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_role_inferred_header").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_roster_member_wita-pargur").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_roster_member_kora-heilt").assertIsDisplayed()

        // 5. Switch active character from Drug to Wita -> Wita's own pairing appears offline with zero note UI!
        vm.selectCharacter(wita.id)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_selected_pair")
        composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Tali Novice")
        composeRule.onAllNodesWithTag("guild_next_play_note_display").assertCountEquals(0)
    }

    @Test
    fun render_360dp_guild_landing_screenshot() {
        val drug = drugHero()
        val wita = witaHero()
        val guild = peopleCenteredViolenceGuild()
        val drugKey = GuildPlanning.memberKey(WowRegion.EU, "drug-freeyth")
        val witaKey = GuildPlanning.memberKey(WowRegion.EU, "wita-pargur")
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")

        val notes = mapOf(
            drugKey to GuildMemberPlanningNote(drugKey, owner = GuildMemberOwner.MINE, usualRole = GuildPlanningRole.DAMAGE, updatedAtEpochMs = fixedNowMs),
            witaKey to GuildMemberPlanningNote(witaKey, owner = GuildMemberOwner.MINE, usualRole = null, secondaryRole = GuildPlanningRole.HEALER, updatedAtEpochMs = fixedNowMs),
            koraKey to GuildMemberPlanningNote(koraKey, owner = GuildMemberOwner.FRIEND, usualRole = GuildPlanningRole.HEALER, updatedAtEpochMs = fixedNowMs)
        )
        val pairings = mapOf(
            GuildPlanning.pairingKey(guild.guildKey, drug.id) to GuildCharacterPairing(
                guildKey = guild.guildKey,
                activeCharacterId = drug.id,
                partnerMemberSlug = "kora-heilt",
                nextPlayNote = "Maraudon run — bring Healing Potions & Dreamfoil",
                updatedAtEpochMs = fixedNowMs
            )
        )
        val cachedProfiles = mapOf(koraKey to koraGermanCachedProfile())

        val landingState = MaruUiState(
            selectedTab = MaruTab.GUILD,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characters = listOf(drug, wita),
            activeCharacter = drug,
            savedArmoryProfile = drugSavedProfile(),
            savedArmoryProfiles = mapOf(drug.id to drugSavedProfile(), wita.id to witaSavedProfile()),
            followedGuilds = listOf(guild),
            guildMemberPlanningNotes = notes,
            guildPairings = pairings,
            cachedGuildMemberProfiles = cachedProfiles
        )

        val outDir = File("build/outputs/test-renders").apply { mkdirs() }

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GuildScreen(
                        uiState = landingState,
                        searchQuery = "",
                        onSearchQueryChange = {},
                        nearLevelOnly = false,
                        onNearLevelOnlyChange = {},
                        onFollowGuild = { _, _, _ -> },
                        onSyncGuild = {},
                        onSelectManualGuild = {},
                        onInspectGuildmate = { _, _, _ -> },
                        onOpenArmory = {},
                        isOfflineOverride = false,
                        nowMs = fixedNowMs
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // Expand Alchemy so two alts with the same profession are visible in the render
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onNodeWithTag("guild_prof_row_alchemy").performClick()
        composeRule.waitForIdle()
        captureActivityToPng(File(outDir, "guild_two_player_landing_360dp.png"))
    }

    @Test
    fun render_360dp_member_profile_sheet_screenshot() {
        val drug = drugHero()
        val guild = peopleCenteredViolenceGuild()
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")
        val koraNote = GuildMemberPlanningNote(
            memberKey = koraKey,
            owner = GuildMemberOwner.FRIEND,
            usualRole = GuildPlanningRole.HEALER,
            secondaryRole = GuildPlanningRole.DAMAGE,
            updatedAtEpochMs = fixedNowMs
        )
        val koraMember = guild.latest!!.members.first { it.normalizedSlug == "kora-heilt" }
        val inspectionState = GuildmateInspectionState(
            member = koraMember,
            guildName = guild.name,
            region = WowRegion.EU,
            isLoading = false,
            preview = null,
            cachedProfile = koraGermanCachedProfile(),
            errorMessage = null,
            profileUnavailableNote = null
        )

        val outDir = File("build/outputs/test-renders").apply { mkdirs() }

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(modifier = Modifier.width(360.dp)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        GuildmateReadOnlySheetContent(
                            state = inspectionState,
                            marketItems = emptyMap(),
                            alreadySavedAsCharacter = false,
                            onAddAsMyCharacter = {},
                            onDismiss = {},
                            planningNote = koraNote,
                            activeCharacterName = drug.name,
                            isPairedWithActive = true,
                            isActiveCharacterSelf = false,
                            onUpdatePlanningNote = { _, _, _ -> },
                            onTogglePairWithActive = {},
                            nowMs = fixedNowMs
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guildmate_sheet_verified_spec").assertIsDisplayed()
        composeRule.onNodeWithTag("guildmate_sheet_planning_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guildmate_sheet_professions_card").assertIsDisplayed()
        captureActivityToPng(File(outDir, "guild_member_profile_sheet_360dp.png"))
    }

    private fun captureActivityToPng(outFile: File) {
        composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        composeRule.runOnUiThread {
            val root: View = composeRule.activity.window.decorView.rootView
            val width = root.width.coerceAtLeast(1)
            val height = root.height.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            bitmap.recycle()
        }
        assertTrue("Expected screenshot ${outFile.absolutePath} to exist", outFile.exists() && outFile.length() > 1_000L)
    }

    @Test
    fun partial_roster_and_failed_profile_lookup_preserve_confirmed_member_details_across_offline_reopen() {
        val prefsName = "guild_partial_refresh_preserve_${System.nanoTime()}"
        val drug = drugHero()
        val wita = witaHero()
        val fullGuild = peopleCenteredViolenceGuild()
        val guildKey = fullGuild.guildKey
        val allFourMembers = fullGuild.latest!!.members
        assertEquals(4, allFourMembers.size)

        val t1 = fixedNowMs - 10L * 60L * 60L * 1000L
        val t2 = fixedNowMs - 2L * 60L * 60L * 1000L
        val t3 = fixedNowMs
        var currentNow = t1

        val koraMember = allFourMembers.first { it.normalizedSlug == "kora-heilt" }
        val koraKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")
        val koraInitialPreview = ArmoryProfilePreview(
            armoryUrl = koraMember.armoryUrl!!,
            locale = "de-de",
            character = ForeverCharacter(
                id = koraKey,
                name = "Kora Heilt",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.SHAMAN,
                spec = "Wiederherstellung",
                level = 45,
                averageItemLevel = 42,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY
            ),
            localizedClassName = "Schamane",
            raceName = "Tauren",
            guildName = "People Centered Violence",
            professions = listOf(
                ArmoryProfessionSnapshot("Kochkunst", skillPoints = 120, maxSkillPoints = 150, isPrimary = false),
                ArmoryProfessionSnapshot("Kräuterkunde", skillPoints = 0, maxSkillPoints = 0, isPrimary = true)
            ),
            reportedStats = ArmoryReportedStats(),
            missingFields = emptyList(),
            blizzardLastUpdatedIso = "2026-10-12T10:00:00Z",
            fetchedAtEpochMs = t1,
            talentTrees = listOf(
                ArmoryTalentTree("restoration", "Wiederherstellung", 26, emptyList()),
                ArmoryTalentTree("enhancement", "Verstärkung", 10, emptyList())
            )
        )
        val koraUpdatedPreview = koraInitialPreview.copy(
            professions = listOf(
                ArmoryProfessionSnapshot("Kochkunst", skillPoints = 145, maxSkillPoints = 150, isPrimary = false),
                ArmoryProfessionSnapshot("Kräuterkunde", skillPoints = 0, maxSkillPoints = 0, isPrimary = true)
            ),
            blizzardLastUpdatedIso = "2026-10-12T20:00:00Z",
            fetchedAtEpochMs = t3
        )

        var nextRosterResult: GuildFetchResult = GuildFetchResult.Success(
            GuildSnapshot(
                guildKey = guildKey,
                slug = "people-centered-violence",
                name = "People Centered Violence",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                memberCount = 4,
                members = allFourMembers,
                observedAtEpochMs = t1,
                guildUrl = fullGuild.guildUrl,
                isComplete = true,
                checkedMemberCount = 4
            )
        )
        var nextKoraProfileResult: ArmoryFetchResult = ArmoryFetchResult.Success(koraInitialPreview)

        // Pre-seed user's own two characters as fresh saved Armory profiles so profile refresh targets Kora (Tali has no URL)
        val store1 = SharedPreferencesPersonalStore(composeRule.activity, prefsName)
        store1.saveArmoryProfile(drugSavedProfile().copy(lastSuccessfulImportMs = t1))
        store1.saveArmoryProfile(witaSavedProfile().copy(lastSuccessfulImportMs = t1))

        val vm1 = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store1,
            clockMillis = { currentNow },
            autoFetchOnInit = false,
            guildFetcher = { _, _, _ -> nextRosterResult },
            guildProfileFetcher = { url ->
                if (url.contains("kora-heilt")) nextKoraProfileResult
                else ArmoryFetchResult.Failure(
                    reason = ArmoryFetchFailureReason.HTTP_ERROR,
                    userMessage = "Not found",
                    technicalDetail = "HTTP 404",
                    canonicalUrl = url
                )
            }
        )

        // 1. Successful full refresh records all 4 guild characters and Kora's confirmed spec + numeric profession skill
        vm1.followAndSyncGuild(WowRegion.EU, "people-centered-violence", "People Centered Violence")
        composeRule.waitForIdle()
        vm1.refreshGuildMemberProfiles(guildKey)
        composeRule.waitForIdle()

        val afterFull = store1.state.value
        assertEquals(4, afterFull.followedGuilds[guildKey]?.latest?.members?.size)
        val koraAfterFull = afterFull.cachedGuildMemberProfiles[koraKey]
        assertNotNull(koraAfterFull)
        assertEquals("Restoration", koraAfterFull!!.verifiedSpec)
        assertEquals(120, koraAfterFull.professions.first { it.name == "Kochkunst" }.skillPoints)
        assertEquals(t1, koraAfterFull.lastCheckedAtEpochMs)

        // 2. Next roster response is explicitly partial (2 of 4: Drug + Kora), and Kora's profile lookup returns HTTP 500
        currentNow = t2
        nextRosterResult = GuildFetchResult.Success(
            GuildSnapshot(
                guildKey = guildKey,
                slug = "people-centered-violence",
                name = "People Centered Violence",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                memberCount = 4,
                members = listOf(allFourMembers[0], koraMember),
                observedAtEpochMs = t2,
                guildUrl = fullGuild.guildUrl,
                isComplete = false,
                checkedMemberCount = 2
            )
        )
        nextKoraProfileResult = ArmoryFetchResult.Failure(
            reason = ArmoryFetchFailureReason.HTTP_ERROR,
            userMessage = "Armory temporarily unavailable.",
            technicalDetail = "HTTP 500 for kora-heilt",
            canonicalUrl = koraMember.armoryUrl!!
        )

        vm1.followAndSyncGuild(WowRegion.EU, "people-centered-violence", "People Centered Violence")
        composeRule.waitForIdle()
        vm1.refreshGuildMemberProfiles(guildKey)
        composeRule.waitForIdle()

        // 3. Reopen from local storage offline and read as GuildScreen does
        val reopenedStore = SharedPreferencesPersonalStore(composeRule.activity, prefsName)
        val reopenedState = reopenedStore.state.value
        val reopenedGuild = reopenedState.followedGuilds[guildKey]
        assertNotNull(reopenedGuild)
        assertTrue(reopenedGuild!!.latest!!.isPartialRoster)
        assertEquals("Successful partial roster check should advance its own timestamp", t2, reopenedGuild.lastCheckedAtEpochMs)
        assertEquals(
            "Omitted members must remain available locally",
            setOf("drug-freeyth", "wita-pargur", "kora-heilt", "tali-novice"),
            reopenedGuild.latest!!.members.map { it.normalizedSlug }.toSet()
        )
        assertTrue(
            "Partial roster must never invent departures",
            reopenedGuild.lastMilestones.none { it.kind == GuildMilestoneKind.LEFT }
        )

        val reopenedKora = reopenedState.cachedGuildMemberProfiles[koraKey]
        assertNotNull(reopenedKora)
        assertEquals("Restoration", reopenedKora!!.verifiedSpec)
        assertEquals(120, reopenedKora.professions.first { it.name == "Kochkunst" }.skillPoints)
        assertEquals("Failed HTTP 500 lookup must NOT advance Kora's profile freshness", t1, reopenedKora.lastCheckedAtEpochMs)

        val resolvedAfterReopen = GuildPlanning.resolveGuildMembers(
            guild = reopenedGuild,
            activeCharacterId = drug.id,
            activeCharacterName = drug.name,
            activeCharacterSlug = "drug-freeyth",
            savedArmoryProfiles = reopenedState.savedArmoryProfiles,
            professionProfiles = reopenedState.professionProfiles,
            cachedMemberProfiles = reopenedState.cachedGuildMemberProfiles,
            planningNotes = reopenedState.guildMemberPlanningNotes
        )
        assertEquals(4, resolvedAfterReopen.size)
        val resolvedKoraAfterReopen = resolvedAfterReopen.first { it.member.normalizedSlug == "kora-heilt" }
        assertEquals("Restoration", resolvedKoraAfterReopen.verifiedSpec)
        assertEquals(GuildPlanningRole.HEALER, resolvedKoraAfterReopen.inferredRole)
        assertFalse(resolvedKoraAfterReopen.hasLocalRoleNote)
        assertEquals("Restoration Shaman · Likely healer", resolvedKoraAfterReopen.compactSpecAndRoleLine)

        val dirAfterReopen = GuildPlanning.buildProfessionDirectory(resolvedAfterReopen)
        val cookingAfterReopen = dirAfterReopen.groups.first { it.canonicalName == "Cooking" }
        val koraCookingBeforeRecover = cookingAfterReopen.holders.single { it.resolvedMember.member.normalizedSlug == "kora-heilt" }
        assertEquals("120/150", koraCookingBeforeRecover.formattedSkill)

        // 4. Later successful profile lookup reports higher Cooking skill (145/150), while Herbalism stays unknown
        currentNow = t3
        reopenedStore.saveArmoryProfile(drugSavedProfile().copy(lastSuccessfulImportMs = t3))
        reopenedStore.saveArmoryProfile(witaSavedProfile().copy(lastSuccessfulImportMs = t3))
        nextKoraProfileResult = ArmoryFetchResult.Success(koraUpdatedPreview)

        val vm2 = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = reopenedStore,
            clockMillis = { currentNow },
            autoFetchOnInit = false,
            guildFetcher = { _, _, _ -> nextRosterResult },
            guildProfileFetcher = { url ->
                if (url.contains("kora-heilt")) nextKoraProfileResult
                else ArmoryFetchResult.Failure(
                    reason = ArmoryFetchFailureReason.HTTP_ERROR,
                    userMessage = "Not found",
                    technicalDetail = "HTTP 404",
                    canonicalUrl = url
                )
            }
        )
        vm2.refreshGuildMemberProfiles(guildKey)
        composeRule.waitForIdle()

        val afterRecovery = reopenedStore.state.value
        val recoveredKora = afterRecovery.cachedGuildMemberProfiles[koraKey]!!
        assertEquals(t3, recoveredKora.lastCheckedAtEpochMs)
        assertEquals(t3, recoveredKora.lastObservedBuildOrSkillChangeMs)
        assertEquals(145, recoveredKora.professions.first { it.name == "Kochkunst" }.skillPoints)

        val resolvedAfterRecovery = GuildPlanning.resolveGuildMembers(
            guild = afterRecovery.followedGuilds[guildKey]!!,
            activeCharacterId = drug.id,
            activeCharacterName = drug.name,
            activeCharacterSlug = "drug-freeyth",
            savedArmoryProfiles = afterRecovery.savedArmoryProfiles,
            professionProfiles = afterRecovery.professionProfiles,
            cachedMemberProfiles = afterRecovery.cachedGuildMemberProfiles,
            planningNotes = afterRecovery.guildMemberPlanningNotes
        )
        val dirAfterRecovery = GuildPlanning.buildProfessionDirectory(resolvedAfterRecovery)
        val cookingAfterRecovery = dirAfterRecovery.groups.first { it.canonicalName == "Cooking" }
        val koraCookingHolders = cookingAfterRecovery.holders.filter { it.resolvedMember.member.normalizedSlug == "kora-heilt" }
        assertEquals("Updated Cooking skill must appear once on Kora", 1, koraCookingHolders.size)
        assertEquals("145/150", koraCookingHolders.single().formattedSkill)

        val herbAfterRecovery = dirAfterRecovery.groups.first { it.canonicalName == "Herbalism" }
        val koraHerb = herbAfterRecovery.holders.single { it.resolvedMember.member.normalizedSlug == "kora-heilt" }
        assertEquals("Previously unknown skill must remain unknown", "Skill unknown", koraHerb.formattedSkill)

        val taliResolved = resolvedAfterRecovery.first { it.member.normalizedSlug == "tali-novice" }
        assertNull(taliResolved.verifiedSpec)
        assertNull(taliResolved.inferredRole)
        assertNull(taliResolved.roleProvenanceLabel)
        assertEquals("Priest · Role unknown", taliResolved.compactSpecAndRoleLine)

        val koraResolved = resolvedAfterRecovery.first { it.member.normalizedSlug == "kora-heilt" }
        assertEquals("Restoration", koraResolved.verifiedSpec)
        assertEquals(GuildPlanningRole.HEALER, koraResolved.inferredRole)
        assertFalse(koraResolved.hasLocalRoleNote)
        assertEquals("Likely from Armory spec", koraResolved.roleProvenanceLabel)
        assertEquals("Restoration Shaman · Likely healer", koraResolved.compactSpecAndRoleLine)
    }

    @Test
    fun guildmate_armory_refresh_updates_roster_filter_pair_sheet_and_milestones_without_duplication() {
        val t0 = 1_796_500_000_000L
        val t1 = t0 + 3_600_000L
        val t2 = t1 + 600_000L
        val t3 = t2 + 600_000L
        var nowMs = t0

        val guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence")
        val drug = ForeverCharacter(
            id = "char_drug_47",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 47,
            averageItemLevel = 44,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val korgaMember41 = GuildRosterMemberSnapshot(
            characterSlug = "korga-axe",
            name = "Korga Axe",
            level = 41,
            wowClass = WowClass.WARRIOR,
            rankId = 1,
            rankName = "Member",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "korga-axe")
        )
        val drugMember47 = GuildRosterMemberSnapshot(
            characterSlug = "drug-freeyth",
            name = "Drug Freeyth",
            level = 47,
            wowClass = WowClass.SHAMAN,
            rankId = 0,
            rankName = "Guild Master",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
        )
        val snapLv41 = GuildSnapshot(
            guildKey = guildKey,
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(drugMember47, korgaMember41),
            observedAtEpochMs = t0,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = true
        )

        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = drugMember47.armoryUrl!!,
                locale = "en-us",
                characterId = drug.id,
                cachedCharacter = drug,
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = t0
            )
        )
        store.saveFollowedGuild(GuildLedger.recordSync(null, snapLv41))
        store.saveGuildCharacterPairing(
            GuildCharacterPairing(
                guildKey = guildKey,
                activeCharacterId = drug.id,
                partnerMemberSlug = "korga-axe",
                updatedAtEpochMs = t0
            )
        )

        val korgaLv42Preview = ArmoryProfilePreview(
            armoryUrl = korgaMember41.armoryUrl!!,
            locale = "en-us",
            character = ForeverCharacter(
                id = "preview_korga",
                name = "Korga Axe",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.WARRIOR,
                spec = "Arms",
                level = 42,
                averageItemLevel = 41,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY
            ),
            localizedClassName = "Warrior",
            raceName = "Orc",
            guildName = "People Centered Violence",
            professions = listOf(ArmoryProfessionSnapshot("Blacksmithing", 215, 225, isPrimary = true)),
            reportedStats = ArmoryReportedStats(),
            missingFields = emptyList(),
            blizzardLastUpdatedIso = null,
            fetchedAtEpochMs = t1
        )

        var nextGuildSnapshot = snapLv41
        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { nowMs },
            autoFetchOnInit = false,
            guildFetcher = { _, _, _ -> GuildFetchResult.Success(nextGuildSnapshot) },
            guildProfileFetcher = { ArmoryFetchResult.Success(korgaLv42Preview) }
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            var searchQuery by remember { mutableStateOf("") }
            var nearLevelOnly by remember { mutableStateOf(false) }

            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        GuildScreen(
                            uiState = state,
                            searchQuery = searchQuery,
                            nearLevelOnly = nearLevelOnly,
                            onSearchQueryChange = { searchQuery = it },
                            onNearLevelOnlyChange = { nearLevelOnly = it },
                            onSyncGuild = vm::syncFollowedGuild,
                            onFollowGuild = { r, s, n -> vm.followAndSyncGuild(r, s, n) },
                            onSelectManualGuild = vm::selectManualGuild,
                            onInspectGuildmate = vm::inspectGuildmate,
                            onOpenArmory = {},
                            onSetGuildPairing = vm::setGuildPairing,
                            onRefreshGuildProfiles = vm::refreshGuildMemberProfiles,
                            isOfflineOverride = false,
                            nowMs = nowMs
                        )
                    }
                    state.inspectedGuildmate?.let { inspected ->
                        GuildmateReadOnlySheetContent(
                            state = inspected,
                            marketItems = emptyMap(),
                            alreadySavedAsCharacter = false,
                            onAddAsMyCharacter = {},
                            onDismiss = vm::dismissGuildmateInspection,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Initially roster row is Lv 41 and ±5 Lv (42..52) excludes Korga
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("korga-axe")
        composeRule.onNodeWithTag("guild_roster_member_korga-axe").assertTextContains("Lv 41", substring = true)
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_near_level_filter_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("guild_roster_member_korga-axe").assertCountEquals(0)

        // Disable filter & open Korga's sheet -> Armory refresh returns Lv 42
        nowMs = t1
        composeRule.onNodeWithTag("guild_show_all_roster_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("korga-axe")
        composeRule.onNodeWithTag("guild_roster_member_korga-axe").performClick()
        composeRule.waitForIdle()

        // Detail sheet shows Lv 42 immediately
        composeRule.onNode(hasText("Lv 42 Warrior", substring = true)).assertIsDisplayed()
        vm.dismissGuildmateInspection()
        composeRule.waitForIdle()

        // Main Guild roster row IMMEDIATELY shows Lv 42 (never stale Lv 41!)
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("korga-axe")
        composeRule.onNodeWithTag("guild_roster_member_korga-axe").assertTextContains("Lv 42", substring = true)

        // ±5 Lv filter (42..52) NOW includes Korga Axe at Lv 42
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_near_level_filter_chip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_roster_member_korga-axe").assertIsDisplayed()

        // Paired partner picker option also shows Lv 42
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_header")
        composeRule.onNodeWithTag("guild_header_more_btn").performClick()
        composeRule.onNodeWithTag("guild_change_partner_menu_item").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_pair_option_korga-axe").assertTextContains("Korga Axe (Lv 42)", substring = true)

        // Dated guild changes feed picked up the verified Lv 41 -> 42 gain
        val guildAfterInspect = store.state.value.followedGuilds[guildKey]!!
        assertEquals(listOf("Korga Axe reached Lv 42 (+1)"), guildAfterInspect.lastMilestones.map { it.headline })
        val campfireSummary = GuildLedger.campfireGuildRowSummary(
            selection = GuildLedger.resolveActiveGuildSelection(drug, store.state.value.savedArmoryProfile, listOf(guildAfterInspect)),
            isOffline = false,
            nowMs = t1 + 60_000L
        )
        assertNotNull(campfireSummary)
        assertTrue(campfireSummary!!.subtitle.contains("Korga Axe reached Lv 42 (+1)"))

        // Lagging guild roster sync still reporting Lv 41 does NOT regress Lv 42
        nowMs = t2
        nextGuildSnapshot = snapLv41.copy(observedAtEpochMs = t2)
        vm.syncFollowedGuild(guildKey)
        composeRule.waitForIdle()
        val afterLaggingRoster = store.state.value.followedGuilds[guildKey]!!
        assertEquals(42, afterLaggingRoster.latest!!.members.first { it.normalizedSlug == "korga-axe" }.level)
        assertEquals(1, afterLaggingRoster.lastMilestones.count { it.headline.contains("Lv 42") })

        // Caught-up guild roster sync reporting Lv 42 produces ZERO duplicate milestones
        nowMs = t3
        nextGuildSnapshot = snapLv41.copy(
            observedAtEpochMs = t3,
            members = listOf(drugMember47, korgaMember41.copy(level = 42))
        )
        vm.syncFollowedGuild(guildKey)
        composeRule.waitForIdle()
        val afterCaughtUpRoster = store.state.value.followedGuilds[guildKey]!!
        assertEquals(42, afterCaughtUpRoster.latest!!.members.first { it.normalizedSlug == "korga-axe" }.level)
        assertEquals(1, afterCaughtUpRoster.lastMilestones.count { it.headline.contains("Lv 42") })
    }

    @Test
    fun reconcileVerifiedLevel_resolves_newer_roster_or_newer_cache_consistently() {
        val guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence")
        val member41 = GuildRosterMemberSnapshot(
            characterSlug = "korga-axe",
            name = "Korga Axe",
            level = 41,
            wowClass = WowClass.WARRIOR,
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "korga-axe")
        )
        val guild41 = GuildLedger.recordSync(
            null,
            GuildSnapshot(
                guildKey = guildKey,
                slug = "people-centered-violence",
                name = "People Centered Violence",
                region = WowRegion.EU,
                memberCount = 1,
                members = listOf(member41),
                observedAtEpochMs = 1_796_500_000_000L,
                guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence")
            )
        )
        val cached42 = CachedGuildMemberProfile(
            memberKey = GuildPlanning.memberKey(WowRegion.EU, "korga-axe"),
            characterSlug = "korga-axe",
            region = WowRegion.EU,
            name = "Korga Axe",
            level = 42,
            wowClass = WowClass.WARRIOR,
            lastCheckedAtEpochMs = 1_796_500_500_000L
        )
        val resolvedFromCache = GuildPlanning.resolveGuildMembers(
            guild = guild41,
            activeCharacterId = null,
            activeCharacterName = null,
            activeCharacterSlug = null,
            savedArmoryProfiles = emptyMap(),
            professionProfiles = emptyMap(),
            cachedMemberProfiles = mapOf(cached42.memberKey to cached42),
            planningNotes = emptyMap()
        )
        assertEquals(42, resolvedFromCache.single().member.level)

        // Newer roster Lv 43 wins over stale cached Lv 42 in both roster and sheet
        val guild43 = GuildLedger.recordSync(
            guild41,
            guild41.latest!!.copy(
                observedAtEpochMs = 1_796_501_000_000L,
                members = listOf(member41.copy(level = 43))
            )
        )
        val resolvedFromRoster = GuildPlanning.resolveGuildMembers(
            guild = guild43,
            activeCharacterId = null,
            activeCharacterName = null,
            activeCharacterSlug = null,
            savedArmoryProfiles = emptyMap(),
            professionProfiles = emptyMap(),
            cachedMemberProfiles = mapOf(cached42.memberKey to cached42),
            planningNotes = emptyMap()
        )
        assertEquals(43, resolvedFromRoster.single().member.level)
        assertEquals(
            43,
            GuildPlanning.reconcileVerifiedLevel(
                rosterLevel = 43,
                rosterObservedAtMs = 1_796_501_000_000L,
                profileLevel = cached42.level,
                profileObservedAtMs = cached42.lastCheckedAtEpochMs
            )
        )
    }
}
