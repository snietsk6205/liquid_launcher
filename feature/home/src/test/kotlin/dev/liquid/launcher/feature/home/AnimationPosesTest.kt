package dev.liquid.launcher.feature.home

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.18.0: the Animations page's poses end at rest, start hidden, and the drawer's follows its progress. */
class AnimationPosesTest {
    private val board = Rect(0f, 0f, 1080f, 1800f)
    private val cell = Rect(100f, 1500f, 300f, 1700f)

    @Test
    fun everyArrivalEndsAtRest() {
        val pose = ArrivalPose()
        for (style in ArrivalMotion.entries) {
            for (opening in listOf(true, false)) {
                pose.set(style, arrivalMs(style, opening).toFloat(), opening, cell, board, 3f)
                assertEquals("$style alpha", 1f, pose.alpha, 0f)
                assertEquals("$style scale", 1f, pose.scaleX, 0f)
                assertEquals("$style shift", 0f, pose.shiftY, 0f)
            }
        }
    }

    @Test
    fun arrivalsStartOutOfPlace() {
        val pose = ArrivalPose()
        for (style in ArrivalMotion.entries.filter { it != ArrivalMotion.OFF }) {
            pose.set(style, 0f, opening = true, cell, board, 3f)
            val moved = pose.alpha < 1f || pose.scaleX != 1f || pose.shiftY != 0f || pose.turnX != 0f
            assertTrue("$style starts moved", moved)
        }
    }

    @Test
    fun anUnplacedCellIsHiddenNotFlashed() {
        val pose = ArrivalPose()
        pose.set(ArrivalMotion.SPRING, 10f, opening = true, Rect.Zero, board, 3f)
        assertEquals(0f, pose.alpha, 0f)
    }

    @Test
    fun drawerMotionFollowsProgress() {
        val style = ArrivalMotion.DOMINO
        val total = arrivalMs(style, opening = true).toFloat()
        assertEquals(0f, drawerArrivalMs(style, 0f), 0f)
        assertTrue(drawerArrivalMs(style, 0.5f) in 0.4f * total..0.6f * total)
        assertEquals(total, drawerArrivalMs(style, 0.94f), 0.5f)
        assertEquals(total, drawerArrivalMs(style, 1.2f), 0f)
    }

    @Test
    fun overshootPassesAndSettles() {
        assertTrue(overshootOut(0.8f, 2.4f) > 1f)
        assertEquals(1f, overshootOut(1f, 2.4f), 0f)
        assertEquals(1f, springAt(3000f, 0.56f, 230f), 0.001f)
    }

    @Test
    fun settingIdsMapToMotions() {
        assertEquals(ArrivalMotion.WAVE_ZOOM, ArrivalMotion.of("waveZoom"))
        assertEquals(ArrivalMotion.OFF, ArrivalMotion.of("nonsense"))
        assertEquals(PopupMotion.DROP, PopupMotion.of("nonsense"))
        assertEquals(PanelMotion.GROW, PanelMotion.of("grow"))
        assertEquals(WordMotion.SHRINK_POP, WordMotion.of("shrinkPop"))
    }
}
