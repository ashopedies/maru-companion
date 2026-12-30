package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuctionUpgradeScan
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.data.isVerifiedAhGearOffer
import com.example.data.matchingScoreProfile
import com.example.domain.ArmorType
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DataFreshnessTier
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterStats
import com.example.domain.ClassEquipmentRules
import com.example.domain.DownrankSpellRow
import com.example.domain.DungeonDropCatalog
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.GearCategoryFilter
import com.example.domain.GearComparisonReliability
import com.example.domain.GearComparisonVerdict
import com.example.domain.GearFilterSlot
import com.example.domain.GearMaruCallout
import com.example.domain.GearMaruVoice
import com.example.domain.GearScore
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldEngine
import com.example.domain.PoiseWeightsResolver
import com.example.domain.RandomSuffixResolver
import com.example.domain.SimEngine
import com.example.domain.UnscoredEffectWarningDetail
import com.example.domain.UpgradeCandidateResult
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.gainPerGold
import com.example.ui.KNOWN_AH_ITEMS_ONLY_TEXT
import com.example.ui.LOADING_SAVED_AUCTIONS_TEXT
import com.example.ui.MaruUiState
import com.example.ui.PoiseImportState
import com.example.ui.components.AnimatedRollUpMetricText
import com.example.ui.components.CompactExternalLinkButton
import com.example.ui.components.CompactStatCapsSummary
import com.example.ui.components.GearCategorySegmentedRow
import com.example.ui.components.GearSourceAndSortBar
import com.example.ui.components.GearTopMaruCalloutBanner
import com.example.ui.components.HearthItemSummaryRow
import com.example.ui.components.HearthMetaPill
import com.example.ui.components.HearthScanProgressArc
import com.example.ui.components.MaruCard
import com.example.ui.components.MaruFreshnessScanButton
import com.example.ui.components.MaruGuideBanner
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.rememberFreshnessClockMs
import com.example.ui.components.SectionHeader
import com.example.ui.components.SpecMicroIcon
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.components.itemRarityColor
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruSegmentedButtonColors
import com.example.ui.theme.maruSwitchColors
import com.example.ui.theme.maruTabularFontFamily
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimScreen(
    uiState: MaruUiState,
    onOpenArmory: () -> Unit,
    onSetLeveling: (Boolean) -> Unit = {},
    onSetPlayIntent: (CharacterPlayIntent) -> Unit = {},
    onScanAhUpgrades: ((Boolean) -> Unit)? = null,
    onLoadItemPriceHistory: (suspend (Int) -> com.example.domain.ItemPriceHistoryRecord?)? = null,
    onToggleWatchItem: ((Int) -> Unit)? = null,
    onImportPoiseZip: (() -> Unit)? = null,
    onSetUsePoiseWeights: ((Boolean) -> Unit)? = null,
    onSetPoiseScaleKey: ((String?) -> Unit)? = null,
    onClearPoiseImportError: (() -> Unit)? = null,
    onClearPoiseImportStatus: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    currentEpochDay: Long? = null,
    /** Fixed clock for previews and tests; leave null for the clock that ticks once a minute. */
    nowMs: Long? = null
) {
    val activeChar = uiState.activeCharacter
    val simResult = uiState.simResult
    val reducedMotion = rememberReducedMotion()
    var inspectedOffer by remember(activeChar?.id) {
        mutableStateOf<UpgradeCandidateResult?>(null)
    }

    if (activeChar == null || simResult == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MaruGuideBanner(
                avatarRes = R.drawable.img_maru_anime_armory_1796557524106,
                title = "Ready to gear up!",
                message = "Choose or import a character to inspect stat caps, Auction House upgrades, stat weights, and spell downranking."
            )
            Button(
                onClick = onOpenArmory,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("sim_empty_open_armory")
            ) {
                Icon(Icons.Filled.PersonAdd, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Choose or import character")
            }
        }
        return
    }

    val isLeveling = uiState.simConfig.levelingMode ?: (uiState.simConfig.leveling || activeChar.level < 60)
    val effectiveConfig = remember(uiState.simConfig, isLeveling) {
        if (uiState.simConfig.leveling == isLeveling && uiState.simConfig.levelingMode == isLeveling) {
            uiState.simConfig
        } else {
            uiState.simConfig.copy(
                leveling = isLeveling,
                levelingMode = isLeveling,
                bossLevelDelta = if (isLeveling) 0 else 3
            )
        }
    }
    val activeSaved = remember(activeChar, uiState.savedArmoryProfile) {
        matchingScoreProfile(activeChar, uiState.savedArmoryProfile)
    }
    val normalizedSpec = remember(activeChar.spec) {
        activeChar.spec.takeIf { it.isNotBlank() }?.let {
            ItemDisplayResolver.canonicalSpecName(it)
                .takeUnless { s -> s.equals("Unknown", ignoreCase = true) }
        }
    }
    val activeScorer = remember(
        activeChar,
        effectiveConfig,
        activeSaved,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        gearScoreFor(
            character = activeChar,
            config = effectiveConfig,
            saved = activeSaved,
            intent = uiState.activePlayIntent,
            poisePackage = uiState.poisePackage,
            poiseSelection = uiState.activePoiseSelection
        )
    }

    val context = LocalContext.current.applicationContext
    val scanner = remember(context, uiState.marketSourceId) {
        val source: com.example.data.MarketPriceSource = when (uiState.marketSourceId) {
            com.example.domain.MarketPriceSourceId.UMBRAL -> com.example.data.UmbralMarketClient(context)
            com.example.domain.MarketPriceSourceId.AHLEDGER -> com.example.data.AhLedgerMarket(context)
        }
        AuctionUpgradeScan(context, source)
    }
    val uri = LocalUriHandler.current
    val catalogVersion by MakeGoldEngine.catalogVersionFlow.collectAsState()
    val upgradeDbRevision by ItemDisplayResolver.upgradeDbRevision.collectAsState()
    LaunchedEffect(context) {
        MakeGoldEngine.ensureForeverDropRatesLoaded(context.assets)
    }

    var localScan by remember(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        mutableStateOf<UpgradeScanResult?>(null)
    }
    var scanRequestSeq by remember(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        mutableIntStateOf(0)
    }
    var scanRequestRefresh by remember(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        mutableStateOf(true)
    }
    var localLoading by remember(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        mutableStateOf(false)
    }
    var localError by remember(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        mutableStateOf<String?>(null)
    }

    fun triggerScan(refresh: Boolean) {
        scanRequestRefresh = refresh
        scanRequestSeq++
    }

    // Runs when user taps Scan/Refresh or when an offline local rescore is triggered below.
    LaunchedEffect(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection,
        scanRequestSeq
    ) {
        if (scanRequestSeq == 0) return@LaunchedEffect
        val wantsRefresh = scanRequestRefresh
        if (onScanAhUpgrades != null) {
            onScanAhUpgrades(wantsRefresh)
        } else {
            localLoading = true
            localError = null
            try {
                val observedNames = buildList {
                    uiState.marketItems.values.forEach { snap ->
                        if (snap.name.isNotBlank()) add(snap.name)
                    }
                    uiState.characters.forEach { hero ->
                        hero.equippedItems.forEach { equipped ->
                            if (equipped.name.isNotBlank()) add(equipped.name)
                        }
                    }
                    uiState.activeSyndicatorSnapshot?.observedItemNames?.forEach { name ->
                        if (name.isNotBlank()) add(name)
                    }
                }
                localScan = scanner.run(
                    character = activeChar,
                    config = effectiveConfig,
                    refresh = wantsRefresh,
                    profile = uiState.savedArmoryProfile,
                    intent = uiState.activePlayIntent,
                    observedItemNames = observedNames,
                    poisePackage = uiState.poisePackage,
                    poiseSelection = uiState.activePoiseSelection
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                localError = e.localizedMessage ?: "Scan unavailable"
            } finally {
                localLoading = false
            }
        }
    }

    val scan = if (onScanAhUpgrades != null) uiState.ahUpgradeScan else localScan
    val isRestoringSavedAuctions = onScanAhUpgrades != null && uiState.isRestoringAhUpgrades
    val isKnownItemsOnly = onScanAhUpgrades != null && uiState.isAhUpgradeKnownItemsOnly
    val isScanRunning = if (onScanAhUpgrades != null) uiState.isScanningAhUpgrades else localLoading
    val loading = isScanRunning || isRestoringSavedAuctions
    val error = if (onScanAhUpgrades != null) uiState.ahUpgradeScanError else localError

    val gearClockNowMs = rememberFreshnessClockMs(overrideNowMs = nowMs)
    val ahScopeKey = DataFreshnessPolicy.ahMarketScopeKey(
        activeChar.region,
        activeChar.ruleset,
        activeChar.faction
    )
    val gearScopeKey = DataFreshnessPolicy.gearScanScopeKey(
        activeChar.id,
        activeChar.region,
        activeChar.ruleset,
        activeChar.faction
    )
    val marketFreshness = uiState.sourceFreshness[ahScopeKey]
        ?: uiState.marketLastSyncedMs.takeIf { it > 0L }?.let { obs ->
            com.example.domain.PersistedSourceFreshness(
                scopeKey = ahScopeKey,
                sourceId = com.example.domain.FreshnessSource.AH_MARKET.id,
                lastSyncedAtMs = uiState.marketLastCheckedAtMs.takeIf { it > 0L } ?: obs,
                dataObservedAtMs = obs
            )
        }
    val gearFreshness = uiState.sourceFreshness[gearScopeKey]
    val gearEval = DataFreshnessPolicy.evaluateGearRecommendations(
        nowMs = gearClockNowMs,
        marketFreshness = marketFreshness,
        gearFreshness = gearFreshness,
        currentScoringProfileKey = uiState.currentGearScoringProfileKey,
        inMemoryScanObservedMs = scan?.observed,
        hasExactCurrentScanInMemory = uiState.hasExactGearScanForCurrentScoring ||
            (onScanAhUpgrades == null && scan != null),
        // Keeps the refresh button usable while saved auctions load.
        isScanning = isScanRunning,
        lastAttemptFailed = error != null || scan?.refreshFailed == true
    )
    val nextAhUpdateAtMs = uiState.marketNextUpdateAtMs?.takeIf {
        it > gearClockNowMs &&
            ahScopeKey == DataFreshnessPolicy.ahMarketScopeKey(uiState.region, uiState.ruleset, uiState.faction)
    }
    val hasCachedDb = remember(context, scan?.observed, loading, error) {
        scanner.hasCachedDatabase()
    }
    val hasCachedAhSnapshot = remember(
        context,
        activeChar.region,
        activeChar.ruleset,
        activeChar.faction,
        scan?.observed,
        loading,
        error
    ) {
        scanner.hasCachedMarketSnapshot(activeChar)
    }
    val autoRescoreAttemptKey = listOf(
        activeChar.id,
        activeChar.region.code,
        activeChar.ruleset.apiName,
        activeChar.faction.name,
        uiState.currentGearScoringProfileKey ?: activeScorer.profile.id,
        marketFreshness?.effectiveDataTimestampMs?.toString() ?: "0",
        scanner.databaseLastModifiedMillis().toString()
    ).joinToString("|")
    var lastAutoRescoreKey by remember { mutableStateOf<String?>(null) }
    var autoRescoreSawLoadingKey by remember { mutableStateOf<String?>(null) }
    var autoRescoreFailedKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(loading, lastAutoRescoreKey, autoRescoreAttemptKey, gearEval.isDerivedScoringOutdated) {
        if (loading && lastAutoRescoreKey == autoRescoreAttemptKey) {
            autoRescoreSawLoadingKey = autoRescoreAttemptKey
        } else if (!loading &&
            autoRescoreSawLoadingKey == autoRescoreAttemptKey &&
            gearEval.isDerivedScoringOutdated
        ) {
            autoRescoreFailedKey = autoRescoreAttemptKey
        }
    }

    val localRescoreReason = DataFreshnessPolicy.resolveGearLocalRescoreReason(
        hasCachedItemDatabase = hasCachedDb,
        hasCachedMarketSnapshot = hasCachedAhSnapshot,
        localRescoreFailed = gearEval.isDerivedScoringOutdated &&
            (autoRescoreFailedKey == autoRescoreAttemptKey || uiState.hasSavedAhRestoreFailed)
    )

    // Auto-rescore offline (zero network I/O) whenever Scoring outdated can be resolved
    // strictly from cached item DB + saved AH pool snapshot already on the phone.
    LaunchedEffect(
        gearEval.isDerivedScoringOutdated,
        localRescoreReason,
        loading,
        error,
        autoRescoreAttemptKey
    ) {
        if (gearEval.isDerivedScoringOutdated &&
            localRescoreReason == DataFreshnessPolicy.GearLocalRescoreReason.READY_LOCALLY &&
            !loading &&
            error == null &&
            lastAutoRescoreKey != autoRescoreAttemptKey
        ) {
            lastAutoRescoreKey = autoRescoreAttemptKey
            triggerScan(refresh = false)
        }
    }
    val candidateOffers = remember(scan) {
        val all = scan?.allRankedOffers.orEmpty()
        if (all.isNotEmpty()) all else scan?.offers.orEmpty()
    }
    val verifiedOffers = remember(candidateOffers, uiState.marketItems) {
        candidateOffers.filter { offer ->
            val probe = if (offer.metricDelta <= 0.0) offer.copy(metricDelta = 1.0) else offer
            isVerifiedAhGearOffer(probe, uiState.marketItems, allowSaved = true)
        }
    }
    var includeRandomSuffixBoes by rememberSaveable(activeChar.id) { mutableStateOf(true) }
    val allUnverifiedOffers = remember(scan, candidateOffers, uiState.marketItems) {
        val explicit = scan?.unverifiedOffers.orEmpty()
        val leftover = candidateOffers.filterNot { offer ->
            val probe = if (offer.metricDelta <= 0.0) offer.copy(metricDelta = 1.0) else offer
            isVerifiedAhGearOffer(probe, uiState.marketItems, allowSaved = true)
        }
        (explicit + leftover).distinctBy { it.offerIdentityKey }
    }
    val equippedBySlot = remember(activeChar.equippedItems) {
        activeChar.equippedItems.associateBy { it.slot }
    }
    val currentHitPct = activeSaved?.reportedStats?.hitPct

    val evaluatedRandomSuffixOffers = remember(allUnverifiedOffers, activeScorer, equippedBySlot, currentHitPct) {
        allUnverifiedOffers
            .filter { it.isRandomSuffixRollEstimate }
            .mapNotNull { offer ->
                val eval = GearUpgradeBrowser.evaluateOffer(
                    offer = offer,
                    scorer = activeScorer,
                    equipped = equippedBySlot[offer.item.slot],
                    currentHit = currentHitPct,
                    equippedBySlot = equippedBySlot
                )
                if (eval.isInvalidSwap) return@mapNotNull null
                val synced = offer.copy(
                    metricDelta = eval.deltaPoints,
                    pctGain = eval.gainPercent,
                    equippedScore = eval.equippedScore,
                    candidateScore = eval.candidateScore
                )
                synced to eval
            }
    }
    val randomSuffixRollOffers = remember(evaluatedRandomSuffixOffers) {
        evaluatedRandomSuffixOffers
            .filter { (_, eval) -> GearUpgradeBrowser.isPositiveUpgrade(eval.deltaPoints, eval.gainPercent) }
            .map { (synced, _) -> synced }
    }
    val unverifiedOffers = remember(allUnverifiedOffers, randomSuffixRollOffers, includeRandomSuffixBoes) {
        if (includeRandomSuffixBoes) {
            allUnverifiedOffers.filterNot { it.isRandomSuffixRollEstimate }
        } else {
            val positiveRandomIds = randomSuffixRollOffers.mapTo(mutableSetOf()) { it.item.itemId }
            allUnverifiedOffers.filter { !it.isRandomSuffixRollEstimate || it.item.itemId in positiveRandomIds }
        }
    }
    var showUnverifiedListings by remember(scan) { mutableStateOf(false) }

    val scoredVerifiedOffers = remember(verifiedOffers, activeScorer, equippedBySlot, currentHitPct) {
        verifiedOffers.mapNotNull { offer ->
            val eval = GearUpgradeBrowser.evaluateOffer(
                offer = offer,
                scorer = activeScorer,
                equipped = equippedBySlot[offer.item.slot],
                currentHit = currentHitPct,
                equippedBySlot = equippedBySlot
            )
            if (eval.isInvalidSwap) return@mapNotNull null
            val synced = offer.copy(
                metricDelta = eval.deltaPoints,
                pctGain = eval.gainPercent,
                equippedScore = eval.equippedScore,
                candidateScore = eval.candidateScore
            )
            synced to eval
        }
    }
    val rankedVerifiedOffers = remember(scoredVerifiedOffers) {
        scoredVerifiedOffers
            .filter { (_, eval) -> GearUpgradeBrowser.isPositiveUpgrade(eval.deltaPoints, eval.gainPercent) }
            .sortedWith(
                compareByDescending<Pair<UpgradeCandidateResult, GearUpgradeBrowser.UnifiedGearSwapEvaluation>> { (_, eval) ->
                    eval.ptsPerGold ?: 0.0
                }.thenByDescending { (_, eval) -> eval.deltaPoints }
            )
            .map { (offer, _) -> offer }
    }
    val nonUpgradeVerifiedOffers = remember(scoredVerifiedOffers) {
        scoredVerifiedOffers
            .filterNot { (_, eval) -> GearUpgradeBrowser.isPositiveUpgrade(eval.deltaPoints, eval.gainPercent) }
            .sortedByDescending { (_, eval) -> eval.deltaPoints }
            .map { (offer, _) -> offer }
    }
    var showNonUpgradeOptions by remember(scan) { mutableStateOf(false) }
    val offers = rankedVerifiedOffers
    val activeAhOffers = remember(offers, randomSuffixRollOffers, includeRandomSuffixBoes) {
        if (includeRandomSuffixBoes) offers + randomSuffixRollOffers else offers
    }

    // AH offers (verified + optional random-suffix estimates)
    val ahBrowserEntries = remember(activeAhOffers, activeScorer, equippedBySlot, currentHitPct, catalogVersion) {
        activeAhOffers.map { offer ->
            GearUpgradeBrowser.wrapAhOffer(
                offer = offer,
                scorer = activeScorer,
                equippedBySlot = equippedBySlot,
                currentHit = currentHitPct
            )
        }
    }
    // Few enough to score right away, so the tab opens with these while the database drops load.
    val curatedDungeonEntries = remember(
        activeChar,
        activeScorer,
        currentHitPct,
        uiState.activePlayIntent,
        catalogVersion,
        upgradeDbRevision
    ) {
        GearUpgradeBrowser.markMinorGains(
            entries = GearUpgradeBrowser.buildDungeonCatalogEntries(
                character = activeChar,
                scorer = activeScorer,
                currentHit = currentHitPct
            ),
            character = activeChar,
            scorer = activeScorer,
            currentHit = currentHitPct,
            playIntent = uiState.activePlayIntent
        )
    }
    val databaseDropsKey = remember(
        activeChar,
        effectiveConfig,
        activeSaved,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection,
        currentHitPct,
        catalogVersion,
        upgradeDbRevision
    ) {
        DungeonDropCatalog.Key(
            character = activeChar,
            scoringInputs = listOf(
                effectiveConfig,
                activeSaved,
                uiState.activePlayIntent,
                uiState.poisePackage,
                uiState.activePoiseSelection
            ),
            currentHit = currentHitPct,
            databaseRevision = upgradeDbRevision,
            dropRatesRevision = catalogVersion
        )
    }
    var loadedDatabaseDrops by remember(databaseDropsKey) {
        mutableStateOf(DungeonDropCatalog.cached(databaseDropsKey))
    }
    LaunchedEffect(databaseDropsKey) {
        if (loadedDatabaseDrops == null) {
            loadedDatabaseDrops = withContext(Dispatchers.Default) {
                DungeonDropCatalog.load(databaseDropsKey, activeScorer, uiState.activePlayIntent)
            }
        }
    }
    var includeRaids by rememberSaveable(activeChar.id) { mutableStateOf(false) }
    val dungeonEntries = remember(curatedDungeonEntries, loadedDatabaseDrops, includeRaids) {
        val all = DungeonDropCatalog.markLowDungeons(
            entries = curatedDungeonEntries + loadedDatabaseDrops?.entries.orEmpty(),
            characterLevel = activeChar.level,
            dungeonTopLevels = loadedDatabaseDrops?.dungeonTopLevels.orEmpty()
        )
        if (includeRaids) all else GearUpgradeBrowser.withoutRaidDrops(all)
    }
    val combinedEntries = remember(ahBrowserEntries, dungeonEntries) {
        ahBrowserEntries + dungeonEntries
    }

    var sourceFilterName by rememberSaveable(activeChar.id) { mutableStateOf(GearUpgradeBrowser.DEFAULT_SOURCE.name) }
    var sortOrdersBySourceRaw by rememberSaveable(activeChar.id) {
        mutableStateOf(GearUpgradeBrowser.encodeSortOrdersBySource(GearUpgradeBrowser.defaultSortOrdersBySource()))
    }
    var categoryFilterName by rememberSaveable(activeChar.id) { mutableStateOf(GearCategoryFilter.ALL.name) }
    var focusedSlotFilterName by rememberSaveable(activeChar.id) { mutableStateOf<String?>(null) }
    var capBarsExpanded by rememberSaveable(activeChar.id) { mutableStateOf(false) }

    val sourceFilter = remember(sourceFilterName) {
        GearUpgradeBrowser.resolveSourceFilter(sourceFilterName)
    }
    val sortOrdersBySource = remember(sortOrdersBySourceRaw) {
        GearUpgradeBrowser.decodeSortOrdersBySource(sortOrdersBySourceRaw)
    }
    val effectiveSortOrder = remember(sourceFilter, sortOrdersBySource) {
        GearUpgradeBrowser.effectiveSortOrder(
            sourceFilter,
            sortOrdersBySource[sourceFilter] ?: GearUpgradeBrowser.defaultSortOrder(sourceFilter)
        )
    }
    val categoryFilter = remember(categoryFilterName) {
        GearCategoryFilter.entries.firstOrNull { it.name == categoryFilterName } ?: GearCategoryFilter.ALL
    }
    val focusedSlotFilter = remember(focusedSlotFilterName) {
        focusedSlotFilterName?.let { name ->
            GearFilterSlot.entries.firstOrNull { it.name == name && it != GearFilterSlot.ALL }
        }
    }
    val basePages = remember(combinedEntries, sourceFilter, categoryFilter, effectiveSortOrder) {
        GearUpgradeBrowser.pageUpgradeEntries(
            entries = combinedEntries,
            sourceFilter = sourceFilter,
            categoryFilter = categoryFilter,
            sortOrder = effectiveSortOrder
        )
    }
    val upgradePages = remember(basePages, focusedSlotFilter) {
        if (focusedSlotFilter == null) {
            basePages
        } else {
            GearUpgradeBrowser.pageUpgradeEntries(
                entries = combinedEntries,
                sourceFilter = sourceFilter,
                slotFilter = focusedSlotFilter,
                categoryFilter = categoryFilter,
                sortOrder = effectiveSortOrder
            )
        }
    }
    var shownPageCount by rememberSaveable(
        activeChar.id,
        sourceFilter,
        categoryFilter,
        focusedSlotFilter,
        effectiveSortOrder,
        includeRaids
    ) { mutableIntStateOf(1) }
    val baseDisplayedEntries = remember(basePages) { basePages.shown(1) }
    val displayedEntries = remember(upgradePages, shownPageCount) { upgradePages.shown(shownPageCount) }

    val liveStatCaps = remember(
        activeChar,
        simResult.totalStats,
        effectiveConfig,
        activeScorer.role,
        uiState.activePlayIntent,
        activeSaved?.reportedStats
    ) {
        val capStats = if (activeChar.sourceType == com.example.domain.CharacterSourceType.BLIZZARD_ARMORY) {
            val gearOnly = activeChar.equippedItems.fold(CharacterStats()) { acc, item ->
                acc + GearUpgradeBrowser.resolveEquippedSlot(item).stats
            }
            activeChar.baseStats + gearOnly
        } else {
            simResult.totalStats
        }
        val reported = activeSaved?.reportedStats
        SimEngine.computeStatCaps(
            character = activeChar,
            stats = capStats,
            config = effectiveConfig,
            roleOverride = activeScorer.role,
            intent = uiState.activePlayIntent,
            reportedHitPct = reported?.hitPct,
            reportedCritPct = reported?.critPct,
            reportedArmor = reported?.armor?.toDouble(),
            reportedDodgePct = reported?.dodgePct,
            reportedParryPct = reported?.parryPct,
            reportedBlockPct = reported?.blockPct
        )
    }
    val marketPoolLabel = "${activeChar.region.code} ${activeChar.ruleset.apiName} · ${activeChar.faction.label}"
    val resolvedEpochDay = currentEpochDay ?: remember { GearMaruVoice.currentLocalDateEpochDay() }
    val topMaruCallout = remember(
        activeChar,
        baseDisplayedEntries,
        categoryFilter,
        uiState.ignoreRareTrinketsRingsRelicsForUpgradePrompts,
        uiState.marketItems,
        resolvedEpochDay
    ) {
        GearMaruVoice.resolveTopCallout(
            character = activeChar,
            displayedEntries = baseDisplayedEntries,
            categoryFilter = categoryFilter,
            ignoreRareTrinketsRingsRelics = uiState.ignoreRareTrinketsRingsRelicsForUpgradePrompts,
            marketItems = uiState.marketItems,
            epochDay = resolvedEpochDay
        )
    }

    var inspectedOfferHistory by remember(activeChar.id) {
        mutableStateOf<com.example.domain.ItemPriceHistoryRecord?>(null)
    }
    LaunchedEffect(inspectedOffer?.item?.itemId, onLoadItemPriceHistory) {
        val itemId = inspectedOffer?.item?.itemId?.takeIf { it > 0 }
        inspectedOfferHistory = if (itemId != null && onLoadItemPriceHistory != null) {
            onLoadItemPriceHistory(itemId)
        } else {
            null
        }
    }

    var inspectedUnscoredWarning by remember(activeChar.id) {
        mutableStateOf<UnscoredEffectWarningDetail?>(null)
    }

    inspectedUnscoredWarning?.let { warning ->
        AlertDialog(
            onDismissRequest = { inspectedUnscoredWarning = null },
            modifier = Modifier.testTag("gear_unscored_effect_dialog"),
            title = {
                Text(
                    text = warning.chipLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = warning.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    warning.affectedItems.forEach { affected ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${affected.roleLabel}: ${affected.itemName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            affected.flaggedLines.forEach { line ->
                                Text(
                                    text = "• $line",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (warning.notRelevantLines.isNotEmpty()) {
                        Column(
                            modifier = Modifier.testTag("gear_unscored_effect_not_relevant"),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Not relevant for your spec",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            warning.notRelevantLines.forEach { ignored ->
                                Text(
                                    text = "• ${ignored.itemName}: ${ignored.line}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { inspectedUnscoredWarning = null },
                    modifier = Modifier.testTag("gear_unscored_effect_dialog_close")
                ) {
                    Text("Got it")
                }
            }
        )
    }

    inspectedOffer?.let { offer ->
        val matchedHistory = inspectedOfferHistory?.takeIf { it.itemId == offer.item.itemId }
            ?: uiState.marketHistoriesByItemId[offer.item.itemId]
        val sheetData = buildUpgradeOfferSheetData(
            offer = offer,
            character = activeChar,
            marketPoolLabel = marketPoolLabel,
            observedAtEpochMs = scan?.observed,
            profileLabel = activeScorer.profile.displayName,
            marketItem = uiState.marketItems[offer.item.itemId],
            isOfflineOrCached = scan?.refreshFailed == true || !uiState.isLiveMarketApi,
            scorer = activeScorer,
            currentHit = currentHitPct,
            priceHistory = matchedHistory,
            showPriceHistory = matchedHistory != null,
            nowMs = gearClockNowMs,
            playIntent = uiState.activePlayIntent,
            marketSourceId = uiState.marketSourceId
        )
        MaruItemDetailSheet(
            data = sheetData,
            initialShowCompare = true,
            onDismiss = { inspectedOffer = null }
        )
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("sim_lazy_column"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Compact Cap-Aware Profile Header + Mode Toggle (no duplicate Maru avatar or char name)
        item(key = "gear_summary_and_caps") {
            MaruCard(
                accentBorder = MaterialTheme.maruColors.cardBorder,
                contentPadding = PaddingValues(10.dp),
                modifier = Modifier.testTag("gear_summary_and_caps_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AnimatedContent(
                        targetState = "${activeChar.id}|${activeChar.spec}|${activeScorer.profile.displayName}|$isLeveling",
                        transitionSpec = {
                            if (reducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                            }
                        },
                        label = "sim_spec_header_crossfade"
                    ) { _ ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SpecMicroIcon(
                                specName = normalizedSpec ?: activeScorer.profile.displayName,
                                wowClass = activeChar.wowClass,
                                iconSize = 18.dp,
                                modifier = Modifier.testTag("gear_spec_icon")
                            )
                            Text(
                                text = activeScorer.profile.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("gear_spec_profile_title")
                            )
                            Text(
                                text = "Lv ${activeChar.level}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }

                    val scoringSourceBadgeText = activeScorer.poiseContext?.let { poise ->
                        val scaleAlreadyNamed = poise.scaleName.isNotBlank() &&
                            activeScorer.profile.displayName.contains(poise.scaleName, ignoreCase = true)
                        if (scaleAlreadyNamed) {
                            "Active weights: Poise v${poise.addonVersion}"
                        } else {
                            "Active weights: Poise v${poise.addonVersion} · ${poise.scaleName}"
                        }
                    } ?: "Active weights: Maru Forever default"
                    Text(
                        text = scoringSourceBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("gear_scoring_source_badge")
                    )

                    // Active Leveling vs. Endgame Segmented Toggle
                    val modeSegmentColors = maruSegmentedButtonColors()
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gear_mode_toggle")
                    ) {
                        val modes = listOf(true to "Leveling", false to "Endgame")
                        modes.forEachIndexed { idx, (modeLeveling, label) ->
                            val selected = isLeveling == modeLeveling
                            SegmentedButton(
                                selected = selected,
                                onClick = { if (!selected) onSetLeveling(modeLeveling) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                                colors = modeSegmentColors,
                                modifier = Modifier.testTag(if (modeLeveling) "gear_mode_leveling" else "gear_mode_endgame")
                            ) {
                                Text(
                                    text = label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (GearScore.supportsPlayIntentOverride(activeChar.wowClass)) {
                        PlayIntentInlineSelector(
                            wowClass = activeChar.wowClass,
                            activeIntent = uiState.activePlayIntent,
                            onSelect = onSetPlayIntent
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

                    CompactStatCapsSummary(
                        statCaps = liveStatCaps,
                        targetLevel = activeChar.level + effectiveConfig.bossLevelDelta,
                        expanded = capBarsExpanded,
                        onToggleExpanded = { capBarsExpanded = !capBarsExpanded },
                        reducedMotion = reducedMotion
                    )

                    activeScorer.activeTalentDisclosure(activeChar)?.let { activeTalents ->
                        Text(
                            text = activeTalents,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("gear_active_talent_disclosure")
                        )
                    }
                }
            }
        }

        // 2. Gear Upgrades Heading, Unified Meta Card, Source Bar, and Conditional Filter Row
        item(key = "ah_upgrade_heading") {
            var scanDetailsExpanded by rememberSaveable(activeChar.id) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val curatedCountLabel = GearUpgradeBrowser.formatUpgradeCountSummary(
                    displayedCount = displayedEntries.size,
                    totalMatchingCount = upgradePages.totalCount,
                    sortOrder = effectiveSortOrder
                )
                val realmModeSummary = "$marketPoolLabel · ${if (isLeveling) "Leveling" else "Endgame"}"
                val activeTabSummary = "${sourceFilter.label} · ${effectiveSortOrder.label}"

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gear upgrades",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    val outdatedUnavailableReason = if (gearEval.isDerivedScoringOutdated) {
                        DataFreshnessPolicy.outdatedScoringReasonLabel(localRescoreReason)
                    } else {
                        null
                    }
                    val buttonLabelOverride = if (
                        gearEval.isDerivedScoringOutdated &&
                        localRescoreReason != DataFreshnessPolicy.GearLocalRescoreReason.READY_LOCALLY &&
                        gearEval.primaryButtonLabel == "Recalculate"
                    ) {
                        "Scan to update"
                    } else {
                        null
                    }
                    MaruFreshnessScanButton(
                        evaluation = gearEval.withNextUpdate(
                            nextUpdateAtMs = nextAhUpdateAtMs,
                            nowMs = maxOf(gearClockNowMs, uiState.marketLastCheckedAtMs)
                        ),
                        compact = true,
                        labelOverride = buttonLabelOverride,
                        secondaryTextOverride = outdatedUnavailableReason,
                        showSecondaryInline = gearEval.isFailed || gearEval.isDerivedScoringOutdated ||
                            nextAhUpdateAtMs != null,
                        reducedMotion = reducedMotion,
                        onClick = {
                            val marketObsMs = marketFreshness?.effectiveDataTimestampMs
                            val canLocalRecalc = gearEval.isDerivedScoringOutdated &&
                                gearEval.tier == DataFreshnessTier.REFRESH_USEFUL &&
                                marketObsMs != null &&
                                (gearClockNowMs - marketObsMs) < com.example.domain.FreshnessSource.AH_MARKET.freshThresholdMs &&
                                localRescoreReason == DataFreshnessPolicy.GearLocalRescoreReason.READY_LOCALLY
                            triggerScan(refresh = !canLocalRecalc)
                        },
                        modifier = Modifier.testTag("ah_upgrade_scan_button")
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gear_upgrade_meta_header")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = realmModeSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                                    .testTag("gear_upgrade_meta_row")
                            )
                            Text(
                                text = activeTabSummary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("gear_active_tab_summary")
                            )
                        }

                        val scanSummaryPrefix = when {
                            scan == null -> ""
                            sourceFilter == GearUpgradeSourceFilter.DUNGEONS -> "Drops & quests · "
                            else -> "AH ${formatRelativeAge(scan.observed, gearClockNowMs)} · "
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .then(
                                    if (scan != null) {
                                        Modifier.clickable(onClickLabel = "Toggle scan details") {
                                            scanDetailsExpanded = !scanDetailsExpanded
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                                .testTag("ah_upgrade_scan_age"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$scanSummaryPrefix$curatedCountLabel",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            if (scan != null) {
                                Text(
                                    text = if (scanDetailsExpanded) "Details ▴" else "Details ▾",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (sourceFilter != GearUpgradeSourceFilter.DUNGEONS &&
                            (scan != null || uiState.marketItems.isNotEmpty())
                        ) {
                            com.example.ui.components.MarketSourceAttributionLink(
                                sourceId = uiState.marketSourceId,
                                compact = true
                            )
                        }
                    }
                }

                scan?.let { result ->
                    val shortTime = DateFormat.getTimeInstance(DateFormat.SHORT)
                        .format(Date(result.observed))
                    if (scanDetailsExpanded) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val fixedOfferCount = offers.count { !it.isLiveListedSuffixVariant }
                                val suffixOfferCount = offers.count { it.isLiveListedSuffixVariant } + randomSuffixRollOffers.size
                                Text(
                                    text = "Observed $shortTime · ${result.scored} of ${result.totalListedEligible} listed items scored · $fixedOfferCount fixed AH + $suffixOfferCount suffix AH · ${dungeonEntries.count { !it.isMinorGain && !it.isLowDungeon }} drops",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("ah_upgrade_coverage")
                                )
                                if (nonUpgradeVerifiedOffers.isNotEmpty() && offers.isNotEmpty()) {
                                    FilterChip(
                                        selected = showNonUpgradeOptions,
                                        onClick = { showNonUpgradeOptions = !showNonUpgradeOptions },
                                        label = {
                                            Text(
                                                if (showNonUpgradeOptions) {
                                                    "Showing ${nonUpgradeVerifiedOffers.size} compare options"
                                                } else {
                                                    "Compare non-upgrades (${nonUpgradeVerifiedOffers.size})"
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("ah_upgrade_toggle_non_upgrades")
                                    )
                                }
                                if (unverifiedOffers.isNotEmpty()) {
                                    FilterChip(
                                        selected = showUnverifiedListings,
                                        onClick = { showUnverifiedListings = !showUnverifiedListings },
                                        label = {
                                            Text(
                                                if (showUnverifiedListings) {
                                                    "Showing ${unverifiedOffers.size} unverified"
                                                } else {
                                                    "Show unverified (${unverifiedOffers.size})"
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("ah_upgrade_toggle_unverified")
                                    )
                                }
                                if (result.skipReasons.isNotEmpty()) {
                                    Text(
                                        text = "${result.skipReasons.values.sum()} skipped: " +
                                            result.skipReasons.entries.sortedByDescending { it.value }
                                                .joinToString(" · ") { (reason, count) -> "$reason ($count)" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val unknownPlaceCount = loadedDatabaseDrops?.unknownPlaceCount ?: 0
                                if (sourceFilter == GearUpgradeSourceFilter.DUNGEONS && unknownPlaceCount > 0) {
                                    Text(
                                        text = "$unknownPlaceCount drops left out because the item data doesn't say where they drop.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("gear_unknown_place_drops")
                                    )
                                }
                                if (sourceFilter == GearUpgradeSourceFilter.DUNGEONS &&
                                    loadedDatabaseDrops?.isNewDungeonLootMissing == true
                                ) {
                                    Text(
                                        text = "Loot from the new Forever dungeons isn't in the item data yet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("gear_new_dungeon_loot_missing")
                                    )
                                }
                                Text(
                                    text = "Sorted by ${effectiveSortOrder.label}. Tap any item to inspect & compare stats.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                        }
                    }
                    if (result.refreshFailed) {
                        Text(
                            text = "Refresh failed. Showing the saved snapshot.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (sourceFilter == GearUpgradeSourceFilter.AH &&
                        activeAhOffers.isEmpty() &&
                        !isKnownItemsOnly &&
                        !loading
                    ) {
                        Text(
                            text = "No AH upgrades found among the scored items.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (sourceFilter == GearUpgradeSourceFilter.AH) {
                    val savedListNote = when {
                        isRestoringSavedAuctions -> LOADING_SAVED_AUCTIONS_TEXT
                        isKnownItemsOnly && !loading -> KNOWN_AH_ITEMS_ONLY_TEXT
                        else -> null
                    }
                    savedListNote?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("gear_saved_auctions_note")
                        )
                    }
                }

                if (GearScore.isAmbiguousHybridRole(activeChar, uiState.activePlayIntent)) {
                    val pickPrompt = when (activeChar.wowClass) {
                        com.example.domain.WowClass.WARRIOR -> "pick Solo damage or Tank above"
                        com.example.domain.WowClass.PALADIN, com.example.domain.WowClass.DRUID ->
                            "pick Solo damage, Healing, or Tank above"
                        else -> "pick Solo damage or Healing above"
                    }
                    Text(
                        text = "Role ambiguous · showing ${activeScorer.profile.displayName} ($pickPrompt)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("ah_upgrade_role_hint")
                    )
                }

                if (scan == null && error == null && !loading && sourceFilter != GearUpgradeSourceFilter.DUNGEONS) {
                    OutlinedButton(
                        onClick = { triggerScan(refresh = true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                    ) {
                        Text("Scan Auction House upgrades")
                    }
                }
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // Filter Row 1: Source (AH | Dungeons)
                GearSourceAndSortBar(
                    sourceFilter = sourceFilter,
                    onSelectSource = { nextSource -> sourceFilterName = nextSource.name }
                )

                // Filter Row 2: Category filter + Sort
                GearCategorySegmentedRow(
                    categoryFilter = categoryFilter,
                    onSelectCategory = { nextCategory ->
                        categoryFilterName = nextCategory.name
                        focusedSlotFilterName = null
                    },
                    sourceFilter = sourceFilter,
                    sortOrder = effectiveSortOrder,
                    onSelectSortOrder = { nextSort ->
                        val sanitized = GearUpgradeBrowser.effectiveSortOrder(sourceFilter, nextSort)
                        val updated = sortOrdersBySource + (sourceFilter to sanitized)
                        sortOrdersBySourceRaw = GearUpgradeBrowser.encodeSortOrdersBySource(updated)
                    }
                )

                if (sourceFilter == GearUpgradeSourceFilter.DUNGEONS) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = includeRaids,
                            onClick = { includeRaids = !includeRaids },
                            label = { Text("Include raids") },
                            modifier = Modifier.testTag("gear_include_raids")
                        )
                        GearUpgradeBrowser.formatHiddenUpgrades(
                            upgradePages.hiddenMinorCount,
                            upgradePages.hiddenLowDungeonCount
                        )?.let { hiddenLine ->
                            Text(
                                text = hiddenLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("gear_hidden_upgrades")
                            )
                        }
                    }
                    val hasItemDatabase = remember(upgradeDbRevision, hasCachedDb) {
                        hasCachedDb || ItemDisplayResolver.hasUpgradeDbItemDetails()
                    }
                    if (!hasItemDatabase) {
                        Text(
                            text = "The full dungeon list appears after your first gear refresh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("gear_dungeon_list_incomplete")
                        )
                    }
                }

                if (focusedSlotFilter != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = true,
                            onClick = { focusedSlotFilterName = null },
                            label = {
                                Text("Slot: ${focusedSlotFilter.displayLabel(activeChar.wowClass)}")
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear slot filter",
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("gear_focused_slot_chip")
                        )
                    }
                }
            }
        }

        if (topMaruCallout != null) {
            item(key = "gear_top_maru_callout") {
                GearTopMaruCalloutBanner(
                    callout = topMaruCallout,
                    onClick = {
                        when (val activeCallout = topMaruCallout) {
                            is GearMaruCallout.PowerJump -> {
                                baseDisplayedEntries
                                    .firstOrNull { it.offer.item.itemId == activeCallout.targetItemId }
                                    ?.let { target ->
                                        inspectedOffer = target.offer
                                    }
                            }
                            is GearMaruCallout.LaggingSlot -> {
                                val targetFilterSlot = GearFilterSlot.fromGearSlot(
                                    slot = activeCallout.slot,
                                    isTwoHanded = GearUpgradeBrowser.isMainHandTwoHanded(equippedBySlot)
                                )
                                focusedSlotFilterName = targetFilterSlot.name
                                sourceFilterName = GearUpgradeBrowser.sourceForSlot(
                                    entries = combinedEntries,
                                    current = sourceFilter,
                                    slotFilter = targetFilterSlot,
                                    categoryFilter = categoryFilter,
                                    sortOrder = effectiveSortOrder
                                ).name
                            }
                        }
                    }
                )
            }
        }

        val hasListFilter = focusedSlotFilter != null || categoryFilter != GearCategoryFilter.ALL
        // Without filters, the AH tab already explains an empty list next to its scan button.
        val showsEmptyCard = displayedEntries.isEmpty() && when (sourceFilter) {
            GearUpgradeSourceFilter.AH -> hasListFilter && !isRestoringSavedAuctions
            GearUpgradeSourceFilter.DUNGEONS -> loadedDatabaseDrops != null
        }
        if (showsEmptyCard) {
            item(key = "ah_upgrade_filtered_empty") {
                MaruCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = GearUpgradeBrowser.emptyListMessage(
                                sourceFilter = sourceFilter,
                                slotLabel = focusedSlotFilter?.displayLabel(activeChar.wowClass),
                                categoryFilter = categoryFilter,
                                hiddenMinorCount = upgradePages.hiddenMinorCount,
                                hiddenLowDungeonCount = upgradePages.hiddenLowDungeonCount
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (hasListFilter) {
                            TextButton(
                                onClick = {
                                    categoryFilterName = GearCategoryFilter.ALL.name
                                    focusedSlotFilterName = null
                                },
                                modifier = Modifier.testTag("gear_clear_filters")
                            ) {
                                Text("Clear filters")
                            }
                        }
                    }
                }
            }
        }

        val summaryShowsScanAge = scan != null &&
            scan.observed > 0L &&
            sourceFilter != GearUpgradeSourceFilter.DUNGEONS

        items(displayedEntries, key = { "${if (it.isAhOffer) "ah" else "cat"}_${it.offer.offerIdentityKey}" }) { entry ->
            GearUpgradeEntryCard(
                entry = entry,
                sourceFilter = sourceFilter,
                sortOrder = effectiveSortOrder,
                activeChar = activeChar,
                scorer = activeScorer,
                playIntent = uiState.activePlayIntent,
                equippedBySlot = equippedBySlot,
                marketItems = uiState.marketItems,
                marketHistory = uiState.marketHistoriesByItemId[entry.offer.item.itemId],
                marketSourceId = uiState.marketSourceId,
                scan = scan,
                summaryShowsScanAge = summaryShowsScanAge,
                nowMs = gearClockNowMs,
                isLiveMarketApi = uiState.isLiveMarketApi,
                currentHitPct = currentHitPct,
                isWatched = entry.offer.item.itemId in uiState.watchedItemIds ||
                    entry.offer.item.itemId in uiState.marketRadarPrefs.pinnedItemIds,
                reducedMotion = reducedMotion,
                onInspect = { inspectedOffer = entry.offer },
                onInspectUnscoredWarning = { inspectedUnscoredWarning = it },
                onToggleWatchItem = onToggleWatchItem,
                onOpenAhledger = { itemId, itemName ->
                    runCatching {
                        uri.openUri(uiState.marketSourceId.itemUrl(itemId, itemName))
                    }
                }
            )
        }

        if (upgradePages.hasMore(shownPageCount)) {
            item(key = "gear_show_more") {
                OutlinedButton(
                    onClick = { shownPageCount++ },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .testTag("gear_show_more")
                ) {
                    Text("Show more")
                }
            }
        }

        val shouldDisplayNonUpgrades = nonUpgradeVerifiedOffers.isNotEmpty() &&
            sourceFilter != GearUpgradeSourceFilter.DUNGEONS &&
            (showNonUpgradeOptions || offers.isEmpty())
        if (shouldDisplayNonUpgrades) {
            item(key = "ah_compare_options_header") {
                Text(
                    text = "Compare options",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("ah_upgrade_compare_header")
                )
            }
            items(nonUpgradeVerifiedOffers, key = { "compare_${it.offerIdentityKey}" }) { candidate ->
                val displayItemName = ItemDisplayResolver.displayOfferName(candidate, uiState.marketItems)
                val equippedForSlot = equippedBySlot[candidate.item.slot]
                val resolvedReplacedName = equippedForSlot
                    ?.let { ItemDisplayResolver.displayName(it, uiState.marketItems) }
                    ?: candidate.currentItemName
                val compareAssessment = remember(
                    candidate,
                    activeScorer,
                    equippedForSlot,
                    equippedBySlot,
                    currentHitPct,
                    activeChar,
                    uiState.activePlayIntent
                ) {
                    GearUpgradeBrowser.assessOffer(
                        offer = candidate,
                        scorer = activeScorer,
                        equipped = equippedForSlot,
                        currentHit = currentHitPct,
                        equippedBySlot = equippedBySlot,
                        character = activeChar,
                        playIntent = uiState.activePlayIntent
                    )
                }
                val hasScore = compareAssessment.canTrustScore &&
                    (candidate.metricDelta != 0.0 || candidate.equippedScore > 0.0 || candidate.candidateScore > 0.0)
                val signedScoreLabel = if (hasScore) {
                    val pct = if (candidate.gainPercent != 0.0 || candidate.equippedScore > 0.0) {
                        candidate.gainPercent
                    } else {
                        GearScore.computeGainPercent(candidate.equippedScore, candidate.candidateScore)
                    }
                    GearScore.formatGainPercentBadge(pct)
                } else {
                    "Can't tell"
                }
                val compareMarketDiff = remember(
                    activeChar.region,
                    activeChar.ruleset,
                    uiState.marketItems[candidate.item.itemId],
                    scan?.observed,
                    scan?.refreshFailed,
                    summaryShowsScanAge,
                    gearClockNowMs,
                    uiState.isLiveMarketApi
                ) {
                    GearUpgradeBrowser.resolveCardMarketAndAgeDiff(
                        activeRegion = activeChar.region,
                        activeRuleset = activeChar.ruleset,
                        marketItem = uiState.marketItems[candidate.item.itemId],
                        summaryScanObservedMs = scan?.observed,
                        summaryShowsScanAge = summaryShowsScanAge,
                        nowMs = gearClockNowMs,
                        isCachedFallback = scan?.refreshFailed == true || !uiState.isLiveMarketApi,
                        isSavedListing = candidate.isStaleListing,
                        formatAge = ::formatRelativeAge
                    )
                }
                MaruCard(
                    modifier = Modifier
                        .clickable(onClickLabel = "Compare $displayItemName with equipped") {
                            inspectedOffer = candidate
                        }
                        .testTag("gear_compare_card_${candidate.item.itemId}")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HearthItemSummaryRow(
                            name = displayItemName,
                            slot = candidate.item.slot,
                            rarity = candidate.item.rarity,
                            subtitle = "Replaces $resolvedReplacedName",
                            priceCopper = candidate.ahPriceCopper,
                            marketLabel = compareMarketDiff.marketLabel,
                            quoteAgeLabel = compareMarketDiff.quoteAgeLabel,
                            pointsDeltaLabel = signedScoreLabel,
                            isVerifiedPositiveDelta = false,
                            sourceLabel = candidate.item.sourceLocation.ifBlank { "Auction House" },
                            itemLevelLabel = GearUpgradeBrowser.formatItemLevelLabel(
                                itemId = candidate.item.itemId,
                                fallbackItemLevel = candidate.item.itemLevel
                            ),
                            itemLevelTag = "gear_item_level_${candidate.item.itemId}",
                            iconSize = 38.dp,
                            itemId = candidate.item.itemId.takeIf { it > 0 },
                            compactGearMode = true,
                            onItemNameClick = if (candidate.item.itemId > 0) {
                                { runCatching { uri.openUri(uiState.marketSourceId.itemUrl(candidate.item.itemId, displayItemName)) } }
                            } else null
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.testTag("gear_offer_verdict_${candidate.item.itemId}")
                            ) {
                                Text(
                                    text = "Compare",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = compareAssessment.explanation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        compareAssessment.unscoredEffectWarning?.let { warning ->
                            UnscoredEffectChip(
                                warning = warning,
                                itemId = candidate.item.itemId,
                                onClick = { inspectedUnscoredWarning = warning }
                            )
                        }
                    }
                }
            }
        }

        if (showUnverifiedListings && unverifiedOffers.isNotEmpty()) {
            item(key = "ah_unverified_header") {
                Text(
                    text = "Unverified listings (hidden by default)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.maruColors.volatilityAmber,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("ah_upgrade_unverified_header")
                )
            }
            items(unverifiedOffers, key = { "unverified_${it.offerIdentityKey}" }) { upgrade ->
                val displayItemName = ItemDisplayResolver.displayOfferName(upgrade, uiState.marketItems)
                val equippedForSlot = equippedBySlot[upgrade.item.slot]
                val resolvedReplacedName = equippedForSlot
                    ?.let { ItemDisplayResolver.displayName(it, uiState.marketItems) }
                    ?: upgrade.currentItemName
                val hasScore = upgrade.metricDelta != 0.0 || upgrade.equippedScore > 0.0 || upgrade.candidateScore > 0.0
                val scoreSummary = if (hasScore && abs(upgrade.metricDelta) >= 0.05) {
                    String.format(Locale.US, "%+.1f pts", upgrade.metricDelta)
                } else {
                    "Unscored"
                }
                MaruCard(
                    accentBorder = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.55f),
                    modifier = Modifier
                        .clickable(onClickLabel = "Compare $displayItemName with equipped") {
                            inspectedOffer = upgrade
                        }
                        .testTag("gear_upgrade_unverified_card_${upgrade.item.itemId}")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            com.example.ui.components.HearthItemIcon(
                                slot = upgrade.item.slot,
                                rarity = upgrade.item.rarity,
                                itemName = displayItemName,
                                size = 38.dp,
                                itemId = upgrade.item.itemId.takeIf { it > 0 }
                            )
                            Text(
                                text = displayItemName.ifBlank { "Item #${upgrade.item.itemId}" },
                                style = MaterialTheme.typography.titleMedium,
                                color = itemRarityColor(upgrade.item.rarity),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.16f),
                                modifier = Modifier.testTag("gear_offer_verdict_${upgrade.item.itemId}")
                            ) {
                                Text(
                                    text = "Compare",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.volatilityAmber,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val unverifiedIlvl = GearUpgradeBrowser.formatItemLevelLabel(
                            itemId = upgrade.item.itemId,
                            fallbackItemLevel = upgrade.item.itemLevel
                        )
                        Text(
                            text = listOfNotNull(
                                upgrade.item.slot.label,
                                unverifiedIlvl,
                                "Replaces $resolvedReplacedName"
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$scoreSummary · ${upgrade.ahPriceCopper?.let { formatGoldCompact(it) } ?: "No price"} · Unverified quote or stats",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. How gear is scored (Maru Forever stat weight model)
        item(key = "gear_score_weights") {
            MaruCard(modifier = Modifier.testTag("gear_weights_card")) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val poiseCtx = activeScorer.poiseContext
                    val importedPoise = uiState.poisePackage
                    val scoringHeaderSubtitle = buildString {
                        append(if (isLeveling) "Leveling" else "Endgame")
                        append(" · Lv ${activeChar.level}")
                        if (poiseCtx != null) {
                            append(" · Poise weights")
                        }
                    }
                    SectionHeader(
                        title = "How gear is scored",
                        subtitle = scoringHeaderSubtitle
                    )
                    val importingState = uiState.poiseImportState as? PoiseImportState.Importing
                    val isBusyImporting = uiState.isImportingPoiseZip || importingState != null
                    val importingMessage = importingState?.message ?: "Importing Poise ZIP…"
                    val successSummary = uiState.poiseImportStatus
                        ?: (uiState.poiseImportState as? PoiseImportState.Success)?.summary
                    if (importedPoise != null && onSetUsePoiseWeights != null) {
                        val classScales = importedPoise.scalesFor(activeChar.wowClass)
                        val hasClassScales = classScales.isNotEmpty()
                        val isPoiseEffectivelyChecked = hasClassScales && uiState.activePoiseSelection.usePoiseWeights
                        val resolvedPreviewScale = remember(
                            importedPoise,
                            activeChar,
                            uiState.activePlayIntent,
                            uiState.activePoiseSelection
                        ) {
                            PoiseWeightsResolver.resolveScaleForCharacter(
                                pkg = importedPoise,
                                hero = activeChar,
                                intent = uiState.activePlayIntent,
                                selection = uiState.activePoiseSelection
                            )
                        }
                        val poiseStatusCaption = when {
                            !hasClassScales ->
                                "Unavailable for ${activeChar.wowClass.displayName} in Poise v${importedPoise.addonVersion} — using Maru weights."
                            isPoiseEffectivelyChecked -> {
                                val modeLabel = if (uiState.activePoiseSelection.selectedScaleKey.isNullOrBlank()) "Auto" else "Custom"
                                "On for ${activeChar.name} · ${resolvedPreviewScale?.name ?: "Auto"} ($modeLabel)"
                            }
                            else -> {
                                val previewName = resolvedPreviewScale?.name ?: classScales.first().name
                                "Off for ${activeChar.name} (per-character) · ${classScales.size} ${activeChar.wowClass.displayName} scales ready ($previewName)"
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gear_poise_controls")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "Poise weights",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Poise v${importedPoise.addonVersion} · Defaults rev ${importedPoise.defaultsRevision}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = poiseStatusCaption,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isPoiseEffectivelyChecked) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.testTag("gear_poise_status_caption")
                                        )
                                    }
                                    Switch(
                                        checked = isPoiseEffectivelyChecked,
                                        onCheckedChange = onSetUsePoiseWeights,
                                        enabled = !isBusyImporting && hasClassScales,
                                        colors = maruSwitchColors(),
                                        modifier = Modifier.testTag("gear_switch_poise_weights")
                                    )
                                }
                                if (isBusyImporting) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("gear_poise_importing_indicator"),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = importingMessage,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (isPoiseEffectivelyChecked &&
                                    onSetPoiseScaleKey != null
                                ) {
                                    val selectedKey = uiState.activePoiseSelection.selectedScaleKey
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilterChip(
                                            selected = selectedKey.isNullOrBlank(),
                                            onClick = { onSetPoiseScaleKey(null) },
                                            enabled = !isBusyImporting,
                                            label = { Text("Auto") },
                                            modifier = Modifier.testTag("gear_poise_scale_auto")
                                        )
                                        classScales.forEach { scale ->
                                            FilterChip(
                                                selected = selectedKey.equals(scale.key, ignoreCase = true),
                                                onClick = { onSetPoiseScaleKey(scale.key) },
                                                enabled = !isBusyImporting,
                                                label = { Text(scale.name) },
                                                modifier = Modifier.testTag("gear_poise_scale_${scale.key}")
                                            )
                                        }
                                    }
                                }
                                if (onImportPoiseZip != null) {
                                    TextButton(
                                        onClick = onImportPoiseZip,
                                        enabled = !isBusyImporting,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("gear_import_poise_zip")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.FileUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Update Poise ZIP")
                                    }
                                }
                            }
                        }
                    } else if (onImportPoiseZip != null) {
                        OutlinedButton(
                            onClick = onImportPoiseZip,
                            enabled = !isBusyImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("gear_import_poise_zip")
                        ) {
                            if (isBusyImporting) {
                                Row(
                                    modifier = Modifier.testTag("gear_poise_importing_indicator"),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(importingMessage)
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Import Poise ZIP")
                            }
                        }
                    }
                    if (!successSummary.isNullOrBlank() && !isBusyImporting) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gear_poise_import_success")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = successSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (onClearPoiseImportStatus != null) {
                                    TextButton(
                                        onClick = onClearPoiseImportStatus,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        }
                    }
                    if (!uiState.poiseImportError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gear_poise_import_error")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Could not apply Poise ZIP",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = uiState.poiseImportError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                if (importedPoise != null) {
                                    Text(
                                        text = "Keeping your last working Poise v${importedPoise.addonVersion} profile active.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                if (onClearPoiseImportError != null) {
                                    TextButton(
                                        onClick = onClearPoiseImportError,
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = activeScorer.profile.assumptionsNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("sim_weights_assumptions")
                    )
                    activeScorer.talentDisclosure(activeChar)?.let { disclosure ->
                        Text(
                            text = disclosure,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                    val weights = activeScorer.marginalWeights(currentHitPct)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        weights.forEach { (name, points) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gear_weight_row_$name"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${"%.2f".format(points)} pts",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    if (currentHitPct == null) {
                        Text(
                            text = "Current hit% unavailable — cap-dependent hit swaps are skipped.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (poiseCtx != null && poiseCtx.untrackedPoiseWeights.isNotEmpty()) {
                        val untrackedSummary = poiseCtx.untrackedPoiseWeights.joinToString(", ") { (stat, weight) ->
                            "$stat (${"%.2f".format(weight)})"
                        }
                        Text(
                            text = "Poise stats not tracked on Maru items: $untrackedSummary.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText,
                            modifier = Modifier.testTag("gear_poise_untracked_note")
                        )
                    }
                    if (poiseCtx?.tankScalingNote != null) {
                        Text(
                            text = poiseCtx.tankScalingNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                    }
                    Text(
                        text = if (poiseCtx != null) {
                            "Active scorer: Poise weights v${poiseCtx.addonVersion} (rev ${poiseCtx.defaultsRevision}) · ${poiseCtx.scaleName}"
                        } else {
                            "Active scorer: Maru Forever stat weight model"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier.testTag("gear_active_scorer_footer")
                    )
                }
            }
        }

        // 5. Downrank helper (hidden for non-mana classes)
        if (uiState.downrankRows.isNotEmpty()) {
            item(key = "downrank_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("downrank_section"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SectionHeader(
                        title = "Downrank helper",
                        subtitle = "Dynamic HPM / DPM across ranks learned by Lv ${activeChar.level} (includes +Healing / +Spell Damage and downrank penalties)."
                    )
                    val groupedSpells = uiState.downrankRows.groupBy { it.spellName }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        groupedSpells.forEach { (spellName, ranks) ->
                            DownrankSpellCard(
                                spellName = spellName,
                                ranks = ranks
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownrankSpellCard(
    spellName: String,
    ranks: List<DownrankSpellRow>
) {
    val bestRow = ranks.firstOrNull { it.isBestEfficiency }
    val maxRow = ranks.firstOrNull { it.isMaxRank } ?: ranks.maxByOrNull { it.rank }
    val unitLabel = if (ForeverCatalog.spellRankCatalog.firstOrNull { it.spellName == spellName }?.isHealing == true) {
        "HPM"
    } else {
        "DPM"
    }
    var showAllRanks by rememberSaveable(spellName) { mutableStateOf(false) }

    MaruCard(modifier = Modifier.testTag("downrank_spell_card_$spellName")) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = spellName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                bestRow?.let { best ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.dealGreen.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("downrank_best_$spellName")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Optimal: Rank ${best.rank}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.maruColors.dealGreen
                            )
                            Text(
                                text = "${best.manaCost} mana · ${"%.2f".format(best.outputPerMana)} $unitLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                maxRow?.let { maxRank ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier.testTag("downrank_max_$spellName")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Max Learned: Rank ${maxRank.rank}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${maxRank.manaCost} mana · ${"%.2f".format(maxRank.outputPerMana)} $unitLabel",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = { showAllRanks = !showAllRanks },
                modifier = Modifier.testTag("downrank_toggle_ranks_$spellName")
            ) {
                Text(if (showAllRanks) "Hide ranks ▴" else "All ranks (${ranks.size}) ▾")
            }

            if (showAllRanks) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("Rank", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.maruColors.mutedText, modifier = Modifier.weight(1.25f))
                    Text("Mana", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.maruColors.mutedText, modifier = Modifier.weight(0.65f))
                    Text("Avg", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.maruColors.mutedText, modifier = Modifier.weight(0.75f))
                    Text(unitLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.maruColors.mutedText, modifier = Modifier.weight(0.95f))
                }

                ranks.forEachIndexed { idx, row ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.45f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (row.isBestEfficiency) MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.surface
                            )
                            .padding(vertical = 6.dp, horizontal = 6.dp)
                            .testTag("downrank_row_${row.spellName}_R${row.rank}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1.25f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "R${row.rank} (Lv ${row.learnedLevel})",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (row.isBestEfficiency) FontWeight.Bold else FontWeight.Medium,
                                color = if (row.isBestEfficiency) MaterialTheme.maruColors.dealGreen else MaterialTheme.colorScheme.onSurface
                            )
                            if (row.isMaxRank) {
                                Text(
                                    text = "MAX",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = "${row.manaCost}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.maruColors.arcaneBlue,
                            modifier = Modifier.weight(0.65f)
                        )
                        Text(
                            text = "${"%.0f".format(row.avgOutput)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(0.75f)
                        )
                        Text(
                            text = "${"%.2f".format(row.outputPerMana)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                            fontWeight = FontWeight.Bold,
                            color = if (row.isBestEfficiency) MaterialTheme.maruColors.dealGreen else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(0.95f)
                        )
                    }
                }
            }
        }
    }
}

internal fun playIntentSpecHint(
    wowClass: com.example.domain.WowClass,
    intent: CharacterPlayIntent
): String? = when (intent) {
    CharacterPlayIntent.AUTO -> null
    CharacterPlayIntent.SOLO_DAMAGE -> when (wowClass) {
        com.example.domain.WowClass.SHAMAN -> "Enhancement"
        com.example.domain.WowClass.PRIEST -> "Shadow"
        com.example.domain.WowClass.WARRIOR -> "Arms"
        com.example.domain.WowClass.PALADIN -> "Retribution"
        com.example.domain.WowClass.DRUID -> "Feral"
        else -> ClassEquipmentRules.defaultLevelingSpec(wowClass)
    }
    CharacterPlayIntent.HEALING -> when (wowClass) {
        com.example.domain.WowClass.SHAMAN, com.example.domain.WowClass.DRUID -> "Restoration"
        com.example.domain.WowClass.PALADIN, com.example.domain.WowClass.PRIEST -> "Holy"
        else -> "Healing"
    }
    CharacterPlayIntent.TANK -> when (wowClass) {
        com.example.domain.WowClass.DRUID -> "Bear"
        else -> "Protection"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayIntentInlineSelector(
    wowClass: com.example.domain.WowClass,
    activeIntent: CharacterPlayIntent,
    onSelect: (CharacterPlayIntent) -> Unit
) {
    val supported = remember(wowClass) { GearScore.supportedPlayIntents(wowClass) }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        supported.forEach { intent ->
            val label = when (intent) {
                CharacterPlayIntent.AUTO -> "Auto"
                CharacterPlayIntent.SOLO_DAMAGE -> "Solo damage"
                CharacterPlayIntent.HEALING -> "Healing"
                CharacterPlayIntent.TANK -> "Tank"
            }
            val specHint = playIntentSpecHint(wowClass, intent)
            FilterChip(
                selected = activeIntent == intent,
                onClick = { onSelect(intent) },
                leadingIcon = specHint?.let { hint ->
                    { SpecMicroIcon(specName = hint, wowClass = wowClass, iconSize = 15.dp) }
                },
                label = { Text(label) },
                modifier = Modifier.testTag("sim_weights_play_intent_${intent.name.lowercase()}")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GearUpgradeEntryCard(
    entry: com.example.domain.GearBrowserEntry,
    sourceFilter: GearUpgradeSourceFilter,
    sortOrder: GearUpgradeSortOrder,
    activeChar: com.example.domain.ForeverCharacter,
    scorer: GearScore,
    playIntent: CharacterPlayIntent,
    equippedBySlot: Map<com.example.domain.GearSlot, EquippedSlotItem>,
    marketItems: Map<Int, com.example.domain.MarketItemSnapshot>,
    marketHistory: com.example.domain.ItemPriceHistoryRecord? = null,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL,
    scan: UpgradeScanResult?,
    summaryShowsScanAge: Boolean,
    nowMs: Long,
    isLiveMarketApi: Boolean,
    currentHitPct: Double?,
    isWatched: Boolean,
    reducedMotion: Boolean,
    onInspect: () -> Unit,
    onInspectUnscoredWarning: (UnscoredEffectWarningDetail) -> Unit,
    onToggleWatchItem: ((Int) -> Unit)?,
    onOpenAhledger: (Int, String) -> Unit
) {
    val upgrade = entry.offer
    val equippedForSlot = equippedBySlot[upgrade.item.slot]
    val displayedDelta = entry.displayedDelta
    val displayedGainPercent = entry.gainPercent
    val resolvedGainPercent = when {
        displayedGainPercent > 0.0 -> displayedGainPercent
        displayedDelta >= 0.05 -> GearScore.computeGainPercent(upgrade.equippedScore, upgrade.candidateScore)
        else -> displayedGainPercent
    }
    val weaponSpeedDps = entry.weaponSpeedDpsLabel()
    val reqLevelLabel = entry.requiredLevelLabel(activeChar.level)
    val canEquipNow = entry.canEquipNow(activeChar.level)

    val displayItemName = remember(upgrade, marketItems) {
        ItemDisplayResolver.displayOfferName(upgrade, marketItems)
    }
    val assessment = remember(
        upgrade,
        scorer,
        equippedForSlot,
        equippedBySlot,
        currentHitPct,
        activeChar,
        playIntent
    ) {
        GearUpgradeBrowser.assessOffer(
            offer = upgrade,
            scorer = scorer,
            equipped = equippedForSlot,
            currentHit = currentHitPct,
            equippedBySlot = equippedBySlot,
            character = activeChar,
            playIntent = playIntent
        )
    }

    MaruCard(
        // The footer buttons already carry their own space, so the card needs less below them.
        contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 6.dp),
        modifier = Modifier
            .clickable(onClickLabel = "Compare $displayItemName with equipped", onClick = onInspect)
            .testTag("gear_upgrade_card_${upgrade.item.itemId}")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val resolvedReplacedName = equippedForSlot
                ?.let { ItemDisplayResolver.displayName(it, marketItems) }
                ?: upgrade.currentItemName
            val animatedDeltaPts by animateFloatAsState(
                targetValue = displayedDelta.toFloat(),
                animationSpec = if (reducedMotion) snap() else tween(380, easing = FastOutSlowInEasing),
                label = "sim_delta_pts_${upgrade.item.itemId}"
            )
            val cardMarketDiff = remember(
                entry.isAhOffer,
                activeChar.region,
                activeChar.ruleset,
                marketItems[upgrade.item.itemId],
                scan?.observed,
                scan?.refreshFailed,
                summaryShowsScanAge,
                nowMs,
                isLiveMarketApi
            ) {
                if (!entry.isAhOffer) {
                    GearUpgradeBrowser.GearCardMarketDiffLabels()
                } else {
                    GearUpgradeBrowser.resolveCardMarketAndAgeDiff(
                        activeRegion = activeChar.region,
                        activeRuleset = activeChar.ruleset,
                        marketItem = marketItems[upgrade.item.itemId],
                        summaryScanObservedMs = scan?.observed,
                        summaryShowsScanAge = summaryShowsScanAge,
                        nowMs = nowMs,
                        isCachedFallback = scan?.refreshFailed == true || !isLiveMarketApi,
                        isSavedListing = upgrade.isStaleListing,
                        formatAge = ::formatRelativeAge
                    )
                }
            }
            val missingHitCue = currentHitPct == null && upgrade.item.stats.hitPct > 0
            val isRandomEstimate = upgrade.isRandomSuffixRollEstimate
            val isUnverifiedRoll = upgrade.isUnverifiedRandomSuffixGuess
            val isLiveSuffixVariant = upgrade.isLiveListedSuffixVariant
            val isSuffixEntry = isRandomEstimate
            val verdictLabel = when {
                isRandomEstimate && !isUnverifiedRoll -> "Check AH roll"
                assessment.verdict == GearComparisonVerdict.SMALL_GAIN -> assessment.verdict.label
                assessment.verdict == GearComparisonVerdict.SIDEGRADE -> assessment.verdict.label
                assessment.verdict == GearComparisonVerdict.CANT_TELL -> assessment.verdict.label
                else -> gearOfferVerdictLabel(
                    isVerified = true,
                    displayedDelta = displayedDelta,
                    hasScore = true
                )
            }
            val rollBreakdown = remember(upgrade.longevityLabel, isRandomEstimate) {
                if (!isRandomEstimate) null
                else RandomSuffixResolver.parseTopRollsBreakdown(upgrade.longevityLabel)
            }
            val suffixDiffMeta = listOfNotNull(
                cardMarketDiff.marketLabel,
                cardMarketDiff.quoteAgeLabel
            ).joinToString(" · ").takeIf { it.isNotBlank() }
            val suffixReferenceLine = remember(upgrade, marketItems, suffixDiffMeta, isSuffixEntry) {
                if (!isSuffixEntry) null
                else GearUpgradeBrowser.formatSuffixReferencePriceLine(
                    prices = GearUpgradeBrowser.resolveSuffixReferencePrices(
                        offer = upgrade,
                        marketItem = marketItems[upgrade.item.itemId]
                    ),
                    quoteAgeLabel = suffixDiffMeta,
                    formatCopper = ::formatGoldCompact
                )
            }
            val marketComparison = remember(
                entry.isAhOffer,
                isSuffixEntry,
                isLiveSuffixVariant,
                upgrade,
                activeChar.region,
                activeChar.ruleset,
                activeChar.faction,
                marketItems[upgrade.item.itemId],
                marketHistory,
                marketSourceId,
                scan?.observed,
                nowMs
            ) {
                if (!entry.isAhOffer || isSuffixEntry || isLiveSuffixVariant) {
                    null
                } else {
                    com.example.domain.GearMarketComparison.evaluateForOffer(
                        offer = upgrade,
                        region = activeChar.region,
                        ruleset = activeChar.ruleset,
                        faction = activeChar.faction,
                        marketItem = marketItems[upgrade.item.itemId],
                        history = marketHistory,
                        currentObservedAtMs = scan?.observed,
                        nowMs = nowMs,
                        sourceId = marketSourceId
                    )
                }
            }
            val primaryDeltaLabel = if (assessment.canTrustScore && displayedDelta >= 0.05) {
                String.format(Locale.US, "+%.1f pts", animatedDeltaPts.toDouble())
            } else if (!assessment.canTrustScore) {
                "Can't tell"
            } else {
                null
            }
            HearthItemSummaryRow(
                name = displayItemName,
                slot = upgrade.item.slot,
                rarity = upgrade.item.rarity,
                subtitle = when {
                    isLiveSuffixVariant || isSuffixEntry -> "Suffix · Replaces $resolvedReplacedName"
                    entry.isAhOffer -> "Replaces $resolvedReplacedName"
                    else -> "${upgrade.item.acquireType.label} · Replaces $resolvedReplacedName"
                },
                priceCopper = if (entry.isAhOffer && !isSuffixEntry) upgrade.ahPriceCopper else null,
                marketLabel = if (entry.isAhOffer && !isSuffixEntry) cardMarketDiff.marketLabel else null,
                quoteAgeLabel = if (!isSuffixEntry) cardMarketDiff.quoteAgeLabel else null,
                pointsDeltaLabel = primaryDeltaLabel,
                pointsDeltaTag = "gear_delta_pts_${upgrade.item.itemId}",
                isVerifiedPositiveDelta = assessment.verdict == GearComparisonVerdict.UPGRADE &&
                    displayedDelta >= 0.05 &&
                    resolvedGainPercent > 0.0,
                sourceLabel = upgrade.item.sourceLocation.ifBlank { if (entry.isAhOffer) "Auction House" else upgrade.item.acquireType.label },
                itemLevelLabel = entry.itemLevelLabel(),
                itemLevelTag = "gear_item_level_${upgrade.item.itemId}",
                iconSize = 38.dp,
                itemId = upgrade.item.itemId.takeIf { it > 0 },
                compactGearMode = true,
                onItemNameClick = if (entry.isAhOffer && upgrade.item.itemId > 0) {
                    { onOpenAhledger(upgrade.item.itemId, displayItemName) }
                } else null
            )
            if (marketComparison?.compactCardLabel != null) {
                com.example.ui.components.GearMarketComparisonIndicator(
                    comparison = marketComparison,
                    modifier = Modifier.testTag("gear_price_comparison_${upgrade.item.itemId}")
                )
            }

            val cardHint = assessment.compactCardHint?.takeIf { it.isNotBlank() }
            if (!isRandomEstimate && cardHint != null) {
                Text(
                    text = cardHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (assessment.reliability != GearComparisonReliability.HIGH) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("gear_comparison_hint_${upgrade.item.itemId}")
                )
            }

            rollBreakdown?.let { rolls ->
                val rollAccent = if (isUnverifiedRoll) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.maruColors.volatilityAmber
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gear_random_suffix_hint_${upgrade.item.itemId}")
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isUnverifiedRoll) {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.14f)
                        },
                        border = BorderStroke(
                            0.75.dp,
                            rollAccent.copy(alpha = if (isUnverifiedRoll) 0.35f else 0.45f)
                        )
                    ) {
                        Text(
                            text = RandomSuffixResolver.formatBestRollPillLabel(
                                itemTitle = displayItemName,
                                bestRollLabel = rolls.bestRollLabel,
                                isUnverifiedRoll = isUnverifiedRoll
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = rollAccent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("gear_random_suffix_best_roll_${upgrade.item.itemId}")
                        )
                    }
                    rolls.runnerUpLabel?.let { runners ->
                        Text(
                            text = "Also good: $runners",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("gear_random_suffix_runners_up_${upgrade.item.itemId}")
                        )
                    }
                }
            }

            val value = entry.ptsPerGold
            val showAhValueMetric = sourceFilter == GearUpgradeSourceFilter.AH && entry.isAhOffer && !isSuffixEntry
            val showVerdictBadge = (isRandomEstimate && !isUnverifiedRoll) ||
                assessment.verdict == GearComparisonVerdict.SMALL_GAIN ||
                assessment.verdict == GearComparisonVerdict.SIDEGRADE ||
                assessment.verdict == GearComparisonVerdict.CANT_TELL
            val unscoredWarning = assessment.unscoredEffectWarning
            val showReqLevelBadge = !canEquipNow
            val dropSummary = if (!isSuffixEntry && !entry.isAhOffer) {
                (entry.dropMeta?.summaryBadge() ?: upgrade.item.sourceLocation).takeIf { it.isNotBlank() }
            } else {
                null
            }
            val hasFooterMeta = showVerdictBadge ||
                upgrade.isEstimatedSuffixStats ||
                unscoredWarning != null ||
                showReqLevelBadge ||
                weaponSpeedDps != null ||
                showAhValueMetric ||
                missingHitCue

            if (isSuffixEntry && !suffixReferenceLine.isNullOrBlank()) {
                Text(
                    text = suffixReferenceLine,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("gear_suffix_reference_price_${upgrade.item.itemId}")
                )
            } else if (dropSummary != null && hasFooterMeta) {
                Text(
                    text = dropSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("gear_drop_source_${upgrade.item.itemId}")
                )
            }

            if (hasFooterMeta || dropSummary != null || entry.isAhOffer) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dropSummary != null && !hasFooterMeta) {
                        Text(
                            text = dropSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                                .testTag("gear_drop_source_${upgrade.item.itemId}")
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (showVerdictBadge) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = when (verdictLabel) {
                                        "Check AH roll", "Small gain", "Can't tell" ->
                                            MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.16f)
                                        "Sidegrade" ->
                                            MaterialTheme.maruColors.arcaneBlue.copy(alpha = 0.16f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .testTag("gear_offer_verdict_${upgrade.item.itemId}")
                                ) {
                                    Text(
                                        text = verdictLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (verdictLabel) {
                                            "Check AH roll", "Small gain", "Can't tell" ->
                                                MaterialTheme.maruColors.volatilityAmber
                                            "Sidegrade" -> MaterialTheme.maruColors.arcaneBlue
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            if (upgrade.isEstimatedSuffixStats) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.14f),
                                    border = BorderStroke(
                                        0.75.dp,
                                        MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                ) {
                                    Text(
                                        text = "Estimated stats",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.maruColors.volatilityAmber,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("gear_estimated_stats_${upgrade.item.itemId}")
                                    )
                                }
                            }

                            if (unscoredWarning != null) {
                                UnscoredEffectChip(
                                    warning = unscoredWarning,
                                    itemId = upgrade.item.itemId,
                                    onClick = { onInspectUnscoredWarning(unscoredWarning) },
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }

                            if (showReqLevelBadge) {
                                HearthMetaPill(
                                    text = reqLevelLabel,
                                    tint = MaterialTheme.maruColors.volatilityAmber,
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .testTag("gear_req_level_${upgrade.item.itemId}")
                                )
                            }

                            if (weaponSpeedDps != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .testTag("gear_weapon_speed_dps_${upgrade.item.itemId}")
                                ) {
                                    Text(
                                        text = weaponSpeedDps,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (showAhValueMetric) {
                                if (value != null && abs(value) >= 0.01) {
                                    AnimatedRollUpMetricText(
                                        value = value,
                                        formatter = { v -> "${"%.2f".format(v)} pts / gold" },
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        reducedMotion = reducedMotion,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                } else {
                                    val valueLabel = if (value == null) "—" else "<0.01"
                                    Text(
                                        text = "$valueLabel pts / gold",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                }
                            }

                            if (missingHitCue) {
                                Text(
                                    text = "Hit% unverified",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.maruColors.volatilityAmber,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.isAhOffer) {
                            IconButton(
                                onClick = { onToggleWatchItem?.invoke(upgrade.item.itemId) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("ah_upgrade_watch_${upgrade.item.itemId}")
                            ) {
                                Icon(
                                    imageVector = if (isWatched) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = if (isWatched) "Remove from price watch" else "Watch AH price",
                                    tint = if (isWatched) MaterialTheme.maruColors.coinGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            CompactExternalLinkButton(
                                contentDescription = "Open $displayItemName on ${marketSourceId.displayName}",
                                onClick = { onOpenAhledger(upgrade.item.itemId, displayItemName) },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("ah_upgrade_ahledger_${upgrade.item.itemId}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnscoredEffectChip(
    warning: UnscoredEffectWarningDetail,
    itemId: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The tap area is as tall as the footer buttons, so it adds no height to a one-line footer.
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 36.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("gear_unscored_effect_chip_$itemId")
            .semantics {
                contentDescription = "${warning.chipLabel}. Tap for details."
            }
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.14f),
            border = BorderStroke(0.75.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.maruColors.volatilityAmber,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = warning.chipLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.maruColors.volatilityAmber,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

internal fun gearOfferVerdictLabel(
    isVerified: Boolean,
    displayedDelta: Double,
    hasScore: Boolean
): String = if (isVerified && hasScore && displayedDelta >= 0.05) "Upgrade" else "Compare"

internal fun simCapSummaryTitle(statCaps: List<com.example.domain.StatCapStatus>): String =
    GearUpgradeBrowser.simCapSummaryTitle(statCaps)
