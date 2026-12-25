package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 0.21.0 (D244, D245): the light of the day, tilt, plugging in, and the small pictures of the transitions. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi", application = android.app.Application::class)
class MagicTest {
    @get:Rule
    val rule = createComposeRule()

    private val pictures = TilePictures.make(emptyList())

    private fun options(scale: Double) =
        RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.012f), recordOptions = RoborazziOptions.RecordOptions(resizeScale = scale))

    @Test
    fun noonLeavesTheWallpaperAloneAndNightCoolsIt() {
        assertTrue(SunLight.at(12.5f, 6f, 19f).plain)
        val night = SunLight.at(1f, 6f, 19f)
        assertTrue(night.b > night.r && night.r < 0.7f)
        val golden = SunLight.at(18.1f, 6f, 19f)
        assertTrue(golden.r > 1f && golden.b < 0.8f)
        assertTrue(SunLight.at(1f, 6f, 19f, strength = 0f).plain)
    }

    @Test
    fun theLightNeverJumps() {
        var before = SunLight.at(0f, 6f, 19f)
        for (m in 1 until 24 * 60) {
            val now = SunLight.at(m / 60f, 6f, 19f)
            assertEquals(before.r, now.r, 0.02f)
            assertEquals(before.b, now.b, 0.02f)
            before = now
        }
    }

    @Test
    fun summerDaysAreLongerAndSummerTimeMovesNoon() {
        val (r1, s1) = SunLight.day(172)
        val (r2, s2) = SunLight.day(355)
        assertTrue(s1 - r1 > 14f && s2 - r2 < 10f)
        assertEquals(1f, SunLight.day(172, 2f, 1f).first - r1, 0.001f)
    }

    @Test
    fun tiltFollowsATurnThenCallsItLevelAndLyingStillWritesNothing() {
        val tilt = TiltDepth()
        var t = 0L
        fun run(roll: Float, frames: Int) = repeat(frames) { t += 16_000_000L; tilt.feed(roll, 0f, t) }
        run(0.5f, 60)
        assertEquals(0f, tilt.x.floatValue, 0.001f)
        run(0.7f, 20)
        assertTrue(tilt.x.floatValue > 0.3f)
        run(0.7f, 1200)
        assertEquals(0f, tilt.x.floatValue, 0.06f)
        val rest = tilt.x.floatValue
        run(0.7f, 50)
        assertEquals(rest, tilt.x.floatValue, 0f)
    }

    @Test
    fun aPhoneHeldUprightTiltsSmoothly() {
        // Held from lying flat to past upright, each turned a little sideways: no jump between two neighbours.
        var before: Pair<Float, Float>? = null
        for (degrees in 0..120) {
            val pitch = Math.toRadians(degrees.toDouble())
            val side = Math.toRadians(5.0)
            val now = tiltAngles((-kotlin.math.sin(side)).toFloat(), (kotlin.math.cos(side) * kotlin.math.sin(pitch)).toFloat(), (kotlin.math.cos(side) * kotlin.math.cos(pitch)).toFloat())
            assertEquals(side.toFloat(), now.first, 0.001f)
            before?.let { assertEquals(Math.toRadians(1.0).toFloat(), it.second - now.second, 0.001f) }
            before = now
        }
    }

    @Test
    fun aDay() {
        val hours = listOf(3f, 5.8f, 6.6f, 9f, 13f, 18.2f, 19f, 21f)
        val w = 160
        val h = 294
        val sheet = Bitmap.createBitmap(w * hours.size, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        hours.forEachIndexed { i, hour ->
            val g = SunLight.at(hour, 6.2f, 19.2f)
            val m = ColorMatrix().apply { setSaturation(g.saturation); postConcat(ColorMatrix().apply { setScale(g.r, g.g, g.b, 1f) }) }
            canvas.drawBitmap(pictures.dressed[1], null, RectF(i * w.toFloat(), 0f, (i + 1f) * w, h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(m) })
        }
        sheet.captureRoboImage("src/test/pictures/magic-sun.png", options(0.7))
    }

    @Test
    fun pluggingIn() {
        val w = 360
        val h = 780
        val at = listOf(0.08f, 0.2f, 0.34f, 0.6f, 0.92f)
        val sheet = Bitmap.createBitmap(w * at.size, h * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        for ((r, style) in listOf("liquid", "ring").withIndex()) at.forEachIndexed { i, t ->
            canvas.save()
            canvas.translate(i * w.toFloat(), r * h.toFloat())
            canvas.clipRect(0, 0, w, h)
            canvas.drawBitmap(pictures.dressed[0], null, RectF(0f, 0f, w.toFloat(), h.toFloat()), null)
            ChargePainter().draw(canvas, w.toFloat(), h.toFloat(), 1f, style, t, 76, 0xFF6F8CFF.toInt())
            canvas.restore()
        }
        sheet.captureRoboImage("src/test/pictures/magic-charge.png", options(0.5))
    }

    @Test
    fun transitionTiles() {
        rule.setContent {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in WallpaperTransitions.styles.chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { TransitionPlayer(pictures, it, playing = false, Modifier.size(72.dp, 98.dp)) }
                }
            }
        }
        // The scenes are made off the main thread.
        repeat(20) { Thread.sleep(40); rule.waitForIdle() }
        rule.onRoot().captureRoboImage("src/test/pictures/transition-tiles.png", options(0.7))
    }

    @Test
    fun magicStages() {
        rule.setContent {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MagicStage(pictures, "sun", "on", 1f, { 0.76f }, 0, Modifier.size(80.dp, 200.dp))
                MagicStage(pictures, "tilt", "on", 1f, { 0.25f }, 0, Modifier.size(80.dp, 200.dp))
                MagicStage(pictures, "charge", "liquid", 1f, { 0.4f }, 0, Modifier.size(80.dp, 200.dp))
                MagicStage(pictures, "unlock", "domino", 1f, { 0.27f }, 0, Modifier.size(80.dp, 200.dp))
            }
        }
        rule.onRoot().captureRoboImage("src/test/pictures/magic-stages.png", options(0.8))
    }
}
