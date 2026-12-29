package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.DropRateBasis
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCatalog
import com.example.domain.DataFreshnessPolicy
import com.example.domain.FreshnessSource
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketMover
import com.example.domain.MarketMoversSummary
import com.example.domain.MarketSortOrder
import com.example.domain.ProactiveSynthesizer
import com.example.domain.WatchSourceKind
import com.example.domain.computeMarketMovers
import com.example.domain.deriveCraftRecipeStatus
import com.example.domain.formatCompactAge
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.ui.MaruUiState
import com.example.ui.components.CompactListingMeta
import com.example.ui.components.DealScoreBadge
import com.example.ui.components.MarketRadarCard
import com.example.ui.components.MaruCard
import com.example.ui.components.MaruFreshnessScanButton
import com.example.ui.components.rememberFreshnessClockMs
import com.example.ui.components.PriceHistoryMicroIcon
import com.example.ui.components.RecipeStatusIcon
import com.example.ui.components.MaruGuideBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.WarmHearthAmber
import com.example.ui.components.WowCurrencyText
import com.example.ui.components.hasActiveDealOrSpike
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruColors
import kotlin.math.roundToInt

import androidx.compose.material3.TextButton
import com.example.data.MarketRefreshOutcome
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatDiagnosticsTime(epochMs: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(epochMs))

@Composable
fun AuctionsScreen(
    uiState: MaruUiState,
    onRefreshMarket: () -> Unit,
    onInspectMarketItem: (Int) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    filter: MakeGoldFilterState = uiState.makeGoldFilter,
    onUpdateFilter: ((MakeGoldFilterState) -> MakeGoldFilterState) -> Unit = {},
    onSelectRadarSensitivity: (MarketAlertSensitivity) -> Unit = {},
    onTogglePinRadarItem: (Int) -> Unit = {},
    onToggleWatchItem: (Int, String?, WatchSourceKind, String?) -> Unit = { id, _, _, _ ->
        onTogglePinRadarItem(id)
    },
    onSnoozeRadarItem: (Int) -> Unit = {},
    onClearRadarSnoozes: () -> Unit = {}
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var searchQuery by remember { mutableStateOf(filter.searchQuery) }
    var selectedCategory by remember { mutableStateOf(filter.marketCategory.ifBlank { "All" }) }
    val hasMarketAverage = uiState.marketSourceId.hasSevenDayAverage
    val filterSort = filter.marketSort.availableFor(uiState.marketSourceId)
    var selectedSort by remember { mutableStateOf(filterSort) }
    var showDiagnosticsDetails by remember { mutableStateOf(false) }

    LaunchedEffect(filter.searchQuery, filter.marketCategory, filterSort) {
        if (filter.searchQuery != searchQuery) searchQuery = filter.searchQuery
        val normalizedCat = filter.marketCategory.ifBlank { "All" }
        if (normalizedCat != selectedCategory) selectedCategory = normalizedCat
        if (filterSort != selectedSort) selectedSort = filterSort
    }

    val categories = listOf("All", "Farmable", "Consumables", "Trade Goods", "Enchants", "BoE Gear")

    val allFarmOpportunities = remember(
        uiState.farmGoldOpportunities,
        uiState.activeCharacter,
        uiState.activeProfessionProfile,
        uiState.marketItems,
        uiState.region,
        uiState.ruleset
    ) {
        uiState.farmGoldOpportunities.ifEmpty {
            MakeGoldEngine.evaluateFarms(
                character = uiState.activeCharacter,
                profile = uiState.activeProfessionProfile,
                marketMap = uiState.marketItems,
                region = uiState.region,
                ruleset = uiState.ruleset
            )
        }
    }

    val farmByItemId = remember(allFarmOpportunities) {
        allFarmOpportunities
            .groupBy { it.spec.primaryItemId }
            .mapValues { (_, opps) ->
                opps.sortedWith(
                    compareByDescending<FarmGoldOpportunity> { it.readiness == com.example.domain.OpportunityReadiness.READY_NOW }
                        .thenByDescending { it.dropObservation.basis == DropRateBasis.FOREVER_OBSERVED }
                        .thenByDescending { it.dropChancePct ?: -1.0 }
                        .thenBy { it.spec.farmId }
                ).first()
            }
    }

    val combinedMarketItems = remember(
        uiState.marketItems,
        farmByItemId,
        uiState.region,
        uiState.ruleset
    ) {
        val merged = LinkedHashMap<Int, MarketItemSnapshot>(uiState.marketItems.size + farmByItemId.size)
        merged.putAll(uiState.marketItems)
        farmByItemId.forEach { (itemId, farmOpp) ->
            if (itemId !in merged) {
                merged[itemId] = ProactiveSynthesizer.unobservedMarketItem(
                    itemId = itemId,
                    name = farmOpp.spec.primaryItemName,
                    category = "Trade Goods",
                    rarity = ItemRarity.COMMON,
                    region = uiState.region,
                    ruleset = uiState.ruleset
                ).copy(isStale = farmOpp.isStale)
            }
        }
        merged.values.toList()
    }

    val watchedIds = remember(uiState.watchedItems, uiState.marketRadarPrefs.pinnedItemIds) {
        uiState.watchedItemIds + uiState.marketRadarPrefs.pinnedItemIds
    }

    val filteredMarket = remember(combinedMarketItems, farmByItemId, searchQuery, selectedCategory, selectedSort) {
        val query = searchQuery.trim()
        combinedMarketItems
            .filter { item ->
                val farmOpp = farmByItemId[item.itemId]
                val matchesCategory = when {
                    selectedCategory.equals("All", ignoreCase = true) ->
                        item.itemId in uiState.marketItems || farmOpp != null
                    selectedCategory.equals("Farmable", ignoreCase = true) ->
                        farmOpp != null
                    else -> item.category.equals(selectedCategory, ignoreCase = true)
                }
                val matchesQuery = query.isBlank() ||
                    item.name.contains(query, ignoreCase = true) ||
                    (farmOpp != null && (
                        farmOpp.dropObservation.sourceName.contains(query, ignoreCase = true) ||
                            farmOpp.dropObservation.zone.contains(query, ignoreCase = true) ||
                            farmOpp.spec.requiredProfession?.contains(query, ignoreCase = true) == true
                        ))
                matchesCategory && matchesQuery
            }
            .sortedWith(
                when (selectedSort) {
                    MarketSortOrder.PCT_VS_AVG ->
                        compareByDescending<MarketItemSnapshot> { it.hasObservedQuote && !it.isStale }
                            .thenByDescending { it.isBidOnlyListing && !it.isStale }
                            .thenBy { it.pctVsAvg ?: Double.MAX_VALUE }
                            .thenBy { it.name.lowercase() }

                    MarketSortOrder.ASKING_PRICE ->
                        compareByDescending<MarketItemSnapshot> { it.hasObservedQuote && it.minBuyoutCopper != null }
                            .thenByDescending { it.minBuyoutCopper ?: Long.MIN_VALUE }
                            .thenBy { it.name.lowercase() }

                    MarketSortOrder.LISTINGS ->
                        compareByDescending<MarketItemSnapshot> { it.quantity ?: -1 }
                            .thenByDescending { it.minBuyoutCopper ?: Long.MIN_VALUE }
                            .thenBy { it.name.lowercase() }

                    MarketSortOrder.FOREVER_DROP_RATE ->
                        compareBy<MarketItemSnapshot> { item ->
                            when (farmByItemId[item.itemId]?.dropObservation?.basis) {
                                DropRateBasis.FOREVER_OBSERVED -> 0
                                DropRateBasis.CLASSIC_ERA_FALLBACK -> 1
                                DropRateBasis.FOREVER_UNKNOWN -> 2
                                null -> 3
                            }
                        }
                            .thenByDescending { farmByItemId[it.itemId]?.dropChancePct ?: -1.0 }
                            .thenByDescending { it.minBuyoutCopper ?: Long.MIN_VALUE }
                            .thenBy { it.name.lowercase() }

                    MarketSortOrder.NAME ->
                        compareBy<MarketItemSnapshot> { it.name.lowercase() }
                }
            )
    }

    val links = androidx.compose.ui.platform.LocalUriHandler.current
    val diagnostics = uiState.marketDiagnostics
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("market_lazy_column"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Merchant Maru Banner, Diagnostics Strip & Refresh Controls
        item(key = "merchant_maru_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val sourceId = uiState.marketSourceId
                if (diagnostics == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(uiState.marketSourceSummary, style = MaterialTheme.typography.bodySmall)
                        com.example.ui.components.MarketSourceAttributionLink(
                            sourceId = sourceId,
                            compact = true
                        )
                    }
                }
                // Short player-facing status + expandable Details diagnostics panel
                if (diagnostics != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = when (diagnostics.outcome) {
                                        MarketRefreshOutcome.VERIFIED_QUOTES -> "${sourceId.attributionLabel} ↗"
                                        MarketRefreshOutcome.NETWORK_FAILURE -> "${sourceId.displayName} unavailable · saved scan ↗"
                                        else -> "${sourceId.attributionLabel} (saved scan) ↗"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (diagnostics.outcome) {
                                        MarketRefreshOutcome.VERIFIED_QUOTES -> MaterialTheme.maruColors.dealGreen
                                        else -> MaterialTheme.maruColors.volatilityAmber
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { runCatching { links.openUri(sourceId.attributionUrl) } }
                                        .testTag("market_diagnostics_summary")
                                )
                                TextButton(
                                    onClick = { showDiagnosticsDetails = !showDiagnosticsDetails },
                                    modifier = Modifier.testTag("market_diagnostics_details_button")
                                ) {
                                    Text(if (showDiagnosticsDetails) "Hide details" else "Details")
                                }
                                val marketClockNowMs = rememberFreshnessClockMs()
                                val ahScopeKey = DataFreshnessPolicy.ahMarketScopeKey(
                                    uiState.region,
                                    uiState.ruleset,
                                    uiState.faction
                                )
                                val persistedAh = uiState.sourceFreshness[ahScopeKey]
                                val observedMs = maxOf(
                                    uiState.marketLastSyncedMs,
                                    persistedAh?.dataObservedAtMs ?: 0L
                                ).takeIf { it > 0L }
                                val syncedMs = maxOf(
                                    uiState.marketLastCheckedAtMs,
                                    persistedAh?.lastSyncedAtMs ?: 0L,
                                    observedMs ?: 0L
                                ).takeIf { it > 0L }
                                val lastFailed = diagnostics.outcome != MarketRefreshOutcome.VERIFIED_QUOTES &&
                                    diagnostics.attemptedAtEpochMs >= (syncedMs ?: 0L)
                                val ahEval = DataFreshnessPolicy.evaluate(
                                    source = FreshnessSource.AH_MARKET,
                                    nowMs = marketClockNowMs,
                                    lastSyncedAtMs = syncedMs,
                                    dataObservedAtMs = observedMs,
                                    isScanning = uiState.isRefreshingMarket,
                                    lastAttemptFailed = lastFailed
                                ).withNextUpdate(
                                    nextUpdateAtMs = uiState.marketNextUpdateAtMs,
                                    nowMs = maxOf(marketClockNowMs, uiState.marketLastCheckedAtMs)
                                )
                                MaruFreshnessScanButton(
                                    evaluation = ahEval,
                                    compact = true,
                                    showSecondaryInline = ahEval.isFailed || ahEval.detailHint != null,
                                    reducedMotion = reducedMotion,
                                    onClick = onRefreshMarket,
                                    modifier = Modifier.testTag("refresh_market_button")
                                )
                            }

                            if (showDiagnosticsDetails) {
                                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("market_diagnostics_details_panel")
                                ) {
                                    Text(
                                        text = "Outcome: ${diagnostics.outcome.label} · Pool: ${diagnostics.region.code} ${diagnostics.ruleset.apiName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Endpoint: ${diagnostics.endpointLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = buildString {
                                            append("HTTP status: ${diagnostics.httpStatus?.toString() ?: "None"}")
                                            diagnostics.responseFormatSummary?.let { append(" · Format: $it") }
                                            append(" · Usable quotes: ${diagnostics.usableQuoteCount}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Checked: ${formatDiagnosticsTime(diagnostics.attemptedAtEpochMs)} (${formatRelativeAge(diagnostics.attemptedAtEpochMs)})" +
                                            (diagnostics.retainedVerifiedAtEpochMs?.let {
                                                " · Retained quote: ${formatDiagnosticsTime(it)} (${formatRelativeAge(it)})"
                                            } ?: ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = diagnostics.technicalDetails,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        val marketClockNowMs = rememberFreshnessClockMs()
                        val ahScopeKey = DataFreshnessPolicy.ahMarketScopeKey(
                            uiState.region,
                            uiState.ruleset,
                            uiState.faction
                        )
                        val persistedAh = uiState.sourceFreshness[ahScopeKey]
                        val observedMs = maxOf(
                            uiState.marketLastSyncedMs,
                            persistedAh?.dataObservedAtMs ?: 0L
                        ).takeIf { it > 0L }
                        val syncedMs = maxOf(
                            uiState.marketLastCheckedAtMs,
                            persistedAh?.lastSyncedAtMs ?: 0L,
                            observedMs ?: 0L
                        ).takeIf { it > 0L }
                        val ahEval = DataFreshnessPolicy.evaluate(
                            source = FreshnessSource.AH_MARKET,
                            nowMs = marketClockNowMs,
                            lastSyncedAtMs = syncedMs,
                            dataObservedAtMs = observedMs,
                            isScanning = uiState.isRefreshingMarket,
                            lastAttemptFailed = false
                        ).withNextUpdate(
                            nextUpdateAtMs = uiState.marketNextUpdateAtMs,
                            nowMs = maxOf(marketClockNowMs, uiState.marketLastCheckedAtMs)
                        )
                        MaruFreshnessScanButton(
                            evaluation = ahEval,
                            compact = true,
                            showSecondaryInline = ahEval.isFailed || ahEval.detailHint != null,
                            reducedMotion = reducedMotion,
                            onClick = onRefreshMarket,
                            modifier = Modifier.testTag("refresh_market_button")
                        )
                    }
                }
            }
        }

        // Price Spike & Snipe Radar (shown when alerts, snoozes, or pinned items exist)
        val radarSummary = uiState.marketRadarSummary
        val showRadarCard = !radarSummary.isEmpty ||
            radarSummary.snoozedCount > 0 ||
            uiState.marketRadarPrefs.pinnedItemIds.isNotEmpty()
        if (showRadarCard) {
            item(key = "market_radar_card") {
                MarketRadarCard(
                    summary = radarSummary,
                    preferences = uiState.marketRadarPrefs,
                    onInspectItem = onInspectMarketItem,
                    onSelectSensitivity = onSelectRadarSensitivity,
                    onTogglePin = onTogglePinRadarItem,
                    onSnoozeItem = onSnoozeRadarItem,
                    onClearSnoozes = onClearRadarSnoozes
                )
            }
        }

        // Market Movers (Top 3 Winners & Losers vs. 7d avg, filtered for >= 2 listings & >= 50c avg)
        val marketMovers = computeMarketMovers(uiState.marketItems.values)
        if (hasMarketAverage && !marketMovers.isEmpty) {
            item(key = "market_movers_card") {
                MarketMoversCard(
                    movers = marketMovers,
                    onSelectMover = { mover ->
                        searchQuery = mover.name
                        selectedCategory = "All"
                        onUpdateFilter { it.copy(searchQuery = mover.name, marketCategory = "All") }
                    }
                )
            }
        }

        // Market Search, Farmable Quick Filter, Category & Sort
        item(key = "market_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { next ->
                        searchQuery = next
                        onUpdateFilter { it.copy(searchQuery = next) }
                    },
                    placeholder = { Text("Search items, zones, or farm sources…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("market_search_input")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val farmableSelected = selectedCategory.equals("Farmable", ignoreCase = true)
                    FilterChip(
                        selected = farmableSelected,
                        onClick = {
                            val nextCategory = if (farmableSelected) "All" else "Farmable"
                            val isGeneralSort = selectedSort == MarketSortOrder.ASKING_PRICE ||
                                selectedSort == MarketSortOrder.PCT_VS_AVG
                            val nextSort = if (nextCategory == "Farmable" && isGeneralSort) {
                                MarketSortOrder.FOREVER_DROP_RATE
                            } else {
                                selectedSort
                            }
                            selectedCategory = nextCategory
                            selectedSort = nextSort
                            onUpdateFilter {
                                it.copy(marketCategory = nextCategory, marketSort = nextSort)
                            }
                        },
                        label = {
                            Text(
                                text = "Farmable (${farmByItemId.size})",
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        modifier = Modifier.testTag("market_filter_farmable")
                    )
                    GoldMenu(
                        label = if (farmableSelected) "Category · Farmable" else "Category · $selectedCategory",
                        options = categories,
                        name = { it },
                        choose = { next ->
                            selectedCategory = next
                            onUpdateFilter { it.copy(marketCategory = next) }
                        }
                    )
                    GoldMenu(
                        label = "Sort · ${selectedSort.label}",
                        options = MarketSortOrder.optionsFor(uiState.marketSourceId),
                        name = { it.label },
                        choose = { next ->
                            selectedSort = next
                            onUpdateFilter { it.copy(marketSort = next) }
                        }
                    )
                }
            }
        }

        // Market Explorer List (with curated Farm & Forever drop-rate metadata joined on matching items)
        items(filteredMarket, key = { it.itemId }) { item ->
            val buyout = item.minBuyoutCopper
            val farmOpp = farmByItemId[item.itemId]
            val isWatched = item.itemId in watchedIds
            val baseMarket = com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
                itemId = item.itemId,
                fallbackName = item.name,
                fallbackCategory = item.category,
                fallbackRarity = item.rarity,
                marketItem = item
            )
            MaruCard(
                modifier = Modifier
                    .clickable { onInspectMarketItem(item.itemId) }
                    .testTag("market_item_card_${item.itemId}"),
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        com.example.ui.components.HearthItemIcon(
                            slot = baseMarket.slot,
                            rarity = baseMarket.rarity,
                            itemName = baseMarket.name,
                            category = baseMarket.categoryLabel,
                            size = 38.dp,
                            itemId = baseMarket.itemId.takeIf { it > 0 }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            com.example.ui.components.ExactTapBounds {
                                Text(
                                    text = baseMarket.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = com.example.ui.components.itemRarityColor(baseMarket.rarity),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = if (item.itemId > 0) {
                                        Modifier.clickable(onClickLabel = "Open ${baseMarket.name} on ${uiState.marketSourceId.displayName}") {
                                            runCatching {
                                                links.openUri(uiState.marketSourceId.itemUrl(item.itemId, baseMarket.name))
                                            }
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                            }
                            val metaTint = if (item.isStale || item.isBidOnlyListing) {
                                MaterialTheme.maruColors.volatilityAmber
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val compactAge = item.observedAtEpochMs?.let { formatCompactAge(it) }
                            val hasListingOrAge = item.quantity != null || compactAge != null
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = baseMarket.categoryLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = metaTint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (hasListingOrAge) {
                                    CompactListingMeta(
                                        listedCount = item.quantity,
                                        ageLabel = compactAge,
                                        tint = metaTint
                                    )
                                } else if (!item.hasObservedQuote && !item.isBidOnlyListing) {
                                    Text(
                                        text = "· ${item.sourceLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = metaTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (item.hasObservedQuote) {
                                val bidNow = item.bidCopper?.takeIf { it > 0L }
                                if (bidNow != null) {
                                    Text(
                                        text = "Current bid ${formatGoldCompact(bidNow)} (no buyout now)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.volatilityAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else if (item.isBidOnlyListing) {
                                Text(
                                    text = "Bid only (no buyout)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.volatilityAmber,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (buyout != null && item.hasObservedQuote) {
                                WowCurrencyText(copper = buyout, large = true)
                                val bidNow = item.bidCopper?.takeIf { it > 0L }
                                if (bidNow != null) {
                                    Text(
                                        text = "Bid ${formatGoldCompact(bidNow)} now",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.maruColors.volatilityAmber
                                    )
                                } else {
                                    item.marketAvg7dCopper?.let { avg ->
                                        Text(
                                            text = "7d avg ${formatGoldCompact(avg)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else if (item.isBidOnlyListing && item.bidCopper != null) {
                                WowCurrencyText(copper = item.bidCopper, large = true)
                                Text(
                                    text = "Bid only · no buyout",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.maruColors.volatilityAmber
                                )
                            } else {
                                Text(
                                    text = "No quote",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            item.isBidOnlyListing -> {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.maruColors.volatilityAmberContainer
                                ) {
                                    Text(
                                        text = "BID ONLY · NO BUYOUT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.volatilityAmber,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            item.isStale -> {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.maruColors.volatilityAmberContainer
                                ) {
                                    Text(
                                        text = "STALE QUOTE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.volatilityAmber,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            hasMarketAverage && item.dealScore != null && item.hasObservedQuote -> {
                                DealScoreBadge(dealScore = item.dealScore, pctVsAvg = item.pctVsAvg)
                            }

                            item.quantity != null || item.observedAtEpochMs != null -> {
                                Spacer(modifier = Modifier.width(1.dp))
                            }

                            else -> {
                                Spacer(modifier = Modifier.width(1.dp))
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val isDealOrSpike = hasMarketAverage && hasActiveDealOrSpike(item)
                            if (isDealOrSpike) {
                                val pulseAlpha = if (reducedMotion) {
                                    0.65f
                                } else {
                                    val pulseTransition = rememberInfiniteTransition(label = "market_spark_pulse_${item.itemId}")
                                    val a by pulseTransition.animateFloat(
                                        initialValue = 0.35f,
                                        targetValue = 0.85f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "market_spark_alpha_${item.itemId}"
                                    )
                                    a
                                }
                                val pulseTint = if (item.dealScore == com.example.domain.DealScore.OVERPRICED || (item.pctVsAvg ?: 0.0) >= 6.0) {
                                    WarmHearthAmber
                                } else {
                                    MaterialTheme.maruColors.dealGreen
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .border(
                                            width = 1.dp,
                                            color = pulseTint.copy(alpha = pulseAlpha),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .padding(2.dp)
                                        .testTag("market_deal_pulse_${item.itemId}")
                                ) {
                                    PriceHistoryMicroIcon(
                                        modifier = Modifier.testTag("market_price_history_icon_${item.itemId}")
                                    )
                                }
                            } else {
                                PriceHistoryMicroIcon(
                                    modifier = Modifier.testTag("market_price_history_icon_${item.itemId}")
                                )
                            }
                            IconButton(
                                onClick = {
                                    onToggleWatchItem(
                                        item.itemId,
                                        baseMarket.name,
                                        if (farmOpp != null) WatchSourceKind.FARM else WatchSourceKind.MARKET,
                                        farmOpp?.let { "${it.dropObservation.sourceName} · ${it.dropObservation.zone}" }
                                    )
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("market_watch_button_${item.itemId}")
                            ) {
                                Icon(
                                    imageVector = if (isWatched) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                    contentDescription = if (isWatched) {
                                        "Watching ${baseMarket.name}"
                                    } else {
                                        "Watch ${baseMarket.name}"
                                    },
                                    tint = if (isWatched) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Joined Farm & Forever Drop-Rate metadata when this market item is farmable
                    if (farmOpp != null) {
                        val obs = farmOpp.dropObservation
                        val dropTint = when (obs.basis) {
                            DropRateBasis.FOREVER_OBSERVED -> MaterialTheme.maruColors.dealGreen
                            DropRateBasis.CLASSIC_ERA_FALLBACK -> MaterialTheme.maruColors.volatilityAmber
                            DropRateBasis.FOREVER_UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("market_farm_meta_${item.itemId}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${obs.sourceName} (${farmOpp.spec.sourceKind.label}) · ${obs.zone}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = MakeGoldEngine.formatDropChanceSummary(obs),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = dropTint,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .testTag("farm_drop_badge_${farmOpp.spec.farmId}")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = farmOpp.readinessReason,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (farmOpp.readiness == com.example.domain.OpportunityReadiness.READY_NOW) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.maruColors.volatilityAmber
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    farmOpp.crossProfessionNote?.takeIf { it.isNotBlank() }?.let { note ->
                                        Text(
                                            text = note,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { openDropTableInBrowser(context, obs.sourceReferenceUrl) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("view_drop_table_${farmOpp.spec.farmId}")
                                ) {
                                    Text(
                                        text = "Drop table",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedCategory.equals("Farmable", ignoreCase = true) || filteredMarket.any { it.itemId in farmByItemId }) {
            item(key = "farm_drop_attribution") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Drop rates prefer verified WoW: Forever observations; Classic Era fallback or unverified notes are labeled clearly.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                    Text(
                        text = MakeGoldEngine.DROP_DATA_ATTRIBUTION,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier.testTag("farm_drop_data_attribution")
                    )
                }
            }
        }
    }
}

@Composable
private fun MarketMoversCard(
    movers: MarketMoversSummary,
    onSelectMover: (MarketMover) -> Unit
) {
    MaruCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("market_movers_card"),
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Market Movers (vs. 7d avg)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                            contentDescription = "Top winners",
                            tint = MaterialTheme.maruColors.dealGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Winners",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.maruColors.dealGreen
                        )
                    }
                    if (movers.winners.isEmpty()) {
                        Text(
                            text = "No surges",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                    } else {
                        movers.winners.forEach { mover ->
                            MarketMoverRow(
                                mover = mover,
                                isWinner = true,
                                onClick = { onSelectMover(mover) }
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.TrendingDown,
                            contentDescription = "Top losers",
                            tint = MaterialTheme.maruColors.alertRed,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Losers",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.maruColors.alertRed
                        )
                    }
                    if (movers.losers.isEmpty()) {
                        Text(
                            text = "No dips",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                    } else {
                        movers.losers.forEach { mover ->
                            MarketMoverRow(
                                mover = mover,
                                isWinner = false,
                                onClick = { onSelectMover(mover) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketMoverRow(
    mover: MarketMover,
    isWinner: Boolean,
    onClick: () -> Unit
) {
    val pctTint = if (isWinner) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.alertRed
    val pctLabel = "${if (mover.pctVsAvg >= 0.0) "+" else ""}${"%.0f".format(mover.pctVsAvg)}%"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "Filter Market for ${mover.name}", onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag("market_mover_${mover.itemId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = mover.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = pctLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = pctTint,
            maxLines = 1,
            softWrap = false
        )
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.professionShoppingList(
    uiState: MaruUiState,
    onSelectProfessionRange: (String, Int, Int) -> Unit,
    onInspectMarketItem: (Int) -> Unit
) {
    // Profession Leveling Shopping List & Cost Calculator
    item(key = "profession_selector_card") {
        MaruCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader(
                    title = "Profession Leveling Reagents",
                    subtitle = "1–300 shopping list (usable offline; prices appear when observed)"
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ForeverCatalog.professionRoutes.filter { uiState.activeProfessionProfile?.hasProfession(it.name) == true &&
                        uiState.levelingSelection?.contains(com.example.domain.professionKey(it.name)) != false }) { route ->
                        val profIcon = com.example.domain.WowIconResolver.professionIconName(route.name)
                        FilterChip(
                            selected = uiState.selectedProfession.equals(route.name, ignoreCase = true),
                            onClick = {
                                onSelectProfessionRange(route.name, uiState.profFromSkill, uiState.profToSkill)
                            },
                            leadingIcon = if (profIcon != null) {
                                {
                                    com.example.ui.components.WowIconBadge(
                                        iconName = profIcon,
                                        size = 18.dp,
                                        cornerRadius = 4.dp,
                                        borderColor = MaterialTheme.maruColors.cardBorder,
                                        contentDescription = null,
                                        fallback = {
                                            Text(
                                                text = route.name.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    )
                                }
                            } else null,
                            label = { Text(route.name) },
                            modifier = Modifier.testTag("prof_chip_${route.name}")
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Skill Bracket",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${uiState.profFromSkill} → ${uiState.profToSkill}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    RangeSlider(
                        value = uiState.profFromSkill.toFloat()..uiState.profToSkill.toFloat(),
                        onValueChange = { range ->
                            onSelectProfessionRange(
                                uiState.selectedProfession,
                                range.start.roundToInt(),
                                range.endInclusive.roundToInt()
                            )
                        },
                        valueRange = 1f..300f,
                        steps = 28
                    )
                }

                uiState.professionCost?.let { summary ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Observed Reagent Cost",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (summary.totalCostCopper != null) {
                                    WowCurrencyText(copper = summary.totalCostCopper, large = true)
                                } else {
                                    Text(
                                        text = "No quote (${summary.quotedReagentCount}/${summary.reagents.size} priced)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                }
                                if (summary.dippingCount > 0) {
                                    Text(
                                        text = "${summary.dippingCount} reagent${if (summary.dippingCount == 1) "" else "s"} dipping right now",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.maruColors.dealGreen
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = summary.routeNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    uiState.professionCost?.let { summary ->
        item(key = "profession_reagents_card") {
            MaruCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Required Reagents (${summary.reagents.size})",
                        subtitle = "Tap any reagent to inspect price history"
                    )
                    summary.reagents.forEachIndexed { idx, mat ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        val relatedCraft = uiState.craftGoldOpportunities.firstOrNull { opp ->
                            opp.spec.profession.equals(uiState.selectedProfession, ignoreCase = true) &&
                                (opp.spec.finishedItemId == mat.itemId || opp.reagents.any { it.itemId == mat.itemId })
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (mat.isDipping) MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.4f)
                                    else MaterialTheme.colorScheme.surface
                                )
                                .clickable { onInspectMarketItem(mat.itemId) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.example.ui.components.HearthItemIcon(
                                slot = null,
                                rarity = com.example.domain.ItemRarity.COMMON,
                                itemName = mat.itemName,
                                category = "Trade Goods",
                                size = 28.dp,
                                itemId = mat.itemId.takeIf { it > 0 }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (relatedCraft != null) {
                                        RecipeStatusIcon(
                                            status = deriveCraftRecipeStatus(relatedCraft, uiState.activeProfessionProfile),
                                            iconSize = 14.dp,
                                            modifier = Modifier.testTag("shopping_recipe_status_${mat.itemId}")
                                        )
                                    }
                                    Text(
                                        text = "${mat.quantity}x ${mat.itemName}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (mat.isDipping) MaterialTheme.maruColors.dealGreen else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val priceMeta = when {
                                    mat.unitPriceCopper == null -> "No quote"
                                    mat.isStale -> "${formatGoldCompact(mat.unitPriceCopper)} ea · Stale"
                                    mat.pctVsAvg != null -> "${formatGoldCompact(mat.unitPriceCopper)} ea · ${if (mat.pctVsAvg >= 0) "+" else ""}${"%.0f".format(mat.pctVsAvg)}% vs 7d"
                                    else -> "${formatGoldCompact(mat.unitPriceCopper)} ea"
                                }
                                Text(
                                    text = priceMeta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        mat.isDipping -> MaterialTheme.maruColors.dealGreen
                                        mat.isStale -> MaterialTheme.maruColors.volatilityAmber
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (mat.totalPriceCopper != null) {
                                WowCurrencyText(copper = mat.totalPriceCopper)
                            } else {
                                Text(
                                    text = "No quote",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
