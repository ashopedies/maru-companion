package com.example.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.domain.MaruFontChoice
import com.example.domain.WowClass

@Immutable
data class MaruExtendedColors(
    val dealGreen: Color = DealEmerald,
    val dealGreenContainer: Color = DealEmeraldContainer,
    val alertRed: Color = AlertCrimson,
    val alertRedContainer: Color = AlertCrimsonContainer,
    val volatilityAmber: Color = VolatilityAmber,
    val volatilityAmberContainer: Color = VolatilityAmberContainer,
    val arcaneBlue: Color = ArcaneBlue,
    val coinGold: Color = CoinGold,
    val coinSilver: Color = CoinSilver,
    val coinCopper: Color = CoinCopper,
    val rarityCommon: Color = RarityCommon,
    val rarityUncommon: Color = RarityUncommon,
    val rarityRare: Color = RarityRare,
    val rarityEpic: Color = RarityEpic,
    val rarityLegendary: Color = RarityLegendary,
    val cardBorder: Color = WarmEmberBorder,
    val mutedText: Color = MutedAsh
)

private val MaruDarkExtendedColors = MaruExtendedColors()

// Semantic rarity, coin, warning, and error tokens stay distinct and readable in light mode too
private val MaruLightExtendedColors = MaruExtendedColors(
    dealGreen = Color(0xFF157A4B),
    dealGreenContainer = Color(0xFFD9F5E6),
    alertRed = Color(0xFFB3261E),
    alertRedContainer = Color(0xFFFCE4E2),
    volatilityAmber = Color(0xFF9A5B00),
    volatilityAmberContainer = Color(0xFFFFF0D4),
    arcaneBlue = Color(0xFF1565C0),
    coinGold = Color(0xFFB8860B),
    coinSilver = Color(0xFF5D6570),
    coinCopper = Color(0xFF9C5124),
    rarityCommon = Color(0xFF3E3A36),
    rarityUncommon = Color(0xFF137E00),
    rarityRare = Color(0xFF0059B8),
    rarityEpic = Color(0xFF7B2CBF),
    rarityLegendary = Color(0xFFC45500),
    cardBorder = Color(0xFFD8CBB8),
    mutedText = Color(0xFF6B5F54)
)

val LocalMaruColors = staticCompositionLocalOf { MaruDarkExtendedColors }

@Immutable
data class ClassAccentTokens(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color
)

/**
 * Returns the official WoW class accent color for rings/borders, falling back to a readable
 * slate-silver trim only for pure-white Priest on bright light-mode surfaces.
 */
fun wowClassBorderAccent(wowClass: WowClass, darkSurface: Boolean): Color =
    if (!darkSurface && wowClass == WowClass.PRIEST) Color(0xFF64748B) else wowClass.color

/**
 * Returns a readable (container, content, border) triple for compact WoW class tags/pills
 * anchored to each class's official WoW accent color.
 */
fun wowClassTagColors(wowClass: WowClass, darkSurface: Boolean): Triple<Color, Color, Color> {
    val official = wowClass.color
    return if (darkSurface) {
        Triple(
            official.copy(alpha = 0.16f),
            official,
            official.copy(alpha = 0.55f)
        )
    } else {
        val accent = resolveClassAccentTokens(wowClass, darkTheme = false)
        val fg = accent?.primary ?: Color(0xFF334155)
        val bg = accent?.primaryContainer ?: official.copy(alpha = 0.14f)
        val border = wowClassBorderAccent(wowClass, darkSurface = false).copy(alpha = 0.60f)
        Triple(bg, fg, border)
    }
}

/**
 * WCAG-conscious class accent tokens for both dark and light mode.
 * Never overrides item rarity, price/deal indicators, warnings, or errors.
 */
fun resolveClassAccentTokens(
    wowClass: WowClass?,
    darkTheme: Boolean
): ClassAccentTokens? {
    if (wowClass == null) return null
    return if (darkTheme) {
        when (wowClass) {
            WowClass.WARRIOR -> ClassAccentTokens(
                primary = Color(0xFFC79E7A),
                onPrimary = Color(0xFF1F1308),
                primaryContainer = Color(0xFF45301E),
                onPrimaryContainer = Color(0xFFF2DFC7),
                secondary = Color(0xFFD6B392),
                onSecondary = Color(0xFF1F1308)
            )
            WowClass.MAGE -> ClassAccentTokens(
                primary = Color(0xFF7EAEB5),
                onPrimary = Color(0xFF071E22),
                primaryContainer = Color(0xFF1D3E44),
                onPrimaryContainer = Color(0xFFD4ECF0),
                secondary = Color(0xFF99C4CB),
                onSecondary = Color(0xFF071E22)
            )
            WowClass.ROGUE -> ClassAccentTokens(
                primary = Color(0xFFD4B45A),
                onPrimary = Color(0xFF211A03),
                primaryContainer = Color(0xFF443810),
                onPrimaryContainer = Color(0xFFFDF0CB),
                secondary = Color(0xFFE4CB7C),
                onSecondary = Color(0xFF211A03)
            )
            WowClass.PRIEST -> ClassAccentTokens(
                primary = Color(0xFFE6DDD0),
                onPrimary = Color(0xFF1A1610),
                primaryContainer = Color(0xFF3E362C),
                onPrimaryContainer = Color(0xFFF7F1E7),
                secondary = Color(0xFFD5C9BB),
                onSecondary = Color(0xFF1A1610)
            )
            WowClass.HUNTER -> ClassAccentTokens(
                primary = Color(0xFF8FA973),
                onPrimary = Color(0xFF121E08),
                primaryContainer = Color(0xFF2B3D1B),
                onPrimaryContainer = Color(0xFFDEEBCF),
                secondary = Color(0xFFA6C08C),
                onSecondary = Color(0xFF121E08)
            )
            WowClass.WARLOCK -> ClassAccentTokens(
                primary = Color(0xFF9E84AE),
                onPrimary = Color(0xFF1D1123),
                primaryContainer = Color(0xFF3F2C4A),
                onPrimaryContainer = Color(0xFFEFDEF6),
                secondary = Color(0xFFB89EC7),
                onSecondary = Color(0xFF1D1123)
            )
            WowClass.PALADIN -> ClassAccentTokens(
                primary = Color(0xFFD48F9B),
                onPrimary = Color(0xFF2E0E15),
                primaryContainer = Color(0xFF50272F),
                onPrimaryContainer = Color(0xFFFBDCE1),
                secondary = Color(0xFFE2A8B2),
                onSecondary = Color(0xFF2E0E15)
            )
            WowClass.SHAMAN -> ClassAccentTokens(
                primary = Color(0xFF6E94B0),
                onPrimary = Color(0xFF071B26),
                primaryContainer = Color(0xFF1A3648),
                onPrimaryContainer = Color(0xFFD4E6F2),
                secondary = Color(0xFF8EB1CB),
                onSecondary = Color(0xFF071B26)
            )
            WowClass.DRUID -> ClassAccentTokens(
                primary = Color(0xFFD98A53),
                onPrimary = Color(0xFF261102),
                primaryContainer = Color(0xFF4E2A10),
                onPrimaryContainer = Color(0xFFFBDDC5),
                secondary = Color(0xFFE8A372),
                onSecondary = Color(0xFF261102)
            )
        }
    } else {
        when (wowClass) {
            WowClass.WARRIOR -> ClassAccentTokens(
                primary = Color(0xFF704A27),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFF0DFD1),
                onPrimaryContainer = Color(0xFF301B09),
                secondary = Color(0xFF8A6038),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.MAGE -> ClassAccentTokens(
                primary = Color(0xFF2D6169),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD3EBEE),
                onPrimaryContainer = Color(0xFF0E2C31),
                secondary = Color(0xFF427881),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.ROGUE -> ClassAccentTokens(
                primary = Color(0xFF755C12),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFBF0CC),
                onPrimaryContainer = Color(0xFF312400),
                secondary = Color(0xFF8F711E),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.PRIEST -> ClassAccentTokens(
                primary = Color(0xFF52483D),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFECE3D6),
                onPrimaryContainer = Color(0xFF231C14),
                secondary = Color(0xFF6B5F52),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.HUNTER -> ClassAccentTokens(
                primary = Color(0xFF425E28),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFDEEDCE),
                onPrimaryContainer = Color(0xFF19280B),
                secondary = Color(0xFF58763C),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.WARLOCK -> ClassAccentTokens(
                primary = Color(0xFF533B61),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFEEDDF5),
                onPrimaryContainer = Color(0xFF241230),
                secondary = Color(0xFF6B517A),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.PALADIN -> ClassAccentTokens(
                primary = Color(0xFF82434E),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFF8DDE0),
                onPrimaryContainer = Color(0xFF3A151B),
                secondary = Color(0xFF9B5663),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.SHAMAN -> ClassAccentTokens(
                primary = Color(0xFF28506C),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD4E5F2),
                onPrimaryContainer = Color(0xFF0C2434),
                secondary = Color(0xFF3E6685),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.DRUID -> ClassAccentTokens(
                primary = Color(0xFF854316),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFADCC4),
                onPrimaryContainer = Color(0xFF361702),
                secondary = Color(0xFFA05623),
                onSecondary = Color(0xFFFFFFFF)
            )
        }
    }
}

private val DefaultMaruDarkColorScheme = darkColorScheme(
    primary = ShibaGingerGold,
    onPrimary = HearthObsidian,
    primaryContainer = DeepShibaRust,
    onPrimaryContainer = AmberHighlight,
    secondary = AmberHighlight,
    onSecondary = HearthObsidian,
    secondaryContainer = CarvedBronze,
    onSecondaryContainer = CreamIvory,
    tertiary = DealEmerald,
    onTertiary = HearthObsidian,
    tertiaryContainer = DealEmeraldContainer,
    onTertiaryContainer = DealEmerald,
    background = HearthObsidian,
    onBackground = CreamIvory,
    surface = SmokedTimber,
    onSurface = CreamIvory,
    surfaceVariant = TavernSlate,
    onSurfaceVariant = HearthSand,
    surfaceContainerLowest = HearthObsidian,
    surfaceContainerLow = SmokedTimber,
    surfaceContainer = TavernSlate,
    surfaceContainerHigh = CarvedBronze,
    surfaceContainerHighest = WarmEmberBorder,
    outline = WarmEmberBorder,
    outlineVariant = CarvedBronze,
    error = AlertCrimson,
    onError = CreamIvory,
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = AlertCrimson
)

private val DefaultMaruLightColorScheme = lightColorScheme(
    primary = Color(0xFFB55D14),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFCE2C7),
    onPrimaryContainer = Color(0xFF451F02),
    secondary = Color(0xFF8C4E1B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDE0CE),
    onSecondaryContainer = Color(0xFF2B2016),
    tertiary = Color(0xFF157A4B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD9F5E6),
    onTertiaryContainer = Color(0xFF0A3D25),
    background = Color(0xFFF9F4EC),
    onBackground = Color(0xFF201A14),
    surface = Color(0xFFFFFBF5),
    onSurface = Color(0xFF201A14),
    surfaceVariant = Color(0xFFF0E6D8),
    onSurfaceVariant = Color(0xFF54473B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF6EE),
    surfaceContainer = Color(0xFFF3EBDF),
    surfaceContainerHigh = Color(0xFFECE1D2),
    surfaceContainerHighest = Color(0xFFE3D5C3),
    outline = Color(0xFFB8A996),
    outlineVariant = Color(0xFFD8CBB8),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E2),
    onErrorContainer = Color(0xFF5C110D)
)

/**
 * Builds the Material 3 ColorScheme with optional class-colored primary/focus accents.
 * Preserves semantic error/warning/rarity/price colors intact in both dark and light themes.
 */
fun buildMaruColorScheme(
    darkTheme: Boolean,
    useClassColor: Boolean,
    activeClass: WowClass?
): ColorScheme {
    val base = if (darkTheme) DefaultMaruDarkColorScheme else DefaultMaruLightColorScheme
    if (!useClassColor || activeClass == null) return base
    val accent = resolveClassAccentTokens(activeClass, darkTheme) ?: return base
    return base.copy(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = accent.primaryContainer,
        onPrimaryContainer = accent.onPrimaryContainer,
        secondary = accent.secondary,
        onSecondary = accent.onSecondary
    )
}

@Composable
fun MaruTheme(
    darkTheme: Boolean = true,
    useClassColor: Boolean = false,
    activeClass: WowClass? = null,
    fontChoice: MaruFontChoice = MaruFontChoice.DEFAULT,
    content: @Composable () -> Unit
) {
    val colorScheme = buildMaruColorScheme(
        darkTheme = darkTheme,
        useClassColor = useClassColor,
        activeClass = activeClass
    )
    val extendedColors = if (darkTheme) MaruDarkExtendedColors else MaruLightExtendedColors
    MaruSystemBarsAppearance(darkTheme = darkTheme)
    CompositionLocalProvider(
        LocalMaruColors provides extendedColors,
        LocalMaruFontChoice provides fontChoice
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = maruTypography(fontChoice),
            content = content
        )
    }
}

@Composable
private fun MaruSystemBarsAppearance(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(view) { view.context.findComponentActivity() } ?: return

    SideEffect {
        applyMaruSystemBars(activity = activity, view = view, darkTheme = darkTheme)
    }
    DisposableEffect(lifecycleOwner, activity, view, darkTheme) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                applyMaruSystemBars(activity = activity, view = view, darkTheme = darkTheme)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}

private fun applyMaruSystemBars(
    activity: ComponentActivity,
    view: View,
    darkTheme: Boolean
) {
    val transparent = android.graphics.Color.TRANSPARENT
    val barStyle = if (darkTheme) {
        SystemBarStyle.dark(transparent)
    } else {
        SystemBarStyle.light(transparent, transparent)
    }
    activity.enableEdgeToEdge(
        statusBarStyle = barStyle,
        navigationBarStyle = barStyle
    )
    WindowCompat.getInsetsController(activity.window, view).apply {
        isAppearanceLightStatusBars = !darkTheme
        isAppearanceLightNavigationBars = !darkTheme
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}

val MaterialTheme.maruColors: MaruExtendedColors
    @Composable
    get() = LocalMaruColors.current

/**
 * High-contrast Material 3 [SwitchColors] for both dark and light Maru themes.
 * Keeps the thumb, track, and outline clearly distinguishable when unchecked,
 * checked, or temporarily disabled (e.g., during Poise ZIP import).
 */
@Composable
fun maruSwitchColors(): SwitchColors {
    val scheme = MaterialTheme.colorScheme
    return SwitchDefaults.colors(
        checkedThumbColor = scheme.onPrimary,
        checkedTrackColor = scheme.primary,
        checkedBorderColor = scheme.primary,
        uncheckedThumbColor = scheme.onSurfaceVariant,
        uncheckedTrackColor = scheme.surfaceContainerLow,
        uncheckedBorderColor = scheme.onSurfaceVariant.copy(alpha = 0.72f),
        disabledCheckedThumbColor = scheme.onPrimary.copy(alpha = 0.78f),
        disabledCheckedTrackColor = scheme.primary.copy(alpha = 0.45f),
        disabledCheckedBorderColor = scheme.primary.copy(alpha = 0.45f),
        disabledUncheckedThumbColor = scheme.onSurfaceVariant.copy(alpha = 0.68f),
        disabledUncheckedTrackColor = scheme.surfaceContainerLow.copy(alpha = 0.72f),
        disabledUncheckedBorderColor = scheme.onSurfaceVariant.copy(alpha = 0.50f)
    )
}

/**
 * High-contrast Material 3 [SegmentedButtonColors] so active vs. inactive Gear source tabs
 * (`AH`, `Suffix`, `Dungeons`, `All`), category segments, and mode toggles are immediately
 * distinguishable in both dark and light themes across every class palette.
 */
@Composable
fun maruSegmentedButtonColors(): SegmentedButtonColors {
    val scheme = MaterialTheme.colorScheme
    val maru = MaterialTheme.maruColors
    return SegmentedButtonDefaults.colors(
        activeContainerColor = scheme.primary,
        activeContentColor = scheme.onPrimary,
        activeBorderColor = scheme.primary,
        inactiveContainerColor = scheme.surfaceContainerLow,
        inactiveContentColor = scheme.onSurfaceVariant,
        inactiveBorderColor = maru.cardBorder
    )
}
