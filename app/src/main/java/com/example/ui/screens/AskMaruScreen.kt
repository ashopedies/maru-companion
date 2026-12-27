package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.advisor.AskMaruFocusContext
import com.example.advisor.AskMaruItemRef
import com.example.advisor.AskMaruKnowledgeSummary
import com.example.advisor.AskMaruMessage
import com.example.advisor.AskMaruMessageRole
import com.example.advisor.AskMaruPromptAndPersonality
import com.example.advisor.AskMaruUiState
import com.example.advisor.AskMaruValidatedAnswer
import com.example.domain.ItemRarity
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import kotlinx.coroutines.launch

@Composable
fun AskMaruScreen(
    uiState: MaruUiState,
    onDraftChange: (String) -> Unit,
    onSendMessage: (String?) -> Unit,
    onStopRequest: () -> Unit,
    onRetryMessage: (String) -> Unit,
    onClearConversation: () -> Unit,
    onClearFocus: () -> Unit,
    onOpenSettings: () -> Unit,
    onInspectMarketItem: (Int) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val askState = uiState.askMaru
    val reducedMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    var confirmClearOpen by remember { mutableStateOf(false) }
    var knowledgeExpanded by rememberSaveable { mutableStateOf(false) }

    val showJumpToLatest by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 3 && lastVisible < total - 2
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .testTag("ask_maru_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!askState.hasApiKey) {
                AskMaruSetupContent(
                    askState = askState,
                    uiState = uiState,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                // Compact status / utility bar
                AskMaruHeaderBar(
                    askState = askState,
                    hasMessages = askState.messages.isNotEmpty(),
                    knowledgeExpanded = knowledgeExpanded,
                    onToggleKnowledge = { knowledgeExpanded = !knowledgeExpanded },
                    onOpenSettings = onOpenSettings,
                    onRequestClear = { confirmClearOpen = true }
                )

                if (askState.isOffline) {
                    AskMaruOfflineBanner()
                }

                AnimatedVisibility(
                    visible = knowledgeExpanded && askState.knowledgeSummary != null,
                    enter = if (reducedMotion) fadeIn() else expandVertically() + fadeIn(),
                    exit = if (reducedMotion) fadeOut() else shrinkVertically() + fadeOut()
                ) {
                    askState.knowledgeSummary?.let { summary ->
                        WhatMaruKnowsPanel(
                            summary = summary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (askState.messages.isEmpty()) {
                        AskMaruEmptyContent(
                            uiState = uiState,
                            askState = askState,
                            onPickStarter = { prompt ->
                                onDraftChange(prompt)
                                onSendMessage(prompt)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("ask_maru_message_list")
                        ) {
                            items(
                                items = askState.messages,
                                key = { it.id }
                            ) { message ->
                                AskMaruMessageItem(
                                    message = message,
                                    onInspectMarketItem = onInspectMarketItem,
                                    onRetry = onRetryMessage,
                                    onFollowUpClick = { followUp ->
                                        onDraftChange(followUp)
                                        onSendMessage(followUp)
                                    }
                                )
                            }
                            if (askState.isSending) {
                                item(key = "maru_thinking_indicator") {
                                    MaruThinkingRow(onStop = onStopRequest)
                                }
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showJumpToLatest,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                        ) {
                            Surface(
                                onClick = {
                                    scope.launch {
                                        val last = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                        if (reducedMotion) {
                                            listState.scrollToItem(last)
                                        } else {
                                            listState.animateScrollToItem(last)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shadowElevation = 3.dp,
                                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                modifier = Modifier.testTag("ask_maru_jump_latest")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.ArrowDownward,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Jump to latest",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Editable context pill when arriving from a shortcut
                askState.focusContext?.let { focus ->
                    AskMaruFocusChip(
                        focus = focus,
                        onClear = onClearFocus,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                AskMaruComposerBar(
                    draftText = askState.draftText,
                    isSending = askState.isSending,
                    dailyLimitReached = askState.isDailyLimitReached,
                    onDraftChange = onDraftChange,
                    onSend = { onSendMessage(null) },
                    onStop = onStopRequest
                )
            }
        }
    }

    if (confirmClearOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearOpen = false },
            modifier = Modifier.testTag("ask_maru_clear_dialog"),
            title = {
                Text(
                    text = "Clear this chat?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Removes Maru's current in-memory conversation for ${uiState.activeCharacter?.name ?: "this realm"}. Your character data, Sketchbook memories, and saved API key stay untouched.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearOpen = false
                        onClearConversation()
                    },
                    modifier = Modifier.testTag("ask_maru_confirm_clear")
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearOpen = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AskMaruHeaderBar(
    askState: AskMaruUiState,
    hasMessages: Boolean,
    knowledgeExpanded: Boolean,
    onToggleKnowledge: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestClear: () -> Unit
) {
    val mascot = LocalMaruMascot.current
    val avatarRes = MaruMascotResolver.resolveDrawableRes(
        scene = MaruMascotScene.AVATAR,
        activeClass = mascot.activeClass,
        matchClassLook = mascot.matchClassLook
    )
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(avatarRes),
                    contentDescription = "Maru",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.maruColors.cardBorder, CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Ask Maru",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = askState.activeModel.shortBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = askState.dailyUsageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = maruTabularFontFamily(),
                        color = if (askState.isDailyLimitReached) {
                            MaterialTheme.maruColors.alertRed
                        } else {
                            MaterialTheme.maruColors.mutedText
                        },
                        maxLines = 1
                    )
                }

                if (askState.knowledgeSummary != null) {
                    Surface(
                        onClick = onToggleKnowledge,
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .testTag("ask_maru_knowledge_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "What Maru knows",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = if (knowledgeExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (knowledgeExpanded) "Hide what Maru knows" else "Show what Maru knows",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                if (hasMessages) {
                    IconButton(
                        onClick = onRequestClear,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("ask_maru_clear_button")
                    ) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = "Clear conversation",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("ask_maru_header_settings")
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "Open Ask Maru Settings",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
        }
    }
}

@Composable
private fun AskMaruSetupContent(
    askState: AskMaruUiState,
    uiState: MaruUiState,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mascot = LocalMaruMascot.current
    val heroRes = MaruMascotResolver.resolveDrawableRes(
        scene = MaruMascotScene.CAMPFIRE_HERO,
        activeClass = mascot.activeClass,
        matchClassLook = mascot.matchClassLook
    )
    var guideExpanded by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.testTag("ask_maru_setup_state"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                    ) {
                        Image(
                            painter = painterResource(heroRes),
                            contentDescription = "Maru waiting by the tavern hearth",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                        Text(
                            text = "Pull up a stool with Maru",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Ask Maru connects directly to Google Gemini using your own API key so he can help weigh gear upgrades, crafting margins, farms, and market moves for ${uiState.region.label} ${uiState.ruleset.apiName}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!askState.credentialError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.maruColors.alertRedContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.maruColors.alertRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = askState.credentialError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.maruColors.alertRed
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ask_maru_open_settings_cta")
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open Ask Maru Settings")
                        }
                        Surface(
                            onClick = { guideExpanded = !guideExpanded },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "How to get a free Google AI Studio key",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        if (guideExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                AnimatedVisibility(visible = guideExpanded) {
                                    Column(
                                        modifier = Modifier.padding(top = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "1. Open Ask Maru Settings and tap the Google AI Studio API key link.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "2. Sign in with Google, create or select a project, and generate an API key.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "3. Paste it into Ask Maru Settings and tap Save. Free-tier quotas depend on your Google project.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskMaruEmptyContent(
    uiState: MaruUiState,
    askState: AskMaruUiState,
    onPickStarter: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val mascot = LocalMaruMascot.current
    val heroRes = MaruMascotResolver.resolveDrawableRes(
        scene = MaruMascotScene.CAMPFIRE_HERO,
        activeClass = mascot.activeClass,
        matchClassLook = mascot.matchClassLook
    )
    val greeting = remember(uiState.activeCharacter?.id, uiState.region, uiState.ruleset) {
        AskMaruPromptAndPersonality.localGreeting(
            activeCharacter = uiState.activeCharacter,
            region = uiState.region,
            ruleset = uiState.ruleset
        )
    }
    val starters = remember(
        uiState.activeCharacter?.id,
        uiState.ahUpgradeScan?.offers?.size,
        uiState.craftGoldOpportunities.size,
        uiState.farmGoldOpportunities.size,
        uiState.marketItems.size,
        askState.includeMemoryContext
    ) {
        AskMaruPromptAndPersonality.starterPrompts(
            hasActiveCharacter = uiState.activeCharacter != null,
            hasUpgrades = !uiState.ahUpgradeScan?.offers.isNullOrEmpty(),
            hasCrafts = uiState.craftGoldOpportunities.isNotEmpty(),
            hasFarms = uiState.farmGoldOpportunities.isNotEmpty(),
            hasMarketData = uiState.marketItems.isNotEmpty(),
            includeMemoryContext = askState.includeMemoryContext
        )
    }

    LazyColumn(
        modifier = modifier.testTag("ask_maru_empty_state"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp)
                    ) {
                        Image(
                            painter = painterResource(heroRes),
                            contentDescription = MaruMascotResolver.contentDescription(
                                MaruMascotScene.CAMPFIRE_HERO,
                                mascot.activeClass,
                                mascot.matchClassLook
                            ),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                        )
                                    )
                                )
                        )
                    }
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Replies stay in memory for this character and reset when cleared or closed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Quick questions",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                starters.forEachIndexed { idx, prompt ->
                    Surface(
                        onClick = { onPickStarter(prompt) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("ask_maru_starter_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WhatMaruKnowsPanel(
    summary: AskMaruKnowledgeSummary,
    modifier: Modifier = Modifier
) {
    // Cap the panel so the conversation stays reachable on short displays (small phones, landscape);
    // sources beyond the cap scroll inside the panel instead of pushing the chat off screen.
    val maxPanelHeight = (LocalConfiguration.current.screenHeightDp * 0.25f).dp.coerceAtLeast(96.dp)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxPanelHeight)
            .testTag("what_maru_knows_panel")
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "What Maru knows",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = summary.compactCountLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText
                )
            }
            Text(
                text = "${summary.characterLabel} · ${summary.realmLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.5f))
            summary.sources.forEach { source ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            source.isStale -> Icons.Filled.Warning
                            source.isAvailable -> Icons.Filled.CheckCircle
                            else -> Icons.Filled.Info
                        },
                        contentDescription = null,
                        tint = when {
                            source.isStale -> MaterialTheme.maruColors.volatilityAmber
                            source.isAvailable -> MaterialTheme.maruColors.dealGreen
                            else -> MaterialTheme.maruColors.mutedText
                        },
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = source.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.widthIn(min = 110.dp)
                    )
                    Text(
                        text = source.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AskMaruOfflineBanner() {
    Surface(
        color = MaterialTheme.maruColors.volatilityAmberContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ask_maru_offline_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.WifiOff,
                contentDescription = null,
                tint = MaterialTheme.maruColors.volatilityAmber,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Offline — Ask Maru needs a connection to reply. All local tabs keep working.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.volatilityAmber
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskMaruMessageItem(
    message: AskMaruMessage,
    onInspectMarketItem: (Int) -> Unit,
    onRetry: (String) -> Unit,
    onFollowUpClick: (String) -> Unit
) {
    if (message.role == AskMaruMessageRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
        return
    }

    if (message.isError) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.maruColors.alertRedContainer.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, MaterialTheme.maruColors.alertRed.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ask_maru_error_bubble")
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
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.maruColors.alertRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = message.errorMessage ?: message.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.maruColors.alertRed,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!message.retryPrompt.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onRetry(message.retryPrompt) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .testTag("ask_maru_retry_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        return
    }

    val answer = message.answer
    if (answer != null) {
        AskMaruValidatedCard(
            answer = answer,
            modelBadge = message.modelShortBadge,
            onInspectMarketItem = onInspectMarketItem,
            onFollowUpClick = onFollowUpClick
        )
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskMaruValidatedCard(
    answer: AskMaruValidatedAnswer,
    modelBadge: String?,
    onInspectMarketItem: (Int) -> Unit,
    onFollowUpClick: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ask_maru_answer_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = answer.headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val copyText = buildString {
                            appendLine(answer.headline)
                            appendLine(answer.summary)
                            answer.recommendations.forEach {
                                appendLine("• ${it.title}: ${it.detail}")
                            }
                            if (answer.caveats.isNotEmpty()) {
                                appendLine("Notes: ${answer.caveats.joinToString(" | ")}")
                            }
                        }.trim()
                        clipboard.setText(AnnotatedString(copyText))
                        copied = true
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Filled.CheckCircle else Icons.Filled.ContentCopy,
                        contentDescription = "Copy Maru's reply",
                        tint = if (copied) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.mutedText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = answer.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (answer.recommendations.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    answer.recommendations.forEach { rec ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = rec.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (rec.detail.isNotBlank()) {
                                    Text(
                                        text = rec.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                rec.itemRef?.let { ref ->
                                    VerifiedItemRefChip(
                                        itemRef = ref,
                                        onClick = { onInspectMarketItem(ref.itemId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (answer.itemRefs.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    answer.itemRefs.forEach { ref ->
                        VerifiedItemRefChip(
                            itemRef = ref,
                            onClick = { onInspectMarketItem(ref.itemId) }
                        )
                    }
                }
            }

            if (answer.caveats.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.maruColors.volatilityAmberContainer.copy(alpha = 0.65f),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    answer.caveats.forEach { caveat ->
                        Text(
                            text = caveat,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.volatilityAmber
                        )
                    }
                }
            }

            if (answer.followUpPrompts.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    answer.followUpPrompts.forEach { followUp ->
                        Surface(
                            onClick = { onFollowUpClick(followUp) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Text(
                                text = followUp,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (!modelBadge.isNullOrBlank()) {
                Text(
                    text = "Via $modelBadge",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText
                )
            }
        }
    }
}

@Composable
private fun VerifiedItemRefChip(
    itemRef: AskMaruItemRef,
    onClick: () -> Unit
) {
    val rarityColor = when (itemRef.rarity) {
        ItemRarity.COMMON -> MaterialTheme.maruColors.rarityCommon
        ItemRarity.UNCOMMON -> MaterialTheme.maruColors.rarityUncommon
        ItemRarity.RARE -> MaterialTheme.maruColors.rarityRare
        ItemRarity.EPIC -> MaterialTheme.maruColors.rarityEpic
        ItemRarity.LEGENDARY -> MaterialTheme.maruColors.rarityLegendary
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, rarityColor.copy(alpha = 0.5f)),
        modifier = Modifier
            .heightIn(min = 32.dp)
            .semantics {
                contentDescription = "Inspect ${itemRef.name}"
            }
            .testTag("ask_maru_item_chip_${itemRef.itemId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = itemRef.name,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = rarityColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!itemRef.localBadge.isNullOrBlank()) {
                Text(
                    text = itemRef.localBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = maruTabularFontFamily(),
                    color = if (itemRef.isStale) MaterialTheme.maruColors.volatilityAmber else MaterialTheme.maruColors.mutedText,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MaruThinkingRow(
    onStop: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ask_maru_thinking")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Maru is checking your notes…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onStop,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("ask_maru_stop_button")
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Stop")
            }
        }
    }
}

@Composable
private fun AskMaruFocusChip(
    focus: AskMaruFocusContext,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Context: ${focus.label ?: focus.originLabel ?: "Selected item"}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(22.dp)
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Clear attached context",
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun AskMaruComposerBar(
    draftText: String,
    isSending: Boolean,
    dailyLimitReached: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.6f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            text = if (dailyLimitReached) {
                                "Daily local limit reached"
                            } else {
                                "Ask about gear, crafting, farms…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = false,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (!isSending && draftText.isNotBlank()) onSend()
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ask_maru_composer_input")
                )
                if (isSending) {
                    Surface(
                        onClick = onStop,
                        shape = CircleShape,
                        color = MaterialTheme.maruColors.alertRedContainer,
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("ask_maru_composer_stop")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Stop,
                                contentDescription = "Stop reply",
                                tint = MaterialTheme.maruColors.alertRed
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = onSend,
                        enabled = draftText.isNotBlank(),
                        shape = CircleShape,
                        color = if (draftText.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("ask_maru_send_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send question to Maru",
                                tint = if (draftText.isNotBlank()) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.maruColors.mutedText
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
