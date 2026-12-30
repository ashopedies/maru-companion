package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ArmoryProfilePreview
import com.example.data.ArmoryReportedStats
import com.example.data.FollowedGuildRecord
import com.example.data.GuildLedger
import com.example.data.SavedArmoryProfileRecord
import com.example.data.parseOfficialForeverArmoryUrl
import com.example.domain.ForeverCharacter
import com.example.domain.DataFreshnessPolicy
import com.example.domain.FreshnessSource
import com.example.domain.GearSlot
import com.example.domain.ImportExportCodec
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatRelativeAge
import com.example.ui.MaruUiState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.ui.components.MaruCard
import com.example.ui.components.MaruFreshnessScanButton
import com.example.ui.components.MaruGuideBanner
import com.example.ui.components.rememberFreshnessClockMs
import com.example.ui.components.SectionHeader
import com.example.ui.components.isGearSlotRecentlyUpdated
import com.example.ui.components.rarityUpgradeGleam
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruColors
import com.example.ui.theme.wowClassBorderAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Re-validates the official Blizzard Armory URL before opening it in the system browser.
 * Opening the browser never marks a character as imported.
 */
fun openOfficialArmoryInBrowser(context: Context, rawUrl: String): Boolean {
    val parsed = parseOfficialForeverArmoryUrl(rawUrl) ?: return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(parsed.canonicalUrl)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

private fun formatArmoryTimestamp(epochMs: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMs))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArmoryScreen(
    uiState: MaruUiState,
    onSelectCharacter: (String) -> Unit,
    onDeleteCharacter: (String) -> Unit,
    onPreviewArmoryUrl: (String) -> Unit,
    onConfirmMarket: (String) -> Unit = {},
    onConfirmSaveArmoryPreview: () -> Unit,
    onSaveArmoryLinkOnly: (String) -> Result<Unit>,
    onDismissArmoryPreview: () -> Unit,
    onRefreshSavedArmory: () -> Unit,
    onImportText: (String) -> Unit,
    onUpdateRegionRulesetFaction: (WowRegion, WowRuleset, WowFaction) -> Unit,
    onOpenSimTab: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onCreateLocalCharacter: (String, WowClass, Int, String) -> Unit = { _, _, _, _ -> },
    onSetMainCharacter: (String) -> Unit = {},
    addAltRequestNonce: Int = 0,
    onConsumeAddAltRequest: () -> Unit = {},
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onInspectReagent: ((Int) -> Unit)? = null,
    onSearchArmoryCharacters: (WowRegion, String) -> Unit = { _, _ -> },
    onClearArmorySearch: () -> Unit = {},
    onSearchArmoryGuilds: (WowRegion, String) -> Unit = { _, _ -> },
    onFollowGuild: (WowRegion, String, String?) -> Unit = { _, _, _ -> },
    onSyncFollowedGuild: (String) -> Unit = {},
    onUnfollowGuild: (String) -> Unit = {},
    onLoadItemPriceHistory: (suspend (Int) -> com.example.domain.ItemPriceHistoryRecord?)? = null
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val reducedMotion = rememberReducedMotion()
    val activeGearHistoryKey = uiState.activeCharacter?.let { com.example.data.CampfireMemory.key(it) }
    val activeGearMemory = activeGearHistoryKey?.let { uiState.campfireMemoriesByKey[it] } ?: uiState.campfireMemory
    val armoryNowMs = remember(uiState.activeCharacter?.id, uiState.sketchbookMemories.size, activeGearMemory?.observed) {
        System.currentTimeMillis()
    }
    var isAddingNewAlt by remember { mutableStateOf(false) }
    var armoryUrlInput by remember(uiState.savedArmoryProfile?.armoryUrl) {
        mutableStateOf(if (isAddingNewAlt) "" else uiState.savedArmoryProfile?.armoryUrl.orEmpty())
    }
    var searchRegion by remember(uiState.region) { mutableStateOf(uiState.region) }
    var searchNameInput by remember { mutableStateOf(uiState.armorySearchQuery) }
    var showLinkEditor by remember(uiState.savedArmoryProfile) {
        mutableStateOf(isAddingNewAlt || uiState.savedArmoryProfile == null)
    }
    var otherImportExpanded by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var localNameInput by remember { mutableStateOf("") }
    var localLevelInput by remember { mutableStateOf("60") }
    var localClass by remember { mutableStateOf(WowClass.SHAMAN) }
    var inspectedEquippedItem by remember(uiState.activeCharacter?.id) {
        mutableStateOf<com.example.domain.EquippedSlotItem?>(null)
    }
    var inspectedEquippedHistory by remember(uiState.activeCharacter?.id) {
        mutableStateOf<com.example.domain.ItemPriceHistoryRecord?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(
        inspectedEquippedItem?.itemId,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.marketHistoryRevision
    ) {
        val eq = inspectedEquippedItem
        inspectedEquippedHistory = if (eq != null && onLoadItemPriceHistory != null) {
            onLoadItemPriceHistory(eq.itemId)
        } else {
            null
        }
    }

    var characterPendingDelete by remember { mutableStateOf<ForeverCharacter?>(null) }
    characterPendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { characterPendingDelete = null },
            title = { Text("Remove ${pending.name}?") },
            text = {
                Text(
                    "This removes the character, its saved Armory profile, its Hearth keepsakes and its " +
                        "Ask Maru chat from this device. Its Sketchbook memories stay."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        characterPendingDelete = null
                        onDeleteCharacter(pending.id)
                    },
                    modifier = Modifier.testTag("delete_char_confirm_btn")
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { characterPendingDelete = null },
                    modifier = Modifier.testTag("delete_char_cancel_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    inspectedEquippedItem?.let { equipped ->
        val activeHeroForSheet = uiState.activeCharacter
        val marketPoolForSheet = activeHeroForSheet?.let {
            "${it.region.code} ${it.ruleset.apiName} · ${it.faction.label}"
        } ?: "${uiState.region.code} ${uiState.ruleset.apiName} · ${uiState.faction.label}"
        val unified = com.example.ui.components.buildUnifiedItemSheetData(
            itemId = equipped.itemId,
            uiState = uiState,
            fallbackName = equipped.name,
            onInspectReagent = { id ->
                inspectedEquippedItem = null
                onInspectReagent?.invoke(id)
            }
        )
        val matchedHistory = inspectedEquippedHistory?.takeIf { it.itemId == equipped.itemId }
        val equippedMarketItem = uiState.marketItems[equipped.itemId]
        val activeHeroKey = activeHeroForSheet?.let { com.example.data.CampfireMemory.key(it) }
        val slotHistory = com.example.data.GearSlotHistoryResolver.resolveForCharacterSlot(
            character = activeHeroForSheet,
            slot = equipped.slot,
            sketchbookMemories = uiState.sketchbookMemories,
            campfireMemory = activeHeroKey?.let { uiState.campfireMemoriesByKey[it] } ?: uiState.campfireMemory,
            marketItems = uiState.marketItems
        )
        val sheetData = com.example.ui.components.buildEquippedItemSheetData(
            equipped = equipped,
            marketPoolLabel = marketPoolForSheet,
            marketItem = equippedMarketItem,
            recipeContext = unified.recipeContext,
            farmContext = unified.farmContext,
            priceHistory = matchedHistory,
            showPriceHistory = matchedHistory != null || equippedMarketItem?.hasObservedQuote == true,
            slotHistory = slotHistory,
            marketSourceId = uiState.marketSourceId
        )
        com.example.ui.components.MaruItemDetailSheet(
            data = sheetData,
            onDismiss = { inspectedEquippedItem = null }
        )
    }

    LaunchedEffect(addAltRequestNonce) {
        if (addAltRequestNonce > 0) {
            isAddingNewAlt = true
            showLinkEditor = true
            armoryUrlInput = ""
            searchNameInput = ""
            onClearArmorySearch()
            listState.animateScrollToItem(0)
            onConsumeAddAltRequest()
        }
    }

    val linkEditorVisible = showLinkEditor || uiState.armoryPreview != null || uiState.armoryPreviewError != null
    val showLinkCardFirst = isAddingNewAlt && linkEditorVisible

    Column(modifier = modifier.fillMaxSize()) {
        if (onBack != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("armory_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Back")
                }
                Text(
                    text = "Armory & Roster",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("armory_lazy_column"),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 76.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        // 1. Maru Armory Guide Header
        if (!showLinkCardFirst) {
            item(key = "armory_guide") {
                MaruGuideBanner(
                    avatarRes = R.drawable.img_maru_anime_armory_1796557524106,
                    title = "Manage characters",
                    badgeText = if (uiState.savedArmoryProfile?.hasImportedSnapshot == true) "LINKED" else "${uiState.characters.size} Saved",
                    message = "Paste your official WoW: Forever Armory link once. Maru remembers it for one-tap mobile refreshes and offline viewing."
                )
            }
        }

        // 2. Saved Official Armory Profile Card (shown immediately, including offline)
        if (!showLinkCardFirst) {
            uiState.savedArmoryProfile?.let { saved ->
                item(key = "saved_armory_profile_card") {
                    val savedGuildKey = saved.guildName?.let { gName ->
                        val reg = saved.cachedCharacter?.region ?: uiState.region
                        GuildLedger.guildKey(reg, GuildLedger.slugify(gName))
                    }
                    val matchingFollowedGuild = savedGuildKey?.let { key ->
                        uiState.followedGuilds.firstOrNull { it.guildKey == key }
                    }
                    SavedArmoryCard(
                        saved = saved,
                        isRefreshing = uiState.isRefreshingSavedArmory,
                        refreshError = uiState.armoryRefreshError,
                        persistedFreshness = (saved.characterId ?: saved.cachedCharacter?.id)?.let {
                            uiState.sourceFreshness[DataFreshnessPolicy.armoryScopeKey(it)]
                        },
                        onRefresh = onRefreshSavedArmory,
                        onOpenOnBlizzard = { openOfficialArmoryInBrowser(context, saved.armoryUrl) },
                        onToggleLinkEditor = {
                            isAddingNewAlt = false
                            val opening = !showLinkEditor
                            showLinkEditor = opening
                            if (opening) armoryUrlInput = saved.armoryUrl
                        },
                        isLinkEditorOpen = showLinkEditor,
                        followedGuild = matchingFollowedGuild,
                        isSyncingGuild = savedGuildKey != null && uiState.syncingGuildKey == savedGuildKey,
                        onFollowOrSyncCharacterGuild = saved.guildName?.let { gName ->
                            {
                                val reg = saved.cachedCharacter?.region ?: uiState.region
                                onFollowGuild(reg, GuildLedger.slugify(gName), gName)
                            }
                        }
                    )
                }
            }
        }

        // 3. First-Use / Add-Alt / Link-Change Official Armory Input -> Preview -> Save Flow
        if (linkEditorVisible) {
            item(key = "official_armory_link_flow") {
                MaruCard(
                    accentBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    modifier = Modifier.testTag("armory_link_input_card")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                SectionHeader(
                                    title = when {
                                        isAddingNewAlt -> "Add / Import Alt Character"
                                        uiState.savedArmoryProfile == null -> "Find Character on Official Armory"
                                        else -> "Search or Link Official Armory"
                                    },
                                    subtitle = if (isAddingNewAlt) {
                                        "Search by region & name, paste an Armory link, or add an offline alt"
                                    } else {
                                        "Search by region & name, or paste an official Armory link"
                                    }
                                )
                            }
                            if (isAddingNewAlt && uiState.savedArmoryProfile != null) {
                                TextButton(
                                    onClick = {
                                        isAddingNewAlt = false
                                        showLinkEditor = false
                                        onDismissArmoryPreview()
                                    },
                                    modifier = Modifier.testTag("armory_add_alt_cancel_button")
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }

                        // Region + Name Official Armory Search
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WowRegion.entries.forEach { reg ->
                                FilterChip(
                                    selected = searchRegion == reg,
                                    onClick = { searchRegion = reg },
                                    label = { Text(reg.code) },
                                    modifier = Modifier.testTag("armory_search_region_${reg.code.lowercase()}")
                                )
                            }
                            Text(
                                text = "Forever Armory Search",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = searchNameInput,
                                onValueChange = { searchNameInput = it },
                                placeholder = { Text("Character name (e.g. Kaelen)") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("armory_search_name_input")
                            )
                            Button(
                                onClick = { onSearchArmoryCharacters(searchRegion, searchNameInput) },
                                enabled = searchNameInput.trim().length >= 2 && !uiState.isSearchingArmoryCharacters,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("armory_search_button")
                            ) {
                                if (uiState.isSearchingArmoryCharacters) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text("Search")
                                }
                            }
                        }

                        uiState.armorySearchError?.let { searchErr ->
                            Text(
                                text = searchErr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("armory_search_error")
                            )
                        }

                        if (uiState.armorySearchHasRun && uiState.armorySearchError == null) {
                            if (uiState.armorySearchResults.isEmpty()) {
                                Text(
                                    text = "No ${uiState.armorySearchRegion.code} characters matched \"${uiState.armorySearchQuery}\".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("armory_search_empty")
                                )
                            } else {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.testTag("armory_search_results_list")
                                ) {
                                    Text(
                                        text = if (uiState.armorySearchResults.size > 1) {
                                            "${uiState.armorySearchResults.size} matches in ${uiState.armorySearchRegion.code} — pick the exact character to preview"
                                        } else {
                                            "1 match in ${uiState.armorySearchRegion.code} — tap to preview"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    uiState.armorySearchResults.take(8).forEach { candidate ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                            border = BorderStroke(
                                                1.dp,
                                                (candidate.wowClass?.color ?: MaterialTheme.maruColors.cardBorder).copy(alpha = 0.55f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    armoryUrlInput = candidate.armoryUrl
                                                    onPreviewArmoryUrl(candidate.armoryUrl)
                                                }
                                                .testTag("armory_search_result_${candidate.slug}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = candidate.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = candidate.wowClass?.color ?: MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    val meta = buildList {
                                                        candidate.level?.let { add("Lv $it") }
                                                        candidate.wowClass?.let { add(it.displayName) }
                                                        candidate.ruleset?.let { add(it.apiName) }
                                                        add(candidate.region.code)
                                                    }.joinToString(" · ")
                                                    Text(
                                                        text = meta,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Text(
                                                    text = "Preview",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        Text(
                            text = "Or paste an official Armory link directly",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = armoryUrlInput,
                            onValueChange = { armoryUrlInput = it },
                            placeholder = {
                                Text("https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/…")
                            },
                            leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("armory_url_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.getText()?.text?.trim()?.takeIf { it.isNotBlank() }?.let {
                                        armoryUrlInput = it
                                    }
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("armory_paste_button")
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Paste")
                            }
                            Button(
                                onClick = { onPreviewArmoryUrl(armoryUrlInput) },
                                enabled = armoryUrlInput.isNotBlank() && !uiState.isPreviewingArmoryUrl,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("armory_preview_button")
                            ) {
                                if (uiState.isPreviewingArmoryUrl) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Reading Armory…")
                                } else {
                                    Text("Preview Character")
                                }
                            }
                        }

                        // Preview Card (only retrieved fields; user confirms before saving)
                        uiState.armoryPreview?.let { preview ->
                            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                            ArmoryPreviewConfirmationBlock(
                                preview = preview,
                                onConfirmSave = {
                                    onConfirmSaveArmoryPreview()
                                    isAddingNewAlt = false
                                    showLinkEditor = false
                                },
                                onCancel = onDismissArmoryPreview
                            )
                        }

                        // Honest Import Failure Card (never claims import succeeded; never substitutes sample data)
                        uiState.armoryPreviewError?.let { errMsg ->
                            if (errMsg.startsWith("Choose the ruleset and faction")) {
                                uiState.armoryPreviewErrorUrl?.let { url ->
                                    TextButton(onClick = { onConfirmMarket(url) }) {
                                        Text("Confirm ${uiState.ruleset.apiName} · ${uiState.faction.label}")
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("armory_preview_error_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Automatic import did not complete",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = errMsg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    uiState.armoryPreviewErrorUrl?.let { validUrl ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = { openOfficialArmoryInBrowser(context, validUrl) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("armory_error_open_blizzard_button")
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.OpenInNew,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Open on Blizzard")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    onSaveArmoryLinkOnly(validUrl)
                                                    isAddingNewAlt = false
                                                    showLinkEditor = false
                                                },
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("armory_save_link_only_button")
                                            ) {
                                                Text("Save link only")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isAddingNewAlt) {
                            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                            Text(
                                text = "Or create offline alt",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = localNameInput,
                                    onValueChange = { localNameInput = it },
                                    label = { Text("Alt name") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("add_alt_offline_name_input")
                                )
                                OutlinedTextField(
                                    value = localLevelInput,
                                    onValueChange = { raw -> localLevelInput = raw.filter { it.isDigit() }.take(2) },
                                    label = { Text("Lv") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .width(76.dp)
                                        .testTag("add_alt_offline_level_input")
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(WowClass.entries) { cls ->
                                    FilterChip(
                                        selected = localClass == cls,
                                        onClick = { localClass = cls },
                                        label = { Text(cls.displayName) },
                                        modifier = Modifier.testTag("add_alt_class_${cls.name.lowercase()}")
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val lv = localLevelInput.toIntOrNull()?.coerceIn(1, 60) ?: 60
                                    onCreateLocalCharacter(localNameInput, localClass, lv, localClass.specs.first())
                                    localNameInput = ""
                                    isAddingNewAlt = false
                                    showLinkEditor = false
                                },
                                enabled = localNameInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("add_alt_offline_create_button")
                            ) {
                                Text("Save Offline Alt")
                            }
                        }
                    }
                }
            }
        }

        if (showLinkCardFirst) {
            uiState.savedArmoryProfile?.let { saved ->
                item(key = "saved_armory_profile_card") {
                    val savedGuildKey = saved.guildName?.let { gName ->
                        val reg = saved.cachedCharacter?.region ?: uiState.region
                        GuildLedger.guildKey(reg, GuildLedger.slugify(gName))
                    }
                    val matchingFollowedGuild = savedGuildKey?.let { key ->
                        uiState.followedGuilds.firstOrNull { it.guildKey == key }
                    }
                    SavedArmoryCard(
                        saved = saved,
                        isRefreshing = uiState.isRefreshingSavedArmory,
                        refreshError = uiState.armoryRefreshError,
                        persistedFreshness = (saved.characterId ?: saved.cachedCharacter?.id)?.let {
                            uiState.sourceFreshness[DataFreshnessPolicy.armoryScopeKey(it)]
                        },
                        onRefresh = onRefreshSavedArmory,
                        onOpenOnBlizzard = { openOfficialArmoryInBrowser(context, saved.armoryUrl) },
                        onToggleLinkEditor = {
                            isAddingNewAlt = false
                            val opening = !showLinkEditor
                            showLinkEditor = opening
                            if (opening) armoryUrlInput = saved.armoryUrl
                        },
                        isLinkEditorOpen = showLinkEditor,
                        followedGuild = matchingFollowedGuild,
                        isSyncingGuild = savedGuildKey != null && uiState.syncingGuildKey == savedGuildKey,
                        onFollowOrSyncCharacterGuild = saved.guildName?.let { gName ->
                            {
                                val reg = saved.cachedCharacter?.region ?: uiState.region
                                onFollowGuild(reg, GuildLedger.slugify(gName), gName)
                            }
                        }
                    )
                }
            }
        }

        // 4. Saved Roster (when user has 1+ characters)
        if (uiState.characters.isNotEmpty()) {
            item(key = "cloud_roster_card") {
                MaruCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "Saved Roster",
                            subtitle = "Main sits on the left · tap ☆ to make any alt your main"
                        )
                        val resolvedMainId = uiState.mainCharacterId ?: uiState.characters.firstOrNull()?.id
                        uiState.characters.forEachIndexed { idx, char ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                            val isSelected = char.id == uiState.activeCharacter?.id
                            val isMain = char.id == resolvedMainId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .clickable { onSelectCharacter(char.id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("roster_char_${char.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    com.example.ui.components.WowIconBadge(
                                        iconName = com.example.domain.WowIconResolver.classIconName(char.wowClass),
                                        size = 28.dp,
                                        cornerRadius = 7.dp,
                                        borderColor = char.wowClass.color.copy(alpha = 0.85f),
                                        borderWidth = 1.25.dp,
                                        backgroundColor = char.wowClass.color.copy(alpha = 0.16f),
                                        contentDescription = null,
                                        iconTestTag = "roster_class_icon_${char.id}",
                                        fallback = {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(char.wowClass.color)
                                            )
                                        }
                                    )
                                    Column {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "${char.name} · Lv ${char.level}",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = wowClassBorderAccent(char.wowClass, MaterialTheme.colorScheme.surface.luminance() <= 0.5f)
                                            )
                                            if (isMain) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.testTag("roster_main_badge_${char.id}")
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Star,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "Main",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        val ilvlLabel = if (char.averageItemLevel > 0) {
                                            "iLvl ${char.averageItemLevel}"
                                        } else {
                                            "iLvl unknown"
                                        }
                                        val savedAge = if (char.updatedAtEpochMs > 0L) {
                                            " · Saved ${formatRelativeAge(char.updatedAtEpochMs)}"
                                        } else ""
                                        Text(
                                            text = "${char.spec} ${char.wowClass.displayName} · $ilvlLabel · ${char.sourceType.label}$savedAge",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isMain) {
                                        IconButton(
                                            onClick = { onSetMainCharacter(char.id) },
                                            modifier = Modifier.testTag("set_main_char_${char.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.StarBorder,
                                                contentDescription = "Make ${char.name} my main character",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { characterPendingDelete = char },
                                        modifier = Modifier.testTag("delete_char_${char.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Remove ${char.name}",
                                            tint = MaterialTheme.maruColors.mutedText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Active Character Gear Inspection Sheet
        uiState.activeCharacter?.let { activeChar ->
            item(key = "active_character_sheet") {
                MaruCard(accentBorder = activeChar.wowClass.color.copy(alpha = 0.55f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AnimatedContent(
                                targetState = "${activeChar.id}|${activeChar.spec}",
                                transitionSpec = {
                                    if (reducedMotion) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        fadeIn(tween(240)) togetherWith fadeOut(tween(180))
                                    }
                                },
                                label = "armory_character_spec_crossfade",
                                modifier = Modifier.weight(1f)
                            ) { _ ->
                                val portraitAccent = activeChar.wowClass.color
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (!activeChar.renderUrl.isNullOrBlank()) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(58.dp)
                                                .testTag("armory_portrait_class_aura")
                                        ) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                drawCircle(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(
                                                            portraitAccent.copy(alpha = 0.34f),
                                                            portraitAccent.copy(alpha = 0.12f),
                                                            Color.Transparent
                                                        ),
                                                        center = center,
                                                        radius = size.minDimension * 0.52f
                                                    )
                                                )
                                            }
                                            AsyncImage(
                                                model = activeChar.renderUrl,
                                                contentDescription = "${activeChar.name} character portrait",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(CircleShape)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = activeChar.name,
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = wowClassBorderAccent(activeChar.wowClass, MaterialTheme.colorScheme.surface.luminance() <= 0.5f)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val specOrClassIcon = com.example.domain.WowIconResolver.specIconName(activeChar.wowClass, activeChar.spec)
                                                ?: com.example.domain.WowIconResolver.classIconName(activeChar.wowClass)
                                            com.example.ui.components.WowIconBadge(
                                                iconName = specOrClassIcon,
                                                size = 20.dp,
                                                cornerRadius = 5.dp,
                                                borderColor = activeChar.wowClass.color.copy(alpha = 0.8f),
                                                backgroundColor = activeChar.wowClass.color.copy(alpha = 0.14f),
                                                contentDescription = null,
                                                iconTestTag = "armory_active_spec_icon",
                                                fallback = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(activeChar.wowClass.color)
                                                    )
                                                }
                                            )
                                            Text(
                                                text = "Lv ${activeChar.level} ${activeChar.spec} ${activeChar.wowClass.displayName} · ${activeChar.faction.label} · ${activeChar.region.code} ${activeChar.ruleset.apiName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            Button(
                                onClick = onOpenSimTab,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("armory_open_in_sim_button")
                            ) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gear")
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

                        val bySlot = activeChar.equippedItems.associateBy { it.slot }
                        val marketPoolLabel = "${activeChar.region.code} ${activeChar.ruleset.apiName} · ${activeChar.faction.label}"
                        GearSlot.entries.forEach { slot ->
                            val equipped = bySlot[slot]
                            val slotHistory = remember(
                                activeChar.id,
                                slot,
                                uiState.sketchbookMemories,
                                activeGearMemory
                            ) {
                                com.example.data.GearSlotHistoryResolver.resolveForCharacterSlot(
                                    character = activeChar,
                                    slot = slot,
                                    sketchbookMemories = uiState.sketchbookMemories,
                                    campfireMemory = activeGearMemory,
                                    marketItems = uiState.marketItems
                                )
                            }
                            val isRecentSlotUpdate = isGearSlotRecentlyUpdated(slotHistory, armoryNowMs)
                            val slotRarityColor = equipped?.let { com.example.ui.components.itemRarityColor(it.rarity) }
                                ?: MaterialTheme.colorScheme.primary
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .rarityUpgradeGleam(
                                        rarityColor = slotRarityColor,
                                        isRecent = isRecentSlotUpdate,
                                        triggerKey = "${activeChar.id}|${slot.name}|${equipped?.itemId}",
                                        reducedMotion = reducedMotion,
                                        cornerRadius = 10.dp
                                    )
                                    .then(
                                        if (equipped != null) {
                                            Modifier
                                                .clickable(onClickLabel = "Inspect ${equipped.name}") {
                                                    inspectedEquippedHistory = null
                                                    inspectedEquippedItem = equipped
                                                }
                                                .testTag("armory_gear_slot_${slot.name.lowercase()}")
                                        } else Modifier
                                    )
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val resolvedEquippedName = equipped?.let {
                                    com.example.domain.ItemDisplayResolver.displayName(it, uiState.marketItems)
                                }
                                if (equipped != null) {
                                    com.example.ui.components.HearthItemIcon(
                                        slot = slot,
                                        rarity = equipped.rarity,
                                        itemName = resolvedEquippedName ?: equipped.name,
                                        size = 34.dp,
                                        itemId = equipped.itemId.takeIf { it > 0 },
                                        iconName = equipped.iconName
                                    )
                                } else {
                                    Text(
                                        text = slot.shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.maruColors.mutedText,
                                        modifier = Modifier.width(34.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = resolvedEquippedName ?: "Empty / not equipped",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = equipped?.let { com.example.ui.components.itemRarityColor(it.rarity) }
                                            ?: MaterialTheme.maruColors.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val slotAndEnchant = buildList {
                                        add(slot.label)
                                        if (equipped != null) add(com.example.ui.components.itemRarityLabel(equipped.rarity))
                                    }.joinToString(" · ")
                                    Text(
                                        text = slotAndEnchant,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                    if (equipped != null && slot.enchantable) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            val hasEnch = !equipped.enchantName.isNullOrBlank()
                                            Icon(
                                                imageVector = if (hasEnch) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                                                contentDescription = null,
                                                tint = if (hasEnch) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.volatilityAmber,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = equipped.enchantName ?: "No enchant reported",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (hasEnch) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.volatilityAmber
                                            )
                                        }
                                    }
                                }
                                if (equipped != null) {
                                    val rightTag = when {
                                        equipped.itemLevel > 0 -> "i${equipped.itemLevel}"
                                        equipped.itemId > 0 -> "#${equipped.itemId}"
                                        else -> "Unknown"
                                    }
                                    Text(
                                        text = rightTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Collapsible "Other import options" (/simc & WoWSims kept as optional alternatives)
        item(key = "other_import_options_card") {
            MaruCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { otherImportExpanded = !otherImportExpanded }
                            .padding(vertical = 4.dp)
                            .testTag("other_import_options_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Other import options",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Create offline character, or paste /simc / WoWSims",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (otherImportExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (otherImportExpanded) "Collapse other import options" else "Expand other import options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (otherImportExpanded) {
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        Text(
                            text = "Create character locally (works offline)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = localNameInput,
                                onValueChange = { localNameInput = it },
                                label = { Text("Name") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("offline_char_name_input")
                            )
                            OutlinedTextField(
                                value = localLevelInput,
                                onValueChange = { raw -> localLevelInput = raw.filter { it.isDigit() }.take(2) },
                                label = { Text("Lv") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .width(76.dp)
                                    .testTag("offline_char_level_input")
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(WowClass.entries) { cls ->
                                FilterChip(
                                    selected = localClass == cls,
                                    onClick = { localClass = cls },
                                    label = { Text(cls.displayName) },
                                    modifier = Modifier.testTag("offline_char_class_${cls.name.lowercase()}")
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val lv = localLevelInput.toIntOrNull()?.coerceIn(1, 60) ?: 60
                                onCreateLocalCharacter(localNameInput, localClass, lv, localClass.specs.first())
                                localNameInput = ""
                            },
                            enabled = localNameInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("offline_char_create_button")
                        ) {
                            Text("Save Local Character")
                        }

                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it },
                            placeholder = { Text("Paste /simc output or WoWSims JSON here…") },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("simc_import_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onImportText(importText)
                                    importText = ""
                                },
                                enabled = importText.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_character_button")
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import Locally")
                            }
                            OutlinedButton(
                                onClick = { onImportText(ImportExportCodec.sampleSimcPreset()) },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("load_sample_hero_button")
                            ) {
                                Text("Try Sample")
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedArmoryCard(
    saved: SavedArmoryProfileRecord,
    isRefreshing: Boolean,
    refreshError: String?,
    onRefresh: () -> Unit,
    onOpenOnBlizzard: () -> Unit,
    onToggleLinkEditor: () -> Unit,
    isLinkEditorOpen: Boolean,
    followedGuild: FollowedGuildRecord? = null,
    isSyncingGuild: Boolean = false,
    onFollowOrSyncCharacterGuild: (() -> Unit)? = null,
    persistedFreshness: com.example.domain.PersistedSourceFreshness? = null
) {
    val ch = saved.cachedCharacter
    MaruCard(
        accentBorder = (ch?.wowClass?.color ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.6f),
        modifier = Modifier.testTag("saved_armory_profile_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (!ch?.renderUrl.isNullOrBlank()) {
                        val savedAccent = ch.wowClass.color
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            savedAccent.copy(alpha = 0.30f),
                                            savedAccent.copy(alpha = 0.10f),
                                            Color.Transparent
                                        ),
                                        center = center,
                                        radius = size.minDimension * 0.52f
                                    )
                                )
                            }
                            AsyncImage(
                                model = ch.renderUrl,
                                contentDescription = "${ch.name} Armory portrait",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                    Column {
                        if (ch != null) {
                            Text(
                                text = ch.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = wowClassBorderAccent(ch.wowClass, MaterialTheme.colorScheme.surface.luminance() <= 0.5f),
                                fontWeight = FontWeight.Bold
                            )
                            val classDisplay = saved.localizedClassName?.takeIf {
                                !it.equals(ch.wowClass.displayName, ignoreCase = true)
                            }?.let { "$it (${ch.wowClass.displayName})" } ?: ch.wowClass.displayName
                            val subParts = buildList {
                                add("Lv ${ch.level}")
                                saved.raceName?.let { add(it) }
                                add(classDisplay)
                                add("${ch.region.code} ${ch.ruleset.apiName}")
                            }
                            Text(
                                text = subParts.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val metaParts = buildList {
                                saved.guildName?.let { add("<$it>") }
                                ch.talentsSummary?.let { add(it) }
                            }
                            ArmoryTalentDetails(saved.talentTrees)
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        } else {
                            Text(
                                text = "Saved Official Armory Link",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Link saved — no profile imported yet. Tap Refresh or Open on Blizzard.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.maruColors.volatilityAmber
                            )
                        }
                    }
                }
            }

            // Last successful update timestamp + relative age (visible offline too)
            saved.lastSuccessfulImportMs?.let { updatedMs ->
                Text(
                    text = buildString {
                        append("Last refreshed: ${formatArmoryTimestamp(updatedMs)} (${formatRelativeAge(updatedMs)})")
                        saved.blizzardLastUpdatedIso?.let { append(" · Blizzard snapshot $it") }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("armory_last_updated_text")
                )
            }

            // Primary action buttons side by side: Freshness-aware Refresh + Open on Blizzard
            val armoryClockNowMs = rememberFreshnessClockMs()
            val armoryObservedMs = maxOf(
                saved.lastSuccessfulImportMs ?: 0L,
                persistedFreshness?.dataObservedAtMs ?: 0L
            ).takeIf { it > 0L }
            val armorySyncedMs = maxOf(
                persistedFreshness?.lastSyncedAtMs ?: 0L,
                armoryObservedMs ?: 0L
            ).takeIf { it > 0L }
            val armoryEval = DataFreshnessPolicy.evaluate(
                source = FreshnessSource.CHARACTER_ARMORY,
                nowMs = armoryClockNowMs,
                lastSyncedAtMs = armorySyncedMs,
                dataObservedAtMs = armoryObservedMs,
                isScanning = isRefreshing,
                lastAttemptFailed = !refreshError.isNullOrBlank()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaruFreshnessScanButton(
                    evaluation = armoryEval,
                    showSecondaryInline = armoryEval.isFailed,
                    onClick = onRefresh,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("armory_refresh_button")
                )
                OutlinedButton(
                    onClick = onOpenOnBlizzard,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("armory_open_blizzard_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open on Blizzard", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // One-tap Follow / Sync Character's Guild
            if (!saved.guildName.isNullOrBlank() && onFollowOrSyncCharacterGuild != null) {
                OutlinedButton(
                    onClick = onFollowOrSyncCharacterGuild,
                    enabled = !isSyncingGuild,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("armory_follow_character_guild_button")
                ) {
                    if (isSyncingGuild) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Syncing <${saved.guildName}>…")
                    } else if (followedGuild != null && followedGuild.hasBaseline) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Following <${saved.guildName}> · ${followedGuild.latest?.memberCount ?: 0} members · Sync",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Follow <${saved.guildName}> & Set Baseline",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Failed refresh banner (preserves previous snapshot & original timestamp!)
            if (!refreshError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.maruColors.volatilityAmberContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("armory_refresh_error_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (saved.hasImportedSnapshot) {
                                "Refresh failed — keeping your previous saved profile"
                            } else {
                                "Refresh failed"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.maruColors.volatilityAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = refreshError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Retrieved stats & professions (only fields actually exposed)
            if (ch != null) {
                val statPills = buildReportedStatPills(saved.reportedStats)
                if (statPills.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        statPills.forEach { label ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (saved.professions.isNotEmpty()) {
                    Text(
                        text = "Professions: " + saved.professions.joinToString(" · ") {
                            "${it.name} ${it.skillPoints}/${it.maxSkillPoints}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (saved.missingFields.isNotEmpty()) {
                    Text(
                        text = "Unknown / not exposed: ${saved.missingFields.joinToString(" · ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = saved.armoryUrl.removePrefix("https://"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onToggleLinkEditor,
                    modifier = Modifier.testTag("armory_change_link_button")
                ) {
                    Text(if (isLinkEditorOpen) "Hide link editor" else "Change link")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArmoryPreviewConfirmationBlock(
    preview: ArmoryProfilePreview,
    onConfirmSave: () -> Unit,
    onCancel: () -> Unit
) {
    val ch = preview.character
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, ch.wowClass.color.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("armory_preview_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Armory Preview — Confirm to Save",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${ch.name} · Lv ${ch.level} ${preview.localizedClassName ?: ch.wowClass.displayName}",
                style = MaterialTheme.typography.titleMedium,
                color = wowClassBorderAccent(ch.wowClass, MaterialTheme.colorScheme.surface.luminance() <= 0.5f),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = buildList {
                    preview.raceName?.let { add(it) }
                    add(ch.faction.label)
                    add("${ch.region.code} ${ch.ruleset.apiName}")
                    preview.guildName?.let { add("<$it>") }
                    ch.talentsSummary?.let { add(it) }
                }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            ArmoryTalentDetails(preview.talentTrees)
            val statPills = buildReportedStatPills(preview.reportedStats)
            if (statPills.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    statPills.take(8).forEach { label ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = "Equipped items retrieved: ${ch.equippedItems.size} combat slots (with item IDs)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (preview.professions.isNotEmpty()) {
                Text(
                    text = "Professions: " + preview.professions.joinToString(" · ") {
                        "${it.name} ${it.skillPoints}/${it.maxSkillPoints}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (preview.missingFields.isNotEmpty()) {
                Text(
                    text = "Left unknown: ${preview.missingFields.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConfirmSave,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("armory_confirm_save_button")
                ) {
                    Text("Save Character")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("armory_cancel_preview_button")
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

private fun buildReportedStatPills(s: ArmoryReportedStats): List<String> = buildList {
    s.health?.let { add("HP $it") }
    s.mana?.let { add("Mana $it") }
    s.strength?.let { add("Str $it") }
    s.agility?.let { add("Agi $it") }
    s.intellect?.let { add("Int $it") }
    s.stamina?.let { add("Sta $it") }
    s.spirit?.let { add("Spi $it") }
    s.attackPower?.let { add("AP $it") }
    s.spellPower?.let { add("SP $it") }
    s.healingPower?.let { add("Heal $it") }
    s.critPct?.let { add("Crit ${"%.1f".format(it)}%") }
    s.hitPct?.let { add("Hit ${"%.1f".format(it)}%") }
    s.armor?.let { add("Armor $it") }
}

@Composable
internal fun MarketPoolControls(uiState: MaruUiState, onUpdateRegionRulesetFaction: (WowRegion, WowRuleset, WowFaction) -> Unit) {
            MaruCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Forever Pool Settings",
                        subtitle = "Realmless regional mega-server & AH ruleset"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WowRegion.entries.forEach { reg ->
                            FilterChip(
                                selected = uiState.region == reg,
                                onClick = { onUpdateRegionRulesetFaction(reg, uiState.ruleset, uiState.faction) },
                                label = { Text("${reg.code} (${reg.label})") },
                                modifier = Modifier.testTag("region_chip_${reg.code}")
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WowRuleset.entries) { rs ->
                            FilterChip(
                                selected = uiState.ruleset == rs,
                                onClick = { onUpdateRegionRulesetFaction(uiState.region, rs, uiState.faction) },
                                label = { Text(rs.apiName) },
                                modifier = Modifier.testTag("ruleset_chip_${rs.name}")
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WowFaction.entries.forEach { fac ->
                            FilterChip(
                                selected = uiState.faction == fac,
                                onClick = { onUpdateRegionRulesetFaction(uiState.region, uiState.ruleset, fac) },
                                label = { Text(fac.label) },
                                modifier = Modifier.testTag("faction_chip_${fac.name}")
                            )
                        }
                    }
                }
            }
}

@Composable
private fun ArmoryTalentDetails(trees: List<com.example.data.ArmoryTalentTree>) {
    if (trees.isEmpty()) return
    val open = androidx.compose.runtime.remember(trees) { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.TextButton(onClick = { open.value = !open.value }) {
        Text(if (open.value) "Hide talent ranks" else "View talent ranks")
    }
    if (open.value) trees.forEach { tree ->
        Text("${tree.name} · ${tree.spent} points", style = MaterialTheme.typography.titleSmall)
        tree.talents.forEach { Text("${it.name} · Rank ${it.rank}", style = MaterialTheme.typography.bodySmall) }
    }
}
