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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ForeverCatalog
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketMover
import com.example.domain.MarketMoversSummary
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
    onSelectRadarSensitivity: (MarketAlertSensitivity) -> Unit = {},
    onTogglePinRadarItem: (Int) -> Unit = {},
    onSnoozeRadarItem: (Int) -> Unit = {},
    onClearRadarSnoozes: () -> Unit = {}
) {
    val reducedMotion = rememberReducedMotion()
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var showDiagnosticsDetails by remember { mutableStateOf(false) }

    val categories = listOf("All", "Consumables", "Trade Goods", "Enchants", "BoE Gear")

    val filteredMarket = remember(uiState.marketItems, searchQuery, selectedCategory) {
        uiState.marketItems.values
            .filter { item ->
                (selectedCategory == "All" || item.category.equals(selectedCategory, ignoreCase = true)) &&
                    (searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true))
            }
            .sortedWith(
                compareByDescending<MarketItemSnapshot> { it.hasObservedQuote && !it.isStale }
                    .thenByDescending { it.isBidOnlyListing && !it.isStale }
                    .thenBy { it.pctVsAvg ?: Double.MAX_VALUE }
                    .thenBy { it.name }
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
                if (diagnostics == null) Text(uiState.marketSourceSummary, style = MaterialTheme.typography.bodySmall)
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
                                        MarketRefreshOutcome.VERIFIED_QUOTES -> "Prices from AHledger ↗"
                                        MarketRefreshOutcome.NETWORK_FAILURE -> "AHledger refresh failed · cached ↗"
                                        else -> "Cached AHledger prices ↗"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (diagnostics.outcome) {
                                        MarketRefreshOutcome.VERIFIED_QUOTES -> MaterialTheme.maruColors.dealGreen
                                        else -> MaterialTheme.maruColors.volatilityAmber
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { runCatching { links.openUri("https://ahledger.com/developers") } }
                                        .testTag("market_diagnostics_summary")
                                )
                                TextButton(
                                    onClick = { showDiagnosticsDetails = !showDiagnosticsDetails },
                                    modifier = Modifier.testTag("market_diagnostics_details_button")
                                ) {
                                    Text(if (showDiagnosticsDetails) "Hide details" else "Details")
                                }
                                IconButton(
                                    onClick = onRefreshMarket,
                                    enabled = !uiState.isRefreshingMarket,
                                    modifier = Modifier.testTag("refresh_market_button")
                                ) {
                                    if (uiState.isRefreshingMarket) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    } else {
                                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh AH prices")
                                    }
                                }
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
                        IconButton(
                            onClick = onRefreshMarket,
                            enabled = !uiState.isRefreshingMarket,
                            modifier = Modifier.testTag("refresh_market_button")
                        ) {
                            if (uiState.isRefreshingMarket) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = "Refresh AH prices")
                            }
                        }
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
        if (!marketMovers.isEmpty) {
            item(key = "market_movers_card") {
                MarketMoversCard(
                    movers = marketMovers,
                    onSelectMover = { mover ->
                        searchQuery = mover.name
                        selectedCategory = "All"
                    }
                )
            }
        }

        // Market Search & Category Filter
        item(key = "market_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search catalog items (Black Lotus, Flask, Devilsaur…)") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("market_search_input")
                )
                GoldMenu("Category · $selectedCategory", categories, { it }) { selectedCategory = it }
            }
        }

        // Market Explorer List
        items(filteredMarket, key = { it.itemId }) { item ->
            val buyout = item.minBuyoutCopper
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
                            size = 38.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = baseMarket.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = com.example.ui.components.itemRarityColor(baseMarket.rarity),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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

                            item.dealScore != null && item.hasObservedQuote -> {
                                DealScoreBadge(dealScore = item.dealScore, pctVsAvg = item.pctVsAvg)
                            }

                            item.quantity != null || item.observedAtEpochMs != null -> {
                                Spacer(modifier = Modifier.width(1.dp))
                            }

                            else -> {
                                Spacer(modifier = Modifier.width(1.dp))
                            }
                        }
                        val isDealOrSpike = hasActiveDealOrSpike(item)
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
                    }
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
                        FilterChip(
                            selected = uiState.selectedProfession.equals(route.name, ignoreCase = true),
                            onClick = {
                                onSelectProfessionRange(route.name, uiState.profFromSkill, uiState.profToSkill)
                            },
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
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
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
