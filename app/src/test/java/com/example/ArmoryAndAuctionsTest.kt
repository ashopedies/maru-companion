package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryFetchFailureReason
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryHttpResponse
import com.example.data.ForeverArmoryLinkClient
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketHttpException
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.decodeArmoryPathSegmentUtf8
import com.example.data.parseOfficialForeverArmoryUrl
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.screens.ArmoryScreen
import com.example.ui.screens.AuctionsScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ArmoryAndAuctionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val realDrugFreeythUrl =
        "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth"

    // =========================================================================
    // 1. REAL LIVE PROFILE ACCEPTANCE TEST (fetches actual Blizzard Forever page)
    // =========================================================================

    @Test
    fun realLiveDrugFreeythGermanEuArmoryProfileParsesVerifiedFieldsAndLeavesMissingUnknown() = runTest {
        val liveClient = ForeverArmoryLinkClient(clockMillis = { 1_796_555_000_000L })
        val result = liveClient.fetchCharacterPreview(realDrugFreeythUrl)
        assertTrue(
            "Expected live fetch of $realDrugFreeythUrl to succeed, got: $result",
            result is ArmoryFetchResult.Success
        )
        val preview = (result as ArmoryFetchResult.Success).preview
        val ch = preview.character

        assertEquals(realDrugFreeythUrl, preview.armoryUrl)
        assertEquals("de-de", preview.locale)
        assertEquals("Drug Freeyth", ch.name)
        assertEquals(WowClass.SHAMAN, ch.wowClass)
        assertEquals("Schamane", preview.localizedClassName)
        assertEquals("Orc", preview.raceName)
        assertEquals(WowFaction.HORDE, ch.faction)
        assertEquals(WowRegion.EU, ch.region)
        assertEquals(WowRuleset.Normal, ch.ruleset)
        assertTrue("Level should be >= 51 on live profile, was ${ch.level}", ch.level >= 51)
        assertEquals(CharacterSourceType.BLIZZARD_ARMORY, ch.sourceType)
        assertNotNull(preview.guildName)

        // Item IDs must be populated on retrieved combat gear
        assertTrue("Expected equipped combat gear items", ch.equippedItems.isNotEmpty())
        assertTrue("All retrieved gear items must carry positive item IDs", ch.equippedItems.all { it.itemId > 0 })

        // Item level is not exposed by Forever Armory -> must remain unknown (0 / null)
        assertEquals(0, ch.averageItemLevel)
        assertNull(preview.reportedStats.itemLevel)
        assertNull(preview.reportedStats.hitPct)
        assertTrue(preview.missingFields.any { it.contains("Known recipes", ignoreCase = true) })

        // Professions retrieved from live page
        assertTrue(preview.professions.any { it.name.equals("Alchemy", ignoreCase = true) })
        assertTrue(preview.professions.any { it.name.equals("Herbalism", ignoreCase = true) })
    }

    // =========================================================================
    // 2. FIXTURE-BASED ARMORY TESTS (URL security, missing items, no fallback stats,
    //    preview -> confirm, offline reopen, failed/incomplete refresh preservation)
    // =========================================================================

    @Test
    fun armoryUrlValidatorEnforcesStrictOfficialBlizzardHttpsAllowlist() {
        val de = parseOfficialForeverArmoryUrl(realDrugFreeythUrl)
        assertNotNull(de)
        assertEquals("de-de", de!!.locale)
        assertEquals(WowRegion.EU, de.region)
        assertEquals("drug-freeyth", de.characterSlug)

        val noLocale = parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/forever/us/armory/character/thrall-doom")
        assertNotNull(noLocale)
        assertEquals("en-us", noLocale!!.locale)
        assertEquals(WowRegion.US, noLocale.region)

        // Strict rejections
        assertNull(parseOfficialForeverArmoryUrl("http://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth"))
        assertNull(parseOfficialForeverArmoryUrl("https://evil.example.com/de-de/forever/eu/armory/character/drug-freeyth"))
        assertNull(parseOfficialForeverArmoryUrl("https://user:pass@worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com:8443/de-de/forever/eu/armory/character/drug-freeyth"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/en-us/character/eu/ravencrest/retailhero"))
        assertNull(parseOfficialForeverArmoryUrl("javascript:alert(1)"))
    }

    @Test
    fun armoryUrlSupportsPercentEncodedAndRawUnicodeSlugsWithoutDoubleEncoding() = runTest {
        val expectedCanonical =
            "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-m%C3%B6tteli"
        val expectedEnCanonical =
            "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/debbie-m%C3%B6tteli"
        val encodedUpper = expectedCanonical
        val encodedLower =
            "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-m%c3%b6tteli"
        val rawUnicode =
            "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-mötteli"
        val mixedCaseUnicode =
            "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/Debbie-MÖtteli"
        val nfdEncoded =
            "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-mo%CC%88tteli"

        for (candidate in listOf(encodedUpper, encodedLower, rawUnicode, mixedCaseUnicode, nfdEncoded)) {
            val parsed = parseOfficialForeverArmoryUrl(candidate)
            assertNotNull("Expected valid Armory URL for $candidate", parsed)
            assertEquals("de-de", parsed!!.locale)
            assertEquals(WowRegion.EU, parsed.region)
            assertEquals("debbie-mötteli", parsed.characterSlug)
            assertEquals(expectedCanonical, parsed.canonicalUrl)
            assertFalse("Must not double-encode: ${parsed.canonicalUrl}", parsed.canonicalUrl.contains("%25"))

            // Idempotent re-parse of canonicalUrl
            val reparsed = parseOfficialForeverArmoryUrl(parsed.canonicalUrl)
            assertEquals(parsed, reparsed)
        }

        // Strict path-segment decoding must not turn literal '+' into spaces
        assertEquals("debbie+mötteli", decodeArmoryPathSegmentUtf8("debbie+m%C3%B6tteli"))

        // Reject double-encoded, malformed, invalid UTF-8, '+', and encoded path-traversal slugs
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-m%25C3%25B6tteli"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-m%ZZtteli"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-m%C3"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie-m%FFtteli"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie+mötteli"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie%2Bmötteli"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/%2e%2e"))
        assertNull(parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/debbie%2Fmötteli"))

        // Confirm HTTP requests (primary + secondary /en-us/) preserve single UTF-8 percent-encoding
        val requestedUrls = mutableListOf<String>()
        val fixtureHtml = buildArmoryHtmlFixture(name = "Debbie", surname = "Mötteli", level = 51)
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                requestedUrls += req.url.toString()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(fixtureHtml.toResponseBody("text/html; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val client = ForeverArmoryLinkClient(
            httpClient = okHttp,
            clockMillis = { 1_796_555_000_000L }
        )

        val resEncoded = client.fetchCharacterPreview(encodedUpper)
        assertTrue("Expected success for encoded URL, got $resEncoded", resEncoded is ArmoryFetchResult.Success)
        val previewEncoded = (resEncoded as ArmoryFetchResult.Success).preview
        assertEquals(expectedCanonical, previewEncoded.armoryUrl)
        assertEquals("Debbie Mötteli", previewEncoded.character.name)
        assertEquals("armory_eu_debbie-mötteli", previewEncoded.character.id)

        val resRaw = client.fetchCharacterPreview(rawUnicode)
        assertTrue("Expected success for raw Unicode URL, got $resRaw", resRaw is ArmoryFetchResult.Success)
        val previewRaw = (resRaw as ArmoryFetchResult.Success).preview
        assertEquals(expectedCanonical, previewRaw.armoryUrl)
        assertEquals("Debbie Mötteli", previewRaw.character.name)
        assertEquals("armory_eu_debbie-mötteli", previewRaw.character.id)

        assertEquals(
            listOf(expectedCanonical, expectedEnCanonical, expectedCanonical, expectedEnCanonical),
            requestedUrls
        )
        assertTrue(requestedUrls.none { it.contains("%25") })
    }

    @Test
    fun missingArmoryItemsAndStatsStayUnknownAndNeverTriggerFallbackStatGenerator() = runTest {
        val partialFixtureHtml = buildArmoryHtmlFixture(
            name = "Drug",
            surname = "Freeyth",
            level = 51,
            includeOffHand = false,
            includeChest = false
        )
        val client = ForeverArmoryLinkClient(
            clockMillis = { 1_796_555_000_000L },
            htmlFetcher = { Result.success(ArmoryHttpResponse(200, partialFixtureHtml)) }
        )
        val res = client.fetchCharacterPreview(realDrugFreeythUrl)
        assertTrue(res is ArmoryFetchResult.Success)
        val preview = (res as ArmoryFetchResult.Success).preview
        val ch = preview.character

        // Only the 2 present combat items in the fixture (HEAD + MAIN_HAND); missing slots absent
        assertEquals(2, ch.equippedItems.size)
        assertNull(ch.equippedItems.firstOrNull { it.slot == GearSlot.OFF_HAND })
        assertNull(ch.equippedItems.firstOrNull { it.slot == GearSlot.CHEST })
        assertEquals(10033, ch.equippedItems.first { it.slot == GearSlot.HEAD }.itemId)
        assertEquals(17730, ch.equippedItems.first { it.slot == GearSlot.MAIN_HAND }.itemId)
        assertEquals("Windfuror 3", ch.equippedItems.first { it.slot == GearSlot.MAIN_HAND }.enchantName)
        assertEquals(0, ch.equippedItems.first { it.slot == GearSlot.HEAD }.itemLevel)
        assertEquals(0, ch.averageItemLevel)

        // SimEngine.aggregateStats with no buffs MUST equal exact Armory baseStats + equipped item stats ONLY
        // (No synthetic Shaman classBaseline added!)
        val aggregated = SimEngine.aggregateStats(ch, SimConfig(buffFlags = emptySet()), null, null)
        assertEquals(77.0, aggregated.strength, 0.001)   // base 77 + 0 from items
        assertEquals(90.0, aggregated.intellect, 0.001)  // base 70 + 20 from head
        assertEquals(19.0, aggregated.spellPower, 0.001) // base 0 + 19 from head (NOT +40*51/60 baseline!)
        assertEquals(0.0, aggregated.healingPower, 0.001)
        assertEquals(0.0, aggregated.hitPct, 0.001)
        assertEquals(45.78125, aggregated.weaponDps, 0.001)
    }

    @Test
    fun incompleteRefreshRetainsPreviouslyObservedSlotsForSameCharacter() = runTest {
        val parsed = requireNotNull(parseOfficialForeverArmoryUrl(realDrugFreeythUrl))
        val client = ForeverArmoryLinkClient()
        val full = client.parseArmoryHtml(buildArmoryHtmlFixture("Drug", "Freeyth", 51,
            includeOffHand = true, includeChest = true), parsed) as ArmoryFetchResult.Success
        val partial = client.parseArmoryHtml(buildArmoryHtmlFixture("Drug", "Freeyth", 51,
            includeOffHand = false, includeChest = false), parsed, previous = full.preview.character) as ArmoryFetchResult.Success
        assertEquals(full.preview.character.equippedItems.associateBy { it.slot },
            partial.preview.character.equippedItems.associateBy { it.slot })
    }

    @Test
    fun armoryRefresh_comparesWithTheSnapshotBeforeIt_soChangesReachTheSketchbookAndHistory() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val store = SharedPreferencesPersonalStore(
                ApplicationProvider.getApplicationContext<Context>(), "maru_test_armory_history_${System.nanoTime()}"
            )
            var nowMs = 1_796_555_100_000L
            var html = buildArmoryHtmlFixture("Drug", "Freeyth", 51, includeOffHand = true)
            val vm = MaruViewModel(
                repository = ArmoryTestFakeRepo(),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                currentUserId = "u1",
                personalStore = store,
                armoryLinkClient = ForeverArmoryLinkClient(
                    clockMillis = { nowMs },
                    ioDispatcher = dispatcher,
                    htmlFetcher = { Result.success(ArmoryHttpResponse(200, html)) }
                ),
                clockMillis = { nowMs },
                autoFetchOnInit = false
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()
            vm.previewArmoryUrl(realDrugFreeythUrl)
            runCurrent()
            vm.confirmSaveArmoryPreview()
            runCurrent()

            // Two days and one level later the shield is a different one.
            val firstSeenMs = nowMs
            nowMs += 2L * 24L * 3_600_000L
            html = buildArmoryHtmlFixture("Drug", "Freeyth", 52, includeOffHand = true)
                .replace("\"id\":12345", "\"id\":12346").replace("Test Shield", "Newer Shield")
                .replace("1796554057000", "1796726857000").replace("2026-12-06T10:47:37Z", "2026-12-08T10:47:37Z")
            vm.refreshSavedArmoryProfile()
            val deadline = System.nanoTime() + 20_000_000_000L
            while (System.nanoTime() < deadline &&
                store.state.value.sketchbookMemories.none { it.outgoingItem?.itemId == 12345 }
            ) {
                runCurrent()
                Thread.sleep(10)
            }

            val page = store.state.value.sketchbookMemories.single { it.outgoingItem?.itemId == 12345 }
            assertEquals(12346, page.incomingItem?.itemId)
            assertTrue(store.state.value.sketchbookMemories.any { it.oldLevel == 51 && it.newLevel == 52 })
            val old = store.state.value.equipmentTenure.values.single { it.itemId == 12345 }
            assertEquals(12346, old.replacedByItemId)
            assertEquals(firstSeenMs, old.firstObservedEpochMs)
            assertTrue(old.wasPresentAtBaseline)
            assertFalse(old.isRetirementConfirmed)

            // Refreshing the same profile again changes nothing.
            val pages = store.state.value.sketchbookMemories
            val records = store.state.value.equipmentTenure
            nowMs += 60_000L
            vm.refreshSavedArmoryProfile()
            repeat(20) { runCurrent(); Thread.sleep(10) }
            assertEquals(pages, store.state.value.sketchbookMemories)
            assertEquals(records, store.state.value.equipmentTenure)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun armoryPreviewConfirmOfflineReopenAndFailedRefreshPreservesGoodSnapshot() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val prefsName = "maru_test_armory_offline_${System.nanoTime()}"
            val store = SharedPreferencesPersonalStore(ctx, prefsName)
            var nowMs = 1_796_555_100_000L
            var nextFetchResult: Result<ArmoryHttpResponse> =
                Result.success(ArmoryHttpResponse(200, buildArmoryHtmlFixture("Drug", "Freeyth", 51)))

            val armoryClient = ForeverArmoryLinkClient(
                clockMillis = { nowMs },
                ioDispatcher = dispatcher,
                htmlFetcher = { nextFetchResult }
            )
            val marketClient = SaddlebagAndNewsClient(
                ioDispatcher = dispatcher,
            )
            val repo = ArmoryTestFakeRepo()
            val vm = MaruViewModel(
                repository = repo,
                marketClient = marketClient,
                currentUserId = "u1",
                personalStore = store,
                armoryLinkClient = armoryClient,
                clockMillis = { nowMs },
                autoFetchOnInit = false
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            // 1) Preview does NOT save character until confirmed
            vm.previewArmoryUrl(realDrugFreeythUrl)
            runCurrent()
            assertNotNull(vm.uiState.value.armoryPreview)
            assertNull(vm.uiState.value.savedArmoryProfile)

            // 2) Confirm saves profile locally + to repo + sets remembered URL & timestamp
            vm.confirmSaveArmoryPreview()
            runCurrent()
            assertNull(vm.uiState.value.armoryPreview)
            val saved = vm.uiState.value.savedArmoryProfile
            assertNotNull(saved)
            assertEquals(realDrugFreeythUrl, saved!!.armoryUrl)
            assertEquals("Drug Freeyth", saved.cachedCharacter?.name)
            assertEquals(1_796_555_100_000L, saved.lastSuccessfulImportMs)
            assertEquals(WowRegion.EU, vm.uiState.value.region)
            assertEquals(WowRuleset.Normal, vm.uiState.value.ruleset)
            assertEquals(300, store.state.value.professionProfiles[saved.characterId]?.skillFor("Alchemy"))
            assertTrue(store.state.value.professionProfiles[saved.characterId]?.knownRecipeIds.isNullOrEmpty())

            // 3) Failed refresh (network error) preserves previous good snapshot & original timestamp
            nowMs = 1_796_555_900_000L
            nextFetchResult = Result.failure(IOException("no internet"))
            vm.refreshSavedArmoryProfile()
            runCurrent()
            assertNotNull(vm.uiState.value.armoryRefreshError)
            assertEquals("Drug Freeyth", vm.uiState.value.savedArmoryProfile?.cachedCharacter?.name)
            assertEquals(1_796_555_100_000L, vm.uiState.value.savedArmoryProfile?.lastSuccessfulImportMs)

            // 4) Incomplete response also preserves previous good snapshot & original timestamp
            nextFetchResult = Result.success(
                ArmoryHttpResponse(200, """<script>var characterProfileInitialState = {"character":{"name":""}};</script>""")
            )
            vm.refreshSavedArmoryProfile()
            runCurrent()
            assertTrue(vm.uiState.value.armoryRefreshError!!.contains("incomplete", ignoreCase = true))
            assertEquals("Drug Freeyth", vm.uiState.value.savedArmoryProfile?.cachedCharacter?.name)
            assertEquals(1_796_555_100_000L, vm.uiState.value.savedArmoryProfile?.lastSuccessfulImportMs)
            job.cancel()

            // 5) Simulated offline app restart (empty cloud repo, reloaded SharedPreferences)
            val reopenedStore = SharedPreferencesPersonalStore(ctx, prefsName)
            val offlineVm = MaruViewModel(
                repository = ArmoryTestFakeRepo(),
                marketClient = marketClient,
                currentUserId = "u1",
                personalStore = reopenedStore,
                armoryLinkClient = armoryClient,
                autoFetchOnInit = false
            )
            val offlineJob = backgroundScope.launch { offlineVm.uiState.collect() }
            runCurrent()
            assertEquals("Drug Freeyth", offlineVm.uiState.value.activeCharacter?.name)
            assertEquals(realDrugFreeythUrl, offlineVm.uiState.value.savedArmoryProfile?.armoryUrl)
            assertEquals(1_796_555_100_000L, offlineVm.uiState.value.savedArmoryProfile?.lastSuccessfulImportMs)
            offlineJob.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun saveArmoryLinkOnlyNeverClaimsImportSucceeded() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val store = InMemoryPersonalStore()
            val vm = MaruViewModel(
                repository = ArmoryTestFakeRepo(),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                currentUserId = "u1",
                personalStore = store,
                autoFetchOnInit = false
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            assertTrue(vm.saveArmoryLinkOnly(realDrugFreeythUrl).isSuccess)
            runCurrent()
            val saved = vm.uiState.value.savedArmoryProfile
            assertNotNull(saved)
            assertFalse(saved!!.hasImportedSnapshot)
            assertNull(saved.cachedCharacter)
            assertNull(saved.lastSuccessfulImportMs)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // =========================================================================
    // 3. AUCTIONS DIAGNOSTICS, EU NORMAL HONESTY & RULESET ISOLATION TESTS
    // =========================================================================

    @Test
    fun defaultMarketClientReportsEuNormalPricingUnavailableWithClearDiagnostics() = runTest {
        val client = SaddlebagAndNewsClient(clockMillis = { 1_796_555_000_000L })
        val bundle = client.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)

        assertTrue(bundle.refreshFailed)
        assertFalse(bundle.isLiveApi)
        assertEquals("EU Normal pricing unavailable", bundle.sourceSummary)
        assertEquals(MarketRefreshOutcome.PROVIDER_UNSUPPORTED, bundle.diagnostics.outcome)
        assertEquals(0, bundle.diagnostics.usableQuoteCount)
        assertTrue(bundle.diagnostics.technicalDetails.contains("itemdata", ignoreCase = true))
        assertTrue(bundle.diagnostics.technicalDetails.contains("discord_consent", ignoreCase = true))
        assertTrue(bundle.items.values.all { !it.hasObservedQuote && it.minBuyoutCopper == null })
    }

    @Test
    fun auctionsClientDistinguishesAllFailureAndSuccessOutcomesAndRedactsSecrets() = runTest {
        // 1) Network failure + secret redaction
        val netClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ -> Result.failure(IOException("timeout token=supersecret123")) }
        )
        val netBundle = netClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)
        assertEquals(MarketRefreshOutcome.NETWORK_FAILURE, netBundle.diagnostics.outcome)
        assertNull(netBundle.diagnostics.httpStatus)
        assertFalse(netBundle.diagnostics.technicalDetails.contains("supersecret123"))
        assertTrue(netBundle.diagnostics.technicalDetails.contains("[redacted]"))

        // 2) Provider HTTP error (e.g. HTTP 400)
        val httpErrClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ -> Result.failure(MarketHttpException(400, "Invalid parameter types")) }
        )
        val httpErrBundle = httpErrClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)
        assertEquals(MarketRefreshOutcome.PROVIDER_HTTP_ERROR, httpErrBundle.diagnostics.outcome)
        assertEquals(400, httpErrBundle.diagnostics.httpStatus)

        // 3) HTTP 200 with zero quotes
        val zeroClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ -> Result.success("""{"data":[]}""") }
        )
        val zeroBundle = zeroClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)
        assertEquals(MarketRefreshOutcome.EMPTY_ZERO_QUOTES, zeroBundle.diagnostics.outcome)
        assertEquals(200, zeroBundle.diagnostics.httpStatus)
        assertEquals(0, zeroBundle.diagnostics.usableQuoteCount)

        // 4a) HTTP 200 with HTML instead of JSON -> Unrecognized format
        val htmlClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ -> Result.success("<html><body>502 Bad Gateway</body></html>") }
        )
        val htmlBundle = htmlClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)
        assertEquals(MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS, htmlBundle.diagnostics.outcome)

        // 4b) HTTP 200 with decimal gold units (12.3456) instead of integer copper -> Unrecognized units!
        val decimalGoldClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ ->
                Result.success("""{"data":[{"itemID":13468,"minPrice":12.3456,"quantity":5}]}""")
            }
        )
        val decimalBundle = decimalGoldClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)
        assertEquals(MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS, decimalBundle.diagnostics.outcome)
        assertNull(decimalBundle.items.getValue(13468).minBuyoutCopper)

        // 5) Verified integer-copper per-unit buyout
        val okClient = SaddlebagAndNewsClient(
            providerQuoteProvenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            saddlebagFetcher = { _, _, _ ->
                Result.success("""{"data":[{"itemID":13468,"minPrice":950000,"quantity":12}]}""")
            }
        )
        val okBundle = okClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.Normal)
        assertEquals(MarketRefreshOutcome.VERIFIED_QUOTES, okBundle.diagnostics.outcome)
        assertEquals(1, okBundle.diagnostics.usableQuoteCount)
        assertEquals(950000L, okBundle.items.getValue(13468).minBuyoutCopper)
    }

    @Test
    fun lateEuPvpResponseNeverOverwritesEuNormalAndPreservesPriorVerifiedEuNormalQuote() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val pvpDeferred = CompletableDeferred<Result<String>>()
            val repo = ArmoryTestFakeRepo(
                UserPreferences(id = "u1", userId = "u1", defaultRegion = "EU", defaultRuleset = "PvP", defaultFaction = "HORDE")
            )
            var nowMs = 1_796_555_000_000L
            var normalShouldFail = false
            val marketClient = SaddlebagAndNewsClient(
                clockMillis = { nowMs },
                providerQuoteProvenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                ioDispatcher = dispatcher,
                saddlebagFetcher = { _, ruleset, _ ->
                    when (ruleset) {
                        WowRuleset.PvP -> pvpDeferred.await()
                        WowRuleset.Normal -> if (normalShouldFail) {
                            Result.failure(MarketHttpException(503, "Service unavailable"))
                        } else {
                            Result.success("""{"data":[{"itemID":13468,"minPrice":820000,"quantity":9}]}""")
                        }
                        else -> Result.failure(IOException("unused"))
                    }
                },
            )
            val vm = MaruViewModel(
                repository = repo,
                marketClient = marketClient,
                currentUserId = "u1",
                clockMillis = { nowMs },
                autoFetchOnInit = false
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            // Start in-flight EU PvP fetch
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.PvP)
            runCurrent()

            // Switch to EU Normal and explicitly refresh -> receives verified EU Normal quote at t0
            vm.updateRegionRulesetFaction(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            runCurrent()
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            runCurrent()
            assertEquals(820000L, vm.uiState.value.marketItems[13468]?.minBuyoutCopper)
            assertEquals(1_796_555_000_000L, vm.uiState.value.marketItems[13468]?.observedAtEpochMs)

            // Delayed EU PvP quote arrives with a different price -> MUST NOT overwrite EU Normal!
            pvpDeferred.complete(Result.success("""{"data":[{"itemID":13468,"minPrice":111111,"quantity":99}]}"""))
            runCurrent()
            assertEquals(WowRuleset.Normal, vm.uiState.value.ruleset)
            assertEquals(820000L, vm.uiState.value.marketItems[13468]?.minBuyoutCopper)
            assertEquals(WowRuleset.Normal, vm.uiState.value.marketItems[13468]?.observedRuleset)

            // Subsequent EU Normal failure -> preserves 820000c with ORIGINAL timestamp & marks stale
            nowMs = 1_796_555_600_000L
            normalShouldFail = true
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal)
            runCurrent()
            val retained = vm.uiState.value.marketItems.getValue(13468)
            assertTrue(retained.isStale)
            assertEquals(820000L, retained.minBuyoutCopper)
            assertEquals(1_796_555_000_000L, retained.observedAtEpochMs)
            assertEquals(MarketRefreshOutcome.PROVIDER_HTTP_ERROR, vm.uiState.value.marketDiagnostics?.outcome)
            assertEquals(1_796_555_000_000L, vm.uiState.value.marketDiagnostics?.retainedVerifiedAtEpochMs)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // =========================================================================
    // 4. COMPOSE UI TESTS (Details Diagnostics Button & Primary Armory Layout)
    // =========================================================================

    @Test
    fun auctionsScreenShowsShortSummaryAndDetailsButtonRevealsDiagnostics() {
        val diag = MarketRefreshDiagnostics(
            outcome = MarketRefreshOutcome.PROVIDER_UNSUPPORTED,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            playerSummary = "EU Normal pricing unavailable",
            technicalDetails = "Saddlebag /itemdata returned HTTP 400 and /listings requires discord_consent.",
            endpointLabel = "Saddlebag Exchange WoW: Forever API",
            httpStatus = null,
            responseFormatSummary = "No unauthenticated per-unit buyout endpoint",
            usableQuoteCount = 0,
            attemptedAtEpochMs = 1_796_555_000_000L
        )
        composeRule.setContent {
            MaruTheme {
                AuctionsScreen(
                    uiState = MaruUiState(
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        marketSourceSummary = "EU Normal pricing unavailable",
                        marketDiagnostics = diag
                    ),
                    onRefreshMarket = {},
                    onInspectMarketItem = {}
                )
            }
        }
        composeRule.onNodeWithTag("market_diagnostics_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("market_diagnostics_details_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("market_diagnostics_details_button").performClick()
        composeRule.onNodeWithTag("market_diagnostics_details_panel").assertIsDisplayed()
    }

    @Test
    fun armoryScreenDisplaysSavedProfileWithRefreshOpenOnBlizzardAndCollapsedOtherImports() {
        val saved = SavedArmoryProfileRecord(
            armoryUrl = realDrugFreeythUrl,
            locale = "de-de",
            characterId = "armory_eu_drug-freeyth",
            cachedCharacter = ForeverCharacter(
                id = "armory_eu_drug-freeyth",
                name = "Drug Freeyth",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.SHAMAN,
                spec = "Enhancement",
                level = 51,
                averageItemLevel = 0,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY,
                talentsSummary = "Enhancement (12/26/8)"
            ),
            localizedClassName = "Schamane",
            raceName = "Orc",
            guildName = "People Centered Violence",
            lastSuccessfulImportMs = 1_796_555_000_000L
        )
        composeRule.setContent {
            MaruTheme {
                ArmoryScreen(
                    uiState = MaruUiState(
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        characters = listOfNotNull(saved.cachedCharacter),
                        activeCharacter = saved.cachedCharacter,
                        savedArmoryProfile = saved
                    ),
                    onSelectCharacter = {},
                    onDeleteCharacter = {},
                    onPreviewArmoryUrl = {},
                    onConfirmSaveArmoryPreview = {},
                    onSaveArmoryLinkOnly = { Result.success(Unit) },
                    onDismissArmoryPreview = {},
                    onRefreshSavedArmory = {},
                    onImportText = {},
                    onUpdateRegionRulesetFaction = { _, _, _ -> },
                    onOpenSimTab = {}
                )
            }
        }
        composeRule.onNodeWithTag("saved_armory_profile_card").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_open_blizzard_button").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_last_updated_text").assertIsDisplayed()
        // /simc & WoWSims stay tucked under "Other import options" until expanded
        composeRule.onNodeWithTag("simc_import_input").assertDoesNotExist()
        composeRule.onNodeWithTag("armory_lazy_column").performScrollToKey("other_import_options_card")
        composeRule.onNodeWithText("Other import options").assertExists()
    }

    private fun buildArmoryHtmlFixture(
        name: String,
        surname: String,
        level: Int,
        includeOffHand: Boolean = false,
        includeChest: Boolean = true
    ): String {
        val chestJson = if (includeChest) {
            ""","chest":{"id":17777,"slot":{"type":"CHEST"},"quality":{"type":"RARE"},"name":"Unerbittliche Kette","armor":{"value":274},"stats":[{"type":{"type":"STAMINA"},"value":10}]}"""
        } else ""
        val offHandJson = if (includeOffHand) {
            ""","offHand":{"id":12345,"slot":{"type":"OFF_HAND"},"quality":{"type":"RARE"},"name":"Test Shield","armor":{"value":1000}}"""
        } else ""
        return """
            <!doctype html>
            <html><body>
            <script id="character-profile-mount-initial-state">
            var characterProfileInitialState = {
              "character": {
                "name": "$name",
                "surname": "$surname",
                "level": $level,
                "class": {"enum": "SHAMAN", "id": 7, "name": "Schamane", "slug": "shaman"},
                "race": {"enum": "ORC", "name": "Orc"},
                "faction": {"enum": "HORDE", "name": "Horde"},
                "guild": {"name": "People Centered Violence"},
                "region": "eu",
                "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
                "avatar": {"url": "https://render.worldofwarcraft.com/forever-eu/character/6949/107/9552747-avatar.jpg"},
                "lastUpdatedTimestamp": {"epoch": 1796554057000, "iso8601": "2026-12-06T10:47:37Z"},
                "specs": [
                  {"id": "elemental-combat", "name": "Elementarkampf", "spentPoints": 12},
                  {"id": "enhancement", "name": "Verstärkung", "spentPoints": 26},
                  {"id": "restoration", "name": "Wiederherstellung", "spentPoints": 8}
                ],
                "professions": {
                  "primaries": [
                    {"name": "Alchemy", "tiers": [{"skillPoints": 300, "maxSkillPoints": 300}]},
                    {"name": "Herbalism", "tiers": [{"skillPoints": 300, "maxSkillPoints": 300}]}
                  ],
                  "secondaries": [
                    {"name": "Cooking", "tiers": [{"skillPoints": 300, "maxSkillPoints": 300}]}
                  ]
                },
                "stats": {
                  "overview": [
                    {"enum": "HEALTH", "value": {"type": "WHOLE", "value": 2212}},
                    {"enum": "MANA", "value": {"type": "WHOLE", "value": 3709}},
                    {"enum": "STRENGTH", "details": {"base": {"value": 77}}, "value": {"value": 97}},
                    {"enum": "INTELLECT", "details": {"base": {"value": 70}}, "value": {"value": 180}},
                    {"enum": "AGILITY", "details": {"base": {"value": 42}}, "value": {"value": 77}},
                    {"enum": "STAMINA", "details": {"base": {"value": 82}}, "value": {"value": 105}},
                    {"enum": "SPIRIT", "details": {"base": {"value": 87}}, "value": {"value": 102}},
                    {"enum": "CRITICALSTRIKE", "value": {"value": 11.6153}}
                  ],
                  "groups": [
                    {"name": "General", "stats": [{"enum": "ITEMLEVEL", "value": {"type": "WHOLE"}}]},
                    {"name": "Attack", "stats": [{"enum": "ATTACKPOWER", "value": {"value": 552}}]},
                    {"name": "Spell", "stats": [{"enum": "SPELLPOWER", "value": {"value": 147}}]},
                    {"name": "Defense", "stats": [{"enum": "ARMOR", "value": {"value": 1058}}]}
                  ]
                },
                "gear": {
                  "head": {
                    "id": 10033,
                    "slot": {"type": "HEAD"},
                    "quality": {"type": "UNCOMMON"},
                    "name": "Rotes Magiestoffstirnband",
                    "armor": {"value": 51},
                    "stats": [
                      {"type": {"type": "INTELLECT"}, "value": 20},
                      {"type": {"type": "SPELL_POWER"}, "value": 19}
                    ]
                  },
                  "weapon": {
                    "id": 17730,
                    "slot": {"type": "MAIN_HAND"},
                    "quality": {"type": "RARE"},
                    "name": "Gatorbiss-Axt",
                    "enchantments": [{"display_string": "Windfuror 3"}],
                    "weapon": {"dps": {"value": 45.78125}}
                  }$chestJson$offHandJson
                }
              }
            };
            </script>
            </body></html>
        """.trimIndent()
    }
}

private class ArmoryTestFakeRepo(
    initialPrefs: UserPreferences? = UserPreferences(
        id = "u1", userId = "u1", defaultRegion = "EU", defaultRuleset = "Normal", defaultFaction = "HORDE"
    )
) : MaruRepository {
    private val prefs = MutableStateFlow(initialPrefs)
    private val chars = MutableStateFlow<List<ForeverCharacter>>(emptyList())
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
        prefs.value = UserPreferences("u1", "u1", region.code, ruleset.apiName, faction.name, activeCharacterId)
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
