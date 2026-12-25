package page.nostos.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun fromStorageReadsWebThemesAndMigratesLegacyPaper() {
        assertEquals(ThemeMode.System, ThemeMode.fromStorage(null))
        assertEquals(ThemeMode.System, ThemeMode.fromStorage("system"))
        assertEquals(ThemeMode.Light, ThemeMode.fromStorage("light"))
        assertEquals(ThemeMode.Sepia, ThemeMode.fromStorage("sepia"))
        assertEquals(ThemeMode.Sepia, ThemeMode.fromStorage("paper"))
        assertEquals(ThemeMode.Mist, ThemeMode.fromStorage("mist"))
        assertEquals(ThemeMode.Study, ThemeMode.fromStorage("study"))
        assertEquals(ThemeMode.Dark, ThemeMode.fromStorage("dark"))
        assertEquals(ThemeMode.TrueBlack, ThemeMode.fromStorage("true_black"))
        assertEquals(ThemeMode.System, ThemeMode.fromStorage("unknown"))
        assertEquals(
            listOf("system", "light", "sepia", "mist", "study", "dark", "true_black"),
            ThemeMode.entries.map { it.storageValue },
        )
    }

    @Test
    fun isDarkCoversEveryWebThemeAndFollowsSystem() {
        assertFalse(ThemeMode.Light.isDark(darkTheme = true))
        assertFalse(ThemeMode.Sepia.isDark(darkTheme = true))
        assertTrue(ThemeMode.Mist.isDark(darkTheme = false))
        assertTrue(ThemeMode.Study.isDark(darkTheme = false))
        assertTrue(ThemeMode.Dark.isDark(darkTheme = false))
        assertTrue(ThemeMode.TrueBlack.isDark(darkTheme = false))
        assertTrue(ThemeMode.System.isDark(darkTheme = true))
        assertFalse(ThemeMode.System.isDark(darkTheme = false))
    }

    @Test
    fun newPalettesUseTheExactWebTokenColours() {
        assertEquals(Color(0xFFFBF5EB), SepiaNostosColors.background)
        assertEquals(Color(0xFF2B2118), SepiaNostosColors.text)
        assertEquals(Color(0xFF293E32), SepiaNostosColors.accent)
        assertTrue(SepiaNostosColors.isLight)

        assertEquals(Color(0xFF16181C), MistNostosColors.background)
        assertEquals(Color(0xFF1E2026), MistNostosColors.surface)
        assertEquals(Color(0xFFC8CCD4), MistNostosColors.text)
        assertEquals(Color(0xFF8494B0), MistNostosColors.accent)
        assertFalse(MistNostosColors.isLight)

        assertEquals(Color(0xFF141210), StudyNostosColors.background)
        assertEquals(Color(0xFF1A1814), StudyNostosColors.surface)
        assertEquals(Color(0xFFE4D5BF), StudyNostosColors.text)
        assertEquals(Color(0xFFC9953E), StudyNostosColors.accent)
        assertFalse(StudyNostosColors.isLight)
    }

    @Test
    fun webParityColourRolesUseTheExactTableValues() {
        assertEquals(Color(0xFFE5E7EB), LightNostosColors.controlBorder)
        assertEquals(Color(0xFF121316), LightNostosColors.borderFocus)
        assertEquals(Color(0xFF6E7C90), LightNostosColors.focusRing)
        assertEquals(Color(0xFFEEEEEF), LightNostosColors.hover)
        assertEquals(Color(0xFF293E32), LightNostosColors.accentFill)
        assertEquals(Color(0xFFFFFFFF), LightNostosColors.onAccentFill)
        assertEquals(Color(0xFF121316), LightNostosColors.progress)
        assertEquals(Color(0xFFBA1A1A), LightNostosColors.error)
        assertEquals(Color(0xFFC7C6CB), LightNostosColors.faint)
        assertEquals(Color(0xFFFFFFFF), LightNostosColors.controlActive)
        assertEquals(Color(0xFFEBEDF0), LightNostosColors.dockPill)
        assertEquals(Color(0xFFDFE2E6), LightNostosColors.dockBorder)

        assertEquals(Color(0xFFE6DFD3), SepiaNostosColors.controlBorder)
        assertEquals(Color(0xFF2B2118), SepiaNostosColors.borderFocus)
        assertEquals(Color(0xFF7E6F5F), SepiaNostosColors.focusRing)
        assertEquals(Color(0xFFEFE7D9), SepiaNostosColors.hover)
        assertEquals(Color(0xFF293E32), SepiaNostosColors.accentFill)
        assertEquals(Color(0xFFFEFBF5), SepiaNostosColors.onAccentFill)
        assertEquals(Color(0xFF2B2118), SepiaNostosColors.progress)
        assertEquals(Color(0xFFA8372A), SepiaNostosColors.error)
        assertEquals(Color(0xFFD3CBBF), SepiaNostosColors.faint)
        assertEquals(Color(0xFFFEFBF5), SepiaNostosColors.controlActive)
        assertEquals(Color(0xFFEDE4D6), SepiaNostosColors.dockPill)
        assertEquals(Color(0xFFDFD5C5), SepiaNostosColors.dockBorder)

        assertEquals(Color(0xFF555A66), MistNostosColors.controlBorder)
        assertEquals(Color(0xFF5D6680), MistNostosColors.borderFocus)
        assertEquals(Color(0xFF8494B0), MistNostosColors.focusRing)
        assertEquals(Color(0xFF2D3037), MistNostosColors.hover)
        assertEquals(Color(0xFF4A5874), MistNostosColors.accentFill)
        assertEquals(Color(0xFFDDE0E6), MistNostosColors.onAccentFill)
        assertEquals(Color(0xFFA4B2CB), MistNostosColors.progress)
        assertEquals(Color(0xFFFFB4AB), MistNostosColors.error)
        assertEquals(Color(0xFF42464F), MistNostosColors.faint)
        assertEquals(Color(0xFF383C45), MistNostosColors.controlActive)
        assertEquals(Color(0xFF383C45), MistNostosColors.dockPill)
        assertEquals(Color(0xFF3A3D45), MistNostosColors.dockBorder)

        assertEquals(Color(0xFF5A4F40), StudyNostosColors.controlBorder)
        assertEquals(Color(0xFF6B5E4C), StudyNostosColors.borderFocus)
        assertEquals(Color(0xFFC9953E), StudyNostosColors.focusRing)
        assertEquals(Color(0xFF2A2620), StudyNostosColors.hover)
        assertEquals(Color(0xFF7D5A22), StudyNostosColors.accentFill)
        assertEquals(Color(0xFFF1E6D3), StudyNostosColors.onAccentFill)
        assertEquals(Color(0xFFD4A556), StudyNostosColors.progress)
        assertEquals(Color(0xFFFFB4AB), StudyNostosColors.error)
        assertEquals(Color(0xFF4A4238), StudyNostosColors.faint)
        assertEquals(Color(0xFF3B342B), StudyNostosColors.controlActive)
        assertEquals(Color(0xFF3B342B), StudyNostosColors.dockPill)
        assertEquals(Color(0xFF3A342C), StudyNostosColors.dockBorder)

        assertEquals(Color(0xFF5C6B80), DarkNostosColors.controlBorder)
        assertEquals(Color(0xFF5C6B80), DarkNostosColors.borderFocus)
        assertEquals(Color(0xFF6E7C90), DarkNostosColors.focusRing)
        assertEquals(Color(0xFF20222A), DarkNostosColors.hover)
        assertEquals(Color(0xFF8FBFAE), DarkNostosColors.accent)
        assertEquals(Color(0xFF3A5D53), DarkNostosColors.accentFill)
        assertEquals(Color(0xFFF0F1F4), DarkNostosColors.onAccentFill)
        assertEquals(Color(0xFF8FBFAE), DarkNostosColors.progress)
        assertEquals(Color(0xFFFFB4AB), DarkNostosColors.error)
        assertEquals(Color(0xFF44495A), DarkNostosColors.faint)
        assertEquals(Color(0xFF2F333F), DarkNostosColors.controlActive)
        assertEquals(Color(0xFF313646), DarkNostosColors.dockPill)
        assertEquals(Color(0xFF363B4A), DarkNostosColors.dockBorder)

        assertEquals(Color(0xFF5C6B80), TrueBlackNostosColors.controlBorder)
        assertEquals(Color(0xFF5C6B80), TrueBlackNostosColors.borderFocus)
        assertEquals(Color(0xFF6E7C90), TrueBlackNostosColors.focusRing)
        assertEquals(Color(0xFF1A1B20), TrueBlackNostosColors.hover)
        assertEquals(Color(0xFF8FBFAE), TrueBlackNostosColors.accent)
        assertEquals(Color(0xFF3A5D53), TrueBlackNostosColors.accentFill)
        assertEquals(Color(0xFFF0F1F4), TrueBlackNostosColors.onAccentFill)
        assertEquals(Color(0xFF8FBFAE), TrueBlackNostosColors.progress)
        assertEquals(Color(0xFFFFB4AB), TrueBlackNostosColors.error)
        assertEquals(Color(0xFF44495A), TrueBlackNostosColors.faint)
        assertEquals(Color(0xFF22242C), TrueBlackNostosColors.controlActive)
        assertEquals(Color(0xFF22242C), TrueBlackNostosColors.dockPill)
        assertEquals(Color(0xFF262A33), TrueBlackNostosColors.dockBorder)
    }
}
