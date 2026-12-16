package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketRadarPreferences
import com.example.domain.formatGoldCompact
import com.example.ui.theme.maruColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Collapsible Market Radar card showing live Auction House snipe (buy low) and spike (sell high)
 * opportunities relative to rolling 7-day baseline medians, with sensitivity presets,
 * tap-to-inspect, and one-tap pin / 12h snooze controls.
 */
@Composable
fun MarketRadarCard(
    summary: MarketAlertSummary,
    preferences: MarketRadarPreferences,
    onInspectItem: (Int) -> Unit,
    onSelectSensitivity: (MarketAlertSensitivity) -> Unit,
    onTogglePin: (Int) -> Unit,
    onSnoozeItem: (Int) -> Unit,
    onClearSnoozes: () -> Unit,
    modifier: Modifier = Modifier,
    initialExpanded: Boolean = true
) {
    val reducedMotion = rememberReducedMotion()
    var expanded by rememberSaveable { mutableStateOf(initialExpanded) }
    val badgeTint = when {
        summary.snipeCount > 0 -> MaterialTheme.maruColors.dealGreen
        summary.spikeCount > 0 -> MaterialTheme.maruColors.volatilityAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    MaruCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("market_radar_card"),
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (expanded) "Collapse Market Radar" else "Expand Market Radar"
                    ) {
                        expanded = !expanded
                    }
                    .testTag("market_radar_toggle_header"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Watch alerts",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = summary.compactCountLabel(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("market_radar_count_label")
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse Market Radar" else "Expand Market Radar",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .testTag("market_radar_toggle_chevron")
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                exit = if (reducedMotion) ExitTransition.None else fadeOut() + shrinkVertically()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("market_radar_expanded_body")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MarketAlertSensitivity.entries.forEach { preset ->
                            FilterChip(
                                selected = preferences.sensitivity == preset,
                                onClick = { onSelectSensitivity(preset) },
                                label = {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("radar_sensitivity_${preset.storageKey}")
                            )
                        }
                    }

                    if (summary.alerts.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            summary.alerts.forEachIndexed { idx, alert ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.5f)
                                    )
                                }
                                MarketRadarAlertRow(
                                    alert = alert,
                                    onInspect = { onInspectItem(alert.itemId) },
                                    onTogglePin = { onTogglePin(alert.itemId) },
                                    onSnooze = { onSnoozeItem(alert.itemId) }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = when {
                                summary.snoozedCount > 0 ->
                                    "All matching ${summary.sensitivity.label.lowercase()} Watch alerts are snoozed."
                                preferences.pinnedItemIds.isNotEmpty() ->
                                    "Watching ${preferences.pinnedItemIds.size} ${if (preferences.pinnedItemIds.size == 1) "item" else "items"} · no ${summary.sensitivity.label.lowercase()} price swings right now."
                                else ->
                                    "No ${summary.sensitivity.label.lowercase()} Watch price swings right now."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("market_radar_empty_message")
                        )
                    }

                    if (summary.snoozedCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${summary.snoozedCount} snoozed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = onClearSnoozes,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("radar_clear_snoozes_button")
                            ) {
                                Text("Restore")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketRadarAlertRow(
    alert: MarketAlert,
    onInspect: () -> Unit,
    onTogglePin: () -> Unit,
    onSnooze: () -> Unit
) {
    val accent = when (alert.kind) {
        MarketAlertKind.SNIPE -> MaterialTheme.maruColors.dealGreen
        MarketAlertKind.SPIKE -> MaterialTheme.maruColors.volatilityAmber
    }
    val kindIcon = when (alert.kind) {
        MarketAlertKind.SNIPE -> Icons.AutoMirrored.Rounded.TrendingDown
        MarketAlertKind.SPIKE -> Icons.AutoMirrored.Rounded.TrendingUp
    }
    val pct = alert.pctVsBaseline.roundToInt()
    val signedPct = if (pct >= 0) "+$pct%" else "$pct%"
    val signedDelta = "${if (alert.deltaCopper >= 0L) "+" else "-"}${formatGoldCompact(abs(alert.deltaCopper))}"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onInspect)
            .padding(vertical = 4.dp)
            .testTag("radar_alert_row_${alert.itemId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = kindIcon,
            contentDescription = "${alert.kind.label}: ${alert.kind.actionHint}",
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = alert.itemName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (alert.isPinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned on radar",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(
                text = "${alert.kind.label} · ${formatGoldCompact(alert.currentBuyoutCopper)} ($signedPct ${alert.baselineSource.shortLabel} · $signedDelta)",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            alert.craftContext?.let { ctx ->
                val marginPart = ctx.craftMarginCopper?.let { margin ->
                    val sign = if (margin >= 0L) "+" else "-"
                    " · $sign${formatGoldCompact(abs(margin))} craft"
                }.orEmpty()
                val prefix = if (ctx.isReagentForRecipe) "Reagent for" else "Craft"
                Text(
                    text = "$prefix ${ctx.recipeName}$marginPart",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(
            onClick = onTogglePin,
            modifier = Modifier.testTag("radar_pin_${alert.itemId}")
        ) {
            Icon(
                imageVector = if (alert.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                contentDescription = if (alert.isPinned) {
                    "Unpin ${alert.itemName} from radar"
                } else {
                    "Pin ${alert.itemName} on radar"
                },
                tint = if (alert.isPinned) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onSnooze,
            modifier = Modifier.testTag("radar_snooze_${alert.itemId}")
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsOff,
                contentDescription = "Snooze ${alert.itemName} alert for 12 hours",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Single-line Market Radar banner for non-Market Gold tabs so players can spot active
 * snipes or spikes at a glance and jump straight into Market.
 */
@Composable
fun MarketRadarStrip(
    summary: MarketAlertSummary,
    onOpenMarketRadar: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (summary.isEmpty) return
    val top = summary.alerts.first()
    val pct = top.pctVsBaseline.roundToInt()
    val signedPct = if (pct >= 0) "+$pct%" else "$pct%"
    val accent = when (top.kind) {
        MarketAlertKind.SNIPE -> MaterialTheme.maruColors.dealGreen
        MarketAlertKind.SPIKE -> MaterialTheme.maruColors.volatilityAmber
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenMarketRadar)
            .testTag("make_gold_radar_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Radar,
                contentDescription = "Market Radar active alerts",
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Watch · ${summary.compactCountLabel()}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = "· ${top.itemName} $signedPct",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
