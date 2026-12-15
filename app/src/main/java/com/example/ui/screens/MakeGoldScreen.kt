package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.DemandStatus
import com.example.domain.DropRateBasis
import com.example.domain.FarmDropObservation
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCatalog
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.professionKey
import com.example.domain.MakeGoldSort
import com.example.domain.MarketAlertSensitivity
import com.example.domain.OpportunityReadiness
import com.example.domain.PinnedGoldPlan
import com.example.domain.formatGoldCompact
import com.example.domain.isAllowedDropReferenceUrl
import com.example.ui.MaruUiState
import com.example.ui.components.MarketRadarStrip
import com.example.ui.components.WarmHearthAmber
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
    onImportMaruBridgeLua: ((String) -> Unit)? = null,
    onLinkMaruBridgeUri: ((String) -> Unit)? = null,
    onSyncLinkedMaruBridgeNow: (() -> Unit)? = null,
    onSelectRadarSensitivity: (MarketAlertSensitivity) -> Unit = {},
    onTogglePinRadarItem: (Int) -> Unit = {},
    onSnoozeRadarItem: (Int) -> Unit = {},
    onClearRadarSnoozes: () -> Unit = {},
    onSaveMaterialPresence: ((String, Map<Int, Int>, Set<Int>) -> Unit)? = null
) {
    val context = LocalContext.current
    val luaFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            if (onLinkMaruBridgeUri != null) {
                onLinkMaruBridgeUri(uri.toString())
            } else if (onImportMaruBridgeLua != null) {
                val content = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (!content.isNullOrBlank()) {
                    onImportMaruBridgeLua(content)
                }
            }
        }
    }
    val filter = uiState.makeGoldFilter
    val activeChar = uiState.activeCharacter
    val activeProfile = uiState.activeProfessionProfile
    var showProfessionEditor by remember(activeChar?.id) { mutableStateOf(false) }
    val pins = uiState.pinnedGoldPlans
    val nowMs = remember(uiState.marketLastSyncedMs) { System.currentTimeMillis() }
    var bankLastImportedMs by remember(activeChar?.id) {
        mutableLongStateOf(
            activeChar?.id?.let { id ->
                context.getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE).getLong(id, 0L)
            } ?: 0L
        )
    }
    val hasSavedBankSnapshot = bankLastImportedMs > 0L

    val filteredFarms = remember(uiState.farmGoldOpportunities, filter) {
        val matching = uiState.farmGoldOpportunities.filter { opp ->
            (!filter.readyOnly || opp.readiness == OpportunityReadiness.READY_NOW) &&
                (filter.searchQuery.isBlank() ||
                    opp.spec.title.contains(filter.searchQuery, ignoreCase = true) ||
                    opp.spec.primaryItemName.contains(filter.searchQuery, ignoreCase = true) ||
                    opp.dropObservation.sourceName.contains(filter.searchQuery, ignoreCase = true) ||
                    opp.dropObservation.zone.contains(filter.searchQuery, ignoreCase = true))
        }
        MakeGoldEngine.sortFarmOpportunities(matching, filter.sort)
    }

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
    LaunchedEffect(assets) {
        MakeGoldEngine.ensureTsvRecipesLoaded(assets)
        MakeGoldEngine.ensureForeverDropRatesLoaded(assets)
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
                                    observedAtEpochMs = obsTs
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
        uiState.faction
    ) {
        com.example.ui.components.resolveGoldMaterialsObservation(
            decisions = materialDecisions,
            verdictMemory = uiState.materialVerdictMemory,
            characterId = activeChar?.id,
            region = uiState.region,
            ruleset = uiState.ruleset,
            faction = uiState.faction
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
            pinnedRecipeIds = pins.map { it.targetItemId }.toSet(),
            onTogglePinCraft = { craftOpp ->
                val legacyId = "craft_${craftOpp.spec.finishedItemId}_${craftOpp.region.code}_${craftOpp.ruleset.apiName}"
                val existing = pins.firstOrNull { it.id == "${activeChar?.id.orEmpty()}_$legacyId" || it.id == legacyId }
                if (existing != null) onUnpinPlan(existing.id) else onPinCraft(craftOpp)
            },
            onOpenCraft = { craftOpp ->
                onUpdateFilter { it.copy(segment = MakeGoldSegment.CRAFT, searchQuery = craftOpp.spec.name) }
            },
            onFindFarm = { itemName ->
                onUpdateFilter { it.copy(segment = MakeGoldSegment.FARM, searchQuery = itemName) }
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
            pinnedRecipeIds = pins.map { it.targetItemId }.toSet(),
            activeCharacterName = activeChar?.name,
            knownRecipeIds = activeProfile?.knownRecipeIds.orEmpty(),
            onToggleKnownRecipe = toggleKnownCallback
        )
        val sheetData = com.example.ui.components.buildUnifiedItemSheetData(
            itemId = spec.itemId,
            uiState = uiState,
            fallbackName = spec.fallbackName,
            focusCraft = spec.focusCraft,
            focusFarm = spec.focusFarm,
            recipeContextOverride = resolvedRecipeOverride,
            onTogglePinCraft = { craftOpp ->
                val legacyId = "craft_${craftOpp.spec.finishedItemId}_${craftOpp.region.code}_${craftOpp.ruleset.apiName}"
                val existing = pins.firstOrNull { it.id == "${activeChar?.id.orEmpty()}_$legacyId" || it.id == legacyId }
                if (existing != null) onUnpinPlan(existing.id) else onPinCraft(craftOpp)
            },
            onOpenCraft = { craftOpp ->
                onUpdateFilter { it.copy(segment = MakeGoldSegment.CRAFT, searchQuery = craftOpp.spec.name) }
            },
            onFindFarm = { itemName ->
                onUpdateFilter { it.copy(segment = MakeGoldSegment.FARM, searchQuery = itemName) }
            },
            onInspectReagent = { reagentId ->
                inspectedGoldSpec = null
                onInspectMarketItem(reagentId)
            },
            onOpenDropTable = { farmOpp ->
                openDropTableInBrowser(context, farmOpp.dropObservation.sourceReferenceUrl)
            },
            onTogglePinFarm = { farmOpp ->
                val legacyId = "farm_${farmOpp.spec.farmId}_${farmOpp.region.code}_${farmOpp.ruleset.apiName}"
                val existing = pins.firstOrNull { it.id == "${activeChar?.id.orEmpty()}_$legacyId" || it.id == legacyId }
                if (existing != null) onUnpinPlan(existing.id) else onPinFarm(farmOpp)
            },
            onToggleKnownRecipe = toggleKnownCallback,
            isOffline = !uiState.isLiveMarketApi && uiState.marketLastSyncedMs > 0L,
            priceHistory = inspectedGoldHistory?.takeIf { it.itemId == spec.itemId },
            showPriceHistory = true,
            nowMs = nowMs
        )
        com.example.ui.components.MaruItemDetailSheet(
            data = sheetData,
            onDismiss = { inspectedGoldSpec = null }
        )
    }

    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale
            val useOverflowForSaved = maxWidth < 360.dp || fontScale > 1.2f
            val savedCount = uiState.pinnedGoldPlans.size
            val isSavedSelected = filter.segment == MakeGoldSegment.PINNED
            var savedOverflowExpanded by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    MakeGoldSegment.PROFESSIONS,
                    MakeGoldSegment.FARM,
                    MakeGoldSegment.CRAFT,
                    MakeGoldSegment.MARKET
                ).forEach { section ->
                    FilterChip(
                        selected = filter.segment == section,
                        onClick = {
                            onUpdateFilter {
                                it.copy(segment = section, searchQuery = "", expandedOpportunityId = null)
                            }
                        },
                        label = { Text(section.label) },
                        modifier = Modifier.testTag("make_gold_segment_${section.name.lowercase()}")
                    )
                }
                if (useOverflowForSaved) {
                    Box {
                        FilterChip(
                            selected = isSavedSelected,
                            onClick = { savedOverflowExpanded = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isSavedSelected) Icons.Filled.Bookmark else Icons.Filled.MoreVert,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (isSavedSelected) "Saved" else "More",
                                    fontWeight = if (isSavedSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("make_gold_segment_overflow")
                        )
                        DropdownMenu(
                            expanded = savedOverflowExpanded,
                            onDismissRequest = { savedOverflowExpanded = false }
                        ) {
                            DropdownMenuItem(
                                modifier = Modifier.testTag("make_gold_segment_pinned"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isSavedSelected) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = if (savedCount > 0) "Saved snapshots ($savedCount)" else "Saved snapshots",
                                        fontWeight = if (isSavedSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    savedOverflowExpanded = false
                                    onUpdateFilter { it.copy(segment = MakeGoldSegment.PINNED) }
                                }
                            )
                        }
                    }
                } else {
                    FilterChip(
                        selected = isSavedSelected,
                        onClick = { onUpdateFilter { it.copy(segment = MakeGoldSegment.PINNED) } },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSavedSelected) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (savedCount > 0) "Saved ($savedCount)" else "Saved",
                                fontWeight = if (isSavedSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSavedSelected,
                            selectedBorderWidth = 1.5.dp,
                            selectedBorderColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("make_gold_segment_pinned")
                    )
                }
            }
        }
        if (filter.segment == MakeGoldSegment.MARKET) {
            AuctionsScreen(
                uiState = uiState,
                onRefreshMarket = onRefreshMarket,
                onInspectMarketItem = onInspectMarketItem,
                listState = marketListState,
                onSelectRadarSensitivity = onSelectRadarSensitivity,
                onTogglePinRadarItem = onTogglePinRadarItem,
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
            if (!uiState.marketRadarSummary.isEmpty) {
                item(key = "make_gold_radar_strip") {
                    MarketRadarStrip(
                        summary = uiState.marketRadarSummary,
                        onOpenMarketRadar = {
                            onUpdateFilter {
                                it.copy(
                                    segment = MakeGoldSegment.MARKET,
                                    searchQuery = "",
                                    expandedOpportunityId = null
                                )
                            }
                        }
                    )
                }
            }
            if (materialView) {
                val linkedBridge = uiState.maruBridgeLink
                val canPickMaruBridge = onLinkMaruBridgeUri != null || onImportMaruBridgeLua != null
                if (activeChar != null) {
                    item("bank_import_scrolling_row") {
                        BankImport(
                            character = activeChar,
                            marked = markedIds,
                            nowMs = nowMs,
                            onLastImportedChanged = { bankLastImportedMs = it }
                        ) { additions ->
                            val existingOwned = activeProfile?.ownedMaterials.orEmpty().filterValues { it > 0 }
                            val nextPresent = (activeProfile?.presentMaterialIds.orEmpty() + additions) - existingOwned.keys
                            if (onSaveMaterialPresence != null) {
                                onSaveMaterialPresence(activeChar.id, existingOwned, nextPresent)
                            } else {
                                onSaveProfessions(
                                    activeChar.id,
                                    activeProfile?.professions.orEmpty(),
                                    activeProfile?.knownRecipeIds.orEmpty(),
                                    existingOwned
                                )
                            }
                        }
                    }
                    if (hasSavedBankSnapshot) {
                        item("material_recipe_filter_compact") {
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
                        item("material_actions") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton({ editMaterials = true }) { Text("Edit materials") }
                                    if (canPickMaruBridge && linkedBridge == null) {
                                        TextButton(
                                            onClick = { luaFileLauncher.launch(arrayOf("*/*")) },
                                            modifier = Modifier.testTag("import_recipes_lua_button")
                                        ) {
                                            Text("Import recipes (.lua)")
                                        }
                                    }
                                }
                                if (canPickMaruBridge && linkedBridge != null) {
                                    com.example.ui.components.MaruBridgeSyncStatusCard(
                                        link = linkedBridge,
                                        isSyncing = uiState.isSyncingMaruBridge,
                                        onSyncNow = { onSyncLinkedMaruBridgeNow?.invoke() },
                                        onChangeFile = { luaFileLauncher.launch(arrayOf("*/*")) },
                                        testTagPrefix = "marubridge"
                                    )
                                }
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
                        }
                    }
                } else {
                    item("bank_import_choose_character") {
                        Button(onClick = onOpenArmory, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Choose character to scan bank")
                        }
                    }
                }
                if (markedIds.isNotEmpty() && professionRows == null) item("loading_material_recipes") { Text("Checking recipe coverage…") }
                else materialRows(
                    rows = materialDecisions,
                    order = materialOrder,
                    onOrder = { materialOrder = it },
                    onFarm = { name ->
                        onUpdateFilter { it.copy(segment = MakeGoldSegment.FARM, searchQuery = name) }
                    },
                    onInspectMaterial = openMaterialSheet,
                    observation = materialObservation,
                    onClickObservation = { obs ->
                        obs.targetItemId?.let { id ->
                            materialDecisions.firstOrNull { it.id == id }?.let(openMaterialSheet)
                        }
                    },
                    recipeFilter = materialRecipeFilter
                )
                if (activeChar != null && hasSavedBankSnapshot) {
                    item("material_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton({ editMaterials = true }) { Text("Edit materials") }
                                if (canPickMaruBridge && linkedBridge == null) {
                                    TextButton(
                                        onClick = { luaFileLauncher.launch(arrayOf("*/*")) },
                                        modifier = Modifier.testTag("import_recipes_lua_button")
                                    ) {
                                        Text("Import recipes (.lua)")
                                    }
                                }
                            }
                            if (canPickMaruBridge && linkedBridge != null) {
                                com.example.ui.components.MaruBridgeSyncStatusCard(
                                    link = linkedBridge,
                                    isSyncing = uiState.isSyncingMaruBridge,
                                    onSyncNow = { onSyncLinkedMaruBridgeNow?.invoke() },
                                    onChangeFile = { luaFileLauncher.launch(arrayOf("*/*")) },
                                    testTagPrefix = "marubridge"
                                )
                            }
                        }
                    }
                }
            }
            // 4. Filter, Search, and Sort Controls (Farm & Craft views)
            if (!materialView && filter.segment != MakeGoldSegment.PINNED) {
                item(key = "make_gold_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = filter.searchQuery,
                            onValueChange = { q -> onUpdateFilter { it.copy(searchQuery = q) } },
                            placeholder = { Text(if (filter.segment == MakeGoldSegment.FARM) "Find a farm, item or zone" else "Find a recipe or ingredient") },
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

                        if (filter.segment == MakeGoldSegment.FARM) {
                            GoldMenu("Sort · ${filter.sort.label}", MakeGoldSort.entries.filter { it != MakeGoldSort.READINESS }, { it.label }) { mode ->
                                onUpdateFilter { it.copy(sort = mode) }
                            }
                        } else {
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                GoldMenu(craftView.label, CraftView.entries.filter { it != CraftView.TRANSMUTES || activeProfile?.hasProfession("Alchemy") == true }, { it.label }) { craftView = it }
                                if (inBook && professions.isNotEmpty()) GoldMenu(bookProfession ?: "Profession", professions, { it }) { bookProfession = it }
                                if (!inBook) GoldMenu("Sort · ${craftOrder.label}", CraftOrder.entries, { it.label }) { craftOrder = it }
                                if (activeChar != null) TextButton({ showProfessionEditor = true }, modifier = Modifier.testTag("edit_professions_button")) { Text("Edit professions") }
                            }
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
                        val legacyId = "craft_${opp.spec.finishedItemId}_${opp.region.code}_${opp.ruleset.apiName}"
                        val pin = pins.firstOrNull { it.id == "${activeChar?.id.orEmpty()}_$legacyId" || it.id == legacyId }
                        CraftOpportunityCard(
                            opp = opp,
                            nowMs = nowMs,
                            activeProfile = activeProfile,
                            isExpanded = filter.expandedOpportunityId == cardId,
                            isPinned = pin != null,
                            onToggleExpand = {
                                onUpdateFilter {
                                    it.copy(
                                        expandedOpportunityId = if (it.expandedOpportunityId == cardId) null else cardId
                                    )
                                }
                            },
                            onTogglePin = {
                                if (pin != null) onUnpinPlan(pin.id) else onPinCraft(opp)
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
                            }
                        )
                    }
                }
            }

            if (filter.segment == MakeGoldSegment.FARM) {
                if (filteredFarms.isEmpty()) {
                    item(key = "empty_farms") {
                        EmptyGoldStateCard(
                            title = "No matching farm spots",
                            body = "Try a different item or edit gathering skills in Crafting for ${activeChar?.name ?: "your character"}."
                        )
                    }
                } else {
                    items(filteredFarms, key = { it.spec.farmId }) { opp ->
                        val legacyId = "farm_${opp.spec.farmId}_${opp.region.code}_${opp.ruleset.apiName}"
                        val pin = pins.firstOrNull { it.id == "${activeChar?.id.orEmpty()}_$legacyId" || it.id == legacyId }
                        FarmOpportunityCard(
                            opp = opp,
                            nowMs = nowMs,
                            activeProfile = activeProfile,
                            isExpanded = filter.expandedOpportunityId == opp.spec.farmId,
                            isPinned = pin != null,
                            onToggleExpand = {
                                onUpdateFilter {
                                    it.copy(
                                        expandedOpportunityId = if (it.expandedOpportunityId == opp.spec.farmId) null else opp.spec.farmId
                                    )
                                }
                            },
                            onOpenDropTable = {
                                openDropTableInBrowser(context, opp.dropObservation.sourceReferenceUrl)
                            },
                            onTogglePin = {
                                if (pin != null) onUnpinPlan(pin.id) else onPinFarm(opp)
                            },
                            onInspectItem = {
                                openUnifiedGoldSheet(opp.spec.primaryItemId, opp.spec.primaryItemName, null, opp, null)
                            }
                        )
                    }
                    item(key = "farm_drop_data_attribution") {
                        Text(
                            text = MakeGoldEngine.DROP_DATA_ATTRIBUTION,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 8.dp)
                                .testTag("farm_drop_data_attribution")
                        )
                    }
                }
            }

            if (filter.segment == MakeGoldSegment.PINNED) {
                item(key = "saved_snapshots_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Saved price snapshots",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.testTag("saved_snapshots_heading")
                        )
                        Text(
                            text = "Dated craft and farm price records saved for offline reference.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (uiState.pinnedGoldPlans.isEmpty()) {
                    item(key = "empty_pinned") {
                        EmptyGoldStateCard(
                            title = "No saved price snapshots yet",
                            body = "Save any Farm or Craft card to keep its dated prices, source, and breakdown offline."
                        )
                    }
                } else {
                    items(uiState.pinnedGoldPlans, key = { it.id }) { plan ->
                        PinnedPlanCard(
                            plan = plan,
                            nowMs = nowMs,
                            onUnpin = { onUnpinPlan(plan.id) },
                            onInspectItem = {
                                openUnifiedGoldSheet(plan.targetItemId, plan.title, null, null, null)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FarmOpportunityCard(
    opp: FarmGoldOpportunity,
    nowMs: Long,
    activeProfile: CharacterProfessionProfile?,
    isExpanded: Boolean,
    isPinned: Boolean,
    onToggleExpand: () -> Unit,
    onOpenDropTable: () -> Unit,
    onTogglePin: () -> Unit,
    onInspectItem: () -> Unit = {}
) {
    val obs = opp.dropObservation
    val dropSummary = MakeGoldEngine.formatDropChanceSummary(obs)
    val quoteAgeLabel = if (opp.observedAtEpochMs != null) {
        MakeGoldEngine.formatObservationAge(opp.observedAtEpochMs, nowMs, opp.isStale)
    } else null
    val baseItem = com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = opp.spec.primaryItemId,
        fallbackName = opp.spec.primaryItemName
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isExpanded) 1.5.dp else 1.dp,
            color = if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .testTag("farm_card_${opp.spec.farmId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Unified Item Icon + Target Item + Creature/Gathering Source + Zone
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                com.example.ui.components.HearthItemIcon(
                    slot = baseItem.slot,
                    rarity = baseItem.rarity,
                    itemName = baseItem.name,
                    category = baseItem.categoryLabel,
                    size = 38.dp,
                    modifier = Modifier
                        .clickable(onClickLabel = "Inspect ${baseItem.name}", onClick = onInspectItem)
                        .testTag("farm_item_sheet_${opp.spec.farmId}")
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = baseItem.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = com.example.ui.components.itemRarityColor(baseItem.rarity),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onInspectItem)
                    )
                    Text(
                        text = "${obs.sourceName} (${opp.spec.sourceKind.label})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Zone: ${obs.zone}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onInspectItem,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.testTag("farm_item_sheet_btn_${opp.spec.farmId}")
                ) {
                    Text("Item", style = MaterialTheme.typography.labelMedium)
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse details" else "Expand details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Status Badges: Compact Recipe/Skill Status Icon + Drop Rate + Demand
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.example.ui.components.RecipeStatusIcon(
                    status = com.example.domain.deriveFarmRecipeStatus(opp, activeProfile),
                    modifier = Modifier.testTag("farm_recipe_status_${opp.spec.farmId}")
                )
                DropBasisBadge(obs)
                DemandBadge(opp.demand)
            }

            // Strictly Separated Metrics: (1) Drop Chance, (2) Auction Price, (3) Sales Demand
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 1. Drop Chance (independent of auction price)
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Drop chance",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                        Text(
                            text = dropSummary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = when (obs.basis) {
                                DropRateBasis.FOREVER_OBSERVED -> MaterialTheme.maruColors.dealGreen
                                DropRateBasis.CLASSIC_ERA_FALLBACK -> MaterialTheme.maruColors.volatilityAmber
                                DropRateBasis.FOREVER_UNKNOWN -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.testTag("farm_drop_rate_${opp.spec.farmId}")
                        )
                        if (obs.basis == DropRateBasis.CLASSIC_ERA_FALLBACK) {
                            Text(
                                text = "Classic baseline estimate — not yet verified by Forever kill logs.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.volatilityAmber
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.6f))

                    // 2. Auction Price (verified active-pool unit buyout ONLY; never gold/hour)
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Auction price (${opp.region.code} ${opp.ruleset.apiName})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                        Text(
                            text = if (quoteAgeLabel != null) {
                                "${opp.priceStatusLabel} · $quoteAgeLabel"
                            } else {
                                opp.priceStatusLabel
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (opp.verifiedUnitBuyoutCopper != null) {
                                MaterialTheme.maruColors.coinGold
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("farm_price_${opp.spec.farmId}")
                        )
                        GoldTrendStrip(
                            marketAvg7dCopper = opp.marketAvg7dCopper,
                            pctVsAvg = opp.pctVsAvg,
                            priceHistoryCopper = opp.priceHistoryCopper,
                            testTag = "farm_trend_${opp.spec.farmId}"
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.6f))

                    // 3. Sales Demand (kept separate from drop chance & asking price)
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "Sales demand",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                        Text(
                            text = opp.demand.evidenceSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("farm_demand_${opp.spec.farmId}")
                        )
                    }
                }
            }

            // Primary Actions: Exact Source Link ("View drop table") + Offline Pin
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenDropTable,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("view_drop_table_${opp.spec.farmId}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "View drop table",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onTogglePin,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pin_farm_button_${opp.spec.farmId}")
                ) {
                    Icon(
                        imageVector = if (isPinned) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPinned) "Pinned" else "Save snapshot",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                    Text(
                        text = "Route: ${opp.spec.title}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Requirements: ${opp.readinessReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = opp.fitReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Reference: ${obs.sourceReferenceName} (${obs.gameVersionLabel})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
        }
    }
}

@Composable
private fun DropBasisBadge(obs: FarmDropObservation) {
    val (bg, fg) = when (obs.basis) {
        DropRateBasis.FOREVER_OBSERVED ->
            MaterialTheme.maruColors.dealGreenContainer to MaterialTheme.maruColors.dealGreen
        DropRateBasis.CLASSIC_ERA_FALLBACK ->
            MaterialTheme.maruColors.volatilityAmberContainer to MaterialTheme.maruColors.volatilityAmber
        DropRateBasis.FOREVER_UNKNOWN ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text = MakeGoldEngine.formatDropRateBadge(obs),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .testTag("farm_drop_badge_${obs.farmId}")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CraftOpportunityCard(
    opp: CraftGoldOpportunity,
    nowMs: Long,
    activeProfile: CharacterProfessionProfile?,
    isExpanded: Boolean,
    isPinned: Boolean,
    onToggleExpand: () -> Unit,
    onTogglePin: () -> Unit,
    onInspectItem: () -> Unit = {},
    onInspectReagent: (Int) -> Unit = {},
    activeCharacterName: String? = null,
    onToggleKnownRecipe: ((Boolean) -> Unit)? = null
) {
    val recipeStatus = com.example.domain.deriveCraftRecipeStatus(opp, activeProfile)
    val isMaterialsReady = isCraftRecipeMaterialsReady(opp, activeProfile)
    val baseItem = com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = opp.spec.finishedItemId,
        fallbackName = opp.spec.name,
        fallbackCategory = opp.spec.profession
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isExpanded) 1.5.dp else 1.dp,
            color = if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .testTag("craft_card_${opp.spec.finishedItemId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                com.example.ui.components.HearthItemIcon(
                    slot = baseItem.slot,
                    rarity = baseItem.rarity,
                    itemName = baseItem.name,
                    category = baseItem.categoryLabel,
                    size = 38.dp,
                    modifier = Modifier
                        .clickable(onClickLabel = "Inspect ${baseItem.name}", onClick = onInspectItem)
                        .testTag("craft_item_sheet_${opp.spec.finishedItemId}")
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = opp.spec.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = com.example.ui.components.itemRarityColor(baseItem.rarity),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable(onClick = onInspectItem)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${opp.spec.profession} ${opp.spec.requiredSkill ?: "?"}$yieldSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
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
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = maruTabularFontFamily()),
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
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = marginBg,
                        border = BorderStroke(0.75.dp, marginFg.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "$marginSign${"%.1f".format(marginPct)}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                            fontWeight = FontWeight.Bold,
                            color = marginFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            val spend = opp.fullMaterialCostCopper
            val cashOutlay = opp.cashOutlayNowCopper
            val netProceeds = opp.estimatedNetProceedsCopper
            val totalOwned = opp.reagents.sumOf { it.ownedQty }
            val totalToBuy = opp.reagents.sumOf { it.toBuyQty }
            val hasAnyOwned = totalOwned > 0
            val hasPresenceOnly = opp.reagents.any { it.isPresenceOnly }
            val hasRowCues = (spend != null && netProceeds != null) ||
                opp.thinSupplyWarning != null ||
                opp.isStale ||
                opp.usesCachedFallbackPrice
            if (hasRowCues) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (spend != null && netProceeds != null) {
                        Text(
                            text = "Buy ${formatGoldCompact(spend)} → Net ${formatGoldCompact(netProceeds)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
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
                val stockSummary = if (hasAnyOwned) {
                    val outlayText = cashOutlay?.let { " · Cash outlay ${formatGoldCompact(it)}" }.orEmpty()
                    val presenceNote = if (hasPresenceOnly) " · +present (qty unknown)" else ""
                    "$totalOwned owned · $totalToBuy to buy$outlayText$presenceNote"
                } else {
                    val outlayText = cashOutlay?.let { " · Cash outlay ${formatGoldCompact(it)}" }.orEmpty()
                    "Present in bank (qty unknown) · $totalToBuy to buy$outlayText"
                }
                Text(
                    text = stockSummary,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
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
            if (opp.marketAvg7dCopper != null || opp.priceHistoryCopper.size >= 2) {
                GoldTrendStrip(
                    marketAvg7dCopper = opp.marketAvg7dCopper,
                    pctVsAvg = opp.pctVsAvg,
                    priceHistoryCopper = opp.priceHistoryCopper,
                    testTag = "craft_trend_${opp.spec.finishedItemId}"
                )
            }
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.example.ui.components.RecipeStatusIcon(status = recipeStatus)
                        DemandBadge(opp.demand)
                        if (opp.crossProfessionNote != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Cross-profession supply",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (opp.crossProfessionNote != null) {
                        Text(
                            text = opp.crossProfessionNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (opp.thinSupplyWarning != null) {
                        Text(
                            text = opp.thinSupplyWarning,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.maruColors.volatilityAmber,
                            modifier = Modifier.testTag("craft_thin_supply_note_${opp.spec.finishedItemId}")
                        )
                    }

                    val unit = opp.finishedUnitBuyoutCopper
                    Text(
                        text = if (unit == null) "No asking price" else
                            "${formatGoldCompact(unit)} each" + when {
                                opp.isStale -> " · ${MakeGoldEngine.formatObservationAge(opp.observedAtEpochMs, nowMs, true)}"
                                opp.usesCachedFallbackPrice -> " · ${opp.cachedFallbackAgeLabel ?: "cached quote"}"
                                else -> " · asking price"
                            },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily())
                    )
                    val vendorMatsCount = opp.reagents.count { it.buySource == "Vendor" }
                    if (vendorMatsCount > 0) {
                        Text(
                            text = "Includes $vendorMatsCount vendor-priced reagent(s) · 5% AH cut applied to net proceeds.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("craft_cost_line_${opp.spec.finishedItemId}")
                        )
                    }
                    if (opp.marketAvg7dCopper == null && opp.priceHistoryCopper.size < 2) {
                        GoldTrendStrip(
                            marketAvg7dCopper = null,
                            pctVsAvg = null,
                            priceHistoryCopper = emptyList(),
                            testTag = "craft_trend_${opp.spec.finishedItemId}"
                        )
                    }
                    opp.spec.cooldownMinutes?.let {
                        Text("One cooldown use · " + (if (it % 60 == 0) "${it / 60}h" else "${it}m") +
                            " · requires a reusable transmutation stone")
                    }
                    Text(opp.priceBasisLabel, style = MaterialTheme.typography.labelSmall)
                    if (opp.depositCautionNote != null) {
                        Text(
                            text = opp.depositCautionNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("craft_deposit_caution_${opp.spec.finishedItemId}")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                    Text(
                        text = "Readiness: ${opp.readinessReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Demand: ${opp.demand.evidenceSummary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Reagents per batch (tap any reagent to inspect):",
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
                        val supplyNote = mat.suppliedByProfession?.let { " · via $it" }.orEmpty()
                        val stockNote = when {
                            mat.ownedQty > 0 -> " · ${mat.ownedQty} owned · ${mat.toBuyQty} to buy"
                            mat.isPresenceOnly -> " · Present (qty unknown) · ${mat.toBuyQty} to buy"
                            hasAnyOwned || hasPresenceOnly -> " · ${mat.toBuyQty} to buy"
                            else -> ""
                        }
                        Text(
                            text = "• ${mat.requiredQty}x ${mat.itemName} @ $priceText · $sourceLabel$supplyNote$stockNote",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isVendor) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isVendor) {
                                MaterialTheme.maruColors.dealGreen
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("craft_reagent_tap_${mat.itemId}")
                                .clickable { onInspectReagent(mat.itemId) }
                                .padding(vertical = 2.dp)
                        )
                    }
                    Text(
                        text = opp.calculationSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${opp.sourceLabel} · ${opp.region.code} ${opp.ruleset.apiName} · ${
                            MakeGoldEngine.formatObservationAge(opp.observedAtEpochMs, nowMs, opp.isStale)
                        }",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                    if (onToggleKnownRecipe != null && !activeCharacterName.isNullOrBlank()) {
                        if (opp.isRecipeConfirmedKnown) {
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
                                TextButton(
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
                        OutlinedButton(
                            onClick = onInspectItem,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("craft_open_sheet_btn_${opp.spec.finishedItemId}")
                        ) {
                            Text("Item sheet")
                        }
                        Button(
                            onClick = onTogglePin,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pin_craft_button_${opp.spec.finishedItemId}")
                        ) {
                            Icon(
                                imageVector = if (isPinned) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPinned) "Saved" else "Save snapshot",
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

@Composable
private fun PinnedPlanCard(
    plan: PinnedGoldPlan,
    nowMs: Long,
    onUnpin: () -> Unit,
    onInspectItem: () -> Unit = {}
) {
    val baseItem = com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = plan.targetItemId,
        fallbackName = plan.title
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspectItem)
            .testTag("pinned_plan_card_${plan.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                    size = 36.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${plan.kind.label}: ${plan.title}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = com.example.ui.components.itemRarityColor(baseItem.rarity)
                    )
                    Text(
                        text = "${plan.characterName} · ${plan.region.code} ${plan.ruleset.apiName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onUnpin,
                    modifier = Modifier.testTag("unpin_plan_${plan.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Remove saved snapshot",
                        tint = MaterialTheme.maruColors.alertRed
                    )
                }
            }
            Text(
                text = plan.summaryLine,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = plan.calculationBreakdown,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val isPlanStale = (plan.observedAtEpochMs ?: 0L).let { it > 0L && (nowMs - it) > 24 * 60 * 60_000L }
            Text(
                text = "${plan.sourceLabel} · ${
                    MakeGoldEngine.formatObservationAge(plan.observedAtEpochMs, nowMs, isStale = isPlanStale)
                } · Available offline",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.mutedText
            )
        }
    }
}

@Composable
private fun ReadinessBadge(readiness: OpportunityReadiness) {
    val (bg, fg) = when (readiness) {
        OpportunityReadiness.READY_NOW ->
            MaterialTheme.maruColors.dealGreenContainer to MaterialTheme.maruColors.dealGreen
        OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL ->
            MaterialTheme.maruColors.volatilityAmberContainer to MaterialTheme.maruColors.volatilityAmber
        OpportunityReadiness.REQUIREMENTS_UNKNOWN ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text = readiness.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DemandBadge(demand: com.example.domain.DemandAssessment) {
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
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text = demand.status.label,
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
                    FilterChip(
                        selected = enabled,
                        onClick = {
                            if (enabled) selectedProfs.remove(prof)
                            else selectedProfs[prof] = 300
                        },
                        label = { Text(prof) },
                        modifier = Modifier.testTag("prof_chip_${prof.lowercase()}")
                    )
                }
            }

            // Skill sliders for enabled professions
            selectedProfs.entries.sortedBy { it.key }.forEach { (prof, skill) ->
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(prof, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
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
