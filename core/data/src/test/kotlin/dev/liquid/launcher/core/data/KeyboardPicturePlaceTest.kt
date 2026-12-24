package dev.liquid.launcher.core.data

import dev.liquid.launcher.core.data.KeyboardPicturePlace.CUSTOM
import dev.liquid.launcher.core.data.KeyboardPicturePlace.Default
import dev.liquid.launcher.core.data.KeyboardPicturePlace.HIDDEN
import dev.liquid.launcher.core.data.KeyboardPicturePlace.Hidden
import dev.liquid.launcher.core.data.KeyboardPicturePlace.PICTURES
import dev.liquid.launcher.core.data.KeyboardPicturePlace.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPicturePlaceTest {
    private val hidden = Place(HIDDEN, ".Liquid Launcher")
    private val keyboard = Place(CUSTOM, "Keyboard")

    @Test
    fun theStateReadsBackAndEmptyIsTheOldPlace() {
        assertEquals(Default, KeyboardPicturePlace.decode(""))
        assertEquals(Default, KeyboardPicturePlace.decode("pictures"))
        assertEquals(hidden, KeyboardPicturePlace.decode("hidden"))
        assertEquals(keyboard, KeyboardPicturePlace.decode("custom:Keyboard"))
        for (place in listOf(Default, hidden, keyboard, Place(CUSTOM, "A/B"))) assertEquals(place, KeyboardPicturePlace.decode(place.encode()))
        // A broken or default-named custom place is the old place.
        assertEquals(Default, KeyboardPicturePlace.decode("custom:"))
        assertEquals(Default, KeyboardPicturePlace.decode("custom:liquid launcher"))
        assertEquals("Pictures/Keyboard/", keyboard.relative)
        // Hidden is a folder of its own, its name starting with a dot (Android refuses a .nomedia in Pictures).
        assertEquals(hidden, Hidden)
        assertEquals("Pictures/.Liquid Launcher/", hidden.relative)
        assertEquals("Pictures/.Liquid Launcher (hidden from galleries)", hidden.describe())
    }

    @Test
    fun aTypedFolderIsCleanedOrRefusedWithAReason() {
        assertEquals("Keyboard", KeyboardPicturePlace.folder("  /Keyboard/ ").folder)
        assertEquals("Keys/Wallpapers", KeyboardPicturePlace.folder("Pictures\\Keys//Wallpapers/").folder)
        assertEquals("Mes images", KeyboardPicturePlace.folder("pictures/Mes images").folder)
        for (bad in listOf("", "  ", "/", "..", "a/../b", ".hidden", "a/.b", "a:b", "what?", "x".repeat(101))) {
            val t = KeyboardPicturePlace.folder(bad)
            assertNull(bad, t.folder)
            assertNotNull(bad, t.why)
        }
        assertTrue(KeyboardPicturePlace.folder(".keys").why!!.contains("Hidden from galleries"))
    }

    @Test
    fun theChoiceGivesAPlace() {
        assertEquals(Default, KeyboardPicturePlace.chosen(PICTURES, "Keyboard", Default).place)
        assertEquals(hidden, KeyboardPicturePlace.chosen(HIDDEN, "", Default).place)
        assertEquals(keyboard, KeyboardPicturePlace.chosen(CUSTOM, "Keyboard", Default).place)
        // Liquid Launcher's own folder typed: the default place.
        assertEquals(Default, KeyboardPicturePlace.chosen(CUSTOM, "liquid launcher", hidden).place)
        // Capitals only: the folder the pictures are in (Android's storage does not tell them apart).
        assertEquals(keyboard, KeyboardPicturePlace.chosen(CUSTOM, "KEYBOARD", keyboard).place)
        val refused = KeyboardPicturePlace.chosen(CUSTOM, "", keyboard)
        assertNull(refused.place)
        assertNotNull(refused.why)
    }

    @Test
    fun everyOtherPlaceIsAMove() {
        assertFalse(KeyboardPicturePlace.moves(Default, Default))
        assertTrue(KeyboardPicturePlace.moves(Default, hidden))
        assertTrue(KeyboardPicturePlace.moves(hidden, Default))
        assertTrue(KeyboardPicturePlace.moves(Default, keyboard))
        assertTrue(KeyboardPicturePlace.moves(hidden, keyboard))
        assertTrue(KeyboardPicturePlace.moves(keyboard, Place(CUSTOM, "Other")))
        // Capitals only: the same folder for Android's storage.
        assertFalse(KeyboardPicturePlace.moves(keyboard, Place(CUSTOM, "KEYBOARD")))
    }

    @Test
    fun themesKeepTheirNamesInLiquidLaunchersFolderOnly() {
        assertEquals("Liquid wallpaper 1", KeyboardPicturePlace.themeName(0, Default))
        assertEquals("Liquid wallpaper 2", KeyboardPicturePlace.themeName(1, Default))
        // The hidden folder's: a name no typed folder can give (a typed folder cannot start with a dot).
        assertEquals("Liquid wallpaper 2 (.Liquid Launcher)", KeyboardPicturePlace.themeName(1, hidden))
        assertEquals("Liquid wallpaper 1 (Keyboard)", KeyboardPicturePlace.themeName(0, keyboard))
        assertEquals("Liquid wallpaper 2 (Wallpapers)", KeyboardPicturePlace.themeName(1, Place(CUSTOM, "Keys/Wallpapers")))
    }

    @Test
    fun anAnswerAboutTheBackgroundIsSeen() {
        assertTrue(KeyboardWallpaperThemes.backgroundFailed("theme set, but its background image could not be loaded"))
        assertTrue(KeyboardWallpaperThemes.backgroundFailed("Background picture not found: /storage/emulated/0/Pictures/x.jpg"))
        assertTrue(KeyboardWallpaperThemes.backgroundFailed("can't read file: permission denied"))
        assertFalse(KeyboardWallpaperThemes.backgroundFailed("Liquid wallpaper 2"))
        assertFalse(KeyboardWallpaperThemes.backgroundFailed(null))
        // "No theme is called" is another answer (the theme is missing), not the picture.
        assertFalse(KeyboardWallpaperThemes.backgroundFailed("no theme is called \"Liquid wallpaper 2\" (image themes: 3)"))
    }
}
