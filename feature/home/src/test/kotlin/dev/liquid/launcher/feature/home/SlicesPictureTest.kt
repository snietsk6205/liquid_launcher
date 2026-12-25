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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.CompositionLocalProvider
import dev.liquid.launcher.core.data.ThemeDocs
import dev.liquid.launcher.core.data.ThemeResolve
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

    private fun shot(i: Int): ImageBitmap {
        val b = android.graphics.Bitmap.createBitmap(240, 320, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val hue = i * 40f
        val paint = android.graphics.Paint(1)
        paint.shader = android.graphics.LinearGradient(0f, 0f, 240f, 320f, android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.5f, 0.95f)), android.graphics.Color.HSVToColor(floatArrayOf(hue + 60f, 0.7f, 0.35f)), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 240f, 320f, paint)
        paint.shader = null
        paint.color = 0xB0FFFFFF.toInt()
        c.drawCircle(120f, 160f, 60f, paint)
        return b.asImageBitmap()
    }

    private val glass = GlassConfig(dev.liquid.launcher.core.designsystem.GlassQuality.Full, "none", emptyMap())

    /** The Theme lab's default theme: letterpress on paper, a font of its own. */
    private val themed = ControlEnv(ControlLook(), glass, null, theme = ThemeResolve.resolve(ThemeDocs.Default))

    private fun showThemed(panel: SlicesPanel?, env: ControlEnv = themed, content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        val pictures = List(9) { shot(it) }
        rule.setContent {
            CompositionLocalProvider(LocalControls provides env) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF7A8FB8), Color(0xFFD9C6B0))))) {
                    val camera = remember { SliceCamera() }
                    SliceStrip(9, { pictures[it] }, camera, SliceSizes(), accent, false, 1f, { 1f }, "slices", {}, Modifier.fillMaxSize())
                    SlicesControls(SliceSizes(), panel, accent, SliceFilter(SliceShow.RECENT), {}, {}, {}, {}, {}) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun themedBar() {
        showThemed(null) {}
        picture("slices-themed-bar")
    }

    @Test fun themedFilter() {
        showThemed(SlicesPanel.FILTER) {
            SlicesFilterPanel(SliceFilter(SliceShow.RECENT, ColourFamily.BLUE), SliceShow.entries.associateWith { 12 }, ColourFamily.entries, accent) {}
        }
        picture("slices-themed-filter")
    }

    @Test fun themedAdjust() {
        val store = dev.liquid.launcher.core.settings.SettingsStore.inMemory()
        showThemed(SlicesPanel.ADJUST) { AdjustPanel(store, accent, null) {} }
        picture("slices-themed-adjust")
    }

    /** Dark letters on a light sheet, square corners: another theme changes all of it. */
    @Test fun themedAdjustLight() {
        val store = dev.liquid.launcher.core.settings.SettingsStore.inMemory(mapOf("slices.transitionMode" to "list"))
        val base = ThemeResolve.resolve(ThemeDocs.Default)
        val light = base.copy(
            board = base.board!!.copy(background = 0xFFF6F0E2, text = 0xFF2A2520, cornerDp = 10),
            chip = base.chip.copy(fill = 0xFFE9DFC8, text = 0xFF2A2520, active = 0xFF7A3B2E, activeText = 0xFFFFFFFF, cornerDp = 6),
            modifier = (base.modifier ?: base.button).copy(fill = 0xFFE0D3B8, text = 0xFF2A2520),
            space = (base.space ?: base.button).copy(fill = 0xFFF6F0E2, text = 0xFF2A2520),
        )
        showThemed(SlicesPanel.ADJUST, ControlEnv(ControlLook(), glass, null, theme = light)) { AdjustPanel(store, accent, null) {} }
        rule.onNodeWithContentDescription("Tap").performClick()
        rule.waitForIdle()
        picture("slices-themed-light")
    }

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
