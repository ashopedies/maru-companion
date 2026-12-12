package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.data.isVerifiedAhGearOffer
import com.example.data.matchingScoreProfile
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterStats
import com.example.domain.DownrankSpellRow
import com.example.domain.ForeverCatalog
import com.example.domain.GearScore
import com.example.domain.ItemDisplayResolver
import com.example.domain.UpgradeCandidateResult
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.gainPerGold
import com.example.ui.MaruUiState
import com.example.ui.components.HearthItemSummaryRow
import com.example.ui.components.MaruCard
import com.example.ui.components.MaruGuideBanner
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.MaruSingleObservationCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.components.resolveAhUpgradeTradeoffObservation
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
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    val activeChar = uiState.activeCharacter
    val simResult = uiState.simResult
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
    val activeScorer = remember(activeChar, effectiveConfig, activeSaved, uiState.activePlayIntent) {
        gearScoreFor(activeChar, effectiveConfig, activeSaved, uiState.activePlayIntent)
    }

    val context = LocalContext.current.applicationContext
    val scanner = remember(context) { AuctionUpgradeScan(context) }
    val uri = LocalUriHandler.current
    var localScan by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent) {
        mutableStateOf<UpgradeScanResult?>(null)
    }
    var request by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent) {
        mutableIntStateOf(0)
    }
    var localLoading by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent) {
        mutableStateOf(false)
    }
    var localError by remember(activeChar, effectiveConfig, uiState.savedArmoryProfile, uiState.activePlayIntent) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(
        activeChar,
        effectiveConfig,
        uiState.savedArmoryProfile,
        uiState.activePlayIntent,
        request
    ) {
        if (onScanAhUpgrades != null) {
            onScanAhUpgrades(request > 0)
        } else {
            localLoading = true
            localError = null
            try {
                localScan = scanner.run(
                    activeChar,
                    effectiveConfig,
                    request > 0,
                    uiState.savedArmoryProfile,
                    uiState.activePlayIntent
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
    val verifiedOffers = remember(scan, uiState.marketItems) {
        scan?.offers.orEmpty().filter { isVerifiedAhGearOffer(it, uiState.marketItems) }
    }
    val unverifiedOffers = remember(scan, uiState.marketItems) {
        val explicit = scan?.unverifiedOffers.orEmpty()
        val leftover = scan?.offers.orEmpty().filterNot { isVerifiedAhGearOffer(it, uiState.marketItems) }
        (explicit + leftover).distinctBy { it.item.itemId }
    }
    var showUnverifiedListings by remember(scan) { mutableStateOf(false) }

    val equippedBySlot = remember(activeChar.equippedItems) {
        activeChar.equippedItems.associateBy { it.slot }
    }
    val rankedVerifiedOffers = remember(verifiedOffers, activeScorer, equippedBySlot, activeSaved?.reportedStats?.hitPct) {
        verifiedOffers
            .map { offer ->
                val hasAuthoritativeScanDelta =
                    offer.metricDelta != 0.0 || offer.equippedScore > 0.0 || offer.candidateScore > 0.0
                val delta = if (hasAuthoritativeScanDelta) {
                    offer.metricDelta
                } else {
                    val oldStats = equippedBySlot[offer.item.slot]?.stats ?: CharacterStats()
                    activeScorer.explainSwap(
                        old = oldStats,
                        new = offer.item.stats,
                        currentHit = activeSaved?.reportedStats?.hitPct,
                        slot = offer.item.slot
                    )?.totalDeltaPoints ?: offer.metricDelta
                }
                offer to delta
            }
            .filter { (_, delta) -> delta >= 0.05 }
            .sortedWith(
                compareByDescending<Pair<UpgradeCandidateResult, Double>> { (offer, delta) ->
                    val copper = offer.ahPriceCopper?.takeIf { it > 0L }
                    if (copper != null) delta / (copper / 10_000.0) else (offer.gainPerGold ?: 0.0)
                }.thenByDescending { (_, delta) -> delta }
            )
            .map { (offer, _) -> offer }
    }
    val offers = rankedVerifiedOffers
    var selectedSlotFilterName by rememberSaveable(activeChar.id) { mutableStateOf<String?>(null) }
    var selectedMaxGoldFilter by rememberSaveable(activeChar.id) { mutableStateOf<Int?>(null) }
    val availableSlots = remember(offers) {
        offers.map { it.item.slot }.distinct()
    }
    val selectedSlotFilter = remember(selectedSlotFilterName, availableSlots) {
        availableSlots.firstOrNull { it.name == selectedSlotFilterName }
    }
    val displayedOffers = remember(offers, selectedSlotFilter, selectedMaxGoldFilter) {
        offers.filter { offer ->
            val slotOk = selectedSlotFilter == null || offer.item.slot == selectedSlotFilter
            val budgetOk = selectedMaxGoldFilter == null ||
                (offer.ahPriceCopper?.let { it <= selectedMaxGoldFilter!! * 10_000L } ?: true)
            slotOk && budgetOk
        }
    }
    val marketPoolLabel = "${activeChar.region.code} ${activeChar.ruleset.apiName} · ${activeChar.faction.label}"
    val ahTradeoffObservation = remember(offers, activeScorer, equippedBySlot, activeSaved?.reportedStats?.hitPct) {
        resolveAhUpgradeTradeoffObservation(
            offers = offers,
            scorer = activeScorer,
            equippedBySlot = equippedBySlot,
            currentHit = activeSaved?.reportedStats?.hitPct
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
            currentHit = activeSaved?.reportedStats?.hitPct,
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1 & 2. Cap-Aware Summary + Active Leveling vs. Endgame Toggle
        item(key = "gear_summary_and_caps") {
            MaruCard(accentBorder = MaterialTheme.maruColors.cardBorder) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val normalizedSpec = activeChar.spec.takeIf { it.isNotBlank() }?.let {
                        ItemDisplayResolver.canonicalSpecName(it)
                            .takeUnless { s -> s.equals("Unknown", ignoreCase = true) }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            com.example.ui.components.SpecMicroIcon(
                                specName = normalizedSpec ?: activeScorer.profile.displayName,
                                wowClass = activeChar.wowClass,
                                iconSize = 16.dp,
                                modifier = Modifier.testTag("gear_spec_icon")
                            )
                            Text(
                                text = buildList {
                                    add(activeChar.name)
                                    add("Lv ${activeChar.level}")
                                    add(if (normalizedSpec != null) "$normalizedSpec ${activeChar.wowClass.displayName}" else activeChar.wowClass.displayName)
                                }.joinToString(" · "),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Upgrade score · ${activeScorer.profile.displayName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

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

                    // Compact Cap-Aware Summary
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gear_cap_summary"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cap-Aware Summary",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "vs Lv ${activeChar.level + effectiveConfig.bossLevelDelta} target",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        simResult.statCaps.forEach { cap ->
                            val progress = (cap.currentPct / cap.capPct.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                            val barColor = when {
                                cap.isUnderCap -> MaterialTheme.maruColors.alertRed
                                cap.isOverCap -> MaterialTheme.maruColors.volatilityAmber
                                else -> MaterialTheme.maruColors.dealGreen
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = cap.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${"%.1f".format(cap.currentPct)} / ${"%.0f".format(cap.capPct)} · ${cap.statusText}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                        color = barColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = barColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. AH Upgrades (Primary Section)
        item(key = "ah_upgrade_heading") {
            var scanDetailsExpanded by rememberSaveable(activeChar.id) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader(
                    title = "AH Upgrades",
                    subtitle = "$marketPoolLabel · ${if (isLeveling) "Leveling" else "Endgame"}",
                    trailing = {
                        IconButton(
                            onClick = { request++ },
                            enabled = !loading,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ah_upgrade_scan_button")
                        ) {
                            if (loading) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = if (offers.isEmpty()) "Find an upgrade" else "Refresh AH upgrades",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                )
                if (GearScore.isUnknownPriestRole(activeChar, uiState.activePlayIntent)) {
                    Text(
                        text = "Role ambiguous · showing ${activeScorer.profile.displayName} (pick Solo damage or Healing above)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("ah_upgrade_role_hint")
                    )
                }
                scan?.let { result ->
                    val shortTime = DateFormat.getTimeInstance(DateFormat.SHORT)
                        .format(Date(result.observed))
                    Surface(
                        onClick = { scanDetailsExpanded = !scanDetailsExpanded },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("ah_upgrade_scan_age")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Snapshot · ${formatRelativeAge(result.observed)} · ${offers.size} upgrades",
                                    style = MaterialTheme.typography.labelMedium,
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
                                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.6f))
                                Text(
                                    text = "Observed $shortTime · ${result.scored} of ${result.totalListedEligible} listed items scored · ${offers.size} verified upgrades shown",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("ah_upgrade_coverage")
                                )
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
                                        text = "${result.skipReasons.values.sum()} item types skipped: " +
                                            result.skipReasons.entries.sortedByDescending { it.value }
                                                .joinToString(" · ") { (reason, count) -> "$reason ($count)" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "Ranked by upgrade points per gold. Tap any item to compare stats.",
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
                    if (offers.isEmpty() && !loading) {
                        Text(
                            text = "No verified positive upgrades among the scored items.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (scan == null && error == null && !loading) {
                    Text(
                        text = "First scan downloads the Forever item index (about 22 MB).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { request++ },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Find an upgrade")
                    }
                }
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (offers.isNotEmpty()) {
            item(key = "ah_upgrade_filters") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (availableSlots.size > 1) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ah_upgrade_slot_filters")
                        ) {
                            item(key = "slot_all") {
                                FilterChip(
                                    selected = selectedSlotFilter == null,
                                    onClick = { selectedSlotFilterName = null },
                                    label = { Text("All slots") }
                                )
                            }
                            items(availableSlots, key = { it.name }) { slot ->
                                FilterChip(
                                    selected = selectedSlotFilter == slot,
                                    onClick = {
                                        selectedSlotFilterName = if (selectedSlotFilter == slot) null else slot.name
                                    },
                                    label = { Text(slot.label) }
                                )
                            }
                        }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ah_upgrade_budget_filters")
                    ) {
                        val budgetOptions = listOf<Pair<Int?, String>>(
                            null to "Any gold",
                            10 to "≤ 10g",
                            50 to "≤ 50g",
                            150 to "≤ 150g"
                        )
                        items(budgetOptions, key = { it.second }) { (limit, label) ->
                            FilterChip(
                                selected = selectedMaxGoldFilter == limit,
                                onClick = {
                                    selectedMaxGoldFilter = if (selectedMaxGoldFilter == limit && limit != null) null else limit
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        if (ahTradeoffObservation != null) {
            item(key = "ah_upgrade_maru_observation") {
                MaruSingleObservationCard(
                    observation = ahTradeoffObservation,
                    onClick = {
                        offers.firstOrNull { it.item.itemId == ahTradeoffObservation.targetItemId }?.let { target ->
                            inspectedOffer = target
                        }
                    }
                )
            }
        }

        if (offers.isNotEmpty() && displayedOffers.isEmpty()) {
            item(key = "ah_upgrade_filtered_empty") {
                MaruCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "No AH upgrades match your slot or gold filters.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(
                            onClick = {
                                selectedSlotFilterName = null
                                selectedMaxGoldFilter = null
                            }
                        ) {
                            Text("Clear filters")
                        }
                    }
                }
            }
        }

        items(displayedOffers, key = { it.item.itemId }) { upgrade ->
            val quoteAge = scan?.observed?.takeIf { it > 0L }?.let { formatRelativeAge(it) }
            val equippedForSlot = equippedBySlot[upgrade.item.slot]
            val hasAuthoritativeScanDelta =
                upgrade.metricDelta != 0.0 || upgrade.equippedScore > 0.0 || upgrade.candidateScore > 0.0
            val liveSwap = remember(
                upgrade,
                equippedForSlot,
                activeScorer,
                activeSaved?.reportedStats?.hitPct,
                hasAuthoritativeScanDelta
            ) {
                if (hasAuthoritativeScanDelta) {
                    null
                } else {
                    activeScorer.explainSwap(
                        old = equippedForSlot?.stats ?: CharacterStats(),
                        new = upgrade.item.stats,
                        currentHit = activeSaved?.reportedStats?.hitPct,
                        slot = upgrade.item.slot
                    )
                }
            }
            val displayedDelta = if (hasAuthoritativeScanDelta) {
                upgrade.metricDelta
            } else {
                liveSwap?.totalDeltaPoints ?: upgrade.metricDelta
            }
            val displayedGainPercent = when {
                hasAuthoritativeScanDelta && (upgrade.gainPercent != 0.0 || upgrade.equippedScore > 0.0 || upgrade.candidateScore > 0.0) ->
                    if (upgrade.gainPercent != 0.0) upgrade.gainPercent
                    else GearScore.computeGainPercent(upgrade.equippedScore, upgrade.candidateScore)
                liveSwap != null -> liveSwap.gainPercent
                else -> GearScore.computeGainPercent(upgrade.equippedScore, upgrade.candidateScore)
            }
            MaruCard(
                modifier = Modifier
                    .clickable(onClickLabel = "Compare ${upgrade.item.name} with equipped") {
                        inspectedOffer = upgrade
                    }
                    .testTag("gear_upgrade_card_${upgrade.item.itemId}")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val resolvedReplacedName = equippedForSlot
                        ?.let { ItemDisplayResolver.displayName(it, uiState.marketItems) }
                        ?: upgrade.currentItemName
                    HearthItemSummaryRow(
                        name = upgrade.item.name,
                        slot = upgrade.item.slot,
                        rarity = upgrade.item.rarity,
                        subtitle = "Replaces $resolvedReplacedName",
                        priceCopper = upgrade.ahPriceCopper,
                        marketLabel = "${activeChar.region.code} ${activeChar.ruleset.apiName}",
                        quoteAgeLabel = quoteAge,
                        pointsDeltaLabel = GearScore.formatGainPercentBadge(displayedGainPercent),
                        sourceLabel = upgrade.item.sourceLocation.ifBlank { "Auction House" }
                    )
                    val value = upgrade.ahPriceCopper?.takeIf { it > 0L }?.let { copper ->
                        displayedDelta / (copper / 10_000.0)
                    } ?: upgrade.gainPerGold
                    val valueLabel = when {
                        value == null -> "—"
                        abs(value) < 0.01 -> "<0.01"
                        else -> "%.2f".format(value)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$valueLabel pts / gold",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        com.example.ui.components.CompactExternalLinkButton(
                            contentDescription = "Open ${upgrade.item.name} on AHledger",
                            onClick = {
                                uri.openUri(
                                    "https://ahledger.com/items/${upgrade.item.itemId}-" +
                                        upgrade.item.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                                )
                            },
                            modifier = Modifier.testTag("ah_upgrade_ahledger_${upgrade.item.itemId}")
                        )
                    }
                }
            }
        }

        if (showUnverifiedListings && unverifiedOffers.isNotEmpty()) {
            item(key = "ah_unverified_header") {
                Text(
                    text = "UNVERIFIED LISTINGS (HIDDEN BY DEFAULT)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.maruColors.volatilityAmber,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("ah_upgrade_unverified_header")
                )
            }
            items(unverifiedOffers, key = { "unverified_${it.item.itemId}" }) { upgrade ->
                MaruCard(
                    accentBorder = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.55f),
                    modifier = Modifier.testTag("gear_upgrade_unverified_card_${upgrade.item.itemId}")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = upgrade.item.name.ifBlank { "Item #${upgrade.item.itemId}" },
                                style = MaterialTheme.typography.titleSmall,
                                color = upgrade.item.rarity.color,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "UNVERIFIED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.volatilityAmber,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val unverifiedGainPct = GearScore.computeGainPercent(upgrade.equippedScore, upgrade.candidateScore)
                            .let { computed -> if (upgrade.gainPercent != 0.0 || upgrade.equippedScore > 0.0) upgrade.gainPercent else computed }
                        Text(
                            text = "${upgrade.item.slot.label} · ${GearScore.formatGainPercentBadge(unverifiedGainPct)} · ${upgrade.ahPriceCopper?.let { formatGoldCompact(it) } ?: "—"} · Quote or item stats not verified",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. AH Gear Weights (Poise reference weights)
        item(key = "gear_score_weights") {
            MaruCard(modifier = Modifier.testTag("gear_weights_card")) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "AH Gear Weights",
                        subtitle = "${if (isLeveling) "Leveling" else "Endgame"} · Lv ${activeChar.level}"
                    )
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
                    val weights = activeScorer.marginalWeights(activeSaved?.reportedStats?.hitPct)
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
                    if (activeSaved?.reportedStats?.hitPct == null) {
                        Text(
                            text = "Current hit% unavailable — cap-dependent hit swaps are skipped.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Upgrade score Forever stat weight model",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
        }

        // 5. Downrank Helper (hidden for non-mana classes)
        if (uiState.downrankRows.isNotEmpty()) {
            item(key = "downrank_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("downrank_section"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SectionHeader(
                        title = "Downrank Helper",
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
            val specHint = when (intent) {
                CharacterPlayIntent.AUTO -> null
                CharacterPlayIntent.SOLO_DAMAGE -> if (wowClass == com.example.domain.WowClass.SHAMAN) "Enhancement" else "Elemental"
                CharacterPlayIntent.HEALING -> if (wowClass == com.example.domain.WowClass.SHAMAN) "Restoration" else "Healing"
                CharacterPlayIntent.TANK -> "Tank"
            }
            FilterChip(
                selected = activeIntent == intent,
                onClick = { onSelect(intent) },
                leadingIcon = specHint?.let { hint ->
                    { com.example.ui.components.SpecMicroIcon(specName = hint, wowClass = wowClass, iconSize = 15.dp) }
                },
                label = { Text(label) },
                modifier = Modifier.testTag("sim_weights_play_intent_${intent.name.lowercase()}")
            )
        }
    }
}
