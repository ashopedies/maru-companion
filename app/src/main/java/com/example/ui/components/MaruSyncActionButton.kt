package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DataFreshnessTier
import com.example.domain.WowClass
import com.example.ui.theme.AmberHighlight
import com.example.ui.theme.DealEmerald
import com.example.ui.theme.HearthObsidian
import com.example.ui.theme.ShibaGingerGold
import com.example.ui.theme.maruColors
import com.example.ui.theme.resolveClassAccentTokens
import kotlinx.coroutines.delay

enum class MaruSyncButtonPhase {
    IDLE,
    SYNCING,
    DONE
}

enum class MaruSyncButtonSize {
    /** Full hero action button used on Campfire ("Gather Latest"). */
    HERO,

    /** Compact header action button used on Guild ("Sync guild"). */
    COMPACT
}

/**
 * Test-only semantics key exposing which active WoW class color drives [MaruSyncActionButton].
 */
internal object MaruSyncButtonSemantics {
    val classAccent = SemanticsPropertyKey<String>("maruSyncClassAccent")
}

@Immutable
data class MaruSyncButtonPalette(
    val gradientColors: List<Color>,
    val borderColors: List<Color>,
    val topSheenColor: Color,
    val contentColor: Color,
    val iconTint: Color,
    val medallionBg: Color,
    val medallionBorder: Color,
    val pulseGlowColor: Color
)

/**
 * Resolves accessible dark- and light-mode colors for [MaruSyncActionButton] from the active
 * character's WoW class via [resolveClassAccentTokens], falling back gracefully to Maru's warm
 * hearth-gold tokens when no character is active yet.
 */
fun resolveMaruSyncButtonPalette(
    activeClass: WowClass?,
    darkTheme: Boolean,
    phase: MaruSyncButtonPhase,
    enabled: Boolean,
    disabledContainerColor: Color = if (darkTheme) Color(0xFF1B1714) else Color(0xFFFBF6EE),
    disabledBorderColor: Color = if (darkTheme) Color(0xFF42372E) else Color(0xFFD8CBB8),
    disabledContentColor: Color = if (darkTheme) Color(0xFF8C7E73) else Color(0xFF6B5F54)
): MaruSyncButtonPalette {
    if (!enabled && phase != MaruSyncButtonPhase.SYNCING) {
        return MaruSyncButtonPalette(
            gradientColors = listOf(disabledContainerColor, disabledContainerColor, disabledContainerColor),
            borderColors = listOf(disabledBorderColor, disabledBorderColor),
            topSheenColor = Color.Transparent,
            contentColor = disabledContentColor,
            iconTint = disabledContentColor,
            medallionBg = disabledContentColor.copy(alpha = 0.10f),
            medallionBorder = disabledBorderColor.copy(alpha = 0.65f),
            pulseGlowColor = Color.Transparent
        )
    }

    if (phase == MaruSyncButtonPhase.DONE) {
        val doneIcon = if (darkTheme) DealEmerald else Color(0xFF157A4B)
        return MaruSyncButtonPalette(
            gradientColors = if (darkTheme) {
                listOf(Color(0xFF204C35), Color(0xFF173A28), Color(0xFF122E1F))
            } else {
                listOf(Color(0xFFE3F8EC), Color(0xFFD2F2E1), Color(0xFFC4ECD7))
            },
            borderColors = if (darkTheme) {
                listOf(DealEmerald.copy(alpha = 0.75f), DealEmerald.copy(alpha = 0.48f))
            } else {
                listOf(Color(0xFF1A8452).copy(alpha = 0.75f), Color(0xFF1A8452).copy(alpha = 0.48f))
            },
            topSheenColor = if (darkTheme) DealEmerald.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.50f),
            contentColor = if (darkTheme) Color(0xFFDFFAEA) else Color(0xFF0A3D25),
            iconTint = doneIcon,
            medallionBg = doneIcon.copy(alpha = if (darkTheme) 0.18f else 0.14f),
            medallionBorder = doneIcon.copy(alpha = if (darkTheme) 0.36f else 0.28f),
            pulseGlowColor = doneIcon.copy(alpha = 0.14f)
        )
    }

    val classAccent = resolveClassAccentTokens(activeClass, darkTheme)
    val isSyncing = phase == MaruSyncButtonPhase.SYNCING

    if (classAccent != null) {
        val gradientColors = if (darkTheme) {
            if (isSyncing) {
                listOf(
                    lerp(classAccent.primaryContainer, HearthObsidian, 0.22f),
                    lerp(classAccent.primaryContainer, HearthObsidian, 0.36f),
                    lerp(classAccent.primaryContainer, HearthObsidian, 0.50f)
                )
            } else {
                listOf(
                    lerp(classAccent.primaryContainer, HearthObsidian, 0.08f),
                    lerp(classAccent.primaryContainer, HearthObsidian, 0.24f),
                    lerp(classAccent.primaryContainer, HearthObsidian, 0.42f)
                )
            }
        } else {
            if (isSyncing) {
                listOf(
                    lerp(classAccent.primaryContainer, Color.White, 0.12f),
                    classAccent.primaryContainer,
                    lerp(classAccent.primaryContainer, classAccent.primary, 0.06f)
                )
            } else {
                listOf(
                    lerp(classAccent.primaryContainer, Color.White, 0.24f),
                    classAccent.primaryContainer,
                    lerp(classAccent.primaryContainer, classAccent.primary, 0.10f)
                )
            }
        }
        val iconTint = if (darkTheme) classAccent.secondary else classAccent.primary
        val borderTop = if (darkTheme) classAccent.primary.copy(alpha = 0.80f) else classAccent.primary.copy(alpha = 0.72f)
        val borderBottom = if (darkTheme) classAccent.primary.copy(alpha = 0.48f) else classAccent.primary.copy(alpha = 0.46f)
        return MaruSyncButtonPalette(
            gradientColors = gradientColors,
            borderColors = listOf(borderTop, borderBottom),
            topSheenColor = if (darkTheme) classAccent.secondary.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.54f),
            contentColor = classAccent.onPrimaryContainer,
            iconTint = iconTint,
            medallionBg = classAccent.primary.copy(alpha = if (darkTheme) 0.20f else 0.14f),
            medallionBorder = classAccent.primary.copy(alpha = if (darkTheme) 0.44f else 0.30f),
            pulseGlowColor = iconTint.copy(alpha = if (darkTheme) 0.16f else 0.18f)
        )
    }

    // Hearth-gold fallback when no active character class is present yet
    val fallbackIcon = if (darkTheme) AmberHighlight else Color(0xFF9E4B0A)
    return MaruSyncButtonPalette(
        gradientColors = if (darkTheme) {
            if (isSyncing) {
                listOf(Color(0xFF573111), Color(0xFF42240B), Color(0xFF301A08))
            } else {
                listOf(Color(0xFF6A3D15), Color(0xFF512C0D), Color(0xFF3A1E08))
            }
        } else {
            if (isSyncing) {
                listOf(Color(0xFFFAE3C3), Color(0xFFF5D5A8), Color(0xFFEFCA95))
            } else {
                listOf(Color(0xFFFFEBD0), Color(0xFFFAD8AA), Color(0xFFF3C68B))
            }
        },
        borderColors = if (darkTheme) {
            listOf(AmberHighlight.copy(alpha = 0.78f), ShibaGingerGold.copy(alpha = 0.45f))
        } else {
            listOf(Color(0xFFD98A36), Color(0xFFB5641A))
        },
        topSheenColor = if (darkTheme) AmberHighlight.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.58f),
        contentColor = if (darkTheme) {
            if (isSyncing) Color(0xFFFCE4C0) else Color(0xFFFFEED6)
        } else {
            if (isSyncing) Color(0xFF4A2307) else Color(0xFF3B1A03)
        },
        iconTint = fallbackIcon,
        medallionBg = fallbackIcon.copy(alpha = if (darkTheme) 0.17f else 0.14f),
        medallionBorder = fallbackIcon.copy(alpha = if (darkTheme) 0.34f else 0.28f),
        pulseGlowColor = AmberHighlight.copy(alpha = if (darkTheme) 0.14f else 0.18f)
    )
}

/**
 * Shared, class-colored sync action button used across both Campfire ("Gather Latest") and
 * Guild ("Sync guild") so both primary refresh actions share one cohesive visual language
 * tinted by the active character's WoW class color.
 */
@Composable
fun MaruSyncActionButton(
    idleLabel: String,
    syncingLabel: String,
    isSyncing: Boolean,
    activeClass: WowClass?,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    doneLabel: String = "Up to Date",
    enabled: Boolean = true,
    buttonSize: MaruSyncButtonSize = MaruSyncButtonSize.HERO,
    showSuccessOnComplete: Boolean = true,
    stateResetKey: Any? = null,
    fillMaxWidth: Boolean = false,
    idleContentDescription: String = idleLabel,
    syncingContentDescription: String = syncingLabel,
    doneContentDescription: String = doneLabel,
    idleIconTag: String? = null,
    syncingIconTag: String? = null,
    doneIconTag: String? = null,
    idleSubtitle: String? = null,
    freshnessTier: DataFreshnessTier? = null
) {
    val isInspection = LocalInspectionMode.current
    val effectiveReducedMotion = reducedMotion || isInspection
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f

    var wasSyncing by remember(stateResetKey) { mutableStateOf(isSyncing) }
    var showDoneConfirmation by remember(stateResetKey) { mutableStateOf(false) }

    LaunchedEffect(isSyncing, showSuccessOnComplete, stateResetKey) {
        if (isSyncing) {
            wasSyncing = true
            showDoneConfirmation = false
        } else if (wasSyncing) {
            wasSyncing = false
            if (showSuccessOnComplete) {
                showDoneConfirmation = true
                delay(2_200L)
                showDoneConfirmation = false
            }
        } else if (!showSuccessOnComplete) {
            showDoneConfirmation = false
        }
    }

    val phase = when {
        isSyncing -> MaruSyncButtonPhase.SYNCING
        showDoneConfirmation -> MaruSyncButtonPhase.DONE
        else -> MaruSyncButtonPhase.IDLE
    }
    val effectiveEnabled = enabled && !isSyncing

    // Subtle class-tinted pulse while syncing (suppressed under Reduced Motion)
    val syncPulse = if (phase == MaruSyncButtonPhase.SYNCING && !effectiveReducedMotion) {
        val transition = rememberInfiniteTransition(label = "maru_sync_pulse")
        val pulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "maru_sync_pulse_alpha"
        )
        pulse
    } else {
        0.5f
    }

    // Brief tactile settle pop when sync completes (suppressed under Reduced Motion)
    val doneSettleScale = remember(stateResetKey) { Animatable(1f) }
    LaunchedEffect(phase, effectiveReducedMotion) {
        if (phase == MaruSyncButtonPhase.DONE && !effectiveReducedMotion) {
            doneSettleScale.snapTo(1.04f)
            doneSettleScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = Spring.StiffnessMedium
                )
            )
        } else {
            doneSettleScale.snapTo(1f)
        }
    }

    val basePalette = resolveMaruSyncButtonPalette(
        activeClass = activeClass,
        darkTheme = isDarkSurface,
        phase = phase,
        enabled = effectiveEnabled,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        disabledBorderColor = MaterialTheme.maruColors.cardBorder,
        disabledContentColor = MaterialTheme.maruColors.mutedText
    )
    val maruPalette = MaterialTheme.maruColors
    val palette = if (phase == MaruSyncButtonPhase.IDLE && effectiveEnabled && freshnessTier != null) {
        when (freshnessTier) {
            DataFreshnessTier.FRESH -> basePalette.copy(
                borderColors = listOf(
                    maruPalette.dealGreen.copy(alpha = if (isDarkSurface) 0.72f else 0.65f),
                    maruPalette.dealGreen.copy(alpha = if (isDarkSurface) 0.42f else 0.40f)
                ),
                iconTint = maruPalette.dealGreen,
                medallionBg = maruPalette.dealGreen.copy(alpha = if (isDarkSurface) 0.16f else 0.12f),
                medallionBorder = maruPalette.dealGreen.copy(alpha = if (isDarkSurface) 0.40f else 0.34f)
            )
            DataFreshnessTier.STALE, DataFreshnessTier.FAILED -> basePalette.copy(
                borderColors = listOf(
                    maruPalette.volatilityAmber.copy(alpha = if (isDarkSurface) 0.80f else 0.72f),
                    maruPalette.volatilityAmber.copy(alpha = if (isDarkSurface) 0.48f else 0.44f)
                ),
                iconTint = maruPalette.volatilityAmber,
                medallionBg = maruPalette.volatilityAmber.copy(alpha = if (isDarkSurface) 0.18f else 0.14f),
                medallionBorder = maruPalette.volatilityAmber.copy(alpha = if (isDarkSurface) 0.45f else 0.38f)
            )
            else -> basePalette
        }
    } else {
        basePalette
    }

    val cornerDp = if (buttonSize == MaruSyncButtonSize.HERO) 16.dp else 14.dp
    val shape = RoundedCornerShape(cornerDp)
    val minHeight = if (buttonSize == MaruSyncButtonSize.HERO) 48.dp else 40.dp
    val horizontalPadding = if (buttonSize == MaruSyncButtonSize.HERO) 13.dp else 11.dp
    val verticalPadding = if (buttonSize == MaruSyncButtonSize.HERO) 10.dp else 7.dp
    val itemSpacing = if (buttonSize == MaruSyncButtonSize.HERO) 8.dp else 6.dp
    val medallionSize = if (buttonSize == MaruSyncButtonSize.HERO) 26.dp else 22.dp
    val iconSize = if (buttonSize == MaruSyncButtonSize.HERO) 16.dp else 14.dp
    val labelStyle = if (buttonSize == MaruSyncButtonSize.HERO) {
        MaterialTheme.typography.labelLarge
    } else {
        MaterialTheme.typography.labelMedium
    }

    val borderBrush = if (phase == MaruSyncButtonPhase.SYNCING) {
        val alpha = if (effectiveReducedMotion) 0.68f else (0.46f + 0.40f * syncPulse)
        val base = palette.borderColors.first().copy(alpha = 1f)
        Brush.verticalGradient(listOf(base.copy(alpha = alpha), base.copy(alpha = alpha * 0.65f)))
    } else {
        Brush.verticalGradient(palette.borderColors)
    }

    val labelText = when (phase) {
        MaruSyncButtonPhase.IDLE -> idleLabel
        MaruSyncButtonPhase.SYNCING -> syncingLabel
        MaruSyncButtonPhase.DONE -> doneLabel
    }

    val shadowElevation = when {
        !effectiveEnabled && phase != MaruSyncButtonPhase.SYNCING -> 0.dp
        phase == MaruSyncButtonPhase.SYNCING -> 1.dp
        buttonSize == MaruSyncButtonSize.COMPACT -> if (isDarkSurface) 2.dp else 1.dp
        phase == MaruSyncButtonPhase.DONE -> if (isDarkSurface) 3.dp else 2.dp
        else -> if (isDarkSurface) 4.dp else 2.dp
    }

    Surface(
        onClick = onClick,
        enabled = effectiveEnabled,
        shape = shape,
        color = palette.gradientColors[1],
        shadowElevation = shadowElevation,
        border = BorderStroke(1.1.dp, borderBrush),
        modifier = modifier
            .heightIn(min = minHeight)
            .graphicsLayer {
                val s = doneSettleScale.value
                scaleX = s
                scaleY = s
            }
            .semantics {
                role = Role.Button
                if (!effectiveEnabled) disabled()
                this[MaruSyncButtonSemantics.classAccent] = activeClass?.name?.lowercase() ?: "default"
                freshnessTier?.let { this[FreshnessButtonSemantics.tier] = it.name }
                contentDescription = when (phase) {
                    MaruSyncButtonPhase.SYNCING -> syncingContentDescription
                    MaruSyncButtonPhase.DONE -> doneContentDescription
                    MaruSyncButtonPhase.IDLE -> if (!idleSubtitle.isNullOrBlank()) {
                        "$idleContentDescription. $idleSubtitle"
                    } else {
                        idleContentDescription
                    }
                }
                stateDescription = when (phase) {
                    MaruSyncButtonPhase.SYNCING -> "Syncing"
                    MaruSyncButtonPhase.DONE -> "Up to date"
                    MaruSyncButtonPhase.IDLE -> when {
                        !effectiveEnabled -> "Offline"
                        freshnessTier == DataFreshnessTier.FRESH -> "Fresh"
                        freshnessTier == DataFreshnessTier.FAILED -> "Failed"
                        freshnessTier == DataFreshnessTier.STALE -> "Outdated"
                        else -> "Ready"
                    }
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .then(if (fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
                .background(Brush.verticalGradient(palette.gradientColors), shape)
                .drawWithContent {
                    val cornerPx = cornerDp.toPx()
                    if (palette.topSheenColor.alpha > 0f) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(palette.topSheenColor, Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.48f
                            ),
                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                        )
                    }
                    if (phase == MaruSyncButtonPhase.SYNCING && !effectiveReducedMotion) {
                        val glowX = size.width * (0.18f + 0.64f * syncPulse)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.pulseGlowColor,
                                    Color.Transparent
                                ),
                                center = Offset(glowX, size.height * 0.5f),
                                radius = size.width * 0.45f
                            ),
                            radius = size.width * 0.45f,
                            center = Offset(glowX, size.height * 0.5f)
                        )
                    }
                    drawContent()
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(itemSpacing, Alignment.CenterHorizontally)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(medallionSize)
                        .clip(CircleShape)
                        .background(palette.medallionBg)
                        .border(0.75.dp, palette.medallionBorder, CircleShape)
                ) {
                    val renderLeadingIcon: @Composable (MaruSyncButtonPhase) -> Unit = { targetPhase ->
                        when (targetPhase) {
                            MaruSyncButtonPhase.IDLE -> Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = palette.iconTint,
                                modifier = Modifier
                                    .size(iconSize)
                                    .then(if (idleIconTag != null) Modifier.testTag(idleIconTag) else Modifier)
                            )
                            MaruSyncButtonPhase.SYNCING -> HearthScanProgressArc(
                                color = palette.iconTint,
                                strokeWidth = 2.dp,
                                size = iconSize,
                                reducedMotion = effectiveReducedMotion,
                                modifier = if (syncingIconTag != null) Modifier.testTag(syncingIconTag) else Modifier
                            )
                            MaruSyncButtonPhase.DONE -> Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = palette.iconTint,
                                modifier = Modifier
                                    .size(iconSize)
                                    .then(if (doneIconTag != null) Modifier.testTag(doneIconTag) else Modifier)
                            )
                        }
                    }
                    if (effectiveReducedMotion) {
                        renderLeadingIcon(phase)
                    } else {
                        AnimatedContent(
                            targetState = phase,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                            },
                            label = "maru_sync_icon"
                        ) { targetPhase ->
                            renderLeadingIcon(targetPhase)
                        }
                    }
                }
                val activeSubtitle = if (phase == MaruSyncButtonPhase.IDLE) {
                    idleSubtitle?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val renderLabel: @Composable (String) -> Unit = { text ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = text,
                            style = labelStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.contentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activeSubtitle != null) {
                            Text(
                                text = activeSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = when (freshnessTier) {
                                    DataFreshnessTier.FRESH -> maruPalette.dealGreen
                                    DataFreshnessTier.STALE, DataFreshnessTier.FAILED -> maruPalette.volatilityAmber
                                    else -> palette.contentColor.copy(alpha = 0.82f)
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (effectiveReducedMotion) {
                    renderLabel(labelText)
                } else {
                    AnimatedContent(
                        targetState = labelText,
                        transitionSpec = {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                        },
                        label = "maru_sync_label"
                    ) { text ->
                        renderLabel(text)
                    }
                }
            }
        }
    }
}
