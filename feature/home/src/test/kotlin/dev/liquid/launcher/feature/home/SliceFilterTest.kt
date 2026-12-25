package dev.liquid.launcher.feature.home

import dev.liquid.launcher.core.data.ColourFamily
import dev.liquid.launcher.core.data.RememberedImage
import dev.liquid.launcher.core.data.VideoSpec
import dev.liquid.launcher.core.data.WallpaperItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.20.0 (D237): what the Slices picker's Recent and Filter keep. */
class SliceFilterTest {
    private val red = 0xFFE53935.toInt()
    private val blue = 0xFF1E88E5.toInt()
    private val a = WallpaperItem("a", "a.jpg", added = 1, lastUsed = 50, colour = red)
    private val b = WallpaperItem("b", "b.jpg", added = 2, favourite = true, colour = blue)
    private val c = WallpaperItem("c", "c.jpg", added = 3, lastUsed = 90, colour = blue, video = VideoSpec("c.mp4"))
    private val all = listOf(c, b, a)
    private val recent = listOf(c, a)

    private fun ids(filter: SliceFilter) = filter.library(all, recent).map { it.id }

    @Test fun everythingShowsByDefault() {
        assertEquals(listOf("c", "b", "a"), ids(SliceFilter()))
        assertFalse(SliceFilter().active)
        assertNull(SliceFilter().label)
    }

    @Test fun recentKeepsTheOrderOfUse() = assertEquals(listOf("c", "a"), ids(SliceFilter(SliceShow.RECENT)))

    @Test fun kinds() {
        assertEquals(listOf("b"), ids(SliceFilter(SliceShow.FAVOURITES)))
        assertEquals(listOf("b", "a"), ids(SliceFilter(SliceShow.STILL)))
        assertEquals(listOf("c"), ids(SliceFilter(SliceShow.VIDEO)))
        assertEquals(emptyList<String>(), ids(SliceFilter(SliceShow.FOLDERS)))
    }

    @Test fun colourAndKindTogether() {
        val f = SliceFilter(SliceShow.RECENT, ColourFamily.BLUE)
        assertEquals(listOf("c"), ids(f))
        assertEquals("Recent · Blue", f.label)
    }

    @Test fun linkedFoldersOnlyWithoutAColour() {
        val red = RememberedImage("u", colour = 0xFFD02020.toInt())
        val unknown = RememberedImage("v")
        assertTrue(SliceFilter().folder(unknown))
        assertTrue(SliceFilter(SliceShow.FOLDERS).folder(unknown))
        assertFalse(SliceFilter(SliceShow.RECENT).folder(red))
        // 0.21.0: folders and a colour together was always empty.
        assertTrue(SliceFilter(SliceShow.FOLDERS, ColourFamily.RED).folder(red))
        assertTrue(SliceFilter(colour = ColourFamily.RED).folder(red))
        assertFalse(SliceFilter(SliceShow.FOLDERS, ColourFamily.BLUE).folder(red))
        assertFalse(SliceFilter(SliceShow.FOLDERS, ColourFamily.RED).folder(unknown))
    }
}
