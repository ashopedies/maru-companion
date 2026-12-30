package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftSelfUseVerdict
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DataFreshnessTier
import com.example.domain.DemandStatus
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCatalog
import com.example.domain.FreshnessSource
import com.example.ui.components.MaruFreshnessScanButton
import com.example.ui.components.rememberFreshnessClockMs
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.OpportunityReadiness
import com.example.domain.WatchBaselineSource
import com.example.domain.WatchSourceKind
import com.example.domain.WatchedItemStatus
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.isAllowedDropReferenceUrl
import com.example.domain.professionKey
import com.example.ui.MaruUiState
import com.example.ui.components.MarketRadarStrip
import com.example.ui.components.isCraftRecipeMaterialsReady
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Validates that a farming source link uses an allowlisted HTTPS reference host
 * before opening the exact drop table page in the system browser.
 */
fun openDropTableInBrowser(context: Context, rawUrl: String): Boolean {
    if (!isAllowedDropReferenceUrl(rawUrl)) return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim())).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private enum class CraftView(val label: String) {
    BUY("Buy & craft"), TRANSMUTES("Transmutes"), BOOK("Recipe book")
}

private enum class CraftOrder(val label: String) {
    GAIN("Profit per craft"), MARGIN("Margin %"), PRICE("Asking price")
}

@Composable
fun MakeGoldScreen(
    uiState: MaruUiState,
    listState: LazyListState = rememberLazyListState(),
    onUpdateFilter: ((MakeGoldFilterState) -> MakeGoldFilterState) -> Unit,
    onRefreshMarket: () -> Unit,
    onSaveProfessions: (String, List<CharacterProfessionEntry>, Set<Int>, Map<Int, Int>) -> Unit,
    onPinFarm: (FarmGoldOpportunity) -> Unit,
    onPinCraft: (CraftGoldOpportunity) -> Unit,
    onUnpinPlan: (String) -> Unit,
    onOpenArmory: () -> Unit,
    onInspectMarketItem: (Int) -> Unit = {},
    onSelectProfessionRange: (String, Int, Int) -> Unit = { _, _, _ -> },
    onOpenQuickPriceCheck: () -> Unit = {},
    modifier: Modifier = Modifier,
    marketListState: LazyListState = rememberLazyListState(),
    onRecordMaterialVerdicts: (Map<String, com.example.data.MaterialVerdictObservation>) -> Unit = {},
    onToggleKnownRecipe: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    onLoadItemPriceHistory: (suspend (Int) -> com.example.domain.ItemPriceHistoryRecord?)? = null,
    onPickLinkedLuaFiles: (() -> Unit)? = null,
    onSyncAllLinkedLuaFiles: (() -> Unit)? = null,
    onSelectRadarSensitivity: (MarketAlertSensitivity) -> Unit = {},
    onTogglePinRadarItem: (Int) -> Unit = {},
    onToggleWatchItem: (Int, String?, WatchSourceKind, String?) -> Unit = { id, _, _, _ ->
        onTogglePinRadarItem(id)
    },
    onSnoozeRadarItem: (Int) -> Unit = {},
    onClearRadarSnoozes: () -> Unit = {},
    onSaveMaterialPresence: ((String, Map<Int, Int>, Set<Int>) -> Unit)? = null
) {
    val context = LocalContext.current
    val filter = uiState.makeGoldFilter
    val activeChar = uiState.activeCharacter
    val activeProfile = uiState.activeProfessionProfile
    var showProfessionEditor by remember(activeChar?.id) { mutableStateOf(false) }
    val watchedIds = remember(uiState.watchedItemIds, uiState.marketRadarPrefs.pinnedItemIds) {
        uiState.watchedItemIds + uiState.marketRadarPrefs.pinnedItemIds
    }
    val nowMs = rememberFreshnessClockMs()

    var craftView by remember(activeChar?.id, activeProfile?.professions) { mutableStateOf(CraftView.BUY) }
    var craftOrder by remember(activeChar?.id, craftView) { mutableStateOf(CraftOrder.GAIN) }
    androidx.compose.runtime.LaunchedEffect(uiState.pendingCraftJump?.nonce) {
        val jump = uiState.pendingCraftJump ?: return@LaunchedEffect
        craftView = if (jump.isTransmute && activeProfile?.hasProfession("Alchemy") == true) {
            CraftView.TRANSMUTES
        } else {
            CraftView.BUY
        }
    }
    var editMaterials by remember(activeChar?.id) { mutableStateOf(false) }
    val markedIds = activeProfile?.allMarkedMaterialIds()
        .orEmpty()
        .filterNot(MakeGoldEngine::isVendorSourcedItem)
        .toSet()
    val eligible = remember(uiState.craftGoldOpportunities, activeProfile) {
        uiState.craftGoldOpportunities.filter {
            it.readiness == OpportunityReadiness.READY_NOW &&
                activeProfile?.hasProfession(it.spec.profession) == true
        }
    }
    val materialView = filter.segment == MakeGoldSegment.PROFESSIONS
    val professions = activeProfile?.professions.orEmpty().map { it.name }
    var bookProfession by remember(activeChar?.id, professions) { mutableStateOf(professions.firstOrNull()) }
    val assets = LocalContext.current.assets
    var upgradeDbRevision by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    LaunchedEffect(assets) {
        MakeGoldEngine.ensureTsvRecipesLoaded(assets)
        MakeGoldEngine.ensureForeverDropRatesLoaded(assets)
    }
    LaunchedEffect(context) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.example.domain.ItemDisplayResolver.warmFromUpgradeDb(context)
        }
        upgradeDbRevision++
    }
    val inBook = filter.segment == MakeGoldSegment.CRAFT && craftView == CraftView.BOOK
    val professionKeys = remember(professions) { professions.map(::professionKey).toSet() }
    val professionRows: List<List<String>>? by produceState<List<List<String>>?>(
        initialValue = if (professionKeys.isEmpty()) emptyList() else ProfessionRecipesAssetCache.peekFiltered(professionKeys),
        key1 = professionKeys,
        key2 = assets
    ) {
        if (professionKeys.isEmpty()) {
            value = emptyList()
        } else {
            val cached = ProfessionRecipesAssetCache.peekFiltered(professionKeys)
            if (cached != null) {
                value = cached
            } else {
                value = null
                value = ProfessionRecipesAssetCache.loadAndFilter(assets, professionKeys)
            }
        }
    }
    val activeProfessionRows = remember(professionRows, professionKeys) {
        if (professionKeys.isEmpty()) emptyList()
        else professionRows?.filter { it.isNotEmpty() && professionKey(it[0]) in professionKeys }
    }
    val bookRows = remember(activeProfessionRows, bookProfession) {
        bookProfession?.let { name -> activeProfessionRows?.filter { professionKey(it[0]) == professionKey(name) } }
    }
    val candidates = if (inBook) uiState.craftGoldOpportunities.filter {
        bookProfession?.let { name -> professionKey(name) == professionKey(it.spec.profession) } == true
    } else eligible
    val filteredCrafts = remember(candidates, filter.segment, filter.searchQuery, craftView, craftOrder) {
        if (filter.segment != MakeGoldSegment.CRAFT) emptyList() else candidates.filter { opp ->
            (craftView != CraftView.TRANSMUTES || opp.spec.cooldownMinutes != null) &&
                (opp.spec.name.contains(filter.searchQuery, true) || opp.spec.profession.contains(filter.searchQuery, true) ||
                    opp.reagents.any { it.itemName.contains(filter.searchQuery, true) })
        }.sortedWith(
            if (craftOrder == CraftOrder.GAIN) {
                MakeGoldEngine.craftGainComparator()
            } else {
                compareByDescending<CraftGoldOpportunity> {
                    when (craftOrder) {
                        CraftOrder.GAIN -> it.estimatedEconomicMarginCopper?.toDouble()
                        CraftOrder.MARGIN -> it.marginPercent
                        CraftOrder.PRICE -> it.finishedUnitBuyoutCopper?.toDouble()
                    }
                }.thenBy { it.spec.name }
            }
        )
    }
    if (editMaterials && activeChar != null) {
        MaterialPicker(markedIds, onClose = { editMaterials = false }, onSave = { selected ->
            val cleanSelected = selected.filterNot(MakeGoldEngine::isVendorSourcedItem).toSet()
            val retainedOwned = activeProfile?.ownedMaterials.orEmpty()
                .filterValues { it > 0 }
                .filterKeys { it in cleanSelected || MakeGoldEngine.isVendorSourcedItem(it) }
            val nextPresent = cleanSelected - retainedOwned.keys
            if (onSaveMaterialPresence != null) {
                onSaveMaterialPresence(activeChar.id, retainedOwned, nextPresent)
            } else {
                onSaveProfessions(
                    activeChar.id,
                    activeProfile?.professions.orEmpty(),
                    activeProfile?.knownRecipeIds.orEmpty(),
                    retainedOwned
                )
            }
            editMaterials = false
        })
    }

    var materialOrder by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(MaterialOrder.RECOMMENDED) }
    var materialRecipeFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(MaterialRecipeFilter.ALL) }
    val materialDecisions = remember(markedIds, eligible, activeProfessionRows, activeProfile) {
        rankMaterials(markedIds, eligible, activeProfessionRows.orEmpty(), activeProfile)
    }
    androidx.compose.runtime.LaunchedEffect(
        activeChar?.id,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.marketLastSyncedMs,
        uiState.marketSourceId,
        materialView,
        activeProfessionRows,
        materialDecisions
    ) {
        if (materialView && activeProfessionRows != null && activeChar != null && materialDecisions.isNotEmpty()) {
            val observations = buildMap<String, com.example.data.MaterialVerdictObservation> {
                materialDecisions.forEach { decision ->
                    if (!MakeGoldEngine.isVendorSourcedItem(decision.id) &&
                        !decision.isKnownVendorOrCoal &&
                        (decision.verdict == MaterialVerdict.KEEP || decision.verdict == MaterialVerdict.SELL)
                    ) {
                        val obsTs = decision.best?.observedAtEpochMs ?: uiState.marketLastSyncedMs
                        if (obsTs > 0L) {
                            val key = com.example.data.MaterialVerdictObservation.key(
                                characterId = activeChar.id,
                                region = uiState.region,
                                ruleset = uiState.ruleset,
                                faction = uiState.faction,
                                itemId = decision.id
                            )
                            put(
                                key,
                                com.example.data.MaterialVerdictObservation(
                                    verdictName = decision.verdict.name,
                                    bestRecipeId = decision.best?.spec?.finishedItemId,
                                    bestRecipeName = decision.best?.spec?.name,
                                    markedGainCopper = decision.best?.markedGain,
                                    observedAtEpochMs = obsTs,
                                    sourceId = uiState.marketSourceId
                                )
                            )
                        }
                    }
                }
            }
            if (observations.isNotEmpty()) {
                onRecordMaterialVerdicts(observations)
            }
        }
    }
    val materialObservation = remember(
        materialDecisions,
        uiState.materialVerdictMemory,
        activeChar?.id,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.marketSourceId
    ) {
        com.example.ui.components.resolveGoldMaterialsObservation(
            decisions = materialDecisions,
            verdictMemory = uiState.materialVerdictMemory,
            characterId = activeChar?.id,
            region = uiState.region,
            ruleset = uiState.ruleset,
            faction = uiState.faction,
            sourceId = uiState.marketSourceId
        )
    }
    var lastScrolledSegment by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(filter.segment) }
    androidx.compose.runtime.LaunchedEffect(filter.segment) {
        if (lastScrolledSegment != filter.segment) {
            lastScrolledSegment = filter.segment
            listState.scrollToItem(0)
        }
    }
    var showShopping by remember(activeChar?.id) { mutableStateOf(false) }
    data class InspectedGoldItemSpec(
        val itemId: Int,
        val fallbackName: String,
        val focusCraft: CraftGoldOpportunity?,
        val focusFarm: FarmGoldOpportunity?,
        val recipeOverride: com.example.ui.components.ItemRecipeContext?
    )
    var inspectedGoldSpec by remember(activeChar?.id) {
        mutableStateOf<InspectedGoldItemSpec?>(null)
    }
    var inspectedGoldHistory by remember(activeChar?.id) {
        mutableStateOf<com.example.domain.ItemPriceHistoryRecord?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(
        inspectedGoldSpec?.itemId,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.marketHistoryRevision
    ) {
        val spec = inspectedGoldSpec
        inspectedGoldHistory = if (spec != null && onLoadItemPriceHistory != null) {
            onLoadItemPriceHistory(spec.itemId)
        } else {
            null
        }
    }
    val openUnifiedGoldSheet: (
        itemId: Int,
        fallbackName: String,
        focusCraft: CraftGoldOpportunity?,
        focusFarm: FarmGoldOpportunity?,
        recipeOverride: com.example.ui.components.ItemRecipeContext?
    ) -> Unit = { itemId, fallbackName, focusCraft, focusFarm, recipeOverride ->
        inspectedGoldHistory = null
        inspectedGoldSpec = InspectedGoldItemSpec(
            itemId = itemId,
            fallbackName = fallbackName,
            focusCraft = focusCraft,
            focusFarm = focusFarm,
            recipeOverride = recipeOverride
        )
    }
    val openMaterialSheet: (MaterialDecision) -> Unit = { decision ->
        val ordered = listOfNotNull(decision.best) + decision.recipes.filter { it != decision.best }
        val resolvedVerdictLabel = when {
            decision.isOtherProfessionOrVendorOnly || decision.isSkillGatedOnly ->
                materialStatusLabel(decision, showVerdict = false)
            else -> decision.verdict.label
        }
        val resolvedCoverageLabel = when {
            decision.isOtherProfessionOrVendorOnly -> null
            else -> decision.coverage
        }
        val recipeCtx = com.example.ui.components.ItemRecipeContext(
            heading = "Material crafting verdict",
            verdictLabel = resolvedVerdictLabel,
            coverageLabel = resolvedCoverageLabel,
            recipes = ordered,
            unpricedRows = decision.unpriced,
            pinnedRecipeIds = watchedIds,
            onTogglePinCraft = { craftOpp ->
                onToggleWatchItem(
                    craftOpp.spec.finishedItemId,
                    craftOpp.spec.name,
                    WatchSourceKind.CRAFT,
                    craftOpp.spec.profession
                )
            },
            onOpenCraft = { craftOpp ->
                onUpdateFilter { it.copy(segment = MakeGoldSegment.CRAFT, searchQuery = craftOpp.spec.name) }
            },
            onFindFarm = { itemName ->
                onUpdateFilter {
                    it.copy(
                        segment = MakeGoldSegment.MARKET,
                        marketCategory = "Farmable",
                        searchQuery = itemName
                    )
                }
            },
            onInspectReagent = { reagentId ->
                inspectedGoldSpec = null
                onInspectMarketItem(reagentId)
            }
        )
        openUnifiedGoldSheet(decision.id, decision.name, decision.best, null, recipeCtx)
    }

    inspectedGoldSpec?.let { spec ->
        val toggleKnownCallback = activeChar?.id?.let { charId ->
            { recipeId: Int, known: Boolean -> onToggleKnownRecipe(charId, recipeId, known) }
        }
        val resolvedRecipeOverride = spec.recipeOverride?.copy(
            pinnedRecipeIds = watchedIds,
            activeCharacterName = activeChar?.name,
            knownRecipeIds = activeProfile?.knownRecipeIds.orEmpty(),
            onToggleKnownRecipe = toggleKnownCallback
        )
        val sheetData = androidx.compose.runtime.key(upgradeDbRevision) {
            com.example.ui.components.buildUnifiedItemSheetData(
                itemId = spec.itemId,
                uiState = uiState,
                fallbackName = spec.fallbackName,
                focusCraft = spec.focusCraft,
                focusFarm = spec.focusFarm,
                recipeContextOverride = resolvedRecipeOverride,
            onTogglePinCraft = { craftOpp ->
                onToggleWatchItem(
                    craftOpp.spec.finishedItemId,
                    craftOpp.spec.name,
                    WatchSourceKind.CRAFT,
                    craftOpp.spec.profession
                )
            },
            onOpenCraft = { craftOpp ->
                onUpdateFilter { it.copy(segment = MakeGoldSegment.CRAFT, searchQuery = craftOpp.spec.name) }
            },
            onFindFarm = { itemName ->
                onUpdateFilter {
                    it.copy(
                        segment = MakeGoldSegment.MARKET,
                        marketCategory = "Farmable",
                        searchQuery = itemName
                    )
                }
            },
            onInspectReagent = { reagentId ->
                inspectedGoldSpec = null
                onInspectMarketItem(reagentId)
            },
            onOpenDropTable = { farmOpp ->
                openDropTableInBrowser(context, farmOpp.dropObservation.sourceReferenceUrl)
            },
            onTogglePinFarm = { farmOpp ->
                onToggleWatchItem(
                    farmOpp.spec.primaryItemId,
                    farmOpp.spec.primaryItemName,
                    WatchSourceKind.FARM,
                    "${farmOpp.dropObservation.sourceName} · ${farmOpp.dropObservation.zone}"
                )
            },
            onToggleWatch = onToggleWatchItem,
            onToggleKnownRecipe = toggleKnownCallback,
            isOffline = !uiState.isLiveMarketApi && uiState.marketLastSyncedMs > 0L,
            priceHistory = inspectedGoldHistory?.takeIf { it.itemId == spec.itemId },
                showPriceHistory = true,
                nowMs = nowMs
            )
        }
        com.example.ui.components.MaruItemDetailSheet(
            data = sheetData,
            onDismiss = { inspectedGoldSpec = null }
        )
    }

    Column(modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val watchCount = uiState.watchedItems.size
            MakeGoldSegment.entries.forEach { section ->
                val isSelected = filter.segment == section
                val labelText = if (section == MakeGoldSegment.WATCH && watchCount > 0) {
                    "Watch ($watchCount)"
                } else {
                    section.label
                }
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        onUpdateFilter {
                            it.copy(
                                segment = section,
                                searchQuery = "",
                                expandedOpportunityId = null,
                                focusedWatchItemId = null
                            )
                        }
                    },
                    label = { Text(labelText) },
                    modifier = Modifier.testTag("make_gold_segment_${section.name.lowercase()}")
                )
            }
        }
        if (filter.segment == MakeGoldSegment.MARKET) {
            AuctionsScreen(
                uiState = uiState,
                onRefreshMarket = onRefreshMarket,
                onInspectMarketItem = onInspectMarketItem,
                listState = marketListState,
                filter = filter,
                onUpdateFilter = onUpdateFilter,
                onSelectRadarSensitivity = onSelectRadarSensitivity,
                onTogglePinRadarItem = onTogglePinRadarItem,
                onToggleWatchItem = onToggleWatchItem,
                onSnoozeRadarItem = onSnoozeRadarItem,
                onClearRadarSnoozes = onClearRadarSnoozes
            )
            return@Column
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("make_gold_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.marketRadarSummary.isEmpty && filter.segment != MakeGoldSegment.WATCH) {
                item(key = "make_gold_radar_strip") {
                    MarketRadarStrip(
                        summary = uiState.marketRadarSummary,
                        onOpenMarketRadar = {
                            onUpdateFilter {
                                it.copy(
                                    segment = MakeGoldSegment.WATCH,
                                    searchQuery = "",
                                    expandedOpportunityId = null,
                                    focusedWatchItemId = uiState.marketRadarSummary.alerts.firstOrNull()?.itemId
                                )
                            }
                        }
                    )
                }
            }
            if (materialView) {
                if (activeChar != null) {
                    item("active_hero_inventory_card") {
                        ActiveHeroInventorySyncCard(
                            characterName = activeChar.name,
                            syndicatorSnapshot = uiState.activeSyndicatorSnapshot,
                            linkedFiles = uiState.linkedLuaFiles,
                            sourceModifiedMsByUri = uiState.linkedLuaSourceModifiedMsByUri,
                            isSyncing = uiState.isSyncingLinkedLuaFiles,
                            lastSyncSummary = uiState.linkedLuaSyncSummary,
                            nowMs = nowMs,
                            onPickLinkedLuaFiles = onPickLinkedLuaFiles,
                            onSyncAllLinkedLuaFiles = onSyncAllLinkedLuaFiles,
                            onEditMaterials = { editMaterials = true }
                        )
                    }
                    item("material_actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("material_recipe_filter_row"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MaterialRecipeFilter.entries.forEach { chipFilter ->
                                FilterChip(
                                    selected = materialRecipeFilter == chipFilter,
                                    onClick = { materialRecipeFilter = chipFilter },
                                    label = { Text(chipFilter.label) },
                                    modifier = Modifier.testTag("material_filter_${chipFilter.name.lowercase()}")
                                )
                            }
                        }
                    }
                } else {
                    item("bank_import_choose_character") {
                        Button(onClick = onOpenArmory, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Choose character to track inventory")
                        }
                    }
                }
                if (markedIds.isNotEmpty() && professionRows == null) item("loading_material_recipes") { Text("Checking recipe coverage…") }
                else materialRows(
                    rows = materialDecisions,
                    order = materialOrder,
                    onOrder = { materialOrder = it },
                    onFarm = { name ->
                        onUpdateFilter {
                            it.copy(
                                segment = MakeGoldSegment.MARKET,
                                marketCategory = "Farmable",
                                searchQuery = name
                            )
                        }
                    },
                    onInspectMaterial = openMaterialSheet,
                    observation = materialObservation,
                    onClickObservation = { obs ->
                        obs.targetItemId?.let { id ->
                            materialDecisions.firstOrNull { it.id == id }?.let(openMaterialSheet)
                        }
                    },
                    recipeFilter = materialRecipeFilter,
                    activeSyndicatorSnapshot = uiState.activeSyndicatorSnapshot,
                    marketSourceId = uiState.marketSourceId
                )
            }
            // 4. Filter, Search, and Sort Controls (Craft view)
            if (filter.segment == MakeGoldSegment.CRAFT) {
                item(key = "make_gold_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = filter.searchQuery,
                            onValueChange = { q -> onUpdateFilter { it.copy(searchQuery = q) } },
                            placeholder = { Text("Find a recipe or ingredient") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (filter.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onUpdateFilter { it.copy(searchQuery = "") } }) {
                                        Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("make_gold_search_input")
                        )

                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            GoldMenu(craftView.label, CraftView.entries.filter { it != CraftView.TRANSMUTES || activeProfile?.hasProfession("Alchemy") == true }, { it.label }) { craftView = it }
                            if (inBook && professions.isNotEmpty()) GoldMenu(bookProfession ?: "Profession", professions, { it }) { bookProfession = it }
                            if (!inBook) GoldMenu("Sort · ${craftOrder.label}", CraftOrder.entries, { it.label }) { craftOrder = it }
                            if (activeChar != null) TextButton({ showProfessionEditor = true }, modifier = Modifier.testTag("edit_professions_button")) { Text("Edit professions") }
                        }
                        if (!inBook) {
                            com.example.ui.components.MarketSourceAttributionLink(
                                sourceId = uiState.marketSourceId,
                                compact = true
                            )
                        }
                    }
                }
            }

            // 5. Content Cards
            if (craftView == CraftView.TRANSMUTES && (filter.segment == MakeGoldSegment.CRAFT)) {
                val comparable = eligible.filter { it.spec.cooldownMinutes == 2820 && it.estimatedEconomicMarginCopper != null }
                val best = comparable.maxByOrNull { it.estimatedEconomicMarginCopper!! }
                if (comparable.size >= 2 && best != null && best.estimatedEconomicMarginCopper!! > 0) {
                    item("best_long_transmute") {
                        Text("Best 47-hour transmute at current quotes: ${best.spec.name.removePrefix("Transmute: ")} · ${formatGoldCompact(requireNotNull(best.estimatedEconomicMarginCopper))}")
                    }
                }
            }
            if (inBook && (filter.segment == MakeGoldSegment.CRAFT) && bookProfession != null) {
                val modeledNames = candidates.map { it.spec.name.lowercase() }.toSet()
                val references = bookRows.orEmpty().filter { row ->
                    row[1].lowercase() !in modeledNames &&
                        (row[1].contains(filter.searchQuery, true) || row[3].contains(filter.searchQuery, true) ||
                            row[0].contains(filter.searchQuery, true))
                }
                item("book_source") {
                    Text(if (bookRows == null) "Loading recipe book…" else
                        "GuildLoot · Forever build 1.60.1.70685 · ${bookRows.orEmpty().size} source entries")
                }
                items(references) { row ->
                    val selectedBookProf = bookProfession ?: ""
                    val bookStatus = com.example.domain.deriveRecipeStatus(
                        isKnown = activeProfile?.scannedRecipes?.values
                            ?.flatMap { it.entries }
                            ?.any { it.learned && it.name.equals(row[1], ignoreCase = true) } == true,
                        requiredSkill = row[2].toIntOrNull(),
                        currentSkill = activeProfile?.skillFor(selectedBookProf),
                        hasProfession = activeProfile?.hasProfession(selectedBookProf) == true
                    )
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            com.example.ui.components.RecipeStatusIcon(status = bookStatus, iconSize = 15.dp)
                            Text(
                                text = row[1],
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            RecipeLearningLink(row[1])
                        }
                        Text("Skill ${row[2]} · ${row[3]}")
                        Text("Margin unavailable", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (filter.segment == MakeGoldSegment.CRAFT) {
                if (!inBook && uiState.selectedProfession.isNotEmpty() && activeProfile?.hasProfession(uiState.selectedProfession) == true) {
                    item("shopping_toggle") {
                        TextButton(onClick = { showShopping = !showShopping }) {
                            Text(if (showShopping) "Hide profession shopping list" else "Profession shopping list")
                        }
                    }
                    if (showShopping) professionShoppingList(uiState, onSelectProfessionRange, onInspectMarketItem)
                }
                if ((!inBook || bookProfession == null) && filteredCrafts.isEmpty()) {
                    item(key = "empty_crafts") {
                        EmptyGoldStateCard(
                            title = "No matching crafts",
                            body = "Check the search and profession skills for ${activeChar?.name ?: "your character"}."
                        )
                    }
                } else {
                    itemsIndexed(
                        items = filteredCrafts,
                        key = { idx, opp ->
                            val firstIdx = filteredCrafts.indexOfFirst { it.spec.finishedItemId == opp.spec.finishedItemId }
                            if (firstIdx == idx) opp.spec.finishedItemId
                            else "craft_${opp.spec.profession}_${opp.spec.finishedItemId}_${opp.spec.name}_$idx"
                        }
                    ) { _, opp ->
                        val cardId = "craft_${opp.spec.finishedItemId}"
                        val isWatched = opp.spec.finishedItemId in watchedIds
                        CraftOpportunityCard(
                            opp = opp,
                            nowMs = nowMs,
                            activeProfile = activeProfile,
                            isExpanded = filter.expandedOpportunityId == cardId,
                            isWatched = isWatched,
                            upgradeDbRevision = upgradeDbRevision,
                            onToggleExpand = {
                                onUpdateFilter {
                                    it.copy(
                                        expandedOpportunityId = if (it.expandedOpportunityId == cardId) null else cardId
                                    )
                                }
                            },
                            onToggleWatch = {
                                onToggleWatchItem(
                                    opp.spec.finishedItemId,
                                    opp.spec.name,
                                    WatchSourceKind.CRAFT,
                                    opp.spec.profession
                                )
                            },
                            onInspectItem = {
                                openUnifiedGoldSheet(opp.spec.finishedItemId, opp.spec.name, opp, null, null)
                            },
                            onInspectReagent = { reagentId ->
                                onInspectMarketItem(reagentId)
                            },
                            activeCharacterName = activeChar?.name,
                            onToggleKnownRecipe = activeChar?.id?.let { charId ->
                                { known -> onToggleKnownRecipe(charId, opp.spec.finishedItemId, known) }
                            },
                            marketSourceId = uiState.marketSourceId
                        )
                    }
                }
            }

            if (filter.segment == MakeGoldSegment.WATCH) {
                item(key = "watch_tab_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Watch",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.testTag("watch_tab_heading")
                            )
                            Text(
                                text = "Maru records today's price when you watch an item and alerts you on Campfire only when a meaningful swing happens.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            com.example.ui.components.MarketSourceAttributionLink(
                                sourceId = uiState.marketSourceId,
                                compact = true
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MarketAlertSensitivity.entries.forEach { preset ->
                                FilterChip(
                                    selected = uiState.marketRadarPrefs.sensitivity == preset,
                                    onClick = { onSelectRadarSensitivity(preset) },
                                    label = { Text(preset.label) },
                                    modifier = Modifier.testTag("radar_sensitivity_${preset.storageKey}")
                                )
                            }
                        }
                        if (uiState.marketRadarSummary.snoozedCount > 0) {
                            TextButton(
                                onClick = onClearRadarSnoozes,
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("radar_clear_snoozes_button")
                            ) {
                                Text(
                                    text = "Restore snoozed alerts (${uiState.marketRadarSummary.snoozedCount})",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                if (uiState.marketRadarSummary.alerts.isNotEmpty()) {
                    item(key = "watch_active_swings_header") {
                        Text(
                            text = "Active swings · ${uiState.marketRadarSummary.compactCountLabel()}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("watch_active_swings_section")
                        )
                    }
                    items(
                        items = uiState.marketRadarSummary.alerts,
                        key = { "watch_alert_${it.itemId}_${it.kind.name}" }
                    ) { alert ->
                        WatchSwingAlertCard(
                            alert = alert,
                            isFocused = filter.focusedWatchItemId == alert.itemId,
                            marketSourceId = uiState.marketSourceId,
                            onInspect = {
                                openUnifiedGoldSheet(alert.itemId, alert.itemName, null, null, null)
                            },
                            onSnooze = { onSnoozeRadarItem(alert.itemId) }
                        )
                    }
                }

                val orderedStatuses = uiState.watchStatuses.sortedWith(
                    compareByDescending<WatchedItemStatus> { it.record.itemId == filter.focusedWatchItemId }
                        .thenByDescending { it.activeAlert != null }
                        .thenByDescending { it.record.watchedAtEpochMs }
                )

                if (orderedStatuses.isEmpty()) {
                    item(key = "empty_watch") {
                        EmptyGoldStateCard(
                            title = "Nothing watched yet",
                            body = "Tap Watch on any Market item, Crafting recipe, Gear upgrade, or Item sheet. Maru records today's price as your baseline and alerts you only on meaningful price swings."
                        )
                    }
                } else {
                    item(key = "watched_items_header") {
                        Text(
                            text = "Watched items (${orderedStatuses.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("watch_items_heading")
                        )
                    }
                    items(
                        items = orderedStatuses,
                        key = { "watched_item_${it.record.itemId}" }
                    ) { status ->
                        WatchItemCard(
                            status = status,
                            nowMs = nowMs,
                            isFocused = filter.focusedWatchItemId == status.record.itemId,
                            marketSourceId = uiState.marketSourceId,
                            onInspect = {
                                openUnifiedGoldSheet(
                                    status.record.itemId,
                                    status.record.itemName,
                                    null,
                                    null,
                                    null
                                )
                            },
                            onUnwatch = {
                                onToggleWatchItem(
                                    status.record.itemId,
                                    status.record.itemName,
                                    status.record.sourceKind,
                                    status.record.sourceNote
                                )
                            }
                        )
                    }
                }
            }
        }

    } // Gold workspace

    // Profession, Recipe & Owned Materials Editor Sheet
    if (showProfessionEditor && activeChar != null) {
        ProfessionProfileEditorSheet(
            characterName = activeChar.name,
            initialProfile = activeProfile ?: CharacterProfessionProfile(activeChar.id),
            onSave = { profs, recipes, owned ->
                onSaveProfessions(activeChar.id, profs, recipes, owned)
                showProfessionEditor = false
            },
            onDismiss = { showProfessionEditor = false }
        )
    }
}

@Composable
private fun WatchSwingAlertCard(
    alert: MarketAlert,
    isFocused: Boolean,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL,
    onInspect: () -> Unit,
    onSnooze: () -> Unit
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val isSnipe = alert.kind == MarketAlertKind.SNIPE
    val accentColor = if (isSnipe) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.volatilityAmber
    val containerColor = if (isSnipe) {
        MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.maruColors.volatilityAmberContainer.copy(alpha = 0.55f)
    }
    val pctRounded = abs(alert.pctVsBaseline).roundToInt()
    val pctLabel = if (isSnipe) "-$pctRounded%" else "+$pctRounded%"
    val deltaSign = if (alert.deltaCopper >= 0L) "+" else "-"
    val deltaLabel = "$deltaSign${formatGoldCompact(abs(alert.deltaCopper))}"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) MaterialTheme.colorScheme.primary else accentColor.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect)
            .testTag("radar_alert_row_${alert.itemId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.HearthItemIcon(
                slot = null,
                rarity = com.example.domain.ItemRarity.COMMON,
                itemName = alert.itemName,
                category = "Trade Goods",
                size = 34.dp,
                itemId = alert.itemId.takeIf { it > 0 }
            )
            Icon(
                imageVector = if (isSnipe) Icons.AutoMirrored.Rounded.TrendingDown else Icons.AutoMirrored.Rounded.TrendingUp,
                contentDescription = alert.kind.label,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                com.example.ui.components.ExactTapBounds {
                    Text(
                        text = alert.itemName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (alert.itemId > 0) {
                            Modifier.clickable(onClickLabel = "Open ${alert.itemName} on ${marketSourceId.displayName}") {
                                runCatching {
                                    uriHandler.openUri(marketSourceId.itemUrl(alert.itemId, alert.itemName))
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                }
                Text(
                    text = "${formatGoldCompact(alert.currentBuyoutCopper)} · $pctLabel ($deltaLabel ${alert.baselineSource.shortLabel})",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${alert.kind.actionHint} · Baseline ${formatGoldCompact(alert.baselineCopper)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onSnooze,
                modifier = Modifier.testTag("radar_snooze_${alert.itemId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = "Snooze alert for 24 hours",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WatchItemCard(
    status: WatchedItemStatus,
    nowMs: Long,
    isFocused: Boolean,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL,
    onInspect: () -> Unit,
    onUnwatch: () -> Unit
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val record = status.record
    val baseItem = com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = record.itemId,
        fallbackName = record.itemName
    )
    val deltaCopper = status.deltaCopper
    val pct = status.pctVsBaseline
    val deltaColor = when {
        status.activeAlert?.kind == MarketAlertKind.SNIPE -> MaterialTheme.maruColors.dealGreen
        status.activeAlert?.kind == MarketAlertKind.SPIKE -> MaterialTheme.maruColors.volatilityAmber
        pct != null && pct <= -5.0 -> MaterialTheme.maruColors.dealGreen
        pct != null && pct >= 5.0 -> MaterialTheme.maruColors.volatilityAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect)
            .testTag("watch_item_card_${record.itemId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.example.ui.components.HearthItemIcon(
                    slot = baseItem.slot,
                    rarity = baseItem.rarity,
                    itemName = baseItem.name,
                    category = baseItem.categoryLabel,
                    size = 38.dp,
                    itemId = baseItem.itemId.takeIf { it > 0 }
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    com.example.ui.components.ExactTapBounds {
                        Text(
                            text = baseItem.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = com.example.ui.components.itemRarityColor(baseItem.rarity),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (record.itemId > 0) {
                                Modifier.clickable(onClickLabel = "Open ${baseItem.name} on ${marketSourceId.displayName}") {
                                    runCatching {
                                        uriHandler.openUri(marketSourceId.itemUrl(record.itemId, baseItem.name))
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                    }
                    val subtitle = buildString {
                        append(record.sourceKind.label)
                        if (!record.sourceNote.isNullOrBlank()) {
                            append(" · ")
                            append(record.sourceNote)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onUnwatch,
                    modifier = Modifier.testTag("unwatch_item_button_${record.itemId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Remove from Watch",
                        tint = MaterialTheme.maruColors.alertRed
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = status.currentBuyoutCopper?.let { formatGoldCompact(it) } ?: "No live quote yet",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = maruTabularFontFamily()),
                        fontWeight = FontWeight.Bold,
                        color = if (status.currentBuyoutCopper != null) {
                            MaterialTheme.maruColors.coinGold
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    val baselineText = if (status.baselineCopper != null) {
                        val prefix = when (status.baselineSource) {
                            WatchBaselineSource.CAPTURED -> "Baseline"
                            WatchBaselineSource.SEVEN_DAY_MEDIAN -> "7d median"
                            WatchBaselineSource.SEVEN_DAY_AVG -> "7d avg"
                            WatchBaselineSource.NONE -> "Baseline"
                        }
                        "$prefix: ${formatGoldCompact(status.baselineCopper)}"
                    } else {
                        "Baseline will capture on next AH sync"
                    }
                    Text(
                        text = baselineText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (deltaCopper != null && pct != null) {
                    val sign = if (deltaCopper >= 0L) "+" else "-"
                    val pctSign = if (pct >= 0.0) "+" else ""
                    Text(
                        text = "$pctSign${pct.roundToInt()}% ($sign${formatGoldCompact(abs(deltaCopper))})",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                        fontWeight = FontWeight.Bold,
                        color = deltaColor,
                        modifier = Modifier.testTag("watch_item_delta_${record.itemId}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val statusFooter = buildString {
                    if (status.isSnoozed) {
                        append("Alert snoozed")
                    } else if (status.activeAlert != null) {
                        append(status.activeAlert.kind.actionHint)
                    } else {
                        append("Quiet — inside normal range")
                    }
                    if (status.observedAtEpochMs != null) {
                        append(" · ")
                        append(MakeGoldEngine.formatObservationAge(status.observedAtEpochMs, nowMs, status.isStale))
                    }
                }
                Text(
                    text = statusFooter,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onInspect,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("watch_inspect_button_${record.itemId}")
                ) {
                    Text("Inspect", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CraftOpportunityCard(
    opp: CraftGoldOpportunity,
    nowMs: Long,
    activeProfile: CharacterProfessionProfile?,
    isExpanded: Boolean,
    isWatched: Boolean,
    upgradeDbRevision: Int = 0,
    onToggleExpand: () -> Unit,
    onToggleWatch: () -> Unit,
    onInspectItem: () -> Unit = {},
    onInspectReagent: (Int) -> Unit = {},
    activeCharacterName: String? = null,
    onToggleKnownRecipe: ((Boolean) -> Unit)? = null,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val recipeStatus = com.example.domain.deriveCraftRecipeStatus(opp, activeProfile)
    val isMaterialsReady = isCraftRecipeMaterialsReady(opp, activeProfile)
    val fontScale = LocalDensity.current.fontScale
    val baseItem = remember(opp.spec.finishedItemId, opp.spec.name, opp.spec.profession, upgradeDbRevision) {
        com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
            itemId = opp.spec.finishedItemId,
            fallbackName = opp.spec.name,
            fallbackCategory = opp.spec.profession
        )
    }
    var showCalcDetails by androidx.compose.runtime.saveable.rememberSaveable(opp.spec.finishedItemId) {
        mutableStateOf(false)
    }
    val spend = opp.fullMaterialCostCopper
    val cashOutlay = opp.cashOutlayNowCopper
    val netProceeds = opp.estimatedNetProceedsCopper
    val totalOwned = opp.reagents.sumOf { it.ownedQty }
    val totalToBuy = opp.reagents.sumOf { it.toBuyQty }
    val hasAnyOwned = totalOwned > 0
    val hasPresenceOnly = opp.reagents.any { it.isPresenceOnly }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isExpanded) 1.5.dp else 1.dp,
            color = if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!isExpanded) {
                    Modifier.clickable(
                        onClickLabel = "Expand ${opp.spec.name}",
                        onClick = onToggleExpand
                    )
                } else {
                    Modifier
                }
            )
            .semantics {
                stateDescription = if (isExpanded) "Expanded" else "Collapsed"
            }
            .testTag("craft_card_${opp.spec.finishedItemId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header & collapsed summary area always toggles expansion (background, name, profit, pricing, chevron).
            // Only the output item artwork and external lookup icon navigate elsewhere.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = if (isExpanded) "Collapse ${opp.spec.name}" else "Expand ${opp.spec.name}",
                        onClick = onToggleExpand
                    )
                    .semantics {
                        stateDescription = if (isExpanded) "Expanded" else "Collapsed"
                    }
                    .testTag("craft_card_header_${opp.spec.finishedItemId}"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(onClickLabel = "Inspect ${baseItem.name}", onClick = onInspectItem)
                        .testTag("craft_item_sheet_${opp.spec.finishedItemId}")
                ) {
                    com.example.ui.components.HearthItemIcon(
                        slot = baseItem.slot,
                        rarity = baseItem.rarity,
                        itemName = baseItem.name,
                        category = baseItem.categoryLabel,
                        size = 38.dp,
                        itemId = baseItem.itemId.takeIf { it > 0 }
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = opp.spec.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = com.example.ui.components.itemRarityColor(baseItem.rarity),
                            maxLines = if (fontScale >= 1.2f) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        com.example.ui.components.RecipeStatusIcon(
                            status = recipeStatus,
                            modifier = if (opp.shouldShowUnlearnedBadge) {
                                Modifier.testTag("craft_unlearned_badge_${opp.spec.finishedItemId}")
                            } else {
                                Modifier.testTag("craft_recipe_status_${opp.spec.finishedItemId}")
                            }
                        )
                        opp.spec.cooldownMinutes?.let { cooldown ->
                            com.example.ui.components.CooldownMicroBadge(
                                cooldownMinutes = cooldown,
                                modifier = Modifier.testTag("craft_cooldown_badge_${opp.spec.finishedItemId}")
                            )
                        }
                    }
                    val yieldSuffix = when (val qty = opp.outputPerBatch) {
                        null -> " · Yield unconfirmed"
                        1 -> ""
                        else -> " · ${qty}x"
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${opp.spec.profession} ${opp.spec.requiredSkill ?: "?"}$yieldSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        if (isMaterialsReady) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.maruColors.dealGreenContainer,
                                border = BorderStroke(
                                    0.75.dp,
                                    MaterialTheme.maruColors.dealGreen.copy(alpha = 0.45f)
                                )
                            ) {
                                Text(
                                    text = "Mats ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.maruColors.dealGreen,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("craft_ready_cue_${opp.spec.finishedItemId}")
                                )
                            }
                        }
                    }
                }
                RecipeLearningLink(opp.spec.name)
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse details" else "Expand details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val delta = opp.estimatedEconomicMarginCopper
            val verdictText = craftDecisionVerdict(opp)
            val verdictColor = when {
                delta == null -> MaterialTheme.colorScheme.onSurfaceVariant
                delta > 0L -> MaterialTheme.maruColors.dealGreen
                delta < 0L -> MaterialTheme.maruColors.alertRed
                else -> MaterialTheme.colorScheme.onSurface
            }
            val marginPct = opp.marginPercent
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = verdictText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = verdictColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("craft_verdict_${opp.spec.finishedItemId}")
                )
                if (marginPct != null) {
                    val (marginBg, marginFg) = when {
                        marginPct >= 15.0 ->
                            MaterialTheme.maruColors.dealGreenContainer to MaterialTheme.maruColors.dealGreen
                        marginPct > 0.0 ->
                            MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.65f) to MaterialTheme.maruColors.dealGreen
                        marginPct < 0.0 ->
                            MaterialTheme.maruColors.alertRedContainer to MaterialTheme.maruColors.alertRed
                        else ->
                            MaterialTheme.maruColors.volatilityAmberContainer to MaterialTheme.maruColors.volatilityAmber
                    }
                    val marginSign = if (marginPct >= 0.0) "+" else ""
                    val marginText = "$marginSign${"%.1f".format(marginPct)}%"
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = marginBg,
                        border = BorderStroke(0.75.dp, marginFg.copy(alpha = 0.45f)),
                        modifier = Modifier.semantics {
                            contentDescription = "Profit margin $marginText of sale price"
                        }
                    ) {
                        Text(
                            text = marginText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                            fontWeight = FontWeight.Bold,
                            color = marginFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            val costSummaryText = formatCostVsProceedsSummary(opp)
            val hasRowCues = costSummaryText != null ||
                opp.thinSupplyWarning != null ||
                opp.isStale ||
                opp.usesCachedFallbackPrice
            if (hasRowCues) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (costSummaryText != null) {
                        Text(
                            text = costSummaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                    if (opp.isStale) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.maruColors.volatilityAmberContainer,
                            border = BorderStroke(
                                0.75.dp,
                                MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.testTag("craft_stale_badge_${opp.spec.finishedItemId}")
                        ) {
                            Text(
                                text = "Stale quote",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.maruColors.volatilityAmber,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (opp.usesCachedFallbackPrice) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                            border = BorderStroke(
                                0.75.dp,
                                MaterialTheme.maruColors.cardBorder
                            ),
                            modifier = Modifier.testTag("craft_cached_badge_${opp.spec.finishedItemId}")
                        ) {
                            Text(
                                text = opp.cachedFallbackAgeLabel?.let { "Cached · $it" } ?: "Cached quote",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (opp.thinSupplyWarning != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.maruColors.volatilityAmberContainer,
                            border = BorderStroke(
                                0.75.dp,
                                MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.testTag("craft_thin_supply_badge_${opp.spec.finishedItemId}")
                        ) {
                            Text(
                                text = "Thin supply",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.maruColors.volatilityAmber,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
            if (hasAnyOwned || hasPresenceOnly) {
                val stockSummary = formatCraftStockSummary(
                    totalOwned = totalOwned,
                    totalToBuy = totalToBuy,
                    cashOutlayCopper = cashOutlay,
                    hasPresenceOnly = hasPresenceOnly,
                    isMaterialsReady = isMaterialsReady
                )
                Text(
                    text = stockSummary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMaterialsReady) {
                        MaterialTheme.maruColors.dealGreen
                    } else if (hasAnyOwned) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("craft_stock_summary_${opp.spec.finishedItemId}")
                )
            }
            if (marketSourceId.hasSevenDayAverage &&
                (opp.marketAvg7dCopper != null || opp.priceHistoryCopper.size >= 2)
            ) {
                GoldTrendStrip(
                    marketAvg7dCopper = opp.marketAvg7dCopper,
                    pctVsAvg = opp.pctVsAvg,
                    priceHistoryCopper = opp.priceHistoryCopper,
                    testTag = "craft_trend_${opp.spec.finishedItemId}"
                )
            }
            } // end clickable header & summary Column
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.7f))

                    if (opp.spec.finishedItemId > 0) {
                        Text(
                            text = "${opp.spec.name} on ${marketSourceId.displayName} ↗",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(
                                onClickLabel = "Open ${opp.spec.name} on ${marketSourceId.displayName}"
                            ) {
                                runCatching {
                                    uriHandler.openUri(
                                        marketSourceId.itemUrl(opp.spec.finishedItemId, opp.spec.name)
                                    )
                                }
                            }
                        )
                    }

                    // Warnings remain visible immediately without expanding Calculation details.
                    if (opp.thinSupplyWarning != null) {
                        Text(
                            text = opp.thinSupplyWarning,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.maruColors.volatilityAmber,
                            modifier = Modifier.testTag("craft_thin_supply_note_${opp.spec.finishedItemId}")
                        )
                    }

                    // Compact aligned economic breakdown rows (no nested card border).
                    val hasEconomicBreakdown = spend != null &&
                        opp.grossProceedsCopper != null &&
                        netProceeds != null
                    if (hasEconomicBreakdown) {
                        val feePct = (opp.spec.ahFeeRate * 100).toInt()
                        val qty = opp.outputPerBatch ?: 1
                        val askLabel = when {
                            qty > 1 && opp.finishedUnitBuyoutCopper != null ->
                                "Output asking (${qty}× ${formatGoldCompact(opp.finishedUnitBuyoutCopper)})"
                            else -> "Output asking price"
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("craft_breakdown_rows_${opp.spec.finishedItemId}")
                        ) {
                            CraftBreakdownRow(
                                label = "Material value",
                                value = formatGoldCompact(spend!!)
                            )
                            if (cashOutlay != null && (cashOutlay != spend || hasAnyOwned || hasPresenceOnly)) {
                                CraftBreakdownRow(
                                    label = "Cash needed",
                                    value = if (cashOutlay == 0L) "0c (all owned)" else formatGoldCompact(cashOutlay),
                                    valueColor = if (cashOutlay == 0L) MaterialTheme.maruColors.dealGreen else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            CraftBreakdownRow(
                                label = askLabel,
                                value = formatGoldCompact(opp.grossProceedsCopper!!)
                            )
                            CraftBreakdownRow(
                                label = "Net proceeds (after $feePct% AH fee)",
                                value = formatGoldCompact(netProceeds!!),
                                bold = true
                            )
                            opp.markedGain?.let { gain ->
                                val gainSign = if (gain > 0L) "+" else ""
                                CraftBreakdownRow(
                                    label = "vs selling owned mats",
                                    value = "$gainSign${formatGoldCompact(gain)}",
                                    valueColor = when {
                                        gain > 0L -> MaterialTheme.maruColors.dealGreen
                                        gain < 0L -> MaterialTheme.maruColors.alertRed
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    bold = true
                                )
                            }
                        }
                    } else {
                        val missingPriceText = opp.pricingStatusNote?.takeIf { it.isNotBlank() }
                            ?: "No asking price available for this batch."
                        Text(
                            text = missingPriceText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.maruColors.volatilityAmber
                        )
                    }

                    // Simplified "What it makes" block (subtle tint, no extra nested border).
                    val statLines = remember(baseItem) {
                        com.example.ui.components.formatItemStatLines(baseItem.stats, baseItem.slot)
                    }
                    val normalizedEffectLines = remember(baseItem.effectLines) {
                        baseItem.effectLines.map { com.example.ui.components.normalizeTooltipDurationGrammar(it) }
                    }
                    val selfUse = remember(opp) { MakeGoldEngine.summarizeSelfUse(opp) }
                    val selfUseTint = when (selfUse.verdict) {
                        CraftSelfUseVerdict.CRAFT_CHEAPER -> MaterialTheme.maruColors.dealGreen
                        CraftSelfUseVerdict.BUY_AH_CHEAPER -> MaterialTheme.maruColors.volatilityAmber
                        CraftSelfUseVerdict.BREAK_EVEN, CraftSelfUseVerdict.MISSING_QUOTE ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("craft_self_use_panel_${opp.spec.finishedItemId}")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "What it makes",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (statLines.isNotEmpty()) {
                                Text(
                                    text = statLines.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (normalizedEffectLines.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("craft_effect_lines_${opp.spec.finishedItemId}"),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    normalizedEffectLines.forEach { effectLine ->
                                        Text(
                                            text = effectLine,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.maruColors.dealGreen
                                        )
                                    }
                                }
                            }
                            if (statLines.isEmpty() && normalizedEffectLines.isEmpty() &&
                                com.example.ui.components.shouldShowMissingUseEffectWarning(baseItem)
                            ) {
                                Text(
                                    text = "${com.example.ui.components.itemRarityLabel(baseItem.rarity)} · ${baseItem.categoryLabel}. Effect & tooltip text isn't in the offline catalog yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("craft_effect_fallback_${opp.spec.finishedItemId}")
                                )
                            }
                            val metaLine = buildList {
                                if (baseItem.requiredLevel > 0) add("Requires Lv ${baseItem.requiredLevel}")
                                baseItem.bondingLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
                                baseItem.weaponSpeedSec?.takeIf { it > 0.0 }?.let {
                                    add("Speed ${String.format(java.util.Locale.US, "%.2f", it)}s")
                                }
                            }.joinToString(" · ")
                            if (metaLine.isNotEmpty()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.45f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                            Text(
                                text = selfUse.headline,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = selfUseTint,
                                modifier = Modifier.testTag("craft_self_use_verdict_${opp.spec.finishedItemId}")
                            )
                            Text(
                                text = selfUse.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!hasEconomicBreakdown) {
                                selfUse.cashOutlayLine?.let { outlay ->
                                    Text(
                                        text = outlay,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    // Single demand indicator & cross-profession note (no duplicate badge or repeated header icon).
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DemandBadge(
                            demand = opp.demand,
                            listingCount = opp.listingCount,
                            modifier = Modifier.testTag("craft_demand_badge_${opp.spec.finishedItemId}")
                        )
                        opp.spec.cooldownMinutes?.let {
                            Text(
                                text = "Cooldown ${if (it % 60 == 0) "${it / 60}h" else "${it}m"} · reusable stone",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }

                    if (opp.crossProfessionNote != null) {
                        Text(
                            text = opp.crossProfessionNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("craft_cross_prof_note_${opp.spec.finishedItemId}")
                        )
                    }

                    if (marketSourceId.hasSevenDayAverage &&
                        opp.marketAvg7dCopper == null && opp.priceHistoryCopper.size < 2
                    ) {
                        GoldTrendStrip(
                            marketAvg7dCopper = null,
                            pctVsAvg = null,
                            priceHistoryCopper = emptyList(),
                            testTag = "craft_trend_${opp.spec.finishedItemId}"
                        )
                    }

                    Text(
                        text = "Readiness: ${opp.readinessReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Reagents per batch",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    opp.reagents.forEach { mat ->
                        val isVendor = mat.buySource == "Vendor" || MakeGoldEngine.isVendorSourcedItem(mat.itemId)
                        val resolvedUnitPrice = if (isVendor) {
                            MakeGoldEngine.vendorPriceFor(mat.itemId) ?: mat.unitBuyoutCopper
                        } else {
                            mat.unitBuyoutCopper
                        }
                        val priceText = resolvedUnitPrice?.let { formatGoldCompact(it) } ?: "No quote"
                        val sourceLabel = if (isVendor) "Vendor (NPC)" else mat.buySource
                        val supplyNote = if (opp.crossProfessionNote == null) {
                            mat.suppliedByProfession?.let { "via $it" }
                        } else null
                        val stockNote = when {
                            mat.ownedQty > 0 && mat.toBuyQty == 0 -> "${mat.ownedQty} owned · Ready"
                            mat.ownedQty > 0 -> "${mat.ownedQty} owned · ${mat.toBuyQty} to buy"
                            mat.isPresenceOnly -> "Present (qty unknown) · ${mat.toBuyQty} to buy"
                            hasAnyOwned || hasPresenceOnly -> "${mat.toBuyQty} to buy"
                            else -> null
                        }
                        val metaSub = listOfNotNull(sourceLabel, supplyNote, stockNote).joinToString(" · ")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("craft_reagent_tap_${mat.itemId}")
                                .clickable { onInspectReagent(mat.itemId) }
                                .padding(vertical = 3.dp)
                        ) {
                            com.example.ui.components.HearthItemIcon(
                                slot = null,
                                rarity = com.example.domain.ItemRarity.COMMON,
                                itemName = mat.itemName,
                                category = "Trade Goods",
                                size = 24.dp,
                                itemId = mat.itemId.takeIf { it > 0 }
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = "${mat.requiredQty}× ${mat.itemName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = metaSub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        isVendor -> MaterialTheme.maruColors.dealGreen
                                        mat.ownedQty > 0 && mat.toBuyQty == 0 -> MaterialTheme.maruColors.dealGreen
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Text(
                                text = priceText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = maruTabularFontFamily()
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    resolvedUnitPrice == null -> MaterialTheme.maruColors.volatilityAmber
                                    isVendor -> MaterialTheme.maruColors.dealGreen
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }

                    val vendorMatsCount = opp.reagents.count {
                        it.buySource == "Vendor" || MakeGoldEngine.isVendorSourcedItem(it.itemId)
                    }
                    if (vendorMatsCount > 0) {
                        val feePct = (opp.spec.ahFeeRate * 100).toInt()
                        Text(
                            text = formatVendorReagentsNote(vendorMatsCount, feePct),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("craft_cost_line_${opp.spec.finishedItemId}")
                        )
                    }

                    // Expandable Calculation details for formulas and secondary quote metadata.
                    val compactMathLines = remember(opp) { formatCompactCraftMathLines(opp) }
                    val footerNote = remember(opp.priceBasisLabel, opp.depositCautionNote) {
                        formatCraftFooterNote(opp.priceBasisLabel, opp.depositCautionNote)
                    }
                    val sourceAndAgeLine = remember(opp, nowMs) {
                        formatCraftSourceAndAgeLine(opp, nowMs)
                    }
                    val hasCalcDetails = compactMathLines.isNotEmpty() ||
                        footerNote.isNotEmpty() ||
                        sourceAndAgeLine.isNotEmpty()
                    if (hasCalcDetails) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showCalcDetails = !showCalcDetails }
                                    .padding(vertical = 4.dp)
                                    .testTag("craft_calc_details_toggle_${opp.spec.finishedItemId}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Calculation details",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    imageVector = if (showCalcDetails) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (showCalcDetails) {
                                        "Collapse calculation details"
                                    } else {
                                        "Expand calculation details"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (showCalcDetails) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.testTag("craft_calc_details_body_${opp.spec.finishedItemId}")
                                ) {
                                    if (compactMathLines.isNotEmpty()) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("craft_batch_math_${opp.spec.finishedItemId}")
                                        ) {
                                            compactMathLines.forEach { line ->
                                                Text(
                                                    text = line,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    if (footerNote.isNotEmpty()) {
                                        Text(
                                            text = footerNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("craft_deposit_caution_${opp.spec.finishedItemId}")
                                        )
                                    }
                                    if (sourceAndAgeLine.isNotEmpty()) {
                                        Text(
                                            text = sourceAndAgeLine,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("craft_source_age_${opp.spec.finishedItemId}")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (onToggleKnownRecipe != null && !activeCharacterName.isNullOrBlank()) {
                        if (opp.isRecipeConfirmedKnown) {
                            // A Lua scan would keep showing the recipe as known, so there is nothing to undo.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Known by $activeCharacterName",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.maruColors.dealGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("known_by_label_${opp.spec.finishedItemId}")
                                )
                                if (!opp.isKnownFromScan) TextButton(
                                    onClick = { onToggleKnownRecipe(false) },
                                    modifier = Modifier.testTag("undo_known_recipe_btn_${opp.spec.finishedItemId}")
                                ) {
                                    Text("Undo")
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onToggleKnownRecipe(true) },
                                modifier = Modifier.testTag("know_recipe_btn_${opp.spec.finishedItemId}")
                            ) {
                                Text("I know this recipe")
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onInspectItem,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("craft_open_sheet_btn_${opp.spec.finishedItemId}")
                        ) {
                            Text(
                                text = "Item sheet",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        OutlinedButton(
                            onClick = onToggleWatch,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pin_craft_button_${opp.spec.finishedItemId}")
                        ) {
                            Icon(
                                imageVector = if (isWatched) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isWatched) "Watching" else "Watch",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CraftBreakdownRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = valueColor,
            maxLines = 1
        )
    }
}

internal fun formatCostVsProceedsSummary(opp: CraftGoldOpportunity): String? {
    val spend = opp.fullMaterialCostCopper ?: return null
    val netProceeds = opp.estimatedNetProceedsCopper ?: return null
    return "Material value ${formatGoldCompact(spend)} → Net ${formatGoldCompact(netProceeds)}"
}

internal fun formatCraftStockSummary(
    totalOwned: Int,
    totalToBuy: Int,
    cashOutlayCopper: Long?,
    hasPresenceOnly: Boolean,
    isMaterialsReady: Boolean
): String {
    val cashNeededText = cashOutlayCopper?.let { " · Cash needed ${formatGoldCompact(it)}" }.orEmpty()
    return when {
        isMaterialsReady && totalOwned > 0 && totalToBuy == 0 && !hasPresenceOnly ->
            "All mats owned$cashNeededText"
        totalOwned > 0 -> {
            val presenceNote = if (hasPresenceOnly) " · +present (qty unknown)" else ""
            "$totalOwned owned · $totalToBuy to buy$cashNeededText$presenceNote"
        }
        else -> "Present in bank (qty unknown) · $totalToBuy to buy$cashNeededText"
    }
}

internal fun formatVendorReagentsNote(count: Int, ahFeePct: Int = 5): String {
    val noun = if (count == 1) "reagent" else "reagents"
    return "Includes $count vendor-priced $noun · ${ahFeePct}% AH cut applied to net proceeds."
}

internal fun craftDecisionVerdict(opp: CraftGoldOpportunity): String {
    val delta = opp.estimatedEconomicMarginCopper
    if (delta == null) {
        return when {
            opp.outputPerBatch == null -> "Missing output yield"
            opp.finishedUnitBuyoutCopper == null -> "Missing output price"
            opp.reagents.any { it.unitBuyoutCopper == null } -> "Missing reagent price"
            else -> opp.pricingStatusNote ?: "Missing pricing data"
        }
    }
    return when {
        delta > 0L -> "Craft for ${formatGoldCompact(delta)} more per batch"
        delta < 0L -> "Sell the materials (${formatGoldCompact(-delta)} more)"
        else -> "Break even — compare"
    }
}



internal fun formatCompactDemandBadgeLabel(
    demand: com.example.domain.DemandAssessment,
    listingCount: Int?
): String {
    val count = listingCount?.takeIf { it > 0 }
    return if (count != null) "${demand.status.label} · $count listed" else demand.status.label
}

internal fun formatCompactCraftMathLines(opp: CraftGoldOpportunity): List<String> {
    val gross = opp.grossProceedsCopper
    val fee = opp.ahFeeCopper
    val net = opp.estimatedNetProceedsCopper
    val fullMat = opp.fullMaterialCostCopper
    val margin = opp.estimatedEconomicMarginCopper
    if (gross == null || fee == null || net == null || fullMat == null || margin == null) {
        return listOfNotNull(opp.pricingStatusNote?.takeIf { it.isNotBlank() })
    }
    val feePct = (opp.spec.ahFeeRate * 100).toInt()
    val qty = opp.outputPerBatch ?: 1
    val unitPrice = opp.finishedUnitBuyoutCopper ?: (if (qty > 0) gross / qty else gross)
    val outputPrefix = if (qty > 1) {
        "Output ${qty}x @ ${formatGoldCompact(unitPrice)} (${formatGoldCompact(gross)})"
    } else {
        "Output ${formatGoldCompact(gross)}"
    }
    val line1 = "$outputPrefix − ${feePct}% fee (${formatGoldCompact(fee)}) → ${formatGoldCompact(net)} net"

    val cashOutlay = opp.cashOutlayNowCopper
    val outlayPart = if (cashOutlay != null && cashOutlay != fullMat) {
        " (cash needed ${formatGoldCompact(cashOutlay)})"
    } else {
        ""
    }
    val signedMargin = "${if (margin >= 0L) "+" else ""}${formatGoldCompact(margin)}"
    val line2 = "Material value ${formatGoldCompact(fullMat)}$outlayPart · Margin $signedMargin"
    return buildList {
        add(line1)
        add(line2)
        opp.markedGain?.let { gain ->
            add("Extra vs selling owned inputs: ${formatGoldCompact(gain)}/batch")
        }
    }
}

internal fun formatCraftFooterNote(
    priceBasisLabel: String,
    depositCautionNote: String?
): String {
    val basis = priceBasisLabel.trim()
    val hasDepositNote = !depositCautionNote.isNullOrBlank()
    return when {
        basis.isNotEmpty() && hasDepositNote -> "$basis · AH deposit not included."
        basis.isNotEmpty() -> basis
        hasDepositNote -> "AH deposit not included."
        else -> ""
    }
}

internal fun formatCraftSourceAndAgeLine(
    opp: CraftGoldOpportunity,
    nowMs: Long
): String {
    val poolToken = "${opp.region.code} ${opp.ruleset.apiName}"
    val hasObservedTimestamp = opp.observedAtEpochMs != null && opp.observedAtEpochMs > 0L
    val tokens = mutableListOf<String>()
    val seenLower = mutableSetOf<String>()

    opp.sourceLabel
        .split(" · ")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .forEach { token ->
            val lower = token.lowercase(java.util.Locale.US)
            val isRedundantScanTimestamp = hasObservedTimestamp &&
                (lower.startsWith("scanned ") || lower.startsWith("saved scan "))
            if (!isRedundantScanTimestamp && seenLower.add(lower)) {
                tokens += token
            }
        }

    if (seenLower.add(poolToken.lowercase(java.util.Locale.US))) {
        tokens += poolToken
    }

    val rawAge = MakeGoldEngine.formatObservationAge(opp.observedAtEpochMs, nowMs, opp.isStale)
    val compactAge = when {
        rawAge.startsWith("Observed ") -> rawAge.removePrefix("Observed ")
        rawAge.startsWith("Stale · observed ") -> "Stale · ${rawAge.removePrefix("Stale · observed ")}"
        else -> rawAge
    }
    val redundantNoQuote = compactAge.equals("No quote", ignoreCase = true) &&
        tokens.any { it.contains("no observed quote", ignoreCase = true) }
    if (!redundantNoQuote && seenLower.add(compactAge.lowercase(java.util.Locale.US))) {
        tokens += compactAge
    }

    return tokens.joinToString(" · ")
}

@Composable
private fun DemandBadge(
    demand: com.example.domain.DemandAssessment,
    listingCount: Int? = null,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (demand.status) {
        DemandStatus.HIGH_DEMAND ->
            MaterialTheme.maruColors.dealGreenContainer to MaterialTheme.maruColors.dealGreen
        DemandStatus.MODERATE_DEMAND ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        DemandStatus.LOW_DEMAND ->
            MaterialTheme.maruColors.volatilityAmberContainer to MaterialTheme.maruColors.volatilityAmber
        DemandStatus.DEMAND_UNKNOWN ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeLabel = formatCompactDemandBadgeLabel(demand, listingCount)
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        modifier = modifier.semantics {
            contentDescription = demand.evidenceSummary.ifBlank { badgeLabel }
        }
    ) {
        Text(
            text = badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun EmptyGoldStateCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaterialPicker(initial: Set<Int>, onClose: () -> Unit, onSave: (Set<Int>) -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    var search by remember { mutableStateOf("") }
    val catalog = remember {
        val inputs = MakeGoldEngine.defaultCraftSpecs.flatMap { recipe -> recipe.reagents.map { it.first } }.toSet()
        ForeverCatalog.trackedMarketItems
            .filter {
                !MakeGoldEngine.isVendorSourcedItem(it.itemId) &&
                    (it.category == "Trade Goods" || it.category == "Enchants" || it.itemId in inputs)
            }
            .sortedBy { it.name }
    }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("My materials", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(search, { search = it }, singleLine = true, label = { Text("Find a herb or material") })
            LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
                items(catalog.filter { it.name.contains(search, true) }, key = { it.itemId }) { mat ->
                    val checked = mat.itemId in selected
                    Row(Modifier.fillMaxWidth().clickable {
                        selected = if (checked) selected - mat.itemId else selected + mat.itemId
                    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        com.example.ui.components.HearthItemIcon(
                            slot = null,
                            rarity = com.example.domain.ItemRarity.COMMON,
                            itemName = mat.name,
                            category = mat.category,
                            size = 26.dp,
                            itemId = mat.itemId.takeIf { it > 0 }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(mat.name)
                    }
                }
            }
            Button(onClick = { onSave(selected) }, modifier = Modifier.fillMaxWidth()) { Text("Save materials") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfessionProfileEditorSheet(
    characterName: String,
    initialProfile: CharacterProfessionProfile,
    onSave: (List<CharacterProfessionEntry>, Set<Int>, Map<Int, Int>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectedProfs = remember {
        mutableStateMapOf<String, Int>().apply {
            initialProfile.professions.forEach { entry ->
                val name = MakeGoldEngine.supportedProfessions.firstOrNull {
                    professionKey(it) == professionKey(entry.name)
                } ?: entry.name
                put(name, entry.skillLevel)
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "$characterName · Professions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Saved privately on this device. Tap professions to enable and adjust skill levels (1–300).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Profession selection chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MakeGoldEngine.supportedProfessions.forEach { prof ->
                    val enabled = prof in selectedProfs
                    val profIcon = com.example.domain.WowIconResolver.professionIconName(prof)
                    FilterChip(
                        selected = enabled,
                        onClick = {
                            if (enabled) selectedProfs.remove(prof)
                            else selectedProfs[prof] = 300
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
                                            text = prof.take(1).uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                )
                            }
                        } else null,
                        label = { Text(prof) },
                        modifier = Modifier.testTag("prof_chip_${prof.lowercase()}")
                    )
                }
            }

            // Skill sliders for enabled professions
            selectedProfs.entries.sortedBy { it.key }.forEach { (prof, skill) ->
                val profIcon = com.example.domain.WowIconResolver.professionIconName(prof)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (profIcon != null) {
                                com.example.ui.components.WowIconBadge(
                                    iconName = profIcon,
                                    size = 20.dp,
                                    cornerRadius = 5.dp,
                                    borderColor = MaterialTheme.maruColors.cardBorder,
                                    contentDescription = null,
                                    fallback = {
                                        Text(
                                            text = prof.take(1).uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                )
                            }
                            Text(prof, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        }
                        Text("$skill / 300", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = skill.toFloat(),
                        onValueChange = { selectedProfs[prof] = it.roundToInt().coerceIn(1, 300) },
                        valueRange = 1f..300f
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val entries = selectedProfs.entries
                            .sortedBy { it.key }
                            .map { CharacterProfessionEntry(it.key, it.value) }
                        onSave(entries, initialProfile.knownRecipeIds, initialProfile.ownedMaterials)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_professions_button")
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save")
                }
            }
        }
    }
}

@Composable
private fun GoldTrendStrip(
    marketAvg7dCopper: Long?,
    pctVsAvg: Double?,
    priceHistoryCopper: List<Long>,
    testTag: String
) {
    val reducedMotion = rememberReducedMotion()
    val hasActiveSparkDelta = pctVsAvg != null && (pctVsAvg <= -4.0 || abs(pctVsAvg) >= 6.0)
    val lineColor = when {
        pctVsAvg != null && pctVsAvg <= -4.0 -> MaterialTheme.maruColors.dealGreen
        pctVsAvg != null && pctVsAvg >= 6.0 -> MaterialTheme.maruColors.volatilityAmber
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (priceHistoryCopper.size >= 2) {
            val revealAnim = remember(priceHistoryCopper, reducedMotion) {
                Animatable(if (reducedMotion) 1f else 0f)
            }
            LaunchedEffect(priceHistoryCopper, reducedMotion) {
                if (reducedMotion) {
                    revealAnim.snapTo(1f)
                } else {
                    revealAnim.snapTo(0f)
                    revealAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
                    )
                }
            }
            val dotPulse = if (hasActiveSparkDelta && !reducedMotion) {
                val pulseTransition = rememberInfiniteTransition(label = "gold_trend_dot_${testTag}")
                val p by pulseTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "gold_trend_dot_val"
                )
                p
            } else {
                0f
            }
            val reveal = revealAnim.value.coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .width(56.dp)
                    .height(18.dp)
            ) {
                val minVal = priceHistoryCopper.minOrNull()?.toFloat() ?: 0f
                val maxVal = priceHistoryCopper.maxOrNull()?.toFloat() ?: 1f
                val span = (maxVal - minVal).takeIf { it > 0f } ?: 1f
                val path = androidx.compose.ui.graphics.Path()
                var lastOffset = Offset.Zero
                priceHistoryCopper.forEachIndexed { i, v ->
                    val x = size.width * (i.toFloat() / (priceHistoryCopper.size - 1).coerceAtLeast(1))
                    val y = size.height - ((v.toFloat() - minVal) / span) * (size.height - 4f) - 2f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    if (i == priceHistoryCopper.lastIndex) {
                        lastOffset = Offset(x, y)
                    }
                }
                clipRect(
                    left = 0f,
                    top = 0f,
                    right = if (reveal >= 0.999f) size.width else size.width * reveal,
                    bottom = size.height
                ) {
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                    )
                }
                if (reveal >= 0.95f && hasActiveSparkDelta) {
                    val haloR = 3.5.dp.toPx() + 1.8.dp.toPx() * dotPulse
                    drawCircle(
                        color = lineColor.copy(alpha = (0.35f - 0.18f * dotPulse).coerceIn(0.08f, 0.36f)),
                        radius = haloR,
                        center = lastOffset
                    )
                    drawCircle(
                        color = lineColor,
                        radius = 2.2.dp.toPx(),
                        center = lastOffset
                    )
                }
            }
        }
        val label = when {
            marketAvg7dCopper != null && marketAvg7dCopper > 0L && pctVsAvg != null -> {
                val sign = if (pctVsAvg >= 0.0) "+" else ""
                "7d avg: ${formatGoldCompact(marketAvg7dCopper)} ($sign${"%.1f".format(pctVsAvg)}%)"
            }
            marketAvg7dCopper != null && marketAvg7dCopper > 0L -> {
                "7d avg: ${formatGoldCompact(marketAvg7dCopper)}"
            }
            else -> "7d baseline · building history"
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (marketAvg7dCopper != null) FontWeight.SemiBold else FontWeight.Normal,
            color = if (marketAvg7dCopper != null) lineColor else MaterialTheme.maruColors.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveHeroInventorySyncCard(
    characterName: String,
    syndicatorSnapshot: com.example.data.SyndicatorCharacterSnapshot?,
    linkedFiles: List<com.example.data.LinkedLuaFile>,
    sourceModifiedMsByUri: Map<String, Long>,
    isSyncing: Boolean,
    lastSyncSummary: String?,
    nowMs: Long,
    onPickLinkedLuaFiles: (() -> Unit)?,
    onSyncAllLinkedLuaFiles: (() -> Unit)?,
    onEditMaterials: () -> Unit
) {
    val linkedFileCount = linkedFiles.size
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_hero_inventory_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$characterName's Inventory & Gold",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (syndicatorSnapshot?.moneyCopper != null) {
                    Text(
                        text = formatGoldCompact(syndicatorSnapshot.moneyCopper),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = maruTabularFontFamily()),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.maruColors.coinGold,
                        modifier = Modifier.testTag("active_hero_syndicator_gold")
                    )
                } else {
                    Text(
                        text = "No Syndicator sync",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val subtitle = when {
                syndicatorSnapshot != null -> {
                    val age = formatRelativeAge(syndicatorSnapshot.syncedAtMs, nowMs)
                    "${syndicatorSnapshot.distinctItemCount} tracked items (bags · bank · mail) · Synced $age"
                }
                linkedFileCount > 0 ->
                    "$linkedFileCount linked .lua file(s) · Tap Sync all to load $characterName's bags, bank & mail"
                else ->
                    "Link Syndicator.lua once to track $characterName's gold and bags, bank & mail material stock."
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!lastSyncSummary.isNullOrBlank()) {
                Text(
                    text = lastSyncSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("gold_linked_lua_summary")
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onPickLinkedLuaFiles != null) {
                    OutlinedButton(
                        onClick = onPickLinkedLuaFiles,
                        enabled = !isSyncing,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("import_recipes_lua_button")
                    ) {
                        Text("+ Link .lua files")
                    }
                }
                if (linkedFileCount > 0 && onSyncAllLinkedLuaFiles != null) {
                    val anyMod = linkedFiles.any { file ->
                        val cur = sourceModifiedMsByUri[file.uriString]
                        val prev = file.lastSyncedSourceModifiedMs
                        cur != null && prev != null && cur > prev
                    }
                    val anyErr = linkedFiles.any { !it.lastError.isNullOrBlank() }
                    val oldestSyncedMs = linkedFiles.mapNotNull { it.lastSyncedAtMs }.minOrNull()
                    val anyUnsynced = linkedFiles.any { it.lastSyncedAtMs == null }
                    val luaEval = DataFreshnessPolicy.evaluate(
                        source = FreshnessSource.LINKED_SAVED_VARIABLES,
                        nowMs = nowMs,
                        lastSyncedAtMs = if (anyUnsynced && !anyErr) null else oldestSyncedMs,
                        dataObservedAtMs = if (anyUnsynced && !anyErr) null else oldestSyncedMs,
                        isScanning = isSyncing,
                        lastAttemptFailed = anyErr,
                        isSourceFileModified = anyMod,
                        scanNoun = "sync"
                    )
                    val label = when {
                        isSyncing -> "Syncing Lua…"
                        anyErr -> "Retry Lua ($linkedFileCount)"
                        anyMod -> "Updated · Sync ($linkedFileCount)"
                        luaEval.tier == DataFreshnessTier.FRESH -> "✓ Synced ${luaEval.relativeAgeLabel}"
                        luaEval.tier == DataFreshnessTier.NEVER_SCANNED -> "Sync all ($linkedFileCount)"
                        else -> "Sync ($linkedFileCount) · ${luaEval.relativeAgeLabel ?: "now"}"
                    }
                    MaruFreshnessScanButton(
                        evaluation = luaEval,
                        labelOverride = label,
                        showSecondaryInline = false,
                        enabled = !isSyncing,
                        onClick = onSyncAllLinkedLuaFiles,
                        modifier = Modifier.testTag("gold_sync_all_lua_button")
                    )
                }
                TextButton(
                    onClick = onEditMaterials,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("edit_materials_button")
                ) {
                    Text("Edit materials")
                }
            }
        }
    }
}

private object ProfessionRecipesAssetCache {
    @Volatile
    private var cachedAllRows: List<List<String>>? = null

    fun peekFiltered(keys: Set<String>): List<List<String>>? =
        cachedAllRows?.filter { professionKey(it[0]) in keys }

    suspend fun loadAndFilter(assets: android.content.res.AssetManager, keys: Set<String>): List<List<String>> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val all = cachedAllRows ?: run {
                val itemNames = ForeverCatalog.trackedMarketItems.associate { it.itemId to it.name }
                val loaded = runCatching {
                    assets.open("profession_recipes.tsv").bufferedReader().useLines { lines ->
                        lines.mapNotNull { raw ->
                            val line = raw.trim()
                            if (line.isEmpty() || line.startsWith("recipeId\t") || line.startsWith("#")) return@mapNotNull null
                            val cols = line.split('\t')
                            when {
                                cols.size >= 7 -> {
                                    val formattedReagents = cols[6].split(',').mapNotNull { token ->
                                        val parts = token.trim().split(':')
                                        if (parts.size != 2) return@mapNotNull null
                                        val id = parts[0].toIntOrNull() ?: return@mapNotNull null
                                        val qty = parts[1].toIntOrNull() ?: return@mapNotNull null
                                        val name = itemNames[id]
                                            ?: com.example.domain.ItemDisplayResolver.verifiedEnglishBaseName(id)
                                            ?: "Item #$id"
                                        "${qty}× $name"
                                    }.joinToString(", ")
                                    listOf(cols[1].trim(), cols[2].trim(), cols[3].trim(), formattedReagents)
                                }
                                cols.size == 4 -> cols
                                else -> null
                            }
                        }.toList()
                    }
                }.getOrDefault(emptyList())
                cachedAllRows = loaded
                loaded
            }
            all.filter { professionKey(it[0]) in keys }
        }
}
