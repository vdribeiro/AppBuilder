package com.app.builder.ui.navigation.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import com.app.builder.data.storage.AppFile
import com.app.builder.data.theme.CustomTheme
import com.app.builder.data.theme.ThemeMode
import com.app.builder.test.TestCase

class DesignScreenStoreTest: TestCase() {

    /** Verifies that saving a customized theme persists it to the theme file. */
    @Test
    fun saveTheme() = runUnitTest {
        val store = store { DesignScreenStore(themeFile = AppFile.theme) }
        val customTheme = CustomTheme(mode = ThemeMode.DARK, light = mapOf("PRIMARY" to "#123456"), shapes = mapOf("SMALL" to 2f))

        store.send(action = DesignScreenAction.SaveTheme(customTheme = customTheme))
        testScheduler.advanceUntilIdle()

        assertEquals(expected = customTheme, actual = AppFile.theme.load())
    }

    /** Verifies that saving the default theme deletes the theme file. */
    @Test
    fun saveDefaultThemeDeletesFile() = runUnitTest {
        val store = store { DesignScreenStore(themeFile = AppFile.theme) }

        store.send(action = DesignScreenAction.SaveTheme(customTheme = CustomTheme(mode = ThemeMode.LIGHT)))
        testScheduler.advanceUntilIdle()
        store.send(action = DesignScreenAction.SaveTheme(customTheme = CustomTheme()))
        testScheduler.advanceUntilIdle()

        assertNull(actual = AppFile.theme.load())
    }
}
