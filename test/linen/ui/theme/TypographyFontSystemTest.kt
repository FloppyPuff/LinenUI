package linen.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class TypographyFontSystemTest {

    private fun displayTokens(typography: LinenTypography): List<androidx.compose.ui.text.TextStyle> = listOf(
        typography.largeTitle,
        typography.heroFigure,
        typography.statFigure,
        typography.sectionHead,
        typography.cardTitle,
        typography.rowLabel,
        typography.optionTitle,
        typography.action,
        typography.rowSub,
        typography.countPill,
        typography.caption,
        typography.chartLabel,
        typography.mono,
        typography.monoSmall,
        typography.microBrand,
    )

    @Test
    fun brandAndControlTypography_followsSelectedDisplayFontFamily() {
        val space = resolveLinenTypography(LinenDisplayFont.SPACE_GROTESK)
        val google = resolveLinenTypography(LinenDisplayFont.GOOGLE_SANS_FLEX)
        assertEquals(SpaceGroteskTypography, space)
        assertEquals(GoogleSansFlexTypography, google)
        displayTokens(space).forEach { style ->
            assertEquals(SpaceGroteskFontFamily, style.fontFamily)
        }
        displayTokens(google).forEach { style ->
            assertEquals(GoogleSansFlexFontFamily, style.fontFamily)
        }
        assertEquals(SpaceGroteskFontFamily, resolveDisplayFontFamily(LinenDisplayFont.SPACE_GROTESK))
        assertEquals(GoogleSansFlexFontFamily, resolveDisplayFontFamily(LinenDisplayFont.GOOGLE_SANS_FLEX))
    }

    @Test
    fun longFormAndInputTypography_keepsSystemUiFontForChineseReadability() {
        listOf(SpaceGroteskTypography, GoogleSansFlexTypography).forEach { typography ->
            listOf(
                typography.field,
                typography.body,
                typography.optionDesc,
            ).forEach { style ->
                assertEquals(LinenUiFont, style.fontFamily)
            }
        }
    }

    @Test
    fun displayFontPreference_parsesKnownValuesAndFallsBackToSpaceGrotesk() {
        assertEquals(LinenDisplayFont.SPACE_GROTESK, LinenDisplayFont.Default)
        assertEquals(LinenDisplayFont.SPACE_GROTESK, LinenDisplayFont.fromStorage(null))
        assertEquals(LinenDisplayFont.SPACE_GROTESK, LinenDisplayFont.fromStorage("UNKNOWN"))
        assertEquals(LinenDisplayFont.GOOGLE_SANS_FLEX, LinenDisplayFont.fromStorage("GOOGLE_SANS_FLEX"))
    }
}
