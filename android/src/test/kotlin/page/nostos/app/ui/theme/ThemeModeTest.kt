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
}
