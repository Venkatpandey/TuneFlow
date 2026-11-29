package com.tuneflow.tv

import androidx.compose.ui.graphics.Color
import com.tuneflow.core.design.TuneFlowThemeId
import com.tuneflow.core.design.TuneFlowThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AppSettingsDialogTest {
    @Test
    fun themeResolution_defaultTheme() {
        val theme = TuneFlowThemes.fromId("default")
        assertEquals(TuneFlowThemeId.Default, theme.id)
        assertEquals("Default", theme.displayName)
    }

    @Test
    fun themeResolution_plainDarkTheme() {
        val theme = TuneFlowThemes.fromId("plain_dark")
        assertEquals(TuneFlowThemeId.PlainDark, theme.id)
        assertEquals("Plain Dark", theme.displayName)
        assertEquals(Color(0xFF000000), theme.colorScheme.background)
        assertEquals(Color(0xFFFFFFFF), theme.colorScheme.onBackground)
    }

    @Test
    fun themeResolution_redHotTheme() {
        val theme = TuneFlowThemes.fromId("red_hot")
        assertEquals(TuneFlowThemeId.RedHot, theme.id)
        assertEquals("Red Hot", theme.displayName)
        // #990000 background, white text, and #333333 highlights
        assertEquals(Color(0xFF990000), theme.colorScheme.background)
        assertEquals(Color(0xFFFFFFFF), theme.colorScheme.onBackground)
        assertEquals(Color(0xFF333333), theme.colorScheme.surfaceVariant)
        assertEquals(Color(0xFF333333), theme.colorScheme.primaryContainer)
    }

    @Test
    fun themeResolution_matrixTheme() {
        val theme = TuneFlowThemes.fromId("matrix")
        assertEquals(TuneFlowThemeId.Matrix, theme.id)
        assertEquals("Matrix", theme.displayName)
        assertEquals(Color(0xFF000000), theme.colorScheme.background)
        assertEquals(Color(0xFF00FF66), theme.colorScheme.onBackground)
        assertEquals(Color(0xFF00FF66), theme.colorScheme.primary)
    }

    @Test
    fun themeResolution_yellowTheme() {
        val theme = TuneFlowThemes.fromId("yellow")
        assertEquals(TuneFlowThemeId.Yellow, theme.id)
        assertEquals("Yellow", theme.displayName)
        assertEquals(Color(0xFF121004), theme.colorScheme.background)
        assertEquals(Color(0xFFFFE548), theme.colorScheme.onBackground)
        assertEquals(Color(0xFFFFD60A), theme.colorScheme.primary)
    }

    @Test
    fun themeResolution_pacificOceanBlueTheme() {
        val theme = TuneFlowThemes.fromId("pacific_ocean_blue")
        assertEquals(TuneFlowThemeId.PacificOceanBlue, theme.id)
        assertEquals("Pacific Ocean Blue", theme.displayName)
        assertEquals(Color(0xFF013A63), theme.colorScheme.background)
        assertEquals(Color(0xFFFFFFFF), theme.colorScheme.onBackground)
        assertEquals(Color(0xFF56CFE1), theme.colorScheme.primary)
    }

    @Test
    fun themeResolution_caseInsensitiveLegacyAndFallback() {
        assertEquals(TuneFlowThemeId.Matrix, TuneFlowThemes.fromId("MATRIX").id)
        assertEquals(TuneFlowThemeId.RedHot, TuneFlowThemes.fromId("RED_HOT").id)
        assertEquals(TuneFlowThemeId.RedHot, TuneFlowThemes.fromId("BANANABOB").id)
        assertEquals(TuneFlowThemeId.PlainDark, TuneFlowThemes.fromId("PLAIN_DARK").id)
        assertEquals(TuneFlowThemeId.Yellow, TuneFlowThemes.fromId("YELLOW").id)
        assertEquals(TuneFlowThemeId.PacificOceanBlue, TuneFlowThemes.fromId("PACIFIC_OCEAN_BLUE").id)
        assertEquals(TuneFlowThemeId.Default, TuneFlowThemes.fromId("unknown_xyz").id)
        assertEquals(TuneFlowThemeId.Default, TuneFlowThemes.fromId(null).id)
    }

    @Test
    fun allAvailableThemesArePresentInCuratedList() {
        val allThemes = TuneFlowThemes.all
        assertEquals(6, allThemes.size)
        assertNotNull(allThemes.find { it.id == TuneFlowThemeId.Default })
        assertNotNull(allThemes.find { it.id == TuneFlowThemeId.PlainDark })
        assertNotNull(allThemes.find { it.id == TuneFlowThemeId.RedHot })
        assertNotNull(allThemes.find { it.id == TuneFlowThemeId.Matrix })
        assertNotNull(allThemes.find { it.id == TuneFlowThemeId.Yellow })
        assertNotNull(allThemes.find { it.id == TuneFlowThemeId.PacificOceanBlue })
    }
}
