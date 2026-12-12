package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
                primary = Color(0xFFD1A679),
                onPrimary = Color(0xFF1D140B),
                primaryContainer = Color(0xFF473321),
                onPrimaryContainer = Color(0xFFF3DEC8),
                secondary = Color(0xFFE0BE99),
                onSecondary = Color(0xFF1D140B)
            )
            WowClass.MAGE -> ClassAccentTokens(
                primary = Color(0xFF4FD0F2),
                onPrimary = Color(0xFF05202A),
                primaryContainer = Color(0xFF103F4E),
                onPrimaryContainer = Color(0xFFC8F1FC),
                secondary = Color(0xFF88E0F7),
                onSecondary = Color(0xFF05202A)
            )
            WowClass.ROGUE -> ClassAccentTokens(
                primary = Color(0xFFF5E663),
                onPrimary = Color(0xFF211D04),
                primaryContainer = Color(0xFF47400E),
                onPrimaryContainer = Color(0xFFFAF3B2),
                secondary = Color(0xFFF8EE90),
                onSecondary = Color(0xFF211D04)
            )
            WowClass.PRIEST -> ClassAccentTokens(
                primary = Color(0xFFE6ECF5),
                onPrimary = Color(0xFF141920),
                primaryContainer = Color(0xFF39414D),
                onPrimaryContainer = Color(0xFFF5F7FA),
                secondary = Color(0xFFCFD8E6),
                onSecondary = Color(0xFF141920)
            )
            WowClass.HUNTER -> ClassAccentTokens(
                primary = Color(0xFFAAD372),
                onPrimary = Color(0xFF152408),
                primaryContainer = Color(0xFF2E4716),
                onPrimaryContainer = Color(0xFFDDF0C0),
                secondary = Color(0xFFC5E39B),
                onSecondary = Color(0xFF152408)
            )
            WowClass.WARLOCK -> ClassAccentTokens(
                primary = Color(0xFFA5A6FF),
                onPrimary = Color(0xFF14133D),
                primaryContainer = Color(0xFF2E2E6E),
                onPrimaryContainer = Color(0xFFE0E0FF),
                secondary = Color(0xFFC2C3FF),
                onSecondary = Color(0xFF14133D)
            )
            WowClass.PALADIN -> ClassAccentTokens(
                primary = Color(0xFFF48CBA),
                onPrimary = Color(0xFF360B20),
                primaryContainer = Color(0xFF5A223D),
                onPrimaryContainer = Color(0xFFFCD4E6),
                secondary = Color(0xFFF8B0D0),
                onSecondary = Color(0xFF360B20)
            )
            WowClass.SHAMAN -> ClassAccentTokens(
                primary = Color(0xFF58A6FF),
                onPrimary = Color(0xFF041C38),
                primaryContainer = Color(0xFF0F3B6E),
                onPrimaryContainer = Color(0xFFD0E6FF),
                secondary = Color(0xFF8CC1FF),
                onSecondary = Color(0xFF041C38)
            )
            WowClass.DRUID -> ClassAccentTokens(
                primary = Color(0xFFFF9233),
                onPrimary = Color(0xFF2B1300),
                primaryContainer = Color(0xFF572B04),
                onPrimaryContainer = Color(0xFFFFDBBA),
                secondary = Color(0xFFFFB26B),
                onSecondary = Color(0xFF2B1300)
            )
        }
    } else {
        when (wowClass) {
            WowClass.WARRIOR -> ClassAccentTokens(
                primary = Color(0xFF7B522B),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFF2DFCC),
                onPrimaryContainer = Color(0xFF36210E),
                secondary = Color(0xFF94683E),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.MAGE -> ClassAccentTokens(
                primary = Color(0xFF006B8F),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFCBEFFF),
                onPrimaryContainer = Color(0xFF002E3F),
                secondary = Color(0xFF1782A6),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.ROGUE -> ClassAccentTokens(
                primary = Color(0xFF7D6300),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFF1B8),
                onPrimaryContainer = Color(0xFF362900),
                secondary = Color(0xFF967700),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.PRIEST -> ClassAccentTokens(
                primary = Color(0xFF475569),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE2E8F0),
                onPrimaryContainer = Color(0xFF1E293B),
                secondary = Color(0xFF64748B),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.HUNTER -> ClassAccentTokens(
                primary = Color(0xFF3F6B1F),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFDDF2C9),
                onPrimaryContainer = Color(0xFF1B3309),
                secondary = Color(0xFF558531),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.WARLOCK -> ClassAccentTokens(
                primary = Color(0xFF4E47B8),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE3E2FF),
                onPrimaryContainer = Color(0xFF1F1A66),
                secondary = Color(0xFF6760CF),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.PALADIN -> ClassAccentTokens(
                primary = Color(0xFFA6346B),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFD8E8),
                onPrimaryContainer = Color(0xFF4A0F2C),
                secondary = Color(0xFFC24A83),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.SHAMAN -> ClassAccentTokens(
                primary = Color(0xFF0054AD),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD2E6FF),
                onPrimaryContainer = Color(0xFF00254F),
                secondary = Color(0xFF186CC7),
                onSecondary = Color(0xFFFFFFFF)
            )
            WowClass.DRUID -> ClassAccentTokens(
                primary = Color(0xFFB34700),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFDFC7),
                onPrimaryContainer = Color(0xFF471900),
                secondary = Color(0xFFCC5B10),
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

val MaterialTheme.maruColors: MaruExtendedColors
    @Composable
    get() = LocalMaruColors.current
