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
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AuctionUpgradeScan
import com.example.data.GearPriceMatchPrecision
import com.example.data.GearPriceResolver
import com.example.data.GearPriceSource
import com.example.data.ResolvedGearPrice
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.data.isVerifiedAhGearOffer
import com.example.data.matchingScoreProfile
import com.example.domain.ArmorType
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterStats
import com.example.domain.ClassEquipmentRules
import com.example.domain.DownrankSpellRow
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.GearCategoryFilter
import com.example.domain.GearFilterSlot
import com.example.domain.GearMaruCallout
import com.example.domain.GearMaruVoice
import com.example.domain.GearScore
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldEngine
import com.example.domain.RandomSuffixResolver
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.gainPerGold
import com.example.ui.MaruUiState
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
import com.example.ui.components.MaruGuideBanner
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.SectionHeader
import com.example.ui.components.SpecMicroIcon
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import java.text.DateFormat
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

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
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    currentEpochDay: Long? = null,
    nowMs: Long = System.currentTimeMillis()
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
    val poise = uiState.activePoiseSnapshot
    val resolvedPoiseScaleAndWeights = remember(poise, normalizedSpec) {
        poise?.resolvedPrimaryScaleAndWeights(normalizedSpec)
    }
    val hasPoiseWeights = resolvedPoiseScaleAndWeights != null || poise?.weightsByScale?.isNotEmpty() == true
    val hasPoiseBadge = poise != null && (
        !poise.scale.isNullOrBlank() ||
            !poise.second.isNullOrBlank() ||
            hasPoiseWeights
        )
    val syncedPoiseFile = uiState.linkedLuaFiles.firstOrNull {
        it.detectedKind == "Poise" && it.lastSyncedAtMs != null
    }
    val hasSyncedPoiseFile = syncedPoiseFile != null
    val defaultMaruScorer = remember(activeChar, effectiveConfig, activeSaved, uiState.activePlayIntent) {
        gearScoreFor(activeChar, effectiveConfig, activeSaved, uiState.activePlayIntent, poiseSnapshot = null)
    }
    val activeScorer = remember(activeChar, effectiveConfig, activeSaved, uiState.activePlayIntent, poise) {
        gearScoreFor(activeChar, effectiveConfig, activeSaved, uiState.activePlayIntent, poiseSnapshot = poise)
    }

    val context = LocalContext.current.applicationContext
    val scanner = remember(context) { AuctionUpgradeScan(context) }
    val uri = LocalUriHandler.current
    val catalogVersion by MakeGoldEngine.catalogVersionFlow.collectAsState()
    LaunchedEffect(context) {
        MakeGoldEngine.ensureForeverDropRatesLoaded(context.assets)
    }

    var localScan by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent, poise) {
        mutableStateOf<UpgradeScanResult?>(null)
    }
    var request by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent, poise) {
        mutableIntStateOf(0)
    }
    var localLoading by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent, poise) {
        mutableStateOf(false)
    }
    var localError by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent, poise) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        poise,
        request
    ) {
        if (onScanAhUpgrades != null) {
            onScanAhUpgrades(request > 0)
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
                    activeChar,
                    effectiveConfig,
                    request > 0,
                    uiState.savedArmoryProfile,
                    uiState.activePlayIntent,
                    observedItemNames = observedNames,
                    poiseSnapshot = poise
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
    val loading = if (onScanAhUpgrades != null) uiState.isScanningAhUpgrades else localLoading
    val error = if (onScanAhUpgrades != null) uiState.ahUpgradeScanError else localError
    val candidateOffers = remember(scan) {
        val all = scan?.allRankedOffers.orEmpty()
        if (all.isNotEmpty()) all else scan?.offers.orEmpty()
    }
    val verifiedOffers = remember(candidateOffers, uiState.marketItems) {
        candidateOffers.filter { offer ->
            val probe = if (offer.metricDelta <= 0.0) offer.copy(metricDelta = 1.0) else offer
            isVerifiedAhGearOffer(probe, uiState.marketItems)
        }
    }
    var includeRandomSuffixBoes by rememberSaveable(activeChar.id) { mutableStateOf(true) }
    val allUnverifiedOffers = remember(scan, candidateOffers, uiState.marketItems) {
        val explicit = scan?.unverifiedOffers.orEmpty()
        val leftover = candidateOffers.filterNot { offer ->
            val probe = if (offer.metricDelta <= 0.0) offer.copy(metricDelta = 1.0) else offer
            isVerifiedAhGearOffer(probe, uiState.marketItems)
        }
        (explicit + leftover).distinctBy { it.item.itemId }
    }
    val equippedBySlot = remember(activeChar.equippedItems) {
        activeChar.equippedItems.associateBy { it.slot }
    }
    val currentHitPct = activeSaved?.reportedStats?.hitPct

    val evaluatedRandomSuffixOffers = remember(allUnverifiedOffers, activeScorer, equippedBySlot, currentHitPct) {
        allUnverifiedOffers
            .filter { it.isRandomSuffixRollEstimate }
            .map { offer ->
                val eval = GearUpgradeBrowser.evaluateOffer(
                    offer = offer,
                    scorer = activeScorer,
                    equipped = equippedBySlot[offer.item.slot],
                    currentHit = currentHitPct
                )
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
        verifiedOffers.map { offer ->
            val eval = GearUpgradeBrowser.evaluateOffer(
                offer = offer,
                scorer = activeScorer,
                equipped = equippedBySlot[offer.item.slot],
                currentHit = currentHitPct
            )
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

    // Resolve Gear-tab prices (exact-suffix Auctionator > base-only AHLedger for suffix items;
    // AHLedger > Auctionator for base items) before wrapping so pts/gold & sorting match displayed price.
    val resolvedAhOffersWithPrices = remember(
        activeAhOffers,
        uiState.marketItems,
        scan?.observed,
        uiState.auctionatorPriceBook
    ) {
        activeAhOffers.map { offer ->
            val resolved = GearPriceResolver.resolve(
                offer = offer,
                displayItemName = ItemDisplayResolver.displayOfferName(offer, uiState.marketItems),
                marketItems = uiState.marketItems,
                scanObservedMs = scan?.observed,
                auctionatorBook = uiState.auctionatorPriceBook
            )
            val effectiveOffer = if (resolved != null && resolved.copper != offer.ahPriceCopper) {
                offer.copy(ahPriceCopper = resolved.copper)
            } else {
                offer
            }
            effectiveOffer to resolved
        }
    }
    val resolvedPriceByItemId = remember(resolvedAhOffersWithPrices) {
        buildMap {
            resolvedAhOffersWithPrices.forEach { (offer, resolved) ->
                if (resolved != null) put(offer.item.itemId, resolved)
            }
        }
    }
    val auctionatorSuffixDiagnosticNote = remember(
        resolvedAhOffersWithPrices,
        uiState.auctionatorPriceBook,
        uiState.marketItems
    ) {
        val book = uiState.auctionatorPriceBook ?: return@remember null
        val fallbackSuffixOffers = resolvedAhOffersWithPrices.filter { (_, resolved) ->
            resolved != null &&
                resolved.isSuffixItem &&
                resolved.source == GearPriceSource.AHLEDGER &&
                resolved.precision == GearPriceMatchPrecision.BASE
        }
        if (fallbackSuffixOffers.isEmpty()) return@remember null
        if (book.serializedPriceDatabaseDetected) {
            return@remember "Auctionator packed v8 prices could not be decoded — suffix gear is using AHLedger base prices."
        }
        val hasUnmappedNumericForOffers = fallbackSuffixOffers.any { (offer, _) ->
            val displayName = ItemDisplayResolver.displayOfferName(offer, uiState.marketItems)
            val suffix = GearPriceResolver.resolveOfferSuffix(offer, displayName)
            GearPriceResolver.diagnoseSuffixMiss(book, offer.item.itemId, suffix)
                ?.startsWith("unmapped_numeric_suffix_id:") == true
        }
        if (hasUnmappedNumericForOffers) {
            "Auctionator decoded numeric gr: suffix IDs without item-link names — suffix gear is using AHLedger base prices."
        } else {
            null
        }
    }

    // Combine AH offers (verified + optional random-suffix estimates) + Dungeon/Raid/Quest drops
    val ahBrowserEntries = remember(resolvedAhOffersWithPrices, activeScorer, equippedBySlot, currentHitPct, catalogVersion) {
        resolvedAhOffersWithPrices.map { (offer, _) ->
            GearUpgradeBrowser.wrapAhOffer(
                offer = offer,
                scorer = activeScorer,
                equippedBySlot = equippedBySlot,
                currentHit = currentHitPct
            )
        }
    }
    val dungeonCatalogEntries = remember(activeChar, activeScorer, currentHitPct, activeAhOffers, catalogVersion) {
        val ahItemIds = activeAhOffers.map { it.item.itemId }.toSet()
        GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = activeChar,
            scorer = activeScorer,
            currentHit = currentHitPct,
            maxSoonLevels = 3,
            excludeItemIds = ahItemIds
        )
    }
    val combinedEntries = remember(ahBrowserEntries, dungeonCatalogEntries) {
        ahBrowserEntries + dungeonCatalogEntries
    }

    var sourceFilterName by rememberSaveable(activeChar.id) { mutableStateOf(GearUpgradeSourceFilter.ALL.name) }
    var sortOrderName by rememberSaveable(activeChar.id) { mutableStateOf(GearUpgradeSortOrder.BEST_VALUE.name) }
    var categoryFilterName by rememberSaveable(activeChar.id) { mutableStateOf(GearCategoryFilter.ALL.name) }
    var focusedSlotFilterName by rememberSaveable(activeChar.id) { mutableStateOf<String?>(null) }
    var capBarsExpanded by rememberSaveable(activeChar.id) { mutableStateOf(false) }

    val sourceFilter = remember(sourceFilterName) {
        GearUpgradeSourceFilter.entries.firstOrNull { it.name == sourceFilterName } ?: GearUpgradeSourceFilter.ALL
    }
    val sortOrder = remember(sortOrderName) {
        GearUpgradeSortOrder.entries.firstOrNull { it.name == sortOrderName } ?: GearUpgradeSortOrder.BEST_VALUE
    }
    val categoryFilter = remember(categoryFilterName) {
        GearCategoryFilter.entries.firstOrNull { it.name == categoryFilterName } ?: GearCategoryFilter.ALL
    }
    val focusedSlotFilter = remember(focusedSlotFilterName) {
        focusedSlotFilterName?.let { name ->
            GearFilterSlot.entries.firstOrNull { it.name == name && it != GearFilterSlot.ALL }
        }
    }
    val baseDisplayedEntries = remember(
        combinedEntries,
        sourceFilter,
        categoryFilter,
        sortOrder
    ) {
        GearUpgradeBrowser.filterAndSortEntries(
            entries = combinedEntries,
            sourceFilter = sourceFilter,
            categoryFilter = categoryFilter,
            sortOrder = sortOrder
        )
    }
    val displayedEntries = remember(
        combinedEntries,
        baseDisplayedEntries,
        sourceFilter,
        categoryFilter,
        focusedSlotFilter,
        sortOrder
    ) {
        if (focusedSlotFilter == null) {
            baseDisplayedEntries
        } else {
            GearUpgradeBrowser.filterAndSortEntries(
                entries = combinedEntries,
                sourceFilter = sourceFilter,
                slotFilter = focusedSlotFilter,
                categoryFilter = categoryFilter,
                sortOrder = sortOrder
            )
        }
    }

    val liveStatCaps = remember(activeChar, simResult.totalStats, effectiveConfig, activeScorer.role) {
        SimEngine.computeStatCaps(
            character = activeChar,
            stats = simResult.totalStats,
            config = effectiveConfig,
            roleOverride = activeScorer.role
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

    inspectedOffer?.let { offer ->
        val matchedHistory = inspectedOfferHistory?.takeIf { it.itemId == offer.item.itemId }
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
            showPriceHistory = matchedHistory != null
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
                contentPadding = PaddingValues(10.dp)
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
                                text = "${normalizedSpec ?: activeChar.wowClass.displayName} · Lv ${activeChar.level}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }

                    val scoringSourceSummary = when {
                        activeScorer.isPoiseActive -> buildString {
                            append("Active weights: Poise (")
                            append(activeScorer.poiseScaleName ?: poise?.scale ?: "Synced")
                            append(")")
                            if (poise?.weightsFromExportFallback == true) append(" · export")
                        }
                        hasPoiseBadge && poise != null -> {
                            val tag = poise.scale?.takeIf { it.isNotBlank() }
                                ?: poise.second?.takeIf { it.isNotBlank() }
                            when {
                                poise.weightsByScale.isEmpty() && tag != null ->
                                    "Active weights: Maru Forever · Poise tag only ($tag)"
                                tag != null ->
                                    "Active weights: Maru Forever · no Poise weights matched $tag"
                                else ->
                                    "Active weights: Maru Forever · Poise weights inactive"
                            }
                        }
                        hasSyncedPoiseFile ->
                            "Active weights: Maru Forever · Poise.lua unmatched"
                        else ->
                            "Active weights: Maru Forever default"
                    }
                    Text(
                        text = scoringSourceSummary,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (activeScorer.isPoiseActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (activeScorer.isPoiseActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("gear_scoring_source_badge")
                    )

                    // Active Leveling vs. Endgame Segmented Toggle
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gear_mode_toggle")
                    ) {
                        val modes = listOf(true to "Leveling", false to "Endgame")
                        modes.forEachIndexed { idx, (modeLeveling, label) ->
                            SegmentedButton(
                                selected = isLeveling == modeLeveling,
                                onClick = { if (isLeveling != modeLeveling) onSetLeveling(modeLeveling) },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                                modifier = Modifier.testTag(if (modeLeveling) "gear_mode_leveling" else "gear_mode_endgame")
                            ) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

        // 2. Gear Upgrades Heading, Compact Scan Meta, Source/Sort Bar, and Single Slot/Filters Row
        item(key = "ah_upgrade_heading") {
            var scanDetailsExpanded by rememberSaveable(activeChar.id) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val curatedCountLabel = if (displayedEntries.isEmpty()) {
                    "0 upgrades"
                } else {
                    "Top ${displayedEntries.size} ${if (displayedEntries.size == 1) "upgrade" else "upgrades"}"
                }
                SectionHeader(
                    title = "Gear upgrades",
                    subtitle = "$marketPoolLabel · ${if (isLeveling) "Leveling" else "Endgame"}" +
                        if (scan == null && displayedEntries.isNotEmpty()) " · $curatedCountLabel" else "",
                    trailing = {
                        IconButton(
                            onClick = { request++ },
                            enabled = !loading,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("ah_upgrade_scan_button")
                        ) {
                            if (loading) {
                                HearthScanProgressArc(
                                    reducedMotion = reducedMotion,
                                    size = 18.dp,
                                    modifier = Modifier.testTag("ah_scan_progress_arc")
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = if (activeAhOffers.isEmpty()) "Find an upgrade" else "Refresh auction house upgrades",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                )

                scan?.let { result ->
                    val shortTime = DateFormat.getTimeInstance(DateFormat.SHORT)
                        .format(Date(result.observed))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClickLabel = "Toggle scan details") {
                                scanDetailsExpanded = !scanDetailsExpanded
                            }
                            .padding(vertical = 2.dp)
                            .testTag("ah_upgrade_scan_age"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AH ${formatRelativeAge(result.observed)} · $curatedCountLabel",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (scanDetailsExpanded) "Details ▴" else "Details ▾",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
                                Text(
                                    text = "Observed $shortTime · ${result.scored} of ${result.totalListedEligible} listed items scored · ${offers.size} fixed AH + ${randomSuffixRollOffers.size} random-suffix AH · ${dungeonCatalogEntries.size} drops",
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
                                Text(
                                    text = "Sorted by ${sortOrder.label}. Tap any item to inspect & compare stats.",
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
                    if (activeAhOffers.isEmpty() && sourceFilter == GearUpgradeSourceFilter.AH && !loading) {
                        Text(
                            text = "No AH upgrades found among the scored items.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        onClick = { request++ },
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

                auctionatorSuffixDiagnosticNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.volatilityAmber,
                        modifier = Modifier.testTag("gear_auctionator_suffix_diagnostic")
                    )
                }

                // Filter Row 1: Source (AH | Dungeons | All) + Sort
                GearSourceAndSortBar(
                    sourceFilter = sourceFilter,
                    onSelectSource = { sourceFilterName = it.name },
                    sortOrder = sortOrder,
                    onSelectSortOrder = { sortOrderName = it.name }
                )

                // Filter Row 2: Single clean All | Armor | Weapons category segmented row
                GearCategorySegmentedRow(
                    categoryFilter = categoryFilter,
                    onSelectCategory = { nextCategory ->
                        categoryFilterName = nextCategory.name
                        focusedSlotFilterName = null
                    }
                )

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
                                val targetFilterSlot = GearFilterSlot.fromGearSlot(activeCallout.slot)
                                focusedSlotFilterName = targetFilterSlot.name
                                if (sourceFilter != GearUpgradeSourceFilter.ALL) {
                                    val hasCurrentSourceMatch = GearUpgradeBrowser.filterAndSortEntries(
                                        entries = combinedEntries,
                                        sourceFilter = sourceFilter,
                                        slotFilter = targetFilterSlot,
                                        categoryFilter = categoryFilter,
                                        sortOrder = sortOrder
                                    ).isNotEmpty()
                                    if (!hasCurrentSourceMatch) {
                                        sourceFilterName = GearUpgradeSourceFilter.ALL.name
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }

        if (displayedEntries.isEmpty() && (combinedEntries.isNotEmpty() || focusedSlotFilter != null)) {
            item(key = "ah_upgrade_filtered_empty") {
                MaruCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (focusedSlotFilter != null) {
                                "No upgrades found for ${focusedSlotFilter.displayLabel(activeChar.wowClass)} in this scan."
                            } else {
                                "No upgrades match your active source or category filter."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(
                            onClick = {
                                sourceFilterName = GearUpgradeSourceFilter.ALL.name
                                categoryFilterName = GearCategoryFilter.ALL.name
                                focusedSlotFilterName = null
                            }
                        ) {
                            Text("Clear filters")
                        }
                    }
                }
            }
        }

        items(displayedEntries, key = { "${if (it.isAhOffer) "ah" else "cat"}_${it.offer.item.itemId}" }) { entry ->
            GearUpgradeEntryCard(
                entry = entry,
                activeChar = activeChar,
                equippedBySlot = equippedBySlot,
                marketItems = uiState.marketItems,
                scan = scan,
                resolvedPrice = if (entry.isAhOffer) resolvedPriceByItemId[entry.offer.item.itemId] else null,
                nowMs = nowMs,
                isLiveMarketApi = uiState.isLiveMarketApi,
                currentHitPct = currentHitPct,
                isWatched = entry.offer.item.itemId in uiState.watchedItemIds ||
                    entry.offer.item.itemId in uiState.marketRadarPrefs.pinnedItemIds,
                reducedMotion = reducedMotion,
                onInspect = { inspectedOffer = entry.offer },
                onToggleWatchItem = onToggleWatchItem,
                onOpenAhledger = { itemId, itemName ->
                    uri.openUri(
                        "https://ahledger.com/items/$itemId-" +
                            itemName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                    )
                }
            )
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
            items(nonUpgradeVerifiedOffers, key = { "compare_${it.item.itemId}" }) { candidate ->
                val displayItemName = ItemDisplayResolver.displayOfferName(candidate, uiState.marketItems)
                val resolvedPrice = GearPriceResolver.resolve(
                    offer = candidate,
                    displayItemName = displayItemName,
                    marketItems = uiState.marketItems,
                    scanObservedMs = scan?.observed,
                    auctionatorBook = uiState.auctionatorPriceBook
                )
                val effectiveCandidate = if (resolvedPrice != null && resolvedPrice.copper != candidate.ahPriceCopper) {
                    candidate.copy(ahPriceCopper = resolvedPrice.copper)
                } else {
                    candidate
                }
                val isCachedAhLedger = scan?.refreshFailed == true || !uiState.isLiveMarketApi
                val equippedForSlot = equippedBySlot[effectiveCandidate.item.slot]
                val resolvedReplacedName = equippedForSlot
                    ?.let { ItemDisplayResolver.displayName(it, uiState.marketItems) }
                    ?: effectiveCandidate.currentItemName
                val hasScore = effectiveCandidate.metricDelta != 0.0 || effectiveCandidate.equippedScore > 0.0 || effectiveCandidate.candidateScore > 0.0
                val signedScoreLabel = if (hasScore) {
                    val pct = if (effectiveCandidate.gainPercent != 0.0 || effectiveCandidate.equippedScore > 0.0) {
                        effectiveCandidate.gainPercent
                    } else {
                        GearScore.computeGainPercent(effectiveCandidate.equippedScore, effectiveCandidate.candidateScore)
                    }
                    GearScore.formatGainPercentBadge(pct)
                } else {
                    "Unscored"
                }
                val rowFreshnessCue = resolvedPrice?.formatPriceColumnAge(nowMs, isCachedAhLedger)
                    ?: run {
                        val quoteAge = scan?.observed?.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
                        when {
                            scan?.refreshFailed == true -> "Cached · ${quoteAge ?: "saved snapshot"}"
                            !uiState.isLiveMarketApi && quoteAge != null -> "Cached · $quoteAge"
                            else -> quoteAge
                        }
                    }
                MaruCard(
                    modifier = Modifier
                        .clickable(onClickLabel = "Compare $displayItemName with equipped") {
                            inspectedOffer = effectiveCandidate
                        }
                        .testTag("gear_compare_card_${effectiveCandidate.item.itemId}")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HearthItemSummaryRow(
                            name = displayItemName,
                            slot = effectiveCandidate.item.slot,
                            rarity = effectiveCandidate.item.rarity,
                            subtitle = "Replaces $resolvedReplacedName",
                            priceCopper = effectiveCandidate.ahPriceCopper,
                            marketLabel = "${activeChar.region.code} ${activeChar.ruleset.apiName}",
                            quoteAgeLabel = rowFreshnessCue,
                            pointsDeltaLabel = signedScoreLabel,
                            isVerifiedPositiveDelta = false,
                            sourceLabel = effectiveCandidate.item.sourceLocation.ifBlank { "Auction House" },
                            itemLevelLabel = GearUpgradeBrowser.formatItemLevelLabel(
                                itemId = effectiveCandidate.item.itemId,
                                fallbackItemLevel = effectiveCandidate.item.itemLevel
                            ),
                            itemLevelTag = "gear_item_level_${effectiveCandidate.item.itemId}"
                        )
                        if (resolvedPrice != null) {
                            GearPriceSourceMetaLine(
                                resolvedPrice = resolvedPrice,
                                nowMs = nowMs,
                                isCachedAhLedger = isCachedAhLedger,
                                itemId = effectiveCandidate.item.itemId
                            )
                        }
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
                                text = if (candidate.metricDelta < -0.05) {
                                    "Scores lower than equipped · tap to compare"
                                } else if (hasScore) {
                                    "Sidegrade · tap to compare"
                                } else {
                                    "Unscored · tap to compare stats"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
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
            items(unverifiedOffers, key = { "unverified_${it.item.itemId}" }) { upgrade ->
                val displayItemName = ItemDisplayResolver.displayOfferName(upgrade, uiState.marketItems)
                val resolvedPrice = GearPriceResolver.resolve(
                    offer = upgrade,
                    displayItemName = displayItemName,
                    marketItems = uiState.marketItems,
                    scanObservedMs = scan?.observed,
                    auctionatorBook = uiState.auctionatorPriceBook
                )
                val effectiveUpgrade = if (resolvedPrice != null && resolvedPrice.copper != upgrade.ahPriceCopper) {
                    upgrade.copy(ahPriceCopper = resolvedPrice.copper)
                } else {
                    upgrade
                }
                val isCachedAhLedger = scan?.refreshFailed == true || !uiState.isLiveMarketApi
                val equippedForSlot = equippedBySlot[effectiveUpgrade.item.slot]
                val resolvedReplacedName = equippedForSlot
                    ?.let { ItemDisplayResolver.displayName(it, uiState.marketItems) }
                    ?: effectiveUpgrade.currentItemName
                val hasScore = effectiveUpgrade.metricDelta != 0.0 || effectiveUpgrade.equippedScore > 0.0 || effectiveUpgrade.candidateScore > 0.0
                val unverifiedGainPct = GearScore.computeGainPercent(effectiveUpgrade.equippedScore, effectiveUpgrade.candidateScore)
                    .let { computed -> if (effectiveUpgrade.gainPercent != 0.0 || effectiveUpgrade.equippedScore > 0.0) effectiveUpgrade.gainPercent else computed }
                val scoreSummary = if (hasScore) GearScore.formatGainPercentBadge(unverifiedGainPct) else "Unscored"
                MaruCard(
                    accentBorder = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.55f),
                    modifier = Modifier
                        .clickable(onClickLabel = "Compare $displayItemName with equipped") {
                            inspectedOffer = effectiveUpgrade
                        }
                        .testTag("gear_upgrade_unverified_card_${effectiveUpgrade.item.itemId}")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = displayItemName.ifBlank { "Item #${effectiveUpgrade.item.itemId}" },
                                style = MaterialTheme.typography.titleSmall,
                                color = effectiveUpgrade.item.rarity.color,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.16f),
                                modifier = Modifier.testTag("gear_offer_verdict_${effectiveUpgrade.item.itemId}")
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
                            itemId = effectiveUpgrade.item.itemId,
                            fallbackItemLevel = effectiveUpgrade.item.itemLevel
                        )
                        Text(
                            text = listOfNotNull(
                                effectiveUpgrade.item.slot.label,
                                unverifiedIlvl,
                                "Replaces $resolvedReplacedName"
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$scoreSummary · ${effectiveUpgrade.ahPriceCopper?.let { formatGoldCompact(it) } ?: "No price"} · Unverified quote or stats",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (resolvedPrice != null) {
                            GearPriceSourceMetaLine(
                                resolvedPrice = resolvedPrice,
                                nowMs = nowMs,
                                isCachedAhLedger = isCachedAhLedger,
                                itemId = effectiveUpgrade.item.itemId
                            )
                        }
                    }
                }
            }
        }

        // 4. How gear is scored (Active stat weight model + optional Poise comparison)
        item(key = "gear_score_weights") {
            var showPoiseCompare by rememberSaveable(activeChar.id) { mutableStateOf(false) }

            MaruCard(modifier = Modifier.testTag("gear_weights_card")) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "How gear is scored",
                        subtitle = "${if (isLeveling) "Leveling" else "Endgame"} · Lv ${activeChar.level}"
                    )
                    if (hasPoiseBadge && poise != null) {
                        val badgeLine = if (activeScorer.isPoiseActive) {
                            listOfNotNull(
                                "Poise active: ${activeScorer.poiseScaleName ?: poise.scale ?: "Synced"}",
                                poise.second?.takeIf { it.isNotBlank() }?.let { "Alt: $it" }
                            ).joinToString(" · ")
                        } else {
                            val baseTag = listOfNotNull(
                                poise.scale?.takeIf { it.isNotBlank() }?.let { "Poise scale: $it" },
                                poise.second?.takeIf { it.isNotBlank() }?.let { "Alt: $it" }
                            ).joinToString(" · ").ifBlank {
                                val scaleNames = poise.weightsByScale.keys.take(2).joinToString(", ")
                                "Poise weights: $scaleNames"
                            }
                            "$baseTag · Maru default scoring"
                        }
                        Text(
                            text = badgeLine,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (activeScorer.isPoiseActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("gear_poise_scale_badge")
                        )
                    } else if (hasSyncedPoiseFile) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Poise.lua synced · no scale matched ${activeChar.name} yet · Maru default scoring",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("gear_poise_unmatched_note")
                            )
                            val diag = syncedPoiseFile.syncNote?.takeIf { it.isNotBlank() }
                            if (diag != null) {
                                Text(
                                    text = diag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText,
                                    modifier = Modifier.testTag("gear_poise_unmatched_detail")
                                )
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
                    val defaultMaruWeights = remember(defaultMaruScorer, currentHitPct) {
                        defaultMaruScorer.marginalWeights(currentHitPct)
                    }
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
                    if (hasPoiseBadge && poise != null) {
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        TextButton(
                            onClick = { showPoiseCompare = !showPoiseCompare },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("gear_poise_compare_toggle")
                        ) {
                            Text(
                                text = if (showPoiseCompare) "Hide Poise comparison ▴" else "Compare Poise vs Maru ▾",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (showPoiseCompare) {
                            val poiseWeights = resolvedPoiseScaleAndWeights?.second
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gear_poise_comparison_panel")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (poiseWeights != null && poiseWeights.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Stat",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "Maru",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.width(68.dp)
                                            )
                                            Text(
                                                text = "Poise",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.width(68.dp)
                                            )
                                        }
                                        poiseWeights.entries.forEach { (poiseStat, poiseValue) ->
                                            val matchedMaru = findMatchingMaruWeight(poiseStat, defaultMaruWeights)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("gear_poise_weight_row_$poiseStat"),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = poiseStat,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Text(
                                                    text = matchedMaru?.let { "%.2f".format(it) } ?: "—",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.width(68.dp)
                                                )
                                                Text(
                                                    text = "%.2f".format(poiseValue),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.width(68.dp)
                                                )
                                            }
                                        }
                                        if (poise.weightsFromExportFallback) {
                                            Text(
                                                text = if (activeScorer.isPoiseActive) {
                                                    "Parsed from PoiseDB.export · currently driving Gear upgrade scores."
                                                } else {
                                                    "Parsed from PoiseDB.export · Maru Forever model remains primary."
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = if (poise.weightsByScale.isEmpty()) {
                                                "Poise weights table is empty — showing scale tag only. Maru's WoW: Forever stat weight model remains active."
                                            } else {
                                                "No Poise weight table matched '${poise.scale}' — Maru's WoW: Forever stat weight model remains active."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("gear_poise_empty_weights_note")
                                        )
                                    }
                                }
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
                    Text(
                        text = if (activeScorer.isPoiseActive) {
                            "Active scorer: Poise weights (${activeScorer.poiseScaleName ?: poise?.scale ?: "Synced"})"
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

@Composable
private fun GearPriceSourceMetaLine(
    resolvedPrice: ResolvedGearPrice,
    nowMs: Long,
    isCachedAhLedger: Boolean,
    itemId: Int,
    modifier: Modifier = Modifier
) {
    val color = when {
        resolvedPrice.isSuffixItem &&
            resolvedPrice.precision == GearPriceMatchPrecision.BASE &&
            resolvedPrice.source == GearPriceSource.AHLEDGER -> MaterialTheme.maruColors.volatilityAmber
        resolvedPrice.isSuffixItem &&
            resolvedPrice.precision == GearPriceMatchPrecision.SUFFIX &&
            resolvedPrice.source == GearPriceSource.AUCTIONATOR -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.maruColors.mutedText
    }
    Text(
        text = resolvedPrice.formatMetaLabel(nowMs = nowMs, isCachedAhLedger = isCachedAhLedger),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
        fontWeight = if (resolvedPrice.isSuffixItem) FontWeight.Medium else FontWeight.Normal,
        color = color,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.testTag("gear_price_source_meta_$itemId")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GearUpgradeEntryCard(
    entry: com.example.domain.GearBrowserEntry,
    activeChar: com.example.domain.ForeverCharacter,
    equippedBySlot: Map<com.example.domain.GearSlot, EquippedSlotItem>,
    marketItems: Map<Int, com.example.domain.MarketItemSnapshot>,
    scan: UpgradeScanResult?,
    resolvedPrice: ResolvedGearPrice?,
    nowMs: Long,
    isLiveMarketApi: Boolean,
    currentHitPct: Double?,
    isWatched: Boolean,
    reducedMotion: Boolean,
    onInspect: () -> Unit,
    onToggleWatchItem: ((Int) -> Unit)?,
    onOpenAhledger: (Int, String) -> Unit
) {
    val upgrade = entry.offer
    val isCachedAhLedger = scan?.refreshFailed == true || !isLiveMarketApi
    val equippedForSlot = equippedBySlot[upgrade.item.slot]
    val displayedDelta = entry.displayedDelta
    val displayedGainPercent = entry.gainPercent
    val weaponSpeedDps = entry.weaponSpeedDpsLabel()
    val reqLevelLabel = entry.requiredLevelLabel(activeChar.level)
    val canEquipNow = entry.canEquipNow(activeChar.level)

    val displayItemName = remember(upgrade, marketItems) {
        ItemDisplayResolver.displayOfferName(upgrade, marketItems)
    }

    MaruCard(
        contentPadding = PaddingValues(12.dp),
        modifier = Modifier
            .clickable(onClickLabel = "Compare $displayItemName with equipped", onClick = onInspect)
            .testTag("gear_upgrade_card_${upgrade.item.itemId}")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val resolvedReplacedName = equippedForSlot
                ?.let { ItemDisplayResolver.displayName(it, marketItems) }
                ?: upgrade.currentItemName
            val animatedGainPercent by animateFloatAsState(
                targetValue = displayedGainPercent.toFloat(),
                animationSpec = if (reducedMotion) snap() else tween(380, easing = FastOutSlowInEasing),
                label = "sim_gain_pct_${upgrade.item.itemId}"
            )
            val rowFreshnessCue = if (entry.isAhOffer) {
                resolvedPrice?.formatPriceColumnAge(nowMs = nowMs, isCachedAhLedger = isCachedAhLedger)
                    ?: run {
                        val quoteAge = scan?.observed?.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
                        when {
                            scan?.refreshFailed == true -> "Cached · ${quoteAge ?: "saved snapshot"}"
                            !isLiveMarketApi && quoteAge != null -> "Cached · $quoteAge"
                            else -> quoteAge
                        }
                    }
            } else null
            val missingHitCue = currentHitPct == null && upgrade.item.stats.hitPct > 0
            val isRandomEstimate = upgrade.isRandomSuffixRollEstimate
            val isUnverifiedRoll = upgrade.isUnverifiedRandomSuffixGuess
            val verdictLabel = when {
                isUnverifiedRoll -> "Unverified roll"
                isRandomEstimate -> "Check AH roll"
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
            HearthItemSummaryRow(
                name = displayItemName,
                slot = upgrade.item.slot,
                rarity = upgrade.item.rarity,
                subtitle = if (entry.isAhOffer) {
                    "Replaces $resolvedReplacedName"
                } else {
                    "${upgrade.item.acquireType.label} · Replaces $resolvedReplacedName"
                },
                priceCopper = if (entry.isAhOffer) upgrade.ahPriceCopper else null,
                marketLabel = if (entry.isAhOffer) "${activeChar.region.code} ${activeChar.ruleset.apiName}" else null,
                quoteAgeLabel = rowFreshnessCue,
                pointsDeltaLabel = GearScore.formatGainPercentBadge(animatedGainPercent.toDouble()),
                isVerifiedPositiveDelta = !isRandomEstimate && displayedDelta >= 0.05,
                sourceLabel = upgrade.item.sourceLocation.ifBlank { if (entry.isAhOffer) "Auction House" else upgrade.item.acquireType.label },
                itemLevelLabel = entry.itemLevelLabel(),
                itemLevelTag = "gear_item_level_${upgrade.item.itemId}",
                iconSize = 38.dp
            )

            if (entry.isAhOffer && resolvedPrice != null) {
                GearPriceSourceMetaLine(
                    resolvedPrice = resolvedPrice,
                    nowMs = nowMs,
                    isCachedAhLedger = isCachedAhLedger,
                    itemId = upgrade.item.itemId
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
                        .padding(top = 2.dp)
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
                            maxLines = 1,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = when (verdictLabel) {
                            "Upgrade" -> MaterialTheme.maruColors.dealGreenContainer
                            "Check AH roll" -> MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.16f)
                            "Unverified roll" -> MaterialTheme.colorScheme.surfaceVariant
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.testTag("gear_offer_verdict_${upgrade.item.itemId}")
                    ) {
                        Text(
                            text = verdictLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = when (verdictLabel) {
                                "Upgrade" -> MaterialTheme.maruColors.dealGreen
                                "Check AH roll" -> MaterialTheme.maruColors.volatilityAmber
                                "Unverified roll" -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    HearthMetaPill(
                        text = reqLevelLabel,
                        tint = if (canEquipNow) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.volatilityAmber,
                        modifier = Modifier.testTag("gear_req_level_${upgrade.item.itemId}")
                    )

                    if (weaponSpeedDps != null) {
                        HearthMetaPill(
                            text = weaponSpeedDps,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("gear_weapon_speed_dps_${upgrade.item.itemId}")
                        )
                    }

                    if (entry.isAhOffer) {
                        if (value != null && abs(value) >= 0.01) {
                            AnimatedRollUpMetricText(
                                value = value,
                                formatter = { v -> "${"%.2f".format(v)} pts / gold" },
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        } else {
                            val valueLabel = if (value == null) "—" else "<0.01"
                            Text(
                                text = "$valueLabel pts / gold",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    } else {
                        val dropSummary = entry.dropMeta?.summaryBadge()
                            ?: upgrade.item.sourceLocation
                        Text(
                            text = dropSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .testTag("gear_drop_source_${upgrade.item.itemId}")
                        )
                    }

                    if (missingHitCue) {
                        Text(
                            text = "Hit% unverified",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.volatilityAmber,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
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
                    }
                    CompactExternalLinkButton(
                        contentDescription = "Open $displayItemName on AHledger",
                        onClick = { onOpenAhledger(upgrade.item.itemId, displayItemName) },
                        modifier = Modifier.testTag("ah_upgrade_ahledger_${upgrade.item.itemId}")
                    )
                }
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

internal fun findMatchingMaruWeight(
    poiseStat: String,
    maruWeights: List<Pair<String, Double>>
): Double? {
    val norm = poiseStat.trim().lowercase().replace("_", "").replace(" ", "")
    val targetPrefix = when {
        norm in setOf("int", "intellect") -> "intellect"
        norm in setOf("sta", "stamina") -> "stamina"
        norm in setOf("spi", "spirit") -> "spirit"
        norm in setOf("str", "strength") -> "strength"
        norm in setOf("agi", "agility") -> "agility"
        norm in setOf("ap", "attackpower") -> "attack power"
        norm in setOf("sp", "spellpower", "spelldamage", "dmg", "damage") -> "spell damage"
        norm in setOf("heal", "healing", "healingpower", "plusheal") -> "healing"
        norm in setOf("mp5", "manaregen") -> "mp5"
        norm in setOf("hit", "hitrating", "spellhit", "meleehit") -> "hit"
        norm in setOf("crit", "critrating", "spellcrit", "meleecrit") -> "crit"
        norm in setOf("haste", "hasterating", "spellhaste") -> "haste"
        norm == "armor" -> "armor"
        norm in setOf("def", "defense") -> "defense"
        norm in setOf("dodge", "dodgerating") -> "dodge"
        norm in setOf("parry", "parryrating") -> "parry"
        norm in setOf("block", "blockrating") -> "block"
        norm in setOf("blockvalue") -> "block value"
        norm in setOf("dps", "weapondps") -> "weapon dps"
        else -> return maruWeights.firstOrNull { (label, _) ->
            label.lowercase().replace(" ", "") == norm
        }?.second
    }
    return maruWeights.firstOrNull { (label, _) ->
        label.lowercase() == targetPrefix || label.lowercase().startsWith("$targetPrefix ")
    }?.second
}
