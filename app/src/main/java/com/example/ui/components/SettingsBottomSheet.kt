package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhonelinkSetup
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import android.content.Intent
import android.net.Uri
import com.example.advisor.AdvisorModelConfig
import com.example.advisor.AskMaruDailyLimitOption
import com.example.advisor.AskMaruUiState
import com.example.data.GuildCharacterPairing
import com.example.data.ResolvedGuildMember
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ArmoryGuildSearchCandidate
import com.example.data.AttuneDefinitionPackage
import com.example.data.CloudBackupMetadata
import com.example.data.FollowedGuildRecord
import com.example.data.GuildLedger
import com.example.data.LinkedLuaFile
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.MaruFontChoice
import com.example.domain.PoiseWeightPackage
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatRelativeAge
import com.example.ui.AttuneImportState
import com.example.ui.PoiseImportState
import com.example.ui.SignInActionResult
import com.example.ui.SignInFailureUi
import com.example.ui.performInteractiveGoogleSignIn
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruSwitchColors
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruTypography
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBottomSheet(
    appearance: AppearanceSettings,
    activeClass: WowClass?,
    activeCharacterName: String?,
    onSetUseClassColor: (Boolean) -> Unit,
    onSetMatchMaruLook: (Boolean) -> Unit,
    onSetDarkTheme: (Boolean) -> Unit,
    onSetShowResetTimers: (Boolean) -> Unit = {},
    onSetAppFontChoice: (MaruFontChoice) -> Unit = {},
    onDismiss: () -> Unit,
    enchantReminders: Boolean = true,
    onEnchantReminders: (Boolean) -> Unit = {},
    ignoreRareTrinketsRingsRelicsForUpgradePrompts: Boolean = true,
    onIgnoreRareTrinketsRingsRelicsForUpgradePrompts: (Boolean) -> Unit = {},
    professionNames: List<String> = emptyList(),
    levelingSelection: Set<String>? = null,
    onLevelingProfession: (String, Boolean) -> Unit = { _, _ -> },
    activePlayIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
    onSetPlayIntent: (CharacterPlayIntent) -> Unit = {},
    characters: List<ForeverCharacter> = emptyList(),
    mainCharacterId: String? = null,
    onSetMainCharacter: (String) -> Unit = {},
    region: WowRegion = WowRegion.EU,
    ruleset: WowRuleset = WowRuleset.Normal,
    faction: WowFaction = WowFaction.HORDE,
    onUpdateRegionRulesetFaction: (WowRegion, WowRuleset, WowFaction) -> Unit = { _, _, _ -> },
    signedInGoogleUid: String? = null,
    cloudBackupMetadata: CloudBackupMetadata = CloudBackupMetadata(),
    isCloudBackupBusy: Boolean = false,
    cloudBackupStatus: String? = null,
    cloudBackupError: String? = null,
    onGoogleSignedInForBackup: (String) -> Unit = {},
    onBackUpNow: () -> Unit = {},
    onRestoreFromGoogle: () -> Unit = {},
    onDisconnectGoogleBackup: () -> Unit = {},
    signInForBackupAction: (suspend () -> SignInActionResult)? = null,
    isPhoneTransferBusy: Boolean = false,
    phoneTransferStatus: String? = null,
    phoneTransferError: String? = null,
    onExportTransferFile: () -> Unit = {},
    onImportTransferFile: () -> Unit = {},
    followedGuilds: List<FollowedGuildRecord> = emptyList(),
    activeGuildKey: String? = null,
    onSelectGuild: (String?) -> Unit = {},
    onSearchGuilds: ((WowRegion, String) -> Unit)? = null,
    onFollowGuild: ((WowRegion, String, String?) -> Unit)? = null,
    onUnfollowGuild: ((String) -> Unit)? = null,
    guildSearchResults: List<ArmoryGuildSearchCandidate> = emptyList(),
    isSearchingGuilds: Boolean = false,
    guildSearchError: String? = null,
    guildSearchHasRun: Boolean = false,
    syncingGuildKey: String? = null,
    linkedLuaFiles: List<LinkedLuaFile> = emptyList(),
    linkedLuaSourceModifiedMsByUri: Map<String, Long> = emptyMap(),
    unresolvedLuaRelinkHints: List<com.example.data.LinkedLuaRelinkHint> = emptyList(),
    isSyncingLinkedLuaFiles: Boolean = false,
    linkedLuaSyncSummary: String? = null,
    onPickLinkedLuaFiles: (() -> Unit)? = null,
    onSyncAllLinkedLuaFiles: (() -> Unit)? = null,
    onRemoveLinkedLuaFile: ((String) -> Unit)? = null,
    activeCharacterId: String? = null,
    activePairing: GuildCharacterPairing? = null,
    pairedMember: ResolvedGuildMember? = null,
    partnerCandidates: List<ResolvedGuildMember> = emptyList(),
    onSetGuildPairing: ((guildKey: String, activeCharacterId: String, partnerSlug: String?, nextPlayNote: String) -> Unit)? = null,
    poisePackage: PoiseWeightPackage? = null,
    activePoiseSelection: CharacterPoiseSelection = CharacterPoiseSelection(),
    poiseImportState: PoiseImportState = PoiseImportState.Idle,
    poiseImportStatus: String? = null,
    poiseImportError: String? = null,
    isImportingPoiseZip: Boolean = false,
    onImportPoiseZip: (() -> Unit)? = null,
    onSetUsePoiseWeights: ((Boolean) -> Unit)? = null,
    onSetPoiseScaleKey: ((String?) -> Unit)? = null,
    onClearPoiseImportError: (() -> Unit)? = null,
    onClearPoiseImportStatus: (() -> Unit)? = null,
    attunePackage: AttuneDefinitionPackage? = null,
    attuneImportState: AttuneImportState = AttuneImportState.Idle,
    attuneImportStatus: String? = null,
    attuneImportError: String? = null,
    isImportingAttuneZip: Boolean = false,
    onImportAttuneZip: (() -> Unit)? = null,
    onClearAttuneImportError: (() -> Unit)? = null,
    onClearAttuneImportStatus: (() -> Unit)? = null,
    skippedAttuneChainIds: Set<String> = emptySet(),
    onRestoreSkippedAttuneChains: (() -> Unit)? = null,
    askMaruState: AskMaruUiState = AskMaruUiState(),
    onSetAskMaruEnabled: ((Boolean) -> Unit)? = null,
    onSaveAskMaruApiKey: ((String) -> Result<Unit>)? = null,
    onRemoveAskMaruApiKey: (() -> Unit)? = null,
    onSetAskMaruModel: ((String) -> Unit)? = null,
    onSetAskMaruDailyLimit: ((Int) -> Unit)? = null,
    onSetAskMaruIncludeMemory: ((Boolean) -> Unit)? = null,
    onTestAskMaruConnection: (() -> Unit)? = null,
    onClearAllAskMaruConversations: (() -> Unit)? = null,
    onConsumeOpenAskMaruSettingsRequest: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScrollState = rememberScrollState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSigningIn by remember { mutableStateOf(false) }
    var signInFailure by remember { mutableStateOf<SignInFailureUi?>(null) }
    var isAddingGuild by remember { mutableStateOf(false) }
    var searchRegion by remember { mutableStateOf(region) }
    var searchQuery by remember { mutableStateOf("") }
    var partnerPickerOpen by remember { mutableStateOf(false) }
    var showKeyInput by remember { mutableStateOf(false) }
    var keyDraft by remember { mutableStateOf("") }
    var keyVisible by remember { mutableStateOf(false) }
    var keyFeedback by remember { mutableStateOf<String?>(null) }
    var keyFeedbackIsError by remember { mutableStateOf(false) }
    var confirmRemoveKeyOpen by remember { mutableStateOf(false) }
    var confirmClearChatsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(askMaruState.openSettingsRequestNonce) {
        if (askMaruState.openSettingsRequestNonce > 0L) {
            sheetScrollState.animateScrollTo(sheetScrollState.maxValue)
            onConsumeOpenAskMaruSettingsRequest?.invoke()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            keyDraft = ""
            keyVisible = false
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(sheetScrollState)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            // --- REALM & AUCTION HOUSE POOL SECTION ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_realm_selector"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Realm & AH pool",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${region.code} ${ruleset.apiName} · ${faction.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("settings_realm_summary")
                    )
                }
                Text(
                    text = "Sets the regional server pool used for Auction House prices and upgrades.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WowRegion.entries.forEach { reg ->
                        FilterChip(
                            selected = region == reg,
                            onClick = { onUpdateRegionRulesetFaction(reg, ruleset, faction) },
                            label = { Text("${reg.code} (${reg.label})") },
                            modifier = Modifier.testTag("settings_region_chip_${reg.code}")
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WowRuleset.entries.forEach { rs ->
                        FilterChip(
                            selected = ruleset == rs,
                            onClick = { onUpdateRegionRulesetFaction(region, rs, faction) },
                            label = { Text(rs.apiName) },
                            modifier = Modifier.testTag("settings_ruleset_chip_${rs.name}")
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WowFaction.entries.forEach { fac ->
                        FilterChip(
                            selected = faction == fac,
                            onClick = { onUpdateRegionRulesetFaction(region, ruleset, fac) },
                            label = { Text(fac.label) },
                            modifier = Modifier.testTag("settings_faction_chip_${fac.name}")
                        )
                    }
                }
            }

            if (characters.size > 1) {
                val resolvedMainId = mainCharacterId ?: characters.firstOrNull()?.id
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Main character",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Shown first in the top character switcher and roster.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        characters.forEach { char ->
                            val isMain = char.id == resolvedMainId
                            FilterChip(
                                selected = isMain,
                                onClick = { if (!isMain) onSetMainCharacter(char.id) },
                                leadingIcon = if (isMain) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = { Text("${char.name} (${char.level})") },
                                modifier = Modifier.testTag("settings_main_char_${char.id}")
                            )
                        }
                    }
                }
            }

            val hasRecommendationsControls = professionNames.isNotEmpty() ||
                (activeClass != null && GearScore.supportsPlayIntentOverride(activeClass))
            if (hasRecommendationsControls) {
                Text("Recommendations", style = MaterialTheme.typography.titleMedium)
            }
            if (professionNames.isNotEmpty()) {
                Text("Professions to level · ${activeCharacterName.orEmpty()}")
                professionNames.distinct().sorted().forEach { name ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(name)
                        Switch(
                            checked = levelingSelection?.contains(com.example.domain.professionKey(name)) != false,
                            onCheckedChange = { enabled -> onLevelingProfession(name, enabled) },
                            colors = maruSwitchColors()
                        )
                    }
                }
            }
            if (activeClass != null && GearScore.supportsPlayIntentOverride(activeClass)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Gear scoring role · ${activeCharacterName ?: activeClass.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Optional per-character override reused across Campfire and Gear.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            CharacterPlayIntent.AUTO to "Auto",
                            CharacterPlayIntent.SOLO_DAMAGE to "Solo damage",
                            CharacterPlayIntent.HEALING to "Healing"
                        ).forEach { (intent, label) ->
                            FilterChip(
                                selected = activePlayIntent == intent,
                                onClick = { onSetPlayIntent(intent) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("settings_play_intent_${intent.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // --- POISE WEIGHTS (CURSEFORGE ZIP IMPORT) ---
            if (onImportPoiseZip != null || poisePackage != null) {
                val importingState = poiseImportState as? PoiseImportState.Importing
                val isBusyImporting = isImportingPoiseZip || importingState != null
                val importingMessage = importingState?.message ?: "Importing Poise ZIP…"
                val successSummary = poiseImportStatus
                    ?: (poiseImportState as? PoiseImportState.Success)?.summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_poise_weights_section"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Poise weights",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Import an official Poise CurseForge ZIP to use Poise’s stat weights, talent rules, and level scaling across Gear and Campfire. Stored locally on this phone; full addon tooltip/set-bonus parity is not claimed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (poisePackage != null) {
                                Text(
                                    text = "Imported: Poise v${poisePackage.addonVersion} · Defaults rev ${poisePackage.defaultsRevision} · ${poisePackage.totalScaleCount} scales",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("settings_poise_imported_summary")
                                )
                                if (poisePackage.sourceFileName.isNotBlank()) {
                                    Text(
                                        text = "Source: ${poisePackage.sourceFileName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Text(
                                    text = "No Poise ZIP imported yet. Download the Poise release ZIP from CurseForge, then import it here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (onImportPoiseZip != null) {
                                OutlinedButton(
                                    onClick = onImportPoiseZip,
                                    enabled = !isBusyImporting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_import_poise_zip")
                                ) {
                                    if (isBusyImporting) {
                                        Row(
                                            modifier = Modifier.testTag("settings_poise_importing_indicator"),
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
                                        Text(if (poisePackage == null) "Import Poise ZIP" else "Import Poise ZIP (Update)")
                                    }
                                }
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
                                .testTag("settings_poise_import_success")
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

                    if (!poiseImportError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_poise_import_error")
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
                                    text = poiseImportError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                if (poisePackage != null) {
                                    Text(
                                        text = "Keeping your last working Poise v${poisePackage.addonVersion} profile active.",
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

                    if (poisePackage != null && activeClass != null && onSetUsePoiseWeights != null) {
                        val classScales = poisePackage.scalesFor(activeClass)
                        val hasClassScales = classScales.isNotEmpty()
                        val isPoiseEffectivelyChecked = hasClassScales && activePoiseSelection.usePoiseWeights
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = "Use Poise weights · ${activeCharacterName ?: activeClass.displayName}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = when {
                                        !hasClassScales ->
                                            "Unavailable for ${activeClass.displayName} in Poise v${poisePackage.addonVersion} — using Maru’s built-in stat weights."
                                        isPoiseEffectivelyChecked ->
                                            "Active in Gear and Campfire AH recommendations."
                                        else ->
                                            "Off for ${activeCharacterName ?: activeClass.displayName} (per-character) — using Maru’s built-in stat weights."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("settings_poise_status_caption")
                                )
                            }
                            Switch(
                                checked = isPoiseEffectivelyChecked,
                                onCheckedChange = onSetUsePoiseWeights,
                                enabled = !isBusyImporting && hasClassScales,
                                colors = maruSwitchColors(),
                                modifier = Modifier.testTag("settings_switch_poise_weights")
                            )
                        }

                        if (isPoiseEffectivelyChecked && onSetPoiseScaleKey != null) {
                            val selectedKey = activePoiseSelection.selectedScaleKey
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Poise scale (${activeClass.displayName})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val autoSelected = selectedKey.isNullOrBlank()
                                    Surface(
                                        selected = autoSelected,
                                        onClick = { onSetPoiseScaleKey(null) },
                                        enabled = !isBusyImporting,
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (autoSelected) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (autoSelected) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                            } else {
                                                MaterialTheme.maruColors.cardBorder
                                            }
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 32.dp)
                                            .testTag("settings_poise_scale_auto")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Auto",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (autoSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (autoSelected) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    val classPrefixRegex = Regex(
                                        "^${Regex.escape(activeClass.displayName)}\\s*[:\\-–]\\s*",
                                        RegexOption.IGNORE_CASE
                                    )
                                    classScales.forEach { scale ->
                                        val isSelected = selectedKey.equals(scale.key, ignoreCase = true)
                                        val chipLabel = scale.name
                                            .replace(classPrefixRegex, "")
                                            .trim()
                                            .ifBlank { scale.name }
                                        Surface(
                                            selected = isSelected,
                                            onClick = { onSetPoiseScaleKey(scale.key) },
                                            enabled = !isBusyImporting,
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                width = 1.dp,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                } else {
                                                    MaterialTheme.maruColors.cardBorder
                                                }
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 32.dp)
                                                .testTag("settings_poise_scale_${scale.key}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = chipLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.onSecondaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- ATTUNE DEFINITIONS (CURSEFORGE ZIP IMPORT) ---
            if (onImportAttuneZip != null || attunePackage != null) {
                val attuneImportingState = attuneImportState as? AttuneImportState.Importing
                val isBusyImportingAttune = isImportingAttuneZip || attuneImportingState != null
                val attuneImportingMessage = attuneImportingState?.message ?: "Importing Attune ZIP…"
                val attuneSuccessSummary = attuneImportStatus
                    ?: (attuneImportState as? AttuneImportState.Success)?.summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_attune_definitions_section"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Attune definitions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Import an official Attune Forever CurseForge ZIP to verify quest definitions for Campfire independently of your linked Attune.lua character progress.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (attunePackage != null) {
                                val summaryText = if (attunePackage.chainCount > 1) {
                                    "Imported: Attune v${attunePackage.addonVersion} · ${attunePackage.chainCount} chains (${attunePackage.totalActionableStepCount} steps)"
                                } else {
                                    "Imported: Attune v${attunePackage.addonVersion} · ${attunePackage.chain.chainName} (${attunePackage.actionableStepCount} steps)"
                                }
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("settings_attune_imported_summary")
                                )
                                if (attunePackage.sourceFileName.isNotBlank()) {
                                    Text(
                                        text = "Source: ${attunePackage.sourceFileName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (attunePackage.warnings.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier.testTag("settings_attune_import_warnings"),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        attunePackage.warnings.forEach { warning ->
                                            Text(
                                                text = "Note: $warning",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.maruColors.volatilityAmber
                                            )
                                        }
                                    }
                                }
                                if (attunePackage.skippedChainBreakdown.isNotEmpty()) {
                                    var showSkippedBreakdown by remember(attunePackage.contentHash) {
                                        mutableStateOf(false)
                                    }
                                    val skippedTotal = attunePackage.totalSkippedChainCount
                                    TextButton(
                                        onClick = { showSkippedBreakdown = !showSkippedBreakdown },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                                        modifier = Modifier
                                            .heightIn(min = 32.dp)
                                            .testTag("settings_attune_skipped_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (showSkippedBreakdown) {
                                                Icons.Filled.ExpandLess
                                            } else {
                                                Icons.Filled.ExpandMore
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (showSkippedBreakdown) {
                                                "Hide skipped chain breakdown ($skippedTotal)"
                                            } else {
                                                "Show skipped chain breakdown ($skippedTotal)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (showSkippedBreakdown) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("settings_attune_skipped_breakdown")
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                attunePackage.skippedChainBreakdown.forEach { bucket ->
                                                    val samples = if (bucket.sampleChains.isNotEmpty()) {
                                                        " (${bucket.sampleChains.joinToString(", ")})"
                                                    } else {
                                                        ""
                                                    }
                                                    Text(
                                                        text = "• ${bucket.reasonLabel}: ${bucket.count}$samples",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "No Attune ZIP imported yet. Download the Attune Forever release ZIP (Interface 16001) from CurseForge, then import it here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (skippedAttuneChainIds.isNotEmpty() && onRestoreSkippedAttuneChains != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_attune_skipped_chains_row"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${skippedAttuneChainIds.size} skipped for ${activeCharacterName ?: "this character"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = onRestoreSkippedAttuneChains,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier
                                            .heightIn(min = 32.dp)
                                            .testTag("settings_attune_restore_skipped_btn")
                                    ) {
                                        Text(
                                            text = "Restore",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }

                            if (onImportAttuneZip != null) {
                                OutlinedButton(
                                    onClick = onImportAttuneZip,
                                    enabled = !isBusyImportingAttune,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_import_attune_zip")
                                ) {
                                    if (isBusyImportingAttune) {
                                        Row(
                                            modifier = Modifier.testTag("settings_attune_importing_indicator"),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                text = attuneImportingMessage,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.FileUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (attunePackage == null) "Import Attune ZIP" else "Import Attune ZIP (Update)",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!attuneSuccessSummary.isNullOrBlank() && !isBusyImportingAttune) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_attune_import_success")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = attuneSuccessSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (onClearAttuneImportStatus != null) {
                                    TextButton(
                                        onClick = onClearAttuneImportStatus,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            text = "Dismiss",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!attuneImportError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_attune_import_error")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Could not apply Attune ZIP",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = attuneImportError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                if (attunePackage != null) {
                                    Text(
                                        text = "Keeping your last working Attune v${attunePackage.addonVersion} definitions active.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                if (onClearAttuneImportError != null) {
                                    TextButton(
                                        onClick = onClearAttuneImportError,
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text(
                                            text = "Dismiss",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- GEAR & UPGRADE PREFERENCES SECTION ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_gear_preferences_section"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Gear & upgrade prompts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "Ignore Rare+ trinkets, rings & relics in upgrade prompts",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Skip blue/epic trinkets, rings, and totems/relics when flagging outdated item levels.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = ignoreRareTrinketsRingsRelicsForUpgradePrompts,
                        onCheckedChange = onIgnoreRareTrinketsRingsRelicsForUpgradePrompts,
                        colors = maruSwitchColors(),
                        modifier = Modifier.testTag("switch_ignore_rare_trinkets_rings_relics")
                    )
                }
            }

            // --- DUO / LEVELING PARTNER SECTION ---
            if (activeCharacterId != null && activeGuildKey != null && onSetGuildPairing != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_partner_section"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Handshake,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Duo / Leveling partner",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("settings_partner_header")
                        )
                    }
                    Text(
                        text = "Pair a guildmate with ${activeCharacterName ?: "your active character"} for duo leveling and guild tracking.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_partner_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (pairedMember != null) {
                                    Text(
                                        text = pairedMember.member.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("settings_partner_name")
                                    )
                                    Text(
                                        text = "${pairedMember.member.displayLevel} · ${pairedMember.compactSpecAndRoleLine}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("settings_partner_detail")
                                    )
                                } else {
                                    Text(
                                        text = "No partner selected",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("settings_partner_name")
                                    )
                                    Text(
                                        text = "Choose a guildmate to play with.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (pairedMember != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onSetGuildPairing(
                                                activeGuildKey,
                                                activeCharacterId,
                                                null,
                                                activePairing?.nextPlayNote.orEmpty()
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .testTag("settings_partner_clear_btn")
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Button(
                                    onClick = { partnerPickerOpen = true },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("settings_partner_change_btn")
                                ) {
                                    Text(
                                        text = if (pairedMember != null) "Change" else "Choose",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // --- MANAGE GUILDS SECTION ---
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Manage guilds",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("settings_manage_guilds_header")
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_manage_guilds_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Follow and switch between Forever guilds to check rosters, partner crafts, and progression.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (followedGuilds.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            followedGuilds.forEach { followed ->
                                val isSelected = followed.guildKey == activeGuildKey
                                Surface(
                                    onClick = { onSelectGuild(followed.guildKey) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_guild_item_${followed.slug}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = followed.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (isSelected) {
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.testTag("settings_active_guild_badge")
                                                    ) {
                                                        Text(
                                                            text = "Active",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimary,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            val metaText = buildList {
                                                add(followed.region.code)
                                                followed.latest?.let {
                                                    add("${it.memberCount} members")
                                                    if (it.maxLevelCount > 0) add("${it.maxLevelCount} Lv 60")
                                                }
                                            }.joinToString(" · ")
                                            Text(
                                                text = metaText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        if (onUnfollowGuild != null) {
                                            TextButton(
                                                onClick = { onUnfollowGuild(followed.guildKey) },
                                                modifier = Modifier.testTag("settings_unfollow_btn_${followed.slug}")
                                            ) {
                                                Text(
                                                    text = "Unfollow",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val showSearch = isAddingGuild || followedGuilds.isEmpty()
                    if (!showSearch) {
                        OutlinedButton(
                            onClick = { isAddingGuild = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_add_another_guild_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add another guild")
                        }
                    } else {
                        if (followedGuilds.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Add another guild",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                TextButton(onClick = { isAddingGuild = false }) {
                                    Text("Cancel")
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                WowRegion.entries.forEach { reg ->
                                    FilterChip(
                                        selected = searchRegion == reg,
                                        onClick = { searchRegion = reg },
                                        label = { Text(reg.code) },
                                        modifier = Modifier.testTag("settings_guild_search_region_${reg.code.lowercase()}")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Guild name (e.g. Ironbound Vanguard)") },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_guild_search_input")
                                )
                                Button(
                                    onClick = { onSearchGuilds?.invoke(searchRegion, searchQuery) },
                                    enabled = searchQuery.trim().length >= 2 && !isSearchingGuilds,
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("settings_guild_search_btn")
                                ) {
                                    if (isSearchingGuilds) {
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

                            guildSearchError?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("settings_guild_search_error")
                                )
                            }

                            if (guildSearchHasRun && guildSearchError == null) {
                                if (guildSearchResults.isEmpty()) {
                                    Text(
                                        text = "No guilds found matching \"$searchQuery\".",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        guildSearchResults.take(5).forEach { candidate ->
                                            val key = GuildLedger.guildKey(candidate.region, candidate.slug)
                                            val alreadyFollowing = followedGuilds.any { it.guildKey == key }
                                            val syncing = syncingGuildKey == key
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surface,
                                                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("settings_guild_search_result_${candidate.slug}")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = candidate.name,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        val meta = buildList {
                                                            add(candidate.region.code)
                                                            candidate.faction?.let { add(it.label) }
                                                            candidate.ruleset?.let { add(it.apiName) }
                                                        }.joinToString(" · ")
                                                        Text(
                                                            text = meta,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    Button(
                                                        onClick = {
                                                            onFollowGuild?.invoke(candidate.region, candidate.slug, candidate.name)
                                                        },
                                                        enabled = !alreadyFollowing && !syncing,
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                        modifier = Modifier.testTag("settings_guild_follow_btn_${candidate.slug}")
                                                    ) {
                                                        when {
                                                            syncing -> {
                                                                CircularProgressIndicator(
                                                                    strokeWidth = 2.dp,
                                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                                    modifier = Modifier.size(14.dp)
                                                                )
                                                            }
                                                            alreadyFollowing -> Text("Followed")
                                                            else -> Text("Follow")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

            // --- APPEARANCE SECTION ---
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Appearance",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Live Appearance Preview
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(
                            id = MaruMascotResolver.resolveDrawableRes(
                                scene = MaruMascotScene.AVATAR,
                                activeClass = activeClass,
                                matchClassLook = appearance.matchMaruClassLook
                            )
                        ),
                        contentDescription = MaruMascotResolver.contentDescription(
                            scene = MaruMascotScene.AVATAR,
                            activeClass = activeClass,
                            matchClassLook = appearance.matchMaruClassLook
                        ),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .testTag("settings_maru_preview")
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeCharacterName?.let { "$it (${activeClass?.displayName ?: "Unknown"})" }
                                ?: "No active character",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val artNote = when {
                            !appearance.matchMaruClassLook -> "Using original Maru artwork."
                            activeClass == null -> "No active character — showing original Maru."
                            MaruMascotResolver.hasCustomArtworkFor(MaruMascotScene.AVATAR, activeClass) ->
                                "Class artwork active for ${activeClass.displayName}."
                            else -> "No class artwork yet for ${activeClass.displayName} — showing original Maru."
                        }
                        Text(
                            text = artNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Switch A: Use my class color
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Use my class color",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Tints primary controls while keeping rarity, price, and warning colors clear.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = appearance.useClassColor,
                    onCheckedChange = onSetUseClassColor,
                    colors = maruSwitchColors(),
                    modifier = Modifier.testTag("switch_use_class_color")
                )
            }

            // Switch B: Match Maru's look to my class
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Match Maru’s look to my class",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Matches Maru’s outfit to your active class across screens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = appearance.matchMaruClassLook,
                    onCheckedChange = onSetMatchMaruLook,
                    colors = maruSwitchColors(),
                    modifier = Modifier.testTag("switch_match_maru_look")
                )
            }

            // Switch C: Show reset timers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Show reset timers",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Shows the next reset countdown in the header and Campfire.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = appearance.showResetTimers,
                    onCheckedChange = onSetShowResetTimers,
                    colors = maruSwitchColors(),
                    modifier = Modifier.testTag("switch_show_reset_timers")
                )
            }

            // Light / Dark Mode Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = appearance.darkTheme,
                    onClick = { onSetDarkTheme(true) },
                    leadingIcon = { Icon(Icons.Filled.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Dark mode") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_mode_dark")
                )
                FilterChip(
                    selected = !appearance.darkTheme,
                    onClick = { onSetDarkTheme(false) },
                    leadingIcon = { Icon(Icons.Filled.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Light mode") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_mode_light")
                )
            }

            // App font switcher with live 3-line sample preview
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_font_picker"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "App font",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Applies across Campfire, Gold, Gear, and Guild. The Maru logo stays unchanged.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val sampleCharacterLabel = remember(characters, activeCharacterName, mainCharacterId, activeClass) {
                    val hero = characters.firstOrNull { it.name.equals(activeCharacterName, ignoreCase = true) }
                        ?: characters.firstOrNull { it.id == mainCharacterId }
                        ?: characters.firstOrNull()
                    when {
                        hero != null -> {
                            val specPrefix = hero.spec.takeIf { it.isNotBlank() }?.let { "$it " }.orEmpty()
                            "Level ${hero.level} · $specPrefix${hero.wowClass.displayName}"
                        }
                        activeClass != null -> "Level 60 · ${activeClass.displayName}"
                        else -> "Level 52 · Classic Adventurer"
                    }
                }

                listOf(
                    MaruFontChoice.DEFAULT to ("settings_font_default" to "Clean, warm UI sans + crisp tabular numbers"),
                    MaruFontChoice.BARLOW_SEMI_CONDENSED to ("settings_font_barlow" to "Condensed game-HUD readability · SIL OFL 1.1")
                ).forEach { (choice, meta) ->
                    val (choiceTag, subtitle) = meta
                    val selected = appearance.fontChoice == choice
                    val choiceTypography = remember(choice) { maruTypography(choice) }
                    val tabularFamily = maruTabularFontFamily(choice)

                    Surface(
                        onClick = { onSetAppFontChoice(choice) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(choiceTag)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = choice.label,
                                        style = choiceTypography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder)
                                ) {
                                    Text(
                                        text = if (selected) "Selected" else "Use",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.5f))

                            // Exact 3-line sample preview rendered in the candidate font
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Runic Leather Bracers",
                                    style = choiceTypography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "2g 10s · +5%",
                                    style = choiceTypography.labelLarge.copy(
                                        fontFamily = tabularFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.maruColors.dealGreen
                                )
                                Text(
                                    text = sampleCharacterLabel,
                                    style = choiceTypography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

            // --- LUA SYNC FILES (MULTI-FILE SAVEDVARIABLES) ---
            if (onPickLinkedLuaFiles != null || linkedLuaFiles.isNotEmpty() || unresolvedLuaRelinkHints.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Lua Sync Files",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinkedLuaFilesCard(
                    linkedFiles = linkedLuaFiles,
                    isSyncing = isSyncingLinkedLuaFiles,
                    lastSyncSummary = linkedLuaSyncSummary,
                    onLinkFiles = { onPickLinkedLuaFiles?.invoke() },
                    onSyncAllNow = { onSyncAllLinkedLuaFiles?.invoke() },
                    onRemoveFile = { uri -> onRemoveLinkedLuaFile?.invoke(uri) },
                    testTagPrefix = "settings_linked_lua",
                    relinkHints = unresolvedLuaRelinkHints,
                    sourceModifiedMsByUri = linkedLuaSourceModifiedMsByUri
                )
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
            }

            // --- ACCOUNT-FREE PHONE TRANSFER SECTION ---
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PhonelinkSetup,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Phone Transfer (No Account)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_phone_transfer_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Move your workspace to another phone without signing in. Includes characters, Maru's memories, guilds, saved gold plans, addon snapshots (Attune, Poise, Syndicator, Journalator), price history, and settings. Umbral price history is not included.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!phoneTransferStatus.isNullOrBlank()) {
                        Text(
                            text = phoneTransferStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.maruColors.dealGreen,
                            modifier = Modifier.testTag("settings_transfer_status_text")
                        )
                    }

                    if (!phoneTransferError.isNullOrBlank()) {
                        Text(
                            text = phoneTransferError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.maruColors.alertRed,
                            modifier = Modifier.testTag("settings_transfer_error_text")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onExportTransferFile,
                            enabled = !isPhoneTransferBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_transfer_export_button")
                        ) {
                            if (isPhoneTransferBusy) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export file")
                            }
                        }
                        OutlinedButton(
                            onClick = onImportTransferFile,
                            enabled = !isPhoneTransferBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_transfer_import_button")
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore file")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

            // --- OPTIONAL GOOGLE BACKUP SECTION ---
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (signedInGoogleUid != null) Icons.Filled.CloudDone else Icons.Filled.CloudUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Optional Backup",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (signedInGoogleUid != null) {
                            "Your characters and sim profiles can be backed up or restored with Google. Everything else, including saved gold plans, stays only on this phone. Use Phone Transfer to move it."
                        } else {
                            "Maru saves your workspace locally on this device and works completely offline. Optionally back up characters and sim profiles with Google. Saved gold plans are not part of that backup."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val lastBackupMs = cloudBackupMetadata.lastBackupEpochMs
                    val lastMigrationMs = cloudBackupMetadata.lastMigrationEpochMs
                    if (lastBackupMs != null || lastMigrationMs != null) {
                        val ageLine = buildList {
                            if (lastBackupMs != null) add("Last backup: ${formatRelativeAge(lastBackupMs)}")
                            if (lastMigrationMs != null) add("Last restore check: ${formatRelativeAge(lastMigrationMs)}")
                        }.joinToString(" · ")
                        Text(
                            text = ageLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("settings_backup_age_text")
                        )
                    }

                    if (!cloudBackupStatus.isNullOrBlank()) {
                        Text(
                            text = cloudBackupStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.maruColors.dealGreen,
                            modifier = Modifier.testTag("settings_backup_status_text")
                        )
                    }

                    val displayedError = cloudBackupError ?: signInFailure?.message
                    if (!displayedError.isNullOrBlank()) {
                        Text(
                            text = displayedError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.maruColors.alertRed,
                            modifier = Modifier.testTag("settings_backup_error_text")
                        )
                    }

                    if (signedInGoogleUid == null) {
                        Button(
                            onClick = {
                                if (isSigningIn || isCloudBackupBusy) return@Button
                                signInFailure = null
                                isSigningIn = true
                                scope.launch {
                                    try {
                                        val result = signInForBackupAction?.invoke()
                                            ?: performInteractiveGoogleSignIn(context)
                                        when (result) {
                                            is SignInActionResult.Success -> {
                                                val uid = result.user?.uid?.takeIf { it.isNotBlank() }
                                                    ?: "google_connected"
                                                onGoogleSignedInForBackup(uid)
                                            }
                                            is SignInActionResult.Failure -> {
                                                signInFailure = result.failure
                                            }
                                        }
                                    } finally {
                                        isSigningIn = false
                                    }
                                }
                            },
                            enabled = !isSigningIn && !isCloudBackupBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_backup_with_google_button")
                        ) {
                            if (isSigningIn || isCloudBackupBusy) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connecting & backing up…")
                            } else {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Back up with Google")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onBackUpNow,
                                enabled = !isCloudBackupBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_backup_now_button")
                            ) {
                                if (isCloudBackupBusy) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (cloudBackupError == null) "Back up now" else "Retry backup")
                                }
                            }
                            OutlinedButton(
                                onClick = onRestoreFromGoogle,
                                enabled = !isCloudBackupBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_restore_from_google_button")
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restore")
                            }
                        }
                        TextButton(
                            onClick = onDisconnectGoogleBackup,
                            enabled = !isCloudBackupBusy,
                            modifier = Modifier
                                .align(Alignment.Start)
                                .testTag("settings_disconnect_google_button")
                        ) {
                            Text("Disconnect Google backup (keeps local & cloud data)")
                        }
                    }
                }
            }

            // --- AI-ENHANCED MARU (OPTIONAL GEMINI REFLECTIONS) ---
            if (onSetAskMaruEnabled != null) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.6f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_ask_maru_section"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI-enhanced Maru",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Optional Gemini dreams, using your own API key. Tap 'What's he dreaming?' while Maru sleeps at the Campfire. Maru works fully offline without it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = askMaruState.isEnabled,
                            onCheckedChange = onSetAskMaruEnabled,
                            colors = maruSwitchColors(),
                            modifier = Modifier.testTag("settings_ask_maru_toggle")
                        )
                    }

                    if (askMaruState.isEnabled) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // API Key Status & Entry (never leaks plaintext into MaruUiState)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Key,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (askMaruState.hasApiKey) {
                                                MaterialTheme.maruColors.dealGreen
                                            } else {
                                                MaterialTheme.maruColors.volatilityAmber
                                            }
                                        )
                                        Text(
                                            text = if (askMaruState.hasApiKey) {
                                                "Gemini API key saved"
                                            } else {
                                                "No API key saved yet"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.testTag("settings_ask_maru_key_status")
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_VIEW,
                                                        Uri.parse(AdvisorModelConfig.GOOGLE_AI_STUDIO_API_KEY_URL)
                                                    )
                                                )
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("settings_ask_maru_ai_studio_link")
                                    ) {
                                        Text("Get key", style = MaterialTheme.typography.labelSmall)
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(
                                            Icons.Filled.OpenInNew,
                                            contentDescription = "Open Google AI Studio API key page",
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }

                                if (!askMaruState.credentialError.isNullOrBlank() && askMaruState.credentialError != keyFeedback) {
                                    Text(
                                        text = askMaruState.credentialError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.maruColors.alertRed
                                    )
                                }

                                if (showKeyInput || !askMaruState.hasApiKey) {
                                    OutlinedTextField(
                                        value = keyDraft,
                                        onValueChange = {
                                            keyDraft = it
                                            keyFeedback = null
                                        },
                                        label = { Text(if (askMaruState.hasApiKey) "Replace Gemini API key" else "Gemini API key") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        visualTransformation = if (keyVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        trailingIcon = {
                                            TextButton(
                                                onClick = { keyVisible = !keyVisible },
                                                contentPadding = PaddingValues(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                    contentDescription = if (keyVisible) "Hide API key" else "Show API key",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_ask_maru_key_input")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                val result = onSaveAskMaruApiKey?.invoke(keyDraft)
                                                if (result == null || result.isSuccess) {
                                                    keyDraft = ""
                                                    keyVisible = false
                                                    showKeyInput = false
                                                    keyFeedback = "Saved encrypted on this device."
                                                    keyFeedbackIsError = false
                                                } else {
                                                    keyFeedback = result.exceptionOrNull()?.message
                                                        ?: "Could not save API key."
                                                    keyFeedbackIsError = true
                                                }
                                            },
                                            enabled = keyDraft.isNotBlank(),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 42.dp)
                                                .testTag("settings_ask_maru_save_key")
                                        ) {
                                            Text(if (askMaruState.hasApiKey) "Replace key" else "Save key")
                                        }
                                        if (askMaruState.hasApiKey) {
                                            OutlinedButton(
                                                onClick = {
                                                    keyDraft = ""
                                                    keyVisible = false
                                                    showKeyInput = false
                                                    keyFeedback = null
                                                },
                                                modifier = Modifier.heightIn(min = 42.dp)
                                            ) {
                                                Text("Cancel")
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                showKeyInput = true
                                                keyDraft = ""
                                                keyVisible = false
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 40.dp)
                                                .testTag("settings_ask_maru_replace_key_button")
                                        ) {
                                            Text("Replace key")
                                        }
                                        OutlinedButton(
                                            onClick = { confirmRemoveKeyOpen = true },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 40.dp)
                                                .testTag("settings_ask_maru_remove_key_button")
                                        ) {
                                            Text(
                                                "Remove key",
                                                color = MaterialTheme.maruColors.alertRed
                                            )
                                        }
                                    }
                                }

                                keyFeedback?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (keyFeedbackIsError) {
                                            MaterialTheme.maruColors.alertRed
                                        } else {
                                            MaterialTheme.maruColors.dealGreen
                                        }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.5f))

                                // Model selector (centralized in AdvisorModelConfig)
                                Text(
                                    text = "Model",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AdvisorModelConfig.models.forEach { model ->
                                        FilterChip(
                                            selected = askMaruState.selectedModelId == model.id,
                                            onClick = { onSetAskMaruModel?.invoke(model.id) },
                                            label = { Text(model.displayName) },
                                            modifier = Modifier.testTag("settings_ask_maru_model_${model.id}")
                                        )
                                    }
                                }
                                Text(
                                    text = askMaruState.activeModel.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                // Explicit Test Connection (counts against local daily cap)
                                if (onTestAskMaruConnection != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = onTestAskMaruConnection,
                                            enabled = askMaruState.hasApiKey && !askMaruState.isTestingConnection,
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .testTag("settings_ask_maru_test_connection")
                                        ) {
                                            if (askMaruState.isTestingConnection) {
                                                CircularProgressIndicator(
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Testing…")
                                            } else {
                                                Text("Test connection")
                                            }
                                        }
                                        Text(
                                            text = askMaruState.dailyUsageLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = maruTabularFontFamily(),
                                            color = MaterialTheme.maruColors.mutedText
                                        )
                                    }
                                    askMaruState.connectionTestMessage?.let { status ->
                                        Text(
                                            text = status,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (askMaruState.connectionTestIsError) {
                                                MaterialTheme.maruColors.alertRed
                                            } else {
                                                MaterialTheme.maruColors.dealGreen
                                            },
                                            modifier = Modifier.testTag("settings_ask_maru_test_status")
                                        )
                                    }
                                }

                                // Local daily request cap (default 30)
                                Text(
                                    text = "Daily local request limit",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AskMaruDailyLimitOption.entries.forEach { option ->
                                        FilterChip(
                                            selected = askMaruState.dailyLimit == option.limit,
                                            onClick = { onSetAskMaruDailyLimit?.invoke(option.limit) },
                                            label = { Text(option.label) },
                                            modifier = Modifier.testTag("settings_ask_maru_limit_${option.limit}")
                                        )
                                    }
                                }

                                // Optional Personal Memory context (default OFF)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Share Personal Journey & Memories",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Lets Gemini loosely twist one recent Sketchbook milestone, keepsake, or long-serving gear note from your active character (never guildmate names) when you ask what Maru is dreaming.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = askMaruState.includeMemoryContext,
                                        onCheckedChange = { onSetAskMaruIncludeMemory?.invoke(it) },
                                        colors = maruSwitchColors(),
                                        modifier = Modifier.testTag("settings_ask_maru_memory_toggle")
                                    )
                                }

                                if (onClearAllAskMaruConversations != null &&
                                    (askMaruState.hasAnySavedMessages || askMaruState.activeReflection != null)
                                ) {
                                    TextButton(
                                        onClick = { confirmClearChatsOpen = true },
                                        modifier = Modifier.testTag("settings_ask_maru_clear_all")
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Clear transient reflections")
                                    }
                                }

                                // Honest privacy copy
                                Text(
                                    text = "AI-enhanced Maru uses your own Gemini API key and never sends requests automatically. Only when you tap \"What's he dreaming?\" while he's asleep at the Campfire (or Test connection here) is minimal character info sent to Google Gemini. Loot dreams send only the chosen item and dungeon names. Dreams are never saved and vanish when he wakes or you switch characters. Your key is stored encrypted on this device; free-tier availability depends on your Google project.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = {
                    keyDraft = ""
                    keyVisible = false
                    onDismiss()
                },
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(bottom = 14.dp)
            ) {
                Text("Done")
            }
        }
    }

    if (confirmRemoveKeyOpen) {
        AlertDialog(
            onDismissRequest = { confirmRemoveKeyOpen = false },
            title = { Text("Remove Gemini API key?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This deletes your encrypted API key from this device. AI-enhanced Maru will stay turned on until you disable it or enter a new key.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRemoveKeyOpen = false
                        keyDraft = ""
                        keyVisible = false
                        showKeyInput = false
                        keyFeedback = null
                        onRemoveAskMaruApiKey?.invoke()
                    },
                    modifier = Modifier.testTag("settings_ask_maru_confirm_remove_key")
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveKeyOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmClearChatsOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearChatsOpen = false },
            title = { Text("Clear transient reflections?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Removes all in-memory AI-enhanced reflections for every character. Your saved Sketchbook memories, keepsakes, and API key are not affected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearChatsOpen = false
                        onClearAllAskMaruConversations?.invoke()
                    }
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearChatsOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (partnerPickerOpen && activeGuildKey != null && activeCharacterId != null && onSetGuildPairing != null) {
        GuildPartnerPickerBottomSheet(
            candidateMembers = partnerCandidates,
            pairedMember = pairedMember,
            onDismiss = { partnerPickerOpen = false },
            onSelectPartner = { partnerSlug ->
                onSetGuildPairing(
                    activeGuildKey,
                    activeCharacterId,
                    partnerSlug,
                    activePairing?.nextPlayNote.orEmpty()
                )
            }
        )
    }
}
