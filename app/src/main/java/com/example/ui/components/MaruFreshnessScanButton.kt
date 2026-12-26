package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DataFreshnessEvaluation
import com.example.domain.DataFreshnessTier
import com.example.ui.theme.maruColors
import kotlinx.coroutines.delay

/**
 * Test semantics key exposing the resolved [DataFreshnessTier] name on freshness-aware scan controls.
 */
internal object FreshnessButtonSemantics {
    val tier = SemanticsPropertyKey<String>("maruFreshnessTier")
}

/**
 * Provides a self-updating wall-clock timestamp scoped only to the small freshness UI leaf that
 * calls it, so relative age labels ("12m ago" -> "13m ago") refresh once per minute without
 * triggering full-screen recompositions.
 *
 * When [overrideNowMs] is non-null (such as in deterministic tests or parent-managed clocks),
 * no background ticker runs.
 */
@Composable
fun rememberFreshnessClockMs(
    overrideNowMs: Long? = null,
    tickIntervalMs: Long = 60_000L
): Long {
    if (overrideNowMs != null) return overrideNowMs
    val inspection = LocalInspectionMode.current
    val resumeTick = rememberForegroundResumeTick(enabled = !inspection)
    var nowMs by remember(resumeTick) { mutableLongStateOf(System.currentTimeMillis()) }
    if (!inspection && tickIntervalMs > 0L) {
        LaunchedEffect(resumeTick, tickIntervalMs) {
            while (true) {
                delay(tickIntervalMs)
                nowMs = System.currentTimeMillis()
            }
        }
    }
    return nowMs
}

/**
 * Compact, consistent, accessibility-friendly scan/refresh button that communicates source
 * freshness directly without adding extra dashboard cards:
 * - Never scanned: `"Scan now"` (normal accent)
 * - Fresh: `"✓ Scanned 12m ago"` (restrained green accent; still clickable for manual refresh)
 * - Refresh useful: `"Refresh · 2h ago"` / `"Recalculate"` (normal styling)
 * - Stale: `"Refresh · Yesterday"` (restrained amber accent)
 * - Scanning: `"Scanning…"` with progress indicator (disabled to prevent duplicate scans)
 * - Failed: `"Retry scan"` + compact `"Last successful scan 2h ago"` (restrained amber accent)
 *
 * Designed for narrow phones and large Android font scales: grows vertically (`heightIn`) and
 * wraps up to 2 lines cleanly instead of clipping text.
 */
@Composable
fun MaruFreshnessScanButton(
    evaluation: DataFreshnessEvaluation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    labelOverride: String? = null,
    secondaryTextOverride: String? = null,
    showSecondaryInline: Boolean = true,
    compact: Boolean = false,
    fillMaxWidth: Boolean = false,
    reducedMotion: Boolean = false,
    contentDescriptionOverride: String? = null
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val maru = MaterialTheme.maruColors
    val effectiveEnabled = enabled && !evaluation.isScanning
    val primaryText = labelOverride ?: evaluation.primaryButtonLabel
    val secondaryText = if (showSecondaryInline) {
        secondaryTextOverride ?: evaluation.secondaryLabel
    } else {
        null
    }

    val containerColor: Color
    val borderColor: Color
    val contentColor: Color
    val iconTint: Color

    when (evaluation.tier) {
        DataFreshnessTier.FRESH -> {
            containerColor = maru.dealGreen.copy(alpha = if (isDark) 0.14f else 0.10f)
            borderColor = maru.dealGreen.copy(alpha = if (isDark) 0.45f else 0.40f)
            contentColor = maru.dealGreen
            iconTint = maru.dealGreen
        }

        DataFreshnessTier.STALE, DataFreshnessTier.FAILED -> {
            containerColor = maru.volatilityAmber.copy(alpha = if (isDark) 0.15f else 0.12f)
            borderColor = maru.volatilityAmber.copy(alpha = if (isDark) 0.55f else 0.48f)
            contentColor = maru.volatilityAmber
            iconTint = maru.volatilityAmber
        }

        DataFreshnessTier.SCANNING -> {
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            contentColor = MaterialTheme.colorScheme.onSurface
            iconTint = MaterialTheme.colorScheme.primary
        }

        DataFreshnessTier.NEVER_SCANNED -> {
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.18f else 0.12f)
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.55f else 0.45f)
            contentColor = MaterialTheme.colorScheme.primary
            iconTint = MaterialTheme.colorScheme.primary
        }

        DataFreshnessTier.REFRESH_USEFUL -> {
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            borderColor = maru.cardBorder
            contentColor = MaterialTheme.colorScheme.onSurface
            iconTint = MaterialTheme.colorScheme.primary
        }
    }

    val resolvedContentColor = if (!effectiveEnabled && !evaluation.isScanning) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    } else {
        contentColor
    }
    val resolvedIconTint = if (!effectiveEnabled && !evaluation.isScanning) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    } else {
        iconTint
    }
    val resolvedBorderColor = if (!effectiveEnabled && !evaluation.isScanning) {
        maru.cardBorder.copy(alpha = 0.6f)
    } else {
        borderColor
    }

    val a11yDescription = contentDescriptionOverride ?: buildString {
        append(evaluation.source.displayName)
        append(": ")
        append(primaryText)
        if (!secondaryText.isNullOrBlank()) {
            append(". ")
            append(secondaryText)
        }
        if (evaluation.tier == DataFreshnessTier.FRESH) {
            append(". Tap to refresh manually.")
        }
    }
    val a11yState = when (evaluation.tier) {
        DataFreshnessTier.FRESH -> "Fresh"
        DataFreshnessTier.SCANNING -> "Scanning"
        DataFreshnessTier.FAILED -> "Failed"
        DataFreshnessTier.STALE -> "Outdated"
        DataFreshnessTier.REFRESH_USEFUL -> "Refresh available"
        DataFreshnessTier.NEVER_SCANNED -> "Never scanned"
    }

    val minHeight = if (compact) 40.dp else 48.dp
    val contentPadding = if (compact) {
        PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    } else {
        PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    }

    Surface(
        onClick = onClick,
        enabled = effectiveEnabled,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, resolvedBorderColor),
        modifier = modifier
            .then(if (fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = minHeight)
            .heightIn(min = minHeight)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = a11yDescription
                stateDescription = a11yState
                this[FreshnessButtonSemantics.tier] = evaluation.tier.name
            }
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            when (evaluation.tier) {
                DataFreshnessTier.SCANNING -> {
                    if (reducedMotion) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = resolvedIconTint,
                            modifier = Modifier.size(15.dp)
                        )
                    } else {
                        HearthScanProgressArc(
                            color = resolvedIconTint,
                            strokeWidth = 2.dp,
                            size = 15.dp,
                            reducedMotion = false
                        )
                    }
                }

                DataFreshnessTier.FRESH -> {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = resolvedIconTint,
                        modifier = Modifier.size(15.dp)
                    )
                }

                DataFreshnessTier.FAILED -> {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = resolvedIconTint,
                        modifier = Modifier.size(15.dp)
                    )
                }

                else -> {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = resolvedIconTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = primaryText,
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = resolvedContentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!secondaryText.isNullOrBlank()) {
                    Text(
                        text = secondaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
