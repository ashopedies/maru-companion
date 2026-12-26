package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttunePrerequisiteMode
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepState
import com.example.data.EvaluatedAttuneStep
import com.example.ui.theme.maruColors

/**
 * Compact Attune card for Campfire.
 *
 * - Fresh verified step: displays eligible dungeon/attunement chains, actual next action, survey
 *   age, and one-tap quest breakdown trigger.
 * - Unsynced character fallback: when Attune definitions are loaded but the active character has
 *   no synced `Attune.lua` record yet, shows eligible starting steps for their level/faction/class
 *   with a clear note to sync `Attune.lua` for live completion tracking.
 * - Stale verified record: withholds any current-action framing on the card and lets the user
 *   open the sheet to inspect the last known step.
 * - Ambiguous match: shows ambiguity status and withholds recommendations.
 * - Unverified definitions (SavedVariables-only): confirms Attune sync + survey age without
 *   guessing quest names or readiness.
 */
private const val MAX_INLINE_ATTUNE_CHIPS = 5

@Composable
fun CampfireAttuneCard(
    evaluation: AttuneCampfireEvaluation,
    onOpenBreakdown: () -> Unit,
    onSync: () -> Unit,
    busySyncing: Boolean,
    modifier: Modifier = Modifier,
    selectedChainId: String? = null,
    onSelectChain: ((String) -> Unit)? = null,
    onSkipChain: ((String) -> Unit)? = null,
    skippedChainCount: Int = 0,
    onRestoreSkippedChains: (() -> Unit)? = null
) {
    if (!evaluation.shouldShowCampfireCard) return

    val verifiedEligiblePool = (evaluation as? AttuneCampfireEvaluation.VerifiedStepAvailable)
        ?.allEligibleChains
        ?.filterNot { it.totalCount > 0 && it.completedCount >= it.totalCount }
        .orEmpty()
    if (evaluation is AttuneCampfireEvaluation.VerifiedStepAvailable && verifiedEligiblePool.isEmpty()) {
        return
    }
    val activeVerified = if (verifiedEligiblePool.isNotEmpty()) {
        if (selectedChainId != null) {
            verifiedEligiblePool.firstOrNull { it.chain.chainId == selectedChainId } ?: verifiedEligiblePool.first()
        } else {
            verifiedEligiblePool.first()
        }
    } else {
        null
    }
    var chainPickerOpen by remember(evaluation) { mutableStateOf(false) }

    val borderColor = when (evaluation) {
        is AttuneCampfireEvaluation.AmbiguousMatch ->
            MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.65f)
        is AttuneCampfireEvaluation.VerifiedStepAvailable -> {
            val current = activeVerified ?: evaluation
            when {
                current.isStale -> MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.55f)
                !current.hasSyncedProgress -> MaterialTheme.maruColors.cardBorder
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            }
        }
        is AttuneCampfireEvaluation.AwaitingVerifiedDefinitions,
        is AttuneCampfireEvaluation.AllLocallySkipped,
        is AttuneCampfireEvaluation.NoXpWorthyRemaining ->
            MaterialTheme.maruColors.cardBorder
        else -> MaterialTheme.maruColors.cardBorder
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("campfire_attune_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (evaluation) {
                is AttuneCampfireEvaluation.AmbiguousMatch -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = "Attune match ambiguous",
                            tint = MaterialTheme.maruColors.volatilityAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Attune match ambiguous",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_attune_ambiguous_status")
                        )
                    }
                    Text(
                        text = evaluation.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("campfire_attune_ambiguous_reason")
                    )
                    Text(
                        text = "Attune step recommendations are withheld until this character can be matched unambiguously.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }

                is AttuneCampfireEvaluation.AwaitingVerifiedDefinitions -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Attune linked · ${evaluation.characterName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("campfire_attune_awaiting_title")
                        )
                    }
                    Text(
                        text = if (evaluation.isStale) {
                            "Stale · ${evaluation.surveyAgeLabel}"
                        } else {
                            evaluation.surveyAgeLabel
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (evaluation.isStale) {
                            MaterialTheme.maruColors.volatilityAmber
                        } else {
                            MaterialTheme.maruColors.mutedText
                        },
                        modifier = Modifier.testTag("campfire_attune_survey_age")
                    )
                    Text(
                        text = "SavedVariables synced (${evaluation.completedStepCount} completed steps recorded). Import the Attune Forever ZIP in Settings to enable dungeon and attunement quest steps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("campfire_attune_awaiting_definitions")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onOpenBreakdown,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("campfire_attune_open_status")
                        ) {
                            Text(
                                text = "Attune status",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                is AttuneCampfireEvaluation.AllLocallySkipped -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("campfire_attune_all_skipped_state"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Attune proposals skipped",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val sampleNames = evaluation.skippedChainNames.take(3).joinToString(", ")
                        val detailText = if (sampleNames.isNotBlank()) {
                            "${evaluation.skippedCount} skipped for this character ($sampleNames)."
                        } else {
                            "${evaluation.skippedCount} skipped for this character."
                        }
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (onRestoreSkippedChains != null) {
                            val displaySkippedCount = maxOf(evaluation.skippedCount, skippedChainCount)
                            OutlinedButton(
                                onClick = onRestoreSkippedChains,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("campfire_attune_restore_skipped_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$displaySkippedCount skipped · Restore",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                is AttuneCampfireEvaluation.NoXpWorthyRemaining -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("campfire_attune_no_xp_worthy_state"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "No XP-worthy attunements remaining",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val detailParts = buildList {
                            if (evaluation.outLeveledCount > 0) {
                                val noun = if (evaluation.outLeveledCount == 1) "chain" else "chains"
                                add("${evaluation.outLeveledCount} grey-XP $noun hidden for Lv ${evaluation.characterLevel}")
                            }
                            if (evaluation.completedCount > 0) {
                                add("${evaluation.completedCount} completed")
                            }
                        }
                        if (detailParts.isNotEmpty()) {
                            Text(
                                text = detailParts.joinToString(" · ") + ".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (skippedChainCount > 0 && onRestoreSkippedChains != null) {
                            OutlinedButton(
                                onClick = onRestoreSkippedChains,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("campfire_attune_restore_skipped_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$skippedChainCount skipped · Restore",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                is AttuneCampfireEvaluation.VerifiedStepAvailable -> {
                    val allChains = remember(evaluation) {
                        evaluation.allEligibleChains.filterNot {
                            it.totalCount > 0 && it.completedCount >= it.totalCount
                        }
                    }
                    if (allChains.isEmpty()) return@Column
                    val current = activeVerified ?: allChains.first()
                    val chainLabels = remember(allChains) {
                        AttuneCampfirePlanner.disambiguatedChainLabels(allChains)
                    }
                    val visibleChains = remember(allChains, current.chain.chainId) {
                        if (allChains.size <= MAX_INLINE_ATTUNE_CHIPS) {
                            allChains
                        } else {
                            val top = allChains.take(MAX_INLINE_ATTUNE_CHIPS)
                            if (top.any { it.chain.chainId == current.chain.chainId }) {
                                top
                            } else {
                                listOf(current) + allChains
                                    .filterNot { it.chain.chainId == current.chain.chainId }
                                    .take(MAX_INLINE_ATTUNE_CHIPS - 1)
                            }
                        }
                    }
                    val overflowCount = (allChains.size - visibleChains.size).coerceAtLeast(0)

                    if (allChains.size > 1 && onSelectChain != null) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("campfire_attune_chain_switcher"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            items(
                                items = visibleChains,
                                key = { it.chain.chainId }
                            ) { candidate ->
                                val selected = candidate.chain.chainId == current.chain.chainId
                                val chipLabel = chainLabels[candidate.chain.chainId] ?: candidate.chain.chainName
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectChain(candidate.chain.chainId) },
                                    label = {
                                        Text(
                                            text = chipLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("campfire_attune_chain_chip_${candidate.chain.chainId}")
                                )
                            }
                            if (overflowCount > 0) {
                                item(key = "attune_more_chains") {
                                    FilterChip(
                                        selected = false,
                                        onClick = { chainPickerOpen = true },
                                        label = {
                                            Text(
                                                text = "More ($overflowCount)",
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        modifier = Modifier.testTag("campfire_attune_more_chains_btn")
                                    )
                                }
                            }
                        }
                    }

                    if (chainPickerOpen && allChains.size > 1 && onSelectChain != null) {
                        CampfireAttuneChainPickerSheet(
                            chains = allChains,
                            chainLabels = chainLabels,
                            selectedChainId = current.chain.chainId,
                            onSelectChain = { id ->
                                chainPickerOpen = false
                                onSelectChain(id)
                            },
                            onDismiss = { chainPickerOpen = false }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            current.chain.iconName?.let { chainIcon ->
                                WowIconBadge(
                                    iconName = chainIcon,
                                    size = 24.dp,
                                    cornerRadius = 6.dp,
                                    borderColor = MaterialTheme.maruColors.cardBorder,
                                    contentDescription = null,
                                    iconTestTag = "campfire_attune_chain_icon_${current.chain.chainId}",
                                    fallback = {
                                        Icon(
                                            imageVector = Icons.Rounded.Explore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                )
                            }
                            Text(
                                text = chainLabels[current.chain.chainId] ?: current.chain.chainName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("campfire_attune_chain_name")
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                current.hasAlternativePaths && current.alternativePathCount > 1 ->
                                    "Choose 1 of ${current.alternativePathCount}"
                                current.hasAlternativePaths ->
                                    "Choose 1 path"
                                current.hasSyncedProgress ->
                                    "${current.completedCount}/${current.totalCount} done"
                                else ->
                                    "Lv ${current.chain.minLevel}+ · ${current.totalCount} steps"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("campfire_attune_progress_count")
                        )
                    }

                    if (current.isStale) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Stale Attune survey",
                                tint = MaterialTheme.maruColors.volatilityAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Stale · ${current.surveyAgeLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.maruColors.volatilityAmber,
                                modifier = Modifier.testTag("campfire_attune_survey_age")
                            )
                        }
                        Text(
                            text = "Attune data is out of date. Refresh Attune.lua before acting, or open the breakdown to view the last known step.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("campfire_attune_stale_notice")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onOpenBreakdown,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("campfire_attune_open_breakdown")
                            ) {
                                Text(
                                    text = "Last known step",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            TextButton(
                                onClick = onSync,
                                enabled = !busySyncing,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("campfire_attune_refresh_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (busySyncing) "Syncing…" else "Refresh",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            if (onSkipChain != null) {
                                TextButton(
                                    onClick = { onSkipChain(current.chain.chainId) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("campfire_attune_skip_btn")
                                ) {
                                    Text(
                                        text = "Skip",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        val nextActionLine = when {
                            !current.recommendationHeadline.isNullOrBlank() ->
                                current.recommendationHeadline
                            current.hasAlternativePaths && current.readyAlternativeCount > 1 ->
                                "Choose one path · ${current.readyAlternativeCount} available"
                            else -> {
                                val headlinePrefix = if (current.hasSyncedProgress) "Next" else "Start"
                                val nextEvaluated = current.steps.firstOrNull { it.step.stepKey == current.nextStep.stepKey }
                                val qualifier = nextEvaluated?.pathQualifier
                                if (qualifier != null) {
                                    "$headlinePrefix: ${current.nextStep.questTitle} ($qualifier)"
                                } else {
                                    formatAttuneStepHeadline(
                                        prefix = headlinePrefix,
                                        title = current.nextStep.questTitle,
                                        actionSummary = current.nextStep.actionSummary
                                    )
                                }
                            }
                        }
                        Text(
                            text = nextActionLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_attune_next_action")
                        )
                        current.recommendationNote?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("campfire_attune_recommendation_note")
                            )
                        }
                        if (!current.hasSyncedProgress) {
                            val who = current.characterName.ifBlank { "this character" }
                            val levelNote = if (current.characterLevel > 0) "Lv ${current.characterLevel} " else ""
                            Text(
                                text = "No Attune.lua progress synced for $who yet. Showing ${levelNote}starting steps — sync Attune.lua in Settings to track completed quests.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("campfire_attune_unsynced_notice")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = current.surveyAgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("campfire_attune_survey_age")
                            )
                            if (onSkipChain != null) {
                                TextButton(
                                    onClick = { onSkipChain(current.chain.chainId) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("campfire_attune_skip_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Skip",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(
                                onClick = onOpenBreakdown,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("campfire_attune_open_breakdown")
                            ) {
                                Text(
                                    text = "Quest breakdown",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    if (skippedChainCount > 0 && onRestoreSkippedChains != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onRestoreSkippedChains,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .heightIn(min = 32.dp)
                                    .testTag("campfire_attune_restore_skipped_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "$skippedChainCount skipped · Restore",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CampfireAttuneChainPickerSheet(
    chains: List<AttuneCampfireEvaluation.VerifiedStepAvailable>,
    chainLabels: Map<String, String>,
    selectedChainId: String,
    onSelectChain: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("campfire_attune_chain_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Attune chains (${chains.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.7f))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .testTag("campfire_attune_picker_list"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(
                    items = chains,
                    key = { it.chain.chainId }
                ) { candidate ->
                    val isSelected = candidate.chain.chainId == selectedChainId
                    val label = chainLabels[candidate.chain.chainId] ?: candidate.chain.chainName
                    val meta = when {
                        candidate.hasAlternativePaths ->
                            "Choose 1 path · Lv ${candidate.chain.minLevel}+"
                        candidate.hasSyncedProgress ->
                            "${candidate.completedCount}/${candidate.totalCount} done · Lv ${candidate.chain.minLevel}+"
                        else ->
                            "Lv ${candidate.chain.minLevel}+ · ${candidate.totalCount} steps"
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.25.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.maruColors.cardBorder
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChain(candidate.chain.chainId) }
                            .testTag("campfire_attune_picker_row_${candidate.chain.chainId}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WowIconBadge(
                                iconName = candidate.chain.iconName,
                                size = 32.dp,
                                cornerRadius = 8.dp,
                                borderColor = if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.maruColors.cardBorder
                                },
                                contentDescription = null,
                                iconTestTag = "campfire_attune_picker_icon_${candidate.chain.chainId}",
                                fallback = {
                                    Icon(
                                        imageVector = Icons.Rounded.Explore,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.mutedText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One-tap quest breakdown modal sheet for verified Attune chains.
 *
 * When [evaluation.isStale] is true, frames the active step explicitly as "Last known step"
 * instead of presenting it as a current action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampfireAttuneBreakdownSheet(
    evaluation: AttuneCampfireEvaluation.VerifiedStepAvailable,
    onDismiss: () -> Unit,
    onSync: () -> Unit,
    busySyncing: Boolean,
    selectedChainId: String? = null,
    onSelectChain: ((String) -> Unit)? = null,
    onSkipChain: ((String) -> Unit)? = null,
    skippedChainCount: Int = 0,
    onRestoreSkippedChains: (() -> Unit)? = null
) {
    val allChains = remember(evaluation) {
        evaluation.allEligibleChains
            .filterNot { it.totalCount > 0 && it.completedCount >= it.totalCount }
    }
    if (allChains.isEmpty()) return
    val current = if (selectedChainId != null) {
        allChains.firstOrNull { it.chain.chainId == selectedChainId } ?: allChains.first()
    } else {
        allChains.first()
    }
    val chainLabels = remember(allChains) {
        AttuneCampfirePlanner.disambiguatedChainLabels(allChains)
    }
    val stepIndexByTitle = buildMap {
        current.steps.forEachIndexed { idx, evaluated ->
            val norm = evaluated.step.questTitle.trim().lowercase()
            if (norm.isNotEmpty() && norm !in this) {
                put(norm, idx + 1)
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("campfire_attune_breakdown_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (allChains.size > 1 && onSelectChain != null) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campfire_attune_sheet_chain_switcher"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    items(
                        items = allChains,
                        key = { it.chain.chainId }
                    ) { candidate ->
                        val selected = candidate.chain.chainId == current.chain.chainId
                        val chipLabel = chainLabels[candidate.chain.chainId] ?: candidate.chain.chainName
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectChain(candidate.chain.chainId) },
                            label = {
                                Text(
                                    text = chipLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("campfire_attune_sheet_chain_chip_${candidate.chain.chainId}")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        current.chain.iconName?.let { chainIcon ->
                            WowIconBadge(
                                iconName = chainIcon,
                                size = 32.dp,
                                cornerRadius = 8.dp,
                                borderColor = MaterialTheme.maruColors.cardBorder,
                                contentDescription = null,
                                iconTestTag = "campfire_attune_sheet_chain_icon_${current.chain.chainId}",
                                fallback = {
                                    Icon(
                                        imageVector = Icons.Rounded.Explore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }
                        Text(
                            text = chainLabels[current.chain.chainId] ?: current.chain.chainName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("campfire_attune_sheet_title")
                        )
                    }
                    if (onSkipChain != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = { onSkipChain(current.chain.chainId) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("campfire_attune_sheet_skip_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Skip",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    text = when {
                        current.hasAlternativePaths && current.alternativePathCount > 1 ->
                            "Choose 1 of ${current.alternativePathCount} paths · ${current.surveyAgeLabel}"
                        current.hasAlternativePaths ->
                            "Choose one path · ${current.surveyAgeLabel}"
                        current.hasSyncedProgress ->
                            "${current.completedCount} of ${current.totalCount} verified steps complete · ${current.surveyAgeLabel}"
                        else ->
                            "${current.totalCount} verified steps · ${current.surveyAgeLabel}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (current.isStale) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("campfire_attune_sheet_meta")
                )
                if (!current.isStale) {
                    current.recommendationNote?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("campfire_attune_sheet_recommendation_note")
                        )
                    }
                }
            }

            if (current.isStale) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campfire_attune_sheet_stale_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Last known step (stale survey)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.maruColors.volatilityAmber
                        )
                        Text(
                            text = "${formatAttuneStepHeadline("Last known step", current.nextStep.questTitle, current.nextStep.actionSummary)}. Refresh Attune.lua to confirm whether this is still current.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_attune_sheet_last_known_step")
                        )
                        OutlinedButton(
                            onClick = onSync,
                            enabled = !busySyncing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("campfire_attune_sheet_refresh_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (busySyncing) "Syncing…" else "Refresh Linked Lua Files",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            } else if (!current.hasSyncedProgress) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campfire_attune_sheet_unsynced_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val who = current.characterName.ifBlank { "This character" }
                        Text(
                            text = "No Attune.lua progress synced for $who yet. Showing starting steps for your level, class, and faction.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onSync,
                            enabled = !busySyncing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("campfire_attune_sheet_refresh_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (busySyncing) "Syncing…" else "Refresh Linked Lua Files",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.7f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                current.steps.forEachIndexed { idx, evaluated ->
                    AttuneStepBreakdownRow(
                        index = idx + 1,
                        evaluated = evaluated,
                        isStale = current.isStale,
                        stepIndexByTitle = stepIndexByTitle
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Verified against ${current.chain.verifiedSource}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.weight(1f)
                )
                if (skippedChainCount > 0 && onRestoreSkippedChains != null) {
                    TextButton(
                        onClick = onRestoreSkippedChains,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .testTag("campfire_attune_sheet_restore_skipped_btn")
                    ) {
                        Text(
                            text = "$skippedChainCount skipped · Restore",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_INLINE_PREREQ_TITLE_LEN = 44

internal fun formatAttunePrerequisiteLabel(
    missingPrereqTitles: List<String>,
    stepIndexByTitle: Map<String, Int>,
    prerequisiteMode: AttunePrerequisiteMode = AttunePrerequisiteMode.ALL
): String {
    if (missingPrereqTitles.isEmpty()) return "Prerequisites incomplete"
    val formatted = missingPrereqTitles.mapNotNull { rawTitle ->
        val clean = rawTitle.trim()
        if (clean.isEmpty()) return@mapNotNull null
        if (clean.length <= MAX_INLINE_PREREQ_TITLE_LEN) {
            clean
        } else {
            val stepNum = stepIndexByTitle[clean.lowercase()]
            if (stepNum != null) {
                "Step $stepNum"
            } else {
                clean.take(MAX_INLINE_PREREQ_TITLE_LEN - 1).trimEnd() + "…"
            }
        }
    }
    return if (formatted.isNotEmpty()) {
        if (prerequisiteMode == AttunePrerequisiteMode.ANY && formatted.size > 1) {
            "Requires any of: ${formatted.joinToString(", ")}"
        } else {
            "Requires ${formatted.joinToString(", ")}"
        }
    } else {
        "Prerequisites incomplete"
    }
}

internal fun buildConciseAttuneStepDescription(step: AttuneStepDefinition): String? {
    val title = step.questTitle.trim()
    val summary = step.actionSummary.trim()
    if (summary.isEmpty()) return null
    if (summary.equals(title, ignoreCase = true)) return null
    // Fallback: If title is unusually long (>= 45 chars) and summary contains title, condense to actionable verb
    // while keeping legitimate quest titles intact.
    if (title.length >= 45 && summary.contains(title, ignoreCase = true)) {
        val zoneSuffix = step.zoneName?.takeIf { it.isNotBlank() }?.let { " in $it" }.orEmpty()
        return when (step.stepKind) {
            AttuneStepKind.CLICK -> "Interact$zoneSuffix"
            AttuneStepKind.INTERACT -> "Talk to NPC$zoneSuffix"
            AttuneStepKind.KILL -> "Defeat target$zoneSuffix"
            AttuneStepKind.ITEM -> "Obtain item$zoneSuffix"
            AttuneStepKind.QUEST, AttuneStepKind.PICK_UP, AttuneStepKind.TURN_IN -> summary
            AttuneStepKind.TRAVEL -> "Travel$zoneSuffix"
            AttuneStepKind.ATTUNE -> "Complete prerequisite attunement"
            AttuneStepKind.OBJECTIVE -> "Complete objective$zoneSuffix"
            AttuneStepKind.REP -> "Reach required reputation$zoneSuffix"
            AttuneStepKind.LEVEL -> "Reach level ${step.minLevel}"
            AttuneStepKind.END, null -> step.zoneName?.takeIf { it.isNotBlank() }?.let { "Objective in $it" }
        }
    }
    // Clean redundant trailing location if it repeats the step's zoneName
    val cleanSummary = if (!step.zoneName.isNullOrBlank() && summary.endsWith(" in ${step.zoneName}", ignoreCase = true)) {
        summary.substring(0, summary.length - " in ${step.zoneName}".length).trim()
    } else {
        summary
    }
    if (cleanSummary.equals(title, ignoreCase = true)) return null
    return cleanSummary
}

@Composable
private fun AttuneStepBreakdownRow(
    index: Int,
    evaluated: EvaluatedAttuneStep,
    isStale: Boolean,
    stepIndexByTitle: Map<String, Int>
) {
    val step = evaluated.step
    val isHighlighted = evaluated.state == AttuneStepState.READY_NEXT && !evaluated.isReputationGoal
    val isInlineBadge = evaluated.state == AttuneStepState.DONE ||
        (evaluated.state == AttuneStepState.READY_NEXT && !evaluated.isReputationGoal)
    val statusLabel = when (evaluated.state) {
        AttuneStepState.DONE -> "Done"
        AttuneStepState.READY_NEXT -> when {
            isStale -> "Last known step"
            evaluated.isReputationGoal -> "Reputation goal"
            evaluated.isRecommended && evaluated.isAlternativePath -> "Recommended"
            evaluated.isAlternativePath -> "Alternative"
            else -> "Next step"
        }
        AttuneStepState.LOCKED_LEVEL -> "Requires Lv ${step.minLevel}"
        AttuneStepState.LOCKED_PREREQ ->
            formatAttunePrerequisiteLabel(
                missingPrereqTitles = evaluated.missingPrereqTitles,
                stepIndexByTitle = stepIndexByTitle,
                prerequisiteMode = evaluated.prerequisiteMode
            )
    }
    val statusColor = when (evaluated.state) {
        AttuneStepState.DONE -> MaterialTheme.maruColors.dealGreen
        AttuneStepState.READY_NEXT -> when {
            isStale -> MaterialTheme.maruColors.volatilityAmber
            evaluated.isReputationGoal -> MaterialTheme.maruColors.mutedText
            else -> MaterialTheme.colorScheme.primary
        }
        AttuneStepState.LOCKED_LEVEL, AttuneStepState.LOCKED_PREREQ -> MaterialTheme.maruColors.mutedText
    }
    val icon = when (evaluated.state) {
        AttuneStepState.DONE -> Icons.Rounded.CheckCircle
        AttuneStepState.READY_NEXT -> when {
            isStale || evaluated.isReputationGoal -> Icons.Rounded.Schedule
            else -> Icons.Rounded.PlayArrow
        }
        AttuneStepState.LOCKED_LEVEL, AttuneStepState.LOCKED_PREREQ -> Icons.Rounded.Lock
    }
    val conciseDescription = buildConciseAttuneStepDescription(step)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isHighlighted) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
        },
        border = BorderStroke(
            width = if (isHighlighted) 1.25.dp else 1.dp,
            color = if (isHighlighted) statusColor.copy(alpha = 0.6f) else MaterialTheme.maruColors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("campfire_attune_step_row_${step.stepKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (step.iconName != null) {
                WowIconBadge(
                    iconName = step.iconName,
                    size = 28.dp,
                    cornerRadius = 7.dp,
                    borderColor = statusColor.copy(alpha = 0.65f),
                    contentDescription = statusLabel,
                    iconTestTag = "campfire_attune_step_icon_${step.stepKey}",
                    modifier = Modifier.padding(top = 1.dp),
                    fallback = {
                        Icon(
                            imageVector = icon,
                            contentDescription = statusLabel,
                            tint = statusColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = statusLabel,
                    tint = statusColor,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    val displayTitle = evaluated.pathQualifier?.let { qualifier ->
                        "${step.questTitle} ($qualifier)"
                    } ?: step.questTitle
                    Text(
                        text = "$index. $displayTitle",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("campfire_attune_step_title_${step.stepKey}")
                    )
                    if (isInlineBadge) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .testTag("campfire_attune_step_status_${step.stepKey}")
                        )
                    }
                }
                if (!isInlineBadge) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("campfire_attune_step_status_${step.stepKey}")
                    )
                }
                if (!conciseDescription.isNullOrBlank()) {
                    Text(
                        text = conciseDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("campfire_attune_step_desc_${step.stepKey}")
                    )
                }
                val directionsText = step.directions?.trim()?.takeIf {
                    it.isNotEmpty() &&
                        !it.equals(conciseDescription, ignoreCase = true) &&
                        !it.equals(step.questTitle, ignoreCase = true)
                }
                if (!directionsText.isNullOrBlank()) {
                    Text(
                        text = directionsText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("campfire_attune_step_directions_${step.stepKey}")
                    )
                }
                val hintParts = buildList {
                    if (step.minLevel > 1) add("Lv ${step.minLevel}+")
                    step.giverHint
                        ?.takeIf { it.isNotBlank() && !(step.stepKind == AttuneStepKind.REP && it.trim().toIntOrNull() != null) }
                        ?.let { add(it) }
                }
                if (hintParts.isNotEmpty()) {
                    Text(
                        text = hintParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
        }
    }
}

private fun formatAttuneStepHeadline(prefix: String, title: String, actionSummary: String): String {
    val cleanTitle = title.trim()
    val cleanAction = actionSummary.trim()
    return if (cleanTitle.isEmpty() || cleanAction.contains(cleanTitle, ignoreCase = true)) {
        "$prefix: $cleanAction"
    } else {
        "$prefix: $cleanTitle — $cleanAction"
    }
}

/**
 * Status sheet shown when Attune.lua progress is linked before the user has imported a Forever
 * Attune ZIP in Settings. Offers a direct shortcut to import the ZIP without leaving Campfire.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampfireAttuneStatusSheet(
    evaluation: AttuneCampfireEvaluation.AwaitingVerifiedDefinitions,
    onDismiss: () -> Unit,
    onImportAttuneZip: (() -> Unit)?,
    onSync: () -> Unit,
    busySyncing: Boolean
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("campfire_attune_status_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Attune status · ${evaluation.characterName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("campfire_attune_status_sheet_title")
                )
                Text(
                    text = buildString {
                        if (evaluation.isStale) append("Stale · ")
                        append(evaluation.surveyAgeLabel)
                        append(" · ${evaluation.completedStepCount} completed steps recorded")
                        evaluation.addonVersion?.takeIf { it.isNotBlank() }?.let { append(" · save v$it") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (evaluation.isStale) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Text(
                text = "Your Attune.lua progress is linked and saved locally. Import the official CurseForge Attune Forever ZIP (e.g. Attune-Forever-v16001-52.zip) to verify dungeon and attunement quest names, level gates, and prerequisites. Importing definitions never clears your linked progress.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (onImportAttuneZip != null) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onImportAttuneZip()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("campfire_attune_import_zip_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Import Attune ZIP",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            TextButton(
                onClick = onSync,
                enabled = !busySyncing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("campfire_attune_status_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (busySyncing) "Syncing…" else "Refresh Linked Lua Files",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}
