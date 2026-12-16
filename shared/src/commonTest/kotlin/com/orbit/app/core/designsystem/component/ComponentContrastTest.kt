package com.orbit.app.core.designsystem.component

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.orbit.app.core.designsystem.theme.DarkColors
import com.orbit.app.core.designsystem.theme.DarkHighContrastColors
import com.orbit.app.core.designsystem.theme.DarkHighContrastOrbitColors
import com.orbit.app.core.designsystem.theme.LightColors
import com.orbit.app.core.designsystem.theme.LightHighContrastColors
import com.orbit.app.core.designsystem.theme.LightHighContrastOrbitColors
import com.orbit.app.core.designsystem.theme.OrbitColors
import com.orbit.app.core.designsystem.theme.DarkOrbitColors
import com.orbit.app.core.designsystem.theme.LightOrbitColors
import com.orbit.app.core.designsystem.theme.InkSoft
import com.orbit.app.core.designsystem.theme.Ink
import kotlin.test.Test
import kotlin.test.assertTrue

/** Every text color the base components draw passes WCAG AA (4.5:1) on each fill they draw it on. */
/** The smallest step between two surfaces that the eye still reads as one on top of the other. */
private const val SURFACE_STEP = 1.15f

/** With more contrast asked for: every text pair is AAA, and surfaces sit a clear step apart. */
private const val HIGH_CONTRAST_TEXT = 7f
private const val HIGH_CONTRAST_SURFACE_STEP = 1.2f

class ComponentContrastTest {

    private fun ColorScheme.textOnFill(): Map<String, Pair<Color, Color>> = mapOf(
        "button label" to (onPrimary to primary),
        "the label of a destructive button" to (onError to error),
        "text and text buttons on a panel, a sheet or a dialog" to (onSurface to surfaceBright),
        "secondary text on a panel, a sheet or a dialog" to (onSurfaceVariant to surfaceBright),
        "text on a field, a chip or a tonal button" to (onSurface to surfaceContainer),
        "placeholder, icons and the neutral pill on a sunk fill" to (onSurfaceVariant to surfaceContainer),
        "error on a panel" to (error to surfaceBright),
        "error on a field" to (error to surfaceContainer),
        "turn card and floating field" to (inverseOnSurface to inverseSurface),
        "the calendar's completed indicators on a panel" to (onSurfaceVariant to surfaceBright),
        "on the assistant's soft blue" to (onSecondaryContainer to secondaryContainer),
        "the assistant's blue as text on a panel" to (secondary to surfaceBright),
    )

    /** The accent, over what it paints, and each fill that tells spaces and people apart. The fills always carry navy. */
    private fun OrbitColors.textOnAccents(scheme: ColorScheme): Map<String, Pair<Color, Color>> = mapOf(
        "text on the page" to (scheme.onSurface to brand.page),
        "secondary text on the page" to (scheme.onSurfaceVariant to brand.page),
        "the add button" to (Ink to brand.fill),
        "a tile and a header on vivid" to (Ink to brand.vivid),
        "the peek of a header on vivid" to (InkSoft to brand.vivid),
        "the turn card's partner" to (Ink to brand.partner),
        "the selected tab and calendar date" to (scheme.onSurface to brand.selected),
        "a selected past calendar date" to (scheme.onSurfaceVariant to brand.selected),
        "a row that is done" to (scheme.onSurface to brand.done),
        "the quiet title of a row that is done" to (scheme.onSurfaceVariant to brand.done),
        "a balance to get back" to (Ink to credit),
        "a balance owed" to (Ink to debit),
    ) + spaceAccents.mapIndexed { index, fill -> "a face or a badge on fill $index" to (Ink to fill) }

    private fun OrbitColors.textOnStates(scheme: ColorScheme): Map<String, Pair<Color, Color>> = mapOf(
        "an unselected tab" to (inkTertiary to scheme.surfaceBright),
    )

    /**
     * Surfaces that must stand apart from what they sit on, though they carry no text of their own: the page, a panel
     * on it, a field in the panel, and a tonal button wherever it goes. A flat page makes these the only depth (#293).
     */
    private fun ColorScheme.surfaceSteps(): Map<String, Pair<Color, Color>> = mapOf(
        "a panel on the page" to (surfaceBright to surface),
        "a field or a chip in a panel" to (surfaceContainer to surfaceBright),
        "a tonal button on the page" to (secondaryContainer to surface),
        "a tonal button on a panel" to (secondaryContainer to surfaceBright),
    )

    private fun assertStandsApart(pairs: Map<String, Pair<Color, Color>>, step: Float = SURFACE_STEP) =
        pairs.forEach { (use, colors) ->
            val ratio = contrast(colors.first, colors.second)
            assertTrue(ratio >= step, "$use is $ratio:1")
        }

    private fun contrast(a: Color, b: Color): Float {
        val lighter = maxOf(a.luminance(), b.luminance())
        val darker = minOf(a.luminance(), b.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun assertAA(pairs: Map<String, Pair<Color, Color>>, minimum: Float = 4.5f) =
        pairs.forEach { (use, colors) ->
            val ratio = contrast(colors.first, colors.second)
            assertTrue(ratio >= minimum, "$use is $ratio:1")
        }

    private fun assertHighContrast(scheme: ColorScheme, colors: OrbitColors) {
        assertStandsApart(scheme.surfaceSteps(), HIGH_CONTRAST_SURFACE_STEP)
        assertAA(scheme.textOnFill(), HIGH_CONTRAST_TEXT)
        assertAA(colors.textOnAccents(scheme), HIGH_CONTRAST_TEXT)
        assertAA(colors.textOnStates(scheme), HIGH_CONTRAST_TEXT)
    }

    @Test
    fun calendarLateBarsStandApartFromThePanelAndSelection() {
        val themes = listOf(
            LightColors to LightOrbitColors, DarkColors to DarkOrbitColors,
            LightHighContrastColors to LightHighContrastOrbitColors,
            DarkHighContrastColors to DarkHighContrastOrbitColors,
        )
        for ((scheme, colors) in themes) {
            assertStandsApart(
                mapOf(
                    "late bar on the calendar panel" to (scheme.tertiary to scheme.surfaceBright),
                    "late bar on the selected date" to (scheme.tertiary to colors.brand.selected),
                ),
                step = 3f,
            )
        }
    }

    @Test
    fun lightSurfacesStandApart() = assertStandsApart(LightColors.surfaceSteps())

    @Test
    fun darkSurfacesStandApart() = assertStandsApart(DarkColors.surfaceSteps())

    @Test
    fun lightSchemeIsAA() = assertAA(LightColors.textOnFill())

    @Test
    fun darkSchemeIsAA() = assertAA(DarkColors.textOnFill())

    @Test
    fun lightAccentsAreAA() = assertAA(LightOrbitColors.textOnAccents(LightColors))

    @Test
    fun darkAccentsAreAA() = assertAA(DarkOrbitColors.textOnAccents(DarkColors))

    @Test
    fun lightStatesAreAA() = assertAA(LightOrbitColors.textOnStates(LightColors))

    @Test
    fun darkStatesAreAA() = assertAA(DarkOrbitColors.textOnStates(DarkColors))

    @Test
    fun lightHighContrastIsAAA() = assertHighContrast(LightHighContrastColors, LightHighContrastOrbitColors)

    @Test
    fun darkHighContrastIsAAA() = assertHighContrast(DarkHighContrastColors, DarkHighContrastOrbitColors)
}
