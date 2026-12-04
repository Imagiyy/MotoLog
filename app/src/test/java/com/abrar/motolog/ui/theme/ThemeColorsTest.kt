package com.abrar.motolog.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorsTest {

    @Test
    fun fourDistinctSanzoWadaThemesExistWithUniqueArcStyles() {
        assertEquals(4, MotoLogThemes.all.size)
        assertEquals(4, ThemeMode.entries.size)
        assertEquals(
            4,
            MotoLogThemes.all.map { it.arcStyle }.toSet().size
        )
    }

    @Test
    fun noPureBlackOrPureWhiteTokensAnywhereInThemes() {
        val pureBlack = Color(0xFF000000)
        val pureWhite = Color(0xFFFFFFFF)

        MotoLogThemes.all.forEach { theme ->
            val tokens = listOf(
                theme.background,
                theme.surface,
                theme.surfaceVariant,
                theme.onSurface,
                theme.mutedText,
                theme.accent,
                theme.onAccent,
                theme.accentContainer,
                theme.onAccentContainer,
                theme.arcTrack,
                theme.arcLow,
                theme.arcMid,
                theme.arcHigh,
                theme.gpsGood,
                theme.gpsWarning,
                theme.gpsError
            )
            tokens.forEach { token ->
                assertNotEquals("${theme.mode} must not use pure black", pureBlack, token)
                assertNotEquals("${theme.mode} must not use pure white", pureWhite, token)
            }
        }
    }

    @Test
    fun speedDigitsMeetWcagAaaAndMutedMeetsAaInEveryTheme() {
        MotoLogThemes.all.forEach { theme ->
            val onBg = wcagContrastRatio(theme.onSurface.luminance(), theme.background.luminance())
            val onSurface = wcagContrastRatio(theme.onSurface.luminance(), theme.surface.luminance())
            val onVariant = wcagContrastRatio(theme.onSurface.luminance(), theme.surfaceVariant.luminance())

            assertTrue("${theme.mode} onSurface vs background ($onBg) must be >= 7.0 (AAA)", onBg >= 7.0f)
            assertTrue("${theme.mode} onSurface vs surface ($onSurface) must be >= 7.0 (AAA)", onSurface >= 7.0f)
            assertTrue("${theme.mode} onSurface vs surfaceVariant ($onVariant) must be >= 7.0 (AAA)", onVariant >= 7.0f)

            val mutedOnSurface = wcagContrastRatio(theme.mutedText.luminance(), theme.surface.luminance())
            val mutedOnVariant = wcagContrastRatio(theme.mutedText.luminance(), theme.surfaceVariant.luminance())
            assertTrue("${theme.mode} muted vs surface ($mutedOnSurface) must be >= 4.5 (AA)", mutedOnSurface >= 4.5f)
            assertTrue("${theme.mode} muted vs surfaceVariant ($mutedOnVariant) must be >= 4.5 (AA)", mutedOnVariant >= 4.5f)

            val onAccentRatio = wcagContrastRatio(theme.onAccent.luminance(), theme.accent.luminance())
            assertTrue("${theme.mode} onAccent vs accent ($onAccentRatio) must be >= 4.5 (AA)", onAccentRatio >= 4.5f)

            val onContainerRatio = wcagContrastRatio(
                theme.onAccentContainer.luminance(),
                theme.accentContainer.luminance()
            )
            assertTrue("${theme.mode} onAccentContainer vs container ($onContainerRatio) must be >= 7.0", onContainerRatio >= 7.0f)
        }
    }

    @Test
    fun semanticGpsColorsAreIdenticalAcrossAllThemes() {
        val base = MotoLogThemes.SumiShu
        MotoLogThemes.all.forEach { theme ->
            assertEquals(base.gpsGood, theme.gpsGood)
            assertEquals(base.gpsWarning, theme.gpsWarning)
            assertEquals(base.gpsError, theme.gpsError)
        }
    }

    @Test
    fun legacyThemeModesMigrateCleanlyToSanzoWadaModes() {
        assertEquals(ThemeMode.SUMI_SHU, ThemeMode.fromSerialized("RACING_TFT"))
        assertEquals(ThemeMode.SUMI_SHU, ThemeMode.fromSerialized("DARK"))
        assertEquals(ThemeMode.WASHI, ThemeMode.fromSerialized("LIGHT"))
        assertEquals(ThemeMode.AI_KINCHA, ThemeMode.fromSerialized("AI_KINCHA"))
        assertEquals(ThemeMode.MATCHA, ThemeMode.fromSerialized("MATCHA"))
        assertEquals(ThemeMode.SUMI_SHU, ThemeMode.fromSerialized(null))
    }
}

