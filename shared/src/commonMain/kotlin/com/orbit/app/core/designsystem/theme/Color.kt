package com.orbit.app.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// The only place in the app where colors are defined. Contrast ratios are WCAG 2.x, and ComponentContrastTest checks them.
//
// Three key colours, each used as tones of one palette (#293): a cool neutral for the page, panels and text, the brand
// blue and a warm coral. The number after a name is its tone, CIELAB L*: two tones 50 apart are at least 4.5:1, so the
// tone alone says whether text can sit on a fill. Error and the two balance fills are the only colours outside the three.
//
// Each theme has a high-contrast variant, taken when the phone asks for more contrast (Android's contrast level, iOS's
// Increase Contrast): every text pair is 7:1 (WCAG AAA) and the page, a panel and a field stand further apart.

// Ink and paper: text and the primary action, whatever the space.
val Ink = Color(0xFF0E1230)
val Paper = Color(0xFFF3F4F9)
val White = Color(0xFFFFFFFF)
/** The second line on a vivid fill: ink, a little softer. */
val InkSoft = Color(0xFF2A2E4E)

// The cool neutral. Depth is its tones: the page, a panel on it, a sunk fill in the panel. Each step is checked to stand
// apart from the one under it (ComponentContrastTest).
private val Neutral6 = Color(0xFF131318)
private val Neutral17 = Color(0xFF2A292F)
private val Neutral22 = Color(0xFF35343A)
private val Neutral25 = Color(0xFF3B3B41)
private val Neutral30 = Color(0xFF47464C)
private val Neutral40 = Color(0xFF5E5E64)
private val Neutral50 = Color(0xFF77767D)
private val Neutral60 = Color(0xFF919097)
private val Neutral70 = Color(0xFFABAAB2)
private val Neutral80 = Color(0xFFC6C6CD)
private val Neutral87 = Color(0xFFDAD9E1)
private val Neutral90 = Color(0xFFE2E2E9)
private val Neutral92 = Color(0xFFE8E7EF)
private val Neutral94 = Color(0xFFEEEDF5)

// The brand blue.
private val Blue25 = Color(0xFF023A77)
private val Blue30 = Color(0xFF03468C)
private val Blue40 = Color(0xFF045DB7)
private val Blue60 = Color(0xFF5D8EF1)
private val Blue70 = Color(0xFF88A9FF)
private val Blue80 = Color(0xFFB5C5FE)
private val Blue90 = Color(0xFFDBE1FF)
private val Blue95 = Color(0xFFEDF0FE)

// A balance is the one meaning with its own pair, as in every money app: teal to get back, coral owed (#293).
private val CreditFill = Color(0xFF4BDFCB)
private val DebitFill = Color(0xFFFF9A78)

// The warm coral.
private val Coral40 = Color(0xFFA63A22)
private val Coral70 = Color(0xFFFF8B6C)
private val Coral80 = Color(0xFFFEB5A0)
private val Coral90 = Color(0xFFFFDBD1)

// Error is a crimson, 25 degrees of hue away from the coral, so an owed balance never reads as a failure.
private val Crimson30 = Color(0xFF91012F)
private val Crimson40 = Color(0xFFBC0840)
private val Crimson70 = Color(0xFFFF8797)
private val Crimson90 = Color(0xFFFEDADC)

// Surface roles: `surface` is the flat page, `surfaceBright` a panel and `surfaceContainer` the sunk fill of a field or
// a chip. M3 components that default to the container roles read as panels or sunk fills without further styling.
// `primary` is ink, not a brand colour: what matters most on a screen is the strongest contrast, not a hue.
internal val LightColors = lightColorScheme(
    primary = Ink,
    onPrimary = White,
    primaryContainer = Neutral94,
    onPrimaryContainer = Ink,
    inversePrimary = Paper,
    secondary = Blue40,
    onSecondary = White,
    // A tonal button and the assistant's soft fill: blue, so it reads as something to tap on the page and on a panel.
    secondaryContainer = Blue80,
    onSecondaryContainer = Ink,
    tertiary = Coral40,
    onTertiary = White,
    tertiaryContainer = Coral90,
    onTertiaryContainer = Ink,
    background = Neutral92,
    onBackground = Ink,
    surface = Neutral92,
    onSurface = Ink,
    surfaceVariant = Neutral94,
    onSurfaceVariant = Neutral30,
    surfaceContainerLowest = White,
    surfaceContainerLow = White,
    surfaceContainer = Neutral94,
    surfaceContainerHigh = White,
    surfaceContainerHighest = Neutral94,
    surfaceBright = White,
    inverseSurface = Ink,
    inverseOnSurface = White,
    outline = Neutral50,
    outlineVariant = Neutral80,
    error = Crimson40,
    onError = White,
)

internal val DarkColors = darkColorScheme(
    primary = Paper,
    onPrimary = Ink,
    primaryContainer = Neutral22,
    onPrimaryContainer = Paper,
    inversePrimary = Ink,
    secondary = Blue80,
    onSecondary = Ink,
    secondaryContainer = Blue30,
    onSecondaryContainer = Paper,
    tertiary = Coral80,
    onTertiary = Ink,
    tertiaryContainer = Neutral22,
    onTertiaryContainer = Paper,
    background = Neutral6,
    onBackground = Paper,
    surface = Neutral6,
    onSurface = Paper,
    surfaceVariant = Neutral22,
    onSurfaceVariant = Neutral80,
    surfaceContainerLowest = Neutral17,
    surfaceContainerLow = Neutral17,
    surfaceContainer = Neutral22,
    surfaceContainerHigh = Neutral17,
    surfaceContainerHighest = Neutral22,
    surfaceBright = Neutral17,
    inverseSurface = Paper,
    inverseOnSurface = Ink,
    outline = Neutral60,
    outlineVariant = Neutral22,
    error = Crimson70,
    onError = Ink,
)

// More contrast: the secondary text and the error a tone further from their fills, and the page, a panel and a field
// each a clear step apart.
internal val LightHighContrastColors = LightColors.copy(
    primaryContainer = Neutral90,
    secondary = Blue30,
    background = Neutral87,
    surface = Neutral87,
    surfaceVariant = Neutral90,
    onSurfaceVariant = Neutral25,
    surfaceContainer = Neutral90,
    surfaceContainerHighest = Neutral90,
    outline = Neutral30,
    outlineVariant = Neutral50,
    error = Crimson30,
)

internal val DarkHighContrastColors = DarkColors.copy(
    primaryContainer = Neutral30,
    tertiaryContainer = Neutral30,
    surfaceVariant = Neutral30,
    onSurfaceVariant = Neutral90,
    surfaceContainerLowest = Neutral22,
    surfaceContainerLow = Neutral22,
    surfaceContainer = Neutral30,
    surfaceContainerHigh = Neutral22,
    surfaceContainerHighest = Neutral30,
    surfaceBright = Neutral22,
    outline = Neutral80,
    outlineVariant = Neutral50,
    error = Crimson90,
)

/**
 * What the accent paints. [fill], [vivid] and [partner] always carry [Ink] text; [page] carries the theme's own ink;
 * [selected] and [done] are fills on a panel. Read the current one with `OrbitTheme.accent`.
 */
@Immutable
data class OrbitAccent(
    /** Avatars, the add button and the mark. Decorative on the page. */
    val fill: Color,
    /** The loud fills: a colour header, a selected day. */
    val vivid: Color,
    /** The warm fill that sits next to [vivid]. */
    val partner: Color,
    /** The page behind the panels: one flat colour. */
    val page: Color,
    /** The selected tab of the bar. */
    val selected: Color,
    /** A row that is done. */
    val done: Color,
)

/** Semantic colors outside the M3 scheme. Read them via `OrbitTheme.colors`. */
@Immutable
data class OrbitColors(
    /** Fills that tell people apart (avatars) and the badges of spaces. Text on them is always [Ink]. */
    val spaceAccents: List<Color>,
    /** What the accent paints in this theme, the same in every space: a space is told apart by its people (#293). */
    val brand: OrbitAccent,
    /** Ink for what must be read but stay quiet: an unticked check, an unselected tab. */
    val inkTertiary: Color,
    /** The soft shadow of panels. */
    val shadow: Color,
    /** A balance that gets money back, as a whole row. Text on it is always [Ink]. */
    val credit: Color,
    /** A balance that owes money, as a whole row. Text on it is always [Ink]. */
    val debit: Color,
) {
    /** The fill for [index] (a member's position, a space's badge), wrapping around the list. */
    fun spaceAccent(index: Int): Color = spaceAccents[index.mod(spaceAccents.size)]
}

// Tones of the blue and the coral, alternating so two faces side by side differ. Ink is 8:1 or better on each.
private val SpaceAccents = listOf(Blue80, Coral80, Blue70, Coral70, Blue90, Coral90)

internal val LightOrbitColors = OrbitColors(
    spaceAccents = SpaceAccents,
    brand = OrbitAccent(
        fill = Blue60,
        vivid = Blue80,
        partner = Coral80,
        page = Neutral92,
        selected = Blue90,
        done = Blue95,
    ),
    inkTertiary = Neutral40,
    shadow = Ink,
    credit = CreditFill,
    debit = DebitFill,
)

internal val DarkOrbitColors = OrbitColors(
    spaceAccents = SpaceAccents,
    brand = OrbitAccent(
        fill = Blue70,
        vivid = Blue80,
        partner = Coral80,
        page = Neutral6,
        selected = Blue30,
        done = Blue25,
    ),
    inkTertiary = Neutral70,
    shadow = Color.Black,
    credit = CreditFill,
    debit = DebitFill,
)

internal val LightHighContrastOrbitColors = LightOrbitColors.copy(
    brand = LightOrbitColors.brand.copy(fill = Blue70, page = Neutral87),
    inkTertiary = Neutral30,
)

internal val DarkHighContrastOrbitColors = DarkOrbitColors.copy(inkTertiary = Neutral80)
