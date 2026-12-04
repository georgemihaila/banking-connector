package com.example.bankingconnector.ui.theme

import com.example.bankingconnector.data.ThemeMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun followSystemUsesThePhonesSetting() {
        assertTrue(isDarkTheme(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(isDarkTheme(ThemeMode.SYSTEM, systemDark = false))
    }

    @Test
    fun lightIsLightWhateverThePhoneSays() {
        assertFalse(isDarkTheme(ThemeMode.LIGHT, systemDark = true))
    }

    @Test
    fun darkAndOledAreDarkWhateverThePhoneSays() {
        assertTrue(isDarkTheme(ThemeMode.DARK, systemDark = false))
        assertTrue(isDarkTheme(ThemeMode.OLED, systemDark = false))
    }
}
