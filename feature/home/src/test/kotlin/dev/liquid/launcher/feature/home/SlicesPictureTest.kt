package dev.liquid.launcher.feature.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import dev.liquid.launcher.core.data.ColourFamily
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.20.0 (D238): the Slices picker's controls drawn at the phone's size and compared with the saved pictures. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h796dp-xxhdpi", application = android.app.Application::class)
class SlicesPictureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val pressed = mutableListOf<String>()
    private val accent = Color(0xFF4A63E0)

    private fun show(filter: SliceFilter, panel: SlicesPanel? = null, wallpaper: List<Color> = listOf(Color(0xFF1B2238), Color(0xFF3D4660), Color(0xFF0D0F18))) {
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(wallpaper))) {
                val camera = remember { SliceCamera() }
                SliceStrip(9, { null as ImageBitmap? }, camera, SliceSizes(), accent, false, 1f, { 1f }, "slices", {}, Modifier.fillMaxSize())
                SlicesControls(
                    SliceSizes(), panel, accent, filter, {}, { pressed += "recent" }, { pressed += it.name }, { pressed += "shuffle" }, { pressed += "library" },
                ) {
                    SlicesFilterPanel(
                        filter, mapOf(SliceShow.ALL to 160, SliceShow.RECENT to 24, SliceShow.FAVOURITES to 12, SliceShow.STILL to 151, SliceShow.VIDEO to 9),
                        ColourFamily.entries, accent,
                    ) { pressed += it.label ?: "all" }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun picture(name: String) = rule.onRoot().captureRoboImage(
        "src/test/pictures/$name.png",
        RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.004f), recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)),
    )

    @Test fun bar() {
        show(SliceFilter())
        picture("slices-bar")
    }

    @Test fun recentOnABrightWallpaper() {
        show(SliceFilter(SliceShow.RECENT), wallpaper = listOf(Color(0xFFFDF6E3), Color(0xFFFFFFFF), Color(0xFFCFE8FF)))
        rule.onNodeWithContentDescription("Recent, showing; tap for all pictures").assertIsSelected()
        picture("slices-recent-bright")
    }

    @Test fun filter() {
        show(SliceFilter(SliceShow.STILL, ColourFamily.BLUE), SlicesPanel.FILTER)
        picture("slices-filter")
    }

    /** With large text the chips take more rows than the panel has: the last colour must still be in reach. */
    @Test fun filterWithLargeText() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f)
        show(SliceFilter(), SlicesPanel.FILTER)
        rule.onNodeWithContentDescription("Colour: ${ColourFamily.entries.last().label}").performScrollTo().performClick()
        assertEquals(listOf(ColourFamily.entries.last().label), pressed)
    }

    @Test fun everyButtonAnswers() {
        show(SliceFilter())
        for (name in listOf("Recent pictures", "Filter by kind or colour", "Shuffle", "Library and more", "Slices settings: sizes, place, blur and what a tap does")) {
            rule.onNodeWithContentDescription(name).performClick()
        }
        assertEquals(listOf("recent", "FILTER", "shuffle", "library", "ADJUST"), pressed)
    }
}
