package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.domain.GearCategoryFilter
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.StatCapStatus
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruSegmentedButtonColors
import com.example.ui.theme.maruTabularFontFamily
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CompactStatCapsSummary(
    statCaps: List<StatCapStatus>,
    targetLevel: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gear_cap_summary"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = GearUpgradeBrowser.simCapSummaryTitle(statCaps),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
                    .testTag("gear_cap_summary_title")
            )
            Text(
                text = "Lv $targetLevel",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp)
            )
            Surface(
                onClick = onToggleExpanded,
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.testTag("gear_cap_bars_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (expanded) "Hide bars" else "Bars",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse stat cap bars" else "Expand stat cap bars",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("gear_cap_inline_summary"),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            statCaps.filter { it.showInCollapsed }.forEach { cap ->
                val tone = when {
                    cap.isUnavailable -> MaterialTheme.colorScheme.onSurfaceVariant
                    cap.isUnderCap -> MaterialTheme.maruColors.alertRed
                    cap.isOverCap -> MaterialTheme.maruColors.volatilityAmber
                    else -> MaterialTheme.maruColors.dealGreen
                }
                val compactLabel = cap.label
                    .replace(" (Shocks/Spells)", " (Spell)")
                    .replace(" (Judgements)", " (Judge)")
                    .replace(" Target", "")
                    .replace(" Goal", "")
                    .replace(" Cap", "")
                val isRaw = cap.isRawNumber ||
                    cap.label.contains("MP5", ignoreCase = true) ||
                    cap.label.contains("Defense", ignoreCase = true)
                val valueText = when {
                    cap.isUnavailable -> "—"
                    isRaw -> "${String.format(Locale.US, "%.0f", cap.currentPct)}/${String.format(Locale.US, "%.0f", cap.capPct)}"
                    cap.sourceLabel == "Gear only" -> "${String.format(Locale.US, "%.1f", cap.currentPct)}/${String.format(Locale.US, "%.0f", cap.capPct)}% (gear)"
                    else -> "${String.format(Locale.US, "%.1f", cap.currentPct)}/${String.format(Locale.US, "%.0f", cap.capPct)}%"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = compactLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                        fontWeight = FontWeight.Bold,
                        color = tone
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .testTag("gear_cap_bars_expanded"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                statCaps.forEach { cap ->
                    val rawProgress = if (cap.isUnavailable) {
                        0f
                    } else {
                        (cap.currentPct / cap.capPct.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                    }
                    val animatedProgress by animateFloatAsState(
                        targetValue = rawProgress,
                        animationSpec = if (reducedMotion) snap() else tween(420, easing = FastOutSlowInEasing),
                        label = "sim_cap_bar_${cap.label}"
                    )
                    val barColor = when {
                        cap.isUnavailable -> MaterialTheme.colorScheme.onSurfaceVariant
                        cap.isUnderCap -> MaterialTheme.maruColors.alertRed
                        cap.isOverCap -> MaterialTheme.maruColors.volatilityAmber
                        else -> MaterialTheme.maruColors.dealGreen
                    }
                    val isRaw = cap.isRawNumber ||
                        cap.label.contains("MP5", ignoreCase = true) ||
                        cap.label.contains("Defense", ignoreCase = true)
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
                            if (cap.isUnavailable) {
                                Text(
                                    text = "— · ${cap.statusText}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                    color = barColor,
                                    fontWeight = FontWeight.Medium
                                )
                            } else {
                                AnimatedRollUpMetricText(
                                    value = cap.currentPct,
                                    formatter = { v ->
                                        val sourceSuffix = cap.sourceLabel?.takeIf {
                                            it.isNotBlank() && !cap.statusText.contains(it, ignoreCase = true)
                                        }?.let { " · $it" }.orEmpty()
                                        if (isRaw) {
                                            "${String.format(Locale.US, "%.0f", v)} / ${String.format(Locale.US, "%.0f", cap.capPct)} · ${cap.statusText}$sourceSuffix"
                                        } else {
                                            "${String.format(Locale.US, "%.1f", v)} / ${String.format(Locale.US, "%.0f", cap.capPct)}% · ${cap.statusText}$sourceSuffix"
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                    color = barColor,
                                    fontWeight = FontWeight.Bold,
                                    reducedMotion = reducedMotion
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { animatedProgress },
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

@Composable
internal fun GearSourceAndSortBar(
    sourceFilter: GearUpgradeSourceFilter,
    onSelectSource: (GearUpgradeSourceFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val segmentColors = maruSegmentedButtonColors()
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gear_source_toggle")
    ) {
        val sources = GearUpgradeSourceFilter.entries
        sources.forEachIndexed { idx, source ->
            val selected = sourceFilter == source
            SegmentedButton(
                selected = selected,
                onClick = { onSelectSource(source) },
                shape = SegmentedButtonDefaults.itemShape(index = idx, count = sources.size),
                colors = segmentColors,
                icon = {},
                modifier = Modifier.testTag("gear_source_${source.name.lowercase()}")
            ) {
                Text(
                    text = source.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun GearCategorySegmentedRow(
    categoryFilter: GearCategoryFilter,
    onSelectCategory: (GearCategoryFilter) -> Unit,
    sourceFilter: GearUpgradeSourceFilter,
    sortOrder: GearUpgradeSortOrder,
    onSelectSortOrder: (GearUpgradeSortOrder) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val segmentColors = maruSegmentedButtonColors()
    val availableSortOrders = remember(sourceFilter) {
        GearUpgradeBrowser.availableSortOrders(sourceFilter)
    }
    val displayedSortOrder = remember(sourceFilter, sortOrder) {
        GearUpgradeBrowser.effectiveSortOrder(sourceFilter, sortOrder)
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .weight(1f)
                .testTag("gear_category_filters")
        ) {
            val categories = GearCategoryFilter.entries
            categories.forEachIndexed { idx, category ->
                val selected = categoryFilter == category
                SegmentedButton(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = categories.size),
                    colors = segmentColors,
                    icon = {},
                    modifier = Modifier.testTag("gear_category_${category.name.lowercase()}")
                ) {
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Box {
            Surface(
                onClick = { sortMenuExpanded = true },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("gear_sort_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Sort upgrades",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = displayedSortOrder.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false }
            ) {
                availableSortOrders.forEach { order ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = order.label,
                                fontWeight = if (order == displayedSortOrder) FontWeight.Bold else FontWeight.Normal,
                                color = if (order == displayedSortOrder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            onSelectSortOrder(order)
                            sortMenuExpanded = false
                        },
                        modifier = Modifier.testTag("gear_sort_option_${order.name}")
                    )
                }
            }
        }
    }
}
