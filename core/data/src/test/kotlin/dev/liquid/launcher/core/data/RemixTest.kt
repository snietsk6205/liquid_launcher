package dev.liquid.launcher.core.data

import dev.liquid.launcher.core.settings.ChoiceSetting
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemixTest {
    @Test
    fun everyPartOfEveryMoodIsARealChoice() {
        fun check(setting: ChoiceSetting, values: List<String>) = values.forEach { v -> assertTrue("${setting.key}: $v", setting.options.any { it.first == v }) }
        for (mood in Remix.moods) {
            mood.looks.forEach { name -> assertTrue(name, Looks.presets.any { it.name == name }) }
            check(LauncherSettings.WallpaperTransition, mood.transitions)
            check(LauncherSettings.AnimDrawerApps, mood.arrivals)
            check(LauncherSettings.AnimFolderApps, mood.arrivals)
            check(LauncherSettings.AnimMenu, mood.menus)
            check(LauncherSettings.AnimFolder, mood.folders)
            check(LauncherSettings.AnimResults, mood.results)
            check(LauncherSettings.MotionStyle, listOf(mood.feel))
            check(LauncherSettings.MagicCharge, listOf(mood.charge))
        }
    }

    @Test
    fun rollsAnotherMoodAndUndoGoesBackToBeforeTheFirst() {
        val store = SettingsStore.inMemory()
        store.set(LauncherSettings.WallpaperTransition, "slide")
        store.set(LauncherSettings.HomeColumns, 5)
        val random = Random(4)
        val first = Remix.roll(store, random)
        val second = Remix.roll(store, random)
        assertNotEquals(first, second)
        assertTrue(Remix.canUndo(store))
        Remix.undo(store)
        assertEquals("slide", store.get(LauncherSettings.WallpaperTransition))
        assertEquals(LauncherSettings.AnimDrawerApps.default, store.get(LauncherSettings.AnimDrawerApps))
        assertEquals(5, store.get(LauncherSettings.HomeColumns))
        assertFalse(Remix.canUndo(store))
    }

    @Test
    fun undoFromAllDefaultsGoesBackToThem() {
        val store = SettingsStore.inMemory()
        Remix.roll(store, Random(1))
        Remix.undo(store)
        assertTrue(store.exportValues(Remix.keys).isEmpty())
    }
}
