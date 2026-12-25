package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 0.21.0 (D240): the transitions that draw both screens, eight moments of each side by side, compared with the saved pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class TransitionScenesTest {
    private val w = 270
    private val h = 597

    /** A made-up screen: a two-colour wallpaper with hills, a clock and icons. */
    private fun screen(top: Int, bottom: Int, hill: Int, clock: String): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = hill
        c.drawCircle(w * 0.2f, h * 0.95f, w * 0.7f, p)
        p.alpha = 150
        c.drawCircle(w * 0.95f, h * 1.02f, w * 0.75f, p)
        p.color = Color.WHITE
        c.drawCircle(w * 0.72f, h * 0.3f, w * 0.11f, p)
        p.textSize = 54f
        c.drawText(clock, 22f, 96f, p)
        for (y in 0..1) for (x in 0..3) c.drawRoundRect(24f + x * 60f, 400f + y * 62f, 66f + x * 60f, 442f + y * 62f, 12f, 12f, p.apply { color = Color.HSVToColor(floatArrayOf(x * 80f + y * 40f, 0.6f, 0.95f)) })
        return b
    }

    private val old = screen(0xFF20304F.toInt(), 0xFFB36A5E.toInt(), 0xFF141B2E.toInt(), "9:41")
    private val next = screen(0xFFF6D8A8.toInt(), 0xFF7FB3A6.toInt(), 0xFF3F6F5C.toInt(), "9:42")
    private val wall = (0..5).map { i ->
        screen(Color.HSVToColor(floatArrayOf(i * 57f, 0.5f, 0.9f)), Color.HSVToColor(floatArrayOf(i * 57f + 60f, 0.6f, 0.4f)), Color.HSVToColor(floatArrayOf(i * 57f + 20f, 0.6f, 0.3f)), "")
    }

    private fun scene(style: String) = TransitionScene(style, old, next, 0xFF4A63E0.toInt(), null, wall, seed = 4).apply { prepare() }

    private fun sheet(style: String) {
        val scene = scene(style)
        val at = listOf(0.08f, 0.2f, 0.32f, 0.42f, 0.5f, 0.6f, 0.72f, 0.85f)
        val sheet = Bitmap.createBitmap(w * at.size, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        at.forEachIndexed { i, t ->
            c.save()
            c.clipRect(i * w, 0, (i + 1) * w, h)
            c.translate(i * w.toFloat(), 0f)
            scene.draw(c, w.toFloat(), h.toFloat(), 0.75f, t)
            c.restore()
        }
        sheet.captureRoboImage(
            "src/test/pictures/transition-$style.png",
            RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.006f), recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.6)),
        )
    }

    @Test fun guides() = sheet("guides")
    @Test fun cutout() = sheet("cutout")
    @Test fun relay() = sheet("relay")
    @Test fun slatturn() = sheet("slatturn")
    @Test fun arcade() = sheet("arcade")
    @Test fun heart() = sheet("heart")
    @Test fun wall() = sheet("wall")

    /** Every scene starts as the old screen and ends as the new one, so nothing jumps when it begins or leaves. */
    @Test fun startsAndEndsOnTheScreens() {
        for (style in TransitionScene.styles) {
            val scene = scene(style)
            for ((t, want) in listOf(0f to old, 0.004f to old, 0.996f to next, 1f to next)) {
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                scene.draw(Canvas(b), w.toFloat(), h.toFloat(), 0.75f, t)
                assertTrue("$style at $t is ${difference(b, want)} off", difference(b, want) < 6)
            }
        }
    }

    @Test fun everySceneIsATransition() {
        for (style in TransitionScene.styles) assertTrue(style, style in WallpaperTransitions.styles)
        assertEquals(TransitionScene.styles + "sand", WallpaperTransitions.scenes)
    }

    private fun difference(a: Bitmap, b: Bitmap): Int {
        var sum = 0L
        var n = 0
        for (y in 0 until h step 7) for (x in 0 until w step 5) {
            val p = a.getPixel(x, y)
            val q = b.getPixel(x, y)
            sum += kotlin.math.abs(Color.red(p) - Color.red(q)) + kotlin.math.abs(Color.green(p) - Color.green(q)) + kotlin.math.abs(Color.blue(p) - Color.blue(q))
            n += 3
        }
        return (sum / n).toInt()
    }
}
