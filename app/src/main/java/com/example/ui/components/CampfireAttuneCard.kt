package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneStepState
import com.example.data.EvaluatedAttuneStep
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily

/**
 * Compact Attune card for Campfire.
 *
 * - Fresh verified step: displays chain name, actual next action, survey age, and one-tap
 *   quest breakdown trigger.
 * - Stale verified record: withholds any current-action framing on the card and lets the user
 *   open the sheet to inspect the last known step.
 * - Ambiguous match: shows ambiguity status and withholds recommendations.
 * - Unverified definitions (SavedVariables-only): confirms Attune sync + survey age without
 *   guessing quest names or readiness.
 */
@Composable
fun CampfireAttuneCard(
    evaluation: AttuneCampfireEvaluation,
    onOpenBreakdown: () -> Unit,
    onSync: () -> Unit,
    busySyncing: Boolean,
    modifier: Modifier = Modifier
) {
    if (!evaluation.shouldShowCampfireCard) return

    val borderColor = when (evaluation) {
        is AttuneCampfireEvaluation.AmbiguousMatch ->
            MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.65f)
        is AttuneCampfireEvaluation.VerifiedStepAvailable ->
            if (evaluation.isStale) {
                MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            }
        is AttuneCampfireEvaluation.AwaitingVerifiedDefinitions ->
            MaterialTheme.maruColors.cardBorder
        else -> MaterialTheme.maruColors.cardBorder
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("campfire_attune_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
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
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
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
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                        color = if (evaluation.isStale) {
                            MaterialTheme.maruColors.volatilityAmber
                        } else {
                            MaterialTheme.maruColors.mutedText
                        },
                        modifier = Modifier.testTag("campfire_attune_survey_age")
                    )
                    Text(
                        text = "SavedVariables synced (${evaluation.completedStepCount} completed steps recorded). Import the Attune Forever ZIP in Settings to enable Blackrock Depths Key quest steps.",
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
                            Text("Attune status")
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                is AttuneCampfireEvaluation.VerifiedStepAvailable -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = evaluation.chain.chainName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("campfire_attune_chain_name")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${evaluation.completedCount}/${evaluation.totalCount} done",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.maruColors.mutedText,
                            modifier = Modifier.testTag("campfire_attune_progress_count")
                        )
                    }

                    if (evaluation.isStale) {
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
                                text = "Stale · ${evaluation.surveyAgeLabel}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                Text(if (busySyncing) "Syncing…" else "Refresh")
                            }
                        }
                    } else {
                        val nextActionLine = formatAttuneStepHeadline("Next", evaluation.nextStep.questTitle, evaluation.nextStep.actionSummary)
                        Text(
                            text = nextActionLine,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_attune_next_action")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = evaluation.surveyAgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.maruColors.mutedText,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("campfire_attune_survey_age")
                            )
                            TextButton(
                                onClick = onOpenBreakdown,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("campfire_attune_open_breakdown")
                            ) {
                                Text("Quest breakdown")
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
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

/**
 * One-tap quest breakdown modal sheet for a verified Attune chain.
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
                .testTag("campfire_attune_breakdown_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = evaluation.chain.chainName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("campfire_attune_sheet_title")
                )
                Text(
                    text = "${evaluation.completedCount} of ${evaluation.totalCount} verified steps complete · ${evaluation.surveyAgeLabel}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                    color = if (evaluation.isStale) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("campfire_attune_sheet_meta")
                )
            }

            if (evaluation.isStale) {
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
                            text = "${formatAttuneStepHeadline("Last known step", evaluation.nextStep.questTitle, evaluation.nextStep.actionSummary)}. Refresh Attune.lua to confirm whether this is still current.",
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
                            Text(if (busySyncing) "Syncing…" else "Refresh Linked Lua Files")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.7f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                evaluation.steps.forEachIndexed { idx, evaluated ->
                    AttuneStepBreakdownRow(
                        index = idx + 1,
                        evaluated = evaluated,
                        isStale = evaluation.isStale
                    )
                }
            }

            Text(
                text = "Verified against ${evaluation.chain.verifiedSource}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.mutedText,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun AttuneStepBreakdownRow(
    index: Int,
    evaluated: EvaluatedAttuneStep,
    isStale: Boolean
) {
    val step = evaluated.step
    val isHighlighted = evaluated.state == AttuneStepState.READY_NEXT
    val statusLabel = when (evaluated.state) {
        AttuneStepState.DONE -> "Done"
        AttuneStepState.READY_NEXT -> if (isStale) "Last known step" else "Next step"
        AttuneStepState.LOCKED_LEVEL -> "Requires Lv ${step.minLevel}"
        AttuneStepState.LOCKED_PREREQ -> {
            val missing = evaluated.missingPrereqTitles.joinToString(", ")
            if (missing.isNotBlank()) "Requires $missing" else "Prerequisites incomplete"
        }
    }
    val statusColor = when (evaluated.state) {
        AttuneStepState.DONE -> MaterialTheme.maruColors.dealGreen
        AttuneStepState.READY_NEXT -> if (isStale) MaterialTheme.maruColors.volatilityAmber else MaterialTheme.colorScheme.primary
        AttuneStepState.LOCKED_LEVEL, AttuneStepState.LOCKED_PREREQ -> MaterialTheme.maruColors.mutedText
    }
    val icon = when (evaluated.state) {
        AttuneStepState.DONE -> Icons.Rounded.CheckCircle
        AttuneStepState.READY_NEXT -> if (isStale) Icons.Rounded.Schedule else Icons.Rounded.PlayArrow
        AttuneStepState.LOCKED_LEVEL, AttuneStepState.LOCKED_PREREQ -> Icons.Rounded.Lock
    }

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
            Icon(
                imageVector = icon,
                contentDescription = statusLabel,
                tint = statusColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$index. ${step.questTitle}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        modifier = Modifier.testTag("campfire_attune_step_status_${step.stepKey}")
                    )
                }
                Text(
                    text = step.actionSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val hintParts = buildList {
                    if (step.minLevel > 1) add("Lv ${step.minLevel}+")
                    step.giverHint?.takeIf { it.isNotBlank() }?.let { add(it) }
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
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                    color = if (evaluation.isStale) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Text(
                text = "Your Attune.lua progress is linked and saved locally. Import the official CurseForge Attune Forever ZIP (e.g. Attune-Forever-v16001-52.zip) to verify Blackrock Depths Key quest names, level gates, and prerequisites. Importing definitions never clears your linked progress.",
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
                    Text("Import Attune ZIP")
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
                Text(if (busySyncing) "Syncing…" else "Refresh Linked Lua Files")
            }

            Spacer(modifier = Modifier.size(8.dp))
        }
    }
}
