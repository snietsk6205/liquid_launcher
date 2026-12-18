package dev.liquid.launcher.feature.home

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * 0.18.0: the Animations page's motions as plain arithmetic, ported from WM Keyboard 0.6.9
 * (wasi-master/wmkeyboard, feature/ime/.../ui/AnimationPoses.kt, #1860; MIT licence, Copyright (c) 2026 Wasi Master;
 * the file carries no header of its own). There a key, a word of the suggestion strip, the bubble over a key and a
 * panel; here an app in the drawer or a folder, a search result, the long-press menu and a folder.
 *
 * Each pose is a function of how far into its motion it is and of nothing else, so a frame costs one evaluation per
 * moving thing, nothing is carried from frame to frame, and the settings page's tiles play the very motion the
 * launcher plays. What changed from WM Keyboard:
 *  - the drawer's apps are posed by the drawer's own progress, not a clock: they follow the finger, stop when it
 *    stops and go back the same way as the drawer closes (and as a predictive back gesture pulls it);
 *  - Shockwave starts from a point the caller gives (where the finger or the pill is), not always the middle;
 *  - "Off" for the menu and the folder is the launcher's own motion of before (Drop, Grow), which stays the default.
 * The curves (overshoot, quint out, Apple's soft ease out, the damped spring) and the numbers are WM Keyboard's.
 */

/** How the apps of a grid come in: as the drawer opens, as a folder opens, or as the tab changes. */
internal enum class ArrivalMotion(val id: String) {
    OFF("off"), SPRING("spring"), DOMINO("domino"), SHOCKWAVE("shockwave"), ROWS("rows"), CURTAIN("curtain"),
    ORIGAMI("origami"), RAIN("rain"), CENTER_OUT("centerOut"), FLIP("flip"), WAVE("wave"), WAVE_ZOOM("waveZoom"),
    SWEEP("sweep"), ZOOM("zoom"), SLIDE("slide"), FADE("fade");

    companion object {
        fun of(id: String): ArrivalMotion = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/** How a search result (a word of WM Keyboard's strip) comes in. */
internal enum class WordMotion(val id: String) {
    OFF("off"), WAVE("wave"), BOUNCE("bounce"), SHRINK_POP("shrinkPop"), ZOOM_POP("zoomPop"), WOBBLE("wobble"), SLIDE_WAVE("slideWave");

    companion object {
        fun of(id: String): WordMotion = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/** How the long-press menu opens (WM Keyboard's key popup). DROP is the launcher's own of before. */
internal enum class PopupMotion(val id: String) {
    DROP("drop"), BOUNCE("bounce"), ZOOM("zoom"), SLIDE("slide"), FADE("fade");

    companion object {
        fun of(id: String): PopupMotion = entries.firstOrNull { it.id == id } ?: DROP
    }
}

/** How a folder opens (WM Keyboard's panels). GROW is the launcher's own of before. */
internal enum class PanelMotion(val id: String) {
    GROW("grow"), SLIDE("slide"), ZOOM("zoom"), FLIP("flip"), FADE("fade");

    companion object {
        fun of(id: String): PanelMotion = entries.firstOrNull { it.id == id } ?: GROW
    }
}

/**
 * How one app is drawn for one frame of an [ArrivalMotion]. Reused rather than returned: a frame asks for one per app.
 */
internal class ArrivalPose {
    var alpha = 1f
    var scaleX = 1f
    var scaleY = 1f
    var shiftX = 0f
    var shiftY = 0f
    var turnX = 0f
    var turnY = 0f
    var turnZ = 0f
    var pivotX = 0.5f
    var pivotY = 0.5f
    var camera = TURN_CAMERA
    private val spot = CellSpot()

    fun rest() {
        alpha = 1f; scaleX = 1f; scaleY = 1f; shiftX = 0f; shiftY = 0f
        turnX = 0f; turnY = 0f; turnZ = 0f; pivotX = 0.5f; pivotY = 0.5f; camera = TURN_CAMERA
    }

    private fun scale(by: Float) {
        scaleX = by
        scaleY = by
    }

    /**
     * The place of [cell] on [board], [ms] into [style] at its own pace: as the grid opens when [opening], else as it
     * changes tab. [dp] is a dp in the units of the rectangles; [from] is where a shockwave starts, as a fraction of
     * the board (0.5, 0.5: its middle).
     */
    /** 0.19.0 (D234): how much later each cell starts than the one before (1: as the motion has it; 0: all together). */
    var stagger = 1f

    /** A share of a motion that starts at [start] (scaled by [stagger]) and lasts [window]. */
    private fun stage(t: Float, start: Float, window: Float): Float = ((t - start * stagger) / window).coerceIn(0f, 1f)

    fun set(style: ArrivalMotion, ms: Float, opening: Boolean, cell: Rect, board: Rect, dp: Float, from: Offset = Middle) {
        rest()
        if (style == ArrivalMotion.OFF || ms >= arrivalMs(style, opening)) return
        if (cell.width <= 0f || cell.height <= 0f || board.width <= 0f || board.height <= 0f) {
            // Not laid out yet: left out rather than flashed at its place for one frame.
            alpha = 0f
            return
        }
        spot.of(cell, board)
        val t = ms.coerceAtLeast(0f)
        if (opening) opened(style, t, spot, dp, from) else changed(style, t, spot, dp)
    }

    private fun opened(style: ArrivalMotion, ms: Float, at: CellSpot, dp: Float, from: Offset) {
        val t = ms / arrivalMs(style, opening = true)
        when (style) {
            ArrivalMotion.SPRING -> {
                val raw = stage(t, 0.04f + 0.24f * (1f - at.row), 0.56f)
                val rem = 1f - overshootOut(raw, 1.7f)
                alpha = (raw / 0.25f).coerceIn(0f, 1f)
                shiftY = 26f * dp * rem
                scale(1f - 0.18f * rem)
            }
            ArrivalMotion.DOMINO -> {
                val raw = stage(t, 0.02f + 0.24f * at.row + 0.24f * at.col, 0.48f)
                val rem = 1f - overshootOut(raw, 1.3f)
                alpha = (raw / 0.28f).coerceIn(0f, 1f)
                turnX = -82f * rem
                turnY = 26f * rem
                scale(1f - 0.45f * rem)
            }
            ArrivalMotion.SHOCKWAVE -> {
                // Out from [from]: each app starts drawn in towards it, small and tilted, and is thrown to its place.
                val dx = 2f * (at.col - from.x)
                val dy = 2f * (at.row - from.y)
                val dist = (hypot(dx, dy) / 2.84f).coerceIn(0f, 1f)
                val raw = stage(t, 0.02f + 0.40f * dist, 0.48f)
                val rem = 1f - overshootOut(raw, 1.9f)
                alpha = (raw / 0.25f).coerceIn(0f, 1f)
                shiftX = -dx.coerceIn(-1f, 1f) * 42f * dp * rem
                shiftY = -dy.coerceIn(-1f, 1f) * 30f * dp * rem
                turnZ = dx.coerceIn(-1f, 1f) * 12f * rem
                scale(1f - 0.76f * rem)
            }
            ArrivalMotion.ROWS -> {
                val raw = stage(t, 0.02f + 0.40f * (1f - at.row) + 0.06f * at.col, 0.48f)
                val rem = 1f - overshootOut(raw, 1.5f)
                alpha = (raw / 0.30f).coerceIn(0f, 1f)
                shiftY = 66f * dp * rem
                turnX = 48f * rem
                camera = 14f
                scaleX = 1f - 0.28f * rem
                scaleY = 1f - 0.35f * rem
            }
            ArrivalMotion.CURTAIN -> {
                val side = if (at.col < 0.5f) -1f else 1f
                val edge = if (at.col < 0.5f) 2f * at.col else 2f * (1f - at.col)
                val raw = stage(t, 0.02f + 0.28f * edge + 0.14f * at.row, 0.48f)
                val rem = 1f - overshootOut(raw, 1.4f)
                alpha = (raw / 0.28f).coerceIn(0f, 1f)
                shiftX = side * 90f * dp * rem
                turnZ = side * 14f * rem
                scaleX = 1f - 0.32f * rem
                scaleY = 1f - 0.25f * rem
            }
            ArrivalMotion.ORIGAMI -> {
                val p = springAt(ms, damping = 0.56f, stiffness = 230f)
                val rem = 1f - p
                val sx = 1f - 0.14f * rem
                val sy = 1f - 0.58f * rem
                shiftX = (at.cx - at.boardMidX) * (sx - 1f)
                shiftY = (at.bottom - at.boardBottom) * (sy - 1f) + 80f * dp * rem
                scaleX = sx
                scaleY = sy
                turnX = 72f * rem
                pivotY = 1f
                alpha = FastOutSlowInEasing.transform((ms / 160f).coerceIn(0f, 1f))
            }
            ArrivalMotion.RAIN -> {
                val column = (at.col * 9f).roundToInt()
                val phase = ((column * 7 + 3) % 10) / 10f
                val raw = stage(t, 0.02f + 0.32f * phase + 0.16f * at.row, 0.46f)
                val rem = 1f - overshootOut(raw, 1.6f)
                alpha = (raw / 0.25f).coerceIn(0f, 1f)
                shiftY = -56f * dp * rem
                scale(1f - 0.45f * rem)
            }
            ArrivalMotion.ZOOM -> wholeZoom(ms, at, from = 0.9f)
            ArrivalMotion.SLIDE -> wholeSlide(ms, at, slideMs = 240f)
            ArrivalMotion.FADE -> alpha = FastOutSlowInEasing.transform((ms / 200f).coerceIn(0f, 1f))
            ArrivalMotion.OFF, ArrivalMotion.CENTER_OUT, ArrivalMotion.FLIP, ArrivalMotion.WAVE,
            ArrivalMotion.WAVE_ZOOM, ArrivalMotion.SWEEP,
            -> changed(style, ms, at, dp)
        }
    }

    private fun changed(style: ArrivalMotion, ms: Float, at: CellSpot, dp: Float) {
        val r = ms / CELL_WAVE_MS
        when (style) {
            ArrivalMotion.WAVE, ArrivalMotion.WAVE_ZOOM -> {
                val p = FastOutSlowInEasing.transform(stage(r, 0.02f + 0.22f * at.row + 0.14f * at.col, 0.34f))
                val rem = 1f - p
                alpha = p
                shiftY = 14f * dp * rem
                if (style == ArrivalMotion.WAVE_ZOOM) scale(1f - 0.30f * rem)
            }
            ArrivalMotion.CENTER_OUT -> {
                val x = 2f * at.col - 1f
                val y = 2f * at.row - 1f
                val p = FastOutSlowInEasing.transform(stage(r, 0.03f + 0.32f * maxOf(abs(x), abs(y)), 0.34f))
                val rem = 1f - p
                alpha = p
                shiftX = -x * 24f * dp * rem
                shiftY = -y * 16f * dp * rem
                scale(1f - 0.36f * rem)
            }
            ArrivalMotion.CURTAIN -> {
                val x = 2f * at.col - 1f
                val side = if (at.col < 0.5f) -1f else 1f
                val p = FastOutSlowInEasing.transform(stage(r, 0.03f + 0.24f * (1f - abs(x)) + 0.07f * at.row, 0.34f))
                val rem = 1f - p
                alpha = p
                shiftX = side * 36f * dp * rem
                turnZ = side * 9f * rem
            }
            ArrivalMotion.FLIP -> {
                val p = FastOutSlowInEasing.transform(stage(r, 0.03f + 0.30f * (1f - at.row), 0.34f))
                val rem = 1f - p
                alpha = p
                turnX = 76f * rem
                shiftY = 10f * dp * rem
                pivotY = 0.85f
                camera = FLIP_CAMERA
            }
            ArrivalMotion.ROWS, ArrivalMotion.SWEEP -> {
                val local = ms - (ROW_WAIT_MS + ROW_STAGGER_MS * at.rowIndex.coerceAtMost(12)) * stagger
                alpha = FastOutSlowInEasing.transform((local / ROW_FADE_MS).coerceIn(0f, 1f))
                val rem = 1f - LinearOutSlowInEasing.transform((local / ROW_SLIDE_MS).coerceIn(0f, 1f))
                if (style == ArrivalMotion.ROWS) shiftY = at.cellHeight / 7f * rem else shiftX = at.boardWidth / 15f * rem
            }
            ArrivalMotion.ZOOM -> wholeZoom(ms, at, from = 0.94f)
            ArrivalMotion.SLIDE -> wholeSlide(ms, at, slideMs = 175f)
            ArrivalMotion.FADE -> alpha = FastOutSlowInEasing.transform((ms / WHOLE_FADE_MS).coerceIn(0f, 1f))
            ArrivalMotion.OFF, ArrivalMotion.SPRING, ArrivalMotion.DOMINO, ArrivalMotion.SHOCKWAVE,
            ArrivalMotion.ORIGAMI, ArrivalMotion.RAIN,
            -> opened(style, ms, at, dp, Middle)
        }
    }

    private fun wholeZoom(ms: Float, at: CellSpot, from: Float) {
        val s = from + (1f - from) * springAt(ms, damping = 0.82f, stiffness = 520f)
        scale(s)
        shiftX = (at.cx - at.boardMidX) * (s - 1f)
        shiftY = (at.cy - at.boardMidY) * (s - 1f)
        alpha = FastOutSlowInEasing.transform((ms / WHOLE_FADE_MS).coerceIn(0f, 1f))
    }

    private fun wholeSlide(ms: Float, at: CellSpot, slideMs: Float) {
        shiftY = at.boardHeight / 5f * (1f - FastOutSlowInEasing.transform((ms / slideMs).coerceIn(0f, 1f)))
        alpha = FastOutSlowInEasing.transform((ms / WHOLE_FADE_MS).coerceIn(0f, 1f))
    }
}

private val Middle = Offset(0.5f, 0.5f)

/** Where a cell is on its board, as the motions read it. */
private class CellSpot {
    var cx = 0f
    var cy = 0f
    var bottom = 0f
    var row = 0f
    var col = 0f
    var rowIndex = 0
    var cellHeight = 0f
    var boardWidth = 0f
    var boardHeight = 0f
    var boardMidX = 0f
    var boardMidY = 0f
    var boardBottom = 0f

    fun of(cell: Rect, board: Rect) {
        cx = cell.center.x
        cy = cell.center.y
        bottom = cell.bottom
        row = ((cy - board.top - cell.height / 2f) / (board.height - cell.height).coerceAtLeast(1f)).coerceIn(0f, 1f)
        col = ((cx - board.left - cell.width / 2f) / (board.width - cell.width).coerceAtLeast(1f)).coerceIn(0f, 1f)
        rowIndex = ((cy - board.top) / cell.height).toInt().coerceAtLeast(0)
        cellHeight = cell.height
        boardWidth = board.width
        boardHeight = board.height
        boardMidX = board.center.x
        boardMidY = board.center.y
        boardBottom = board.bottom
    }
}

/** Draws the layer as [pose] has it. */
internal fun GraphicsLayerScope.wear(pose: ArrivalPose) {
    if (pose.alpha < 1f) {
        // Through what is drawn rather than a buffer per app: forty of them.
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = pose.alpha.coerceIn(0f, 1f)
    }
    scaleX = pose.scaleX
    scaleY = pose.scaleY
    translationX = pose.shiftX
    translationY = pose.shiftY
    if (pose.turnX != 0f || pose.turnY != 0f) {
        rotationX = pose.turnX
        rotationY = pose.turnY
        cameraDistance = pose.camera
    }
    if (pose.turnZ != 0f) rotationZ = pose.turnZ
    if (pose.pivotX != 0.5f || pose.pivotY != 0.5f) transformOrigin = TransformOrigin(pose.pivotX, pose.pivotY)
}

/** How long [style] runs at its own pace: as the grid opens when [opening], else as it changes tab. */
internal fun arrivalMs(style: ArrivalMotion, opening: Boolean): Int = if (opening) openingMs(style) else changeMs(style)

private fun openingMs(style: ArrivalMotion): Int = when (style) {
    ArrivalMotion.OFF -> 0
    ArrivalMotion.SPRING -> 520
    ArrivalMotion.DOMINO, ArrivalMotion.SHOCKWAVE -> 580
    ArrivalMotion.ROWS, ArrivalMotion.CURTAIN, ArrivalMotion.RAIN -> 540
    ArrivalMotion.ORIGAMI -> 600
    ArrivalMotion.ZOOM -> 360
    ArrivalMotion.SLIDE -> 260
    ArrivalMotion.FADE -> 220
    ArrivalMotion.CENTER_OUT, ArrivalMotion.FLIP, ArrivalMotion.WAVE, ArrivalMotion.WAVE_ZOOM, ArrivalMotion.SWEEP -> changeMs(style)
}

private fun changeMs(style: ArrivalMotion): Int = when (style) {
    ArrivalMotion.OFF -> 0
    ArrivalMotion.WAVE, ArrivalMotion.WAVE_ZOOM, ArrivalMotion.CENTER_OUT, ArrivalMotion.CURTAIN, ArrivalMotion.FLIP -> CELL_WAVE_MS.toInt()
    ArrivalMotion.ROWS, ArrivalMotion.SWEEP -> 340
    ArrivalMotion.ZOOM -> 320
    ArrivalMotion.SLIDE -> 200
    ArrivalMotion.FADE -> 160
    ArrivalMotion.SPRING, ArrivalMotion.DOMINO, ArrivalMotion.SHOCKWAVE, ArrivalMotion.ORIGAMI, ArrivalMotion.RAIN -> openingMs(style)
}

private const val CELL_WAVE_MS = 340f
private const val ROW_WAIT_MS = 45f
private const val ROW_STAGGER_MS = 14f
private const val ROW_FADE_MS = 145f
private const val ROW_SLIDE_MS = 195f
private const val WHOLE_FADE_MS = 145f

// ---- search results ------------------------------------------------------------------------------------------------

/** How long a result takes to come in with [style]. */
internal fun wordMs(style: WordMotion): Int = when (style) {
    WordMotion.OFF -> 0
    WordMotion.BOUNCE -> 300
    WordMotion.WOBBLE -> 310
    WordMotion.WAVE, WordMotion.SHRINK_POP, WordMotion.ZOOM_POP, WordMotion.SLIDE_WAVE -> 290
}

/** How much later the result [slot] places along starts: a beat each, for the first six (WM Keyboard: four). */
internal fun wordWaitMs(slot: Int): Int = slot.coerceIn(0, 5) * 30

/** A result [p] of the way in, [slot] places along: neighbours tilt opposite ways in a wobble. */
internal fun GraphicsLayerScope.wordPose(style: WordMotion, p: Float, slot: Int) {
    if (p >= 1f || style == WordMotion.OFF) return
    transformOrigin = WordOrigin
    compositingStrategy = CompositingStrategy.ModulateAlpha
    when (style) {
        WordMotion.OFF -> Unit
        WordMotion.WAVE -> {
            val e = SoftOut.transform(p.coerceIn(0f, 1f))
            alpha = e
            scaleX = 0.86f + 0.14f * e
            scaleY = scaleX
            translationY = 2f * density * (1f - e)
        }
        WordMotion.BOUNCE -> {
            val e = overshootOut(p, 2.2f)
            alpha = (0.25f + 0.75f * e).coerceIn(0f, 1f)
            translationY = -8.5f * density * (1f - e)
            scaleX = 1.08f - 0.08f * e
            scaleY = scaleX
        }
        WordMotion.SHRINK_POP -> {
            val e = overshootOut(p, 2.4f)
            alpha = (0.2f + 0.8f * e).coerceIn(0f, 1f)
            scaleX = 0.72f + 0.28f * e
            scaleY = scaleX
        }
        WordMotion.ZOOM_POP -> {
            val e = overshootOut(p, 2.2f)
            alpha = (0.2f + 0.8f * e).coerceIn(0f, 1f)
            scaleX = 1.22f - 0.22f * e
            scaleY = scaleX
        }
        WordMotion.WOBBLE -> {
            val e = overshootOut(p, 2.4f)
            alpha = (0.25f + 0.75f * e).coerceIn(0f, 1f)
            rotationZ = (if (slot % 2 == 0) -9f else 9f) * (1f - e)
            scaleX = 0.88f + 0.12f * e
            scaleY = scaleX
        }
        WordMotion.SLIDE_WAVE -> {
            val e = SoftOut.transform(p.coerceIn(0f, 1f))
            alpha = e
            translationX = 10f * density * (1f - e)
        }
    }
}

private val WordOrigin = TransformOrigin(0.5f, 0.6f)

// ---- the long-press menu -------------------------------------------------------------------------------------------

/** How long the menu takes to open with [style] (DROP is on springs and has none). */
internal fun popupMs(style: PopupMotion): Int = when (style) {
    PopupMotion.DROP -> 0
    PopupMotion.BOUNCE -> 260
    else -> 200
}

/** The menu [p] of the way open, growing out of [origin] (the icon). It never starts from nothing. */
internal fun GraphicsLayerScope.popupPose(style: PopupMotion, p: Float, origin: TransformOrigin) {
    if (p >= 1f) return
    val e = quintOut(p)
    transformOrigin = origin
    when (style) {
        PopupMotion.DROP -> Unit
        PopupMotion.BOUNCE -> {
            val s = 0.6f + 0.4f * overshootOut(p, 2.0f)
            scaleX = s
            scaleY = s
            alpha = (p * 4f).coerceIn(0f, 1f)
        }
        PopupMotion.ZOOM -> {
            val s = 0.2f + 0.8f * e
            scaleX = s
            scaleY = s
            alpha = (p * 4f).coerceIn(0f, 1f)
        }
        PopupMotion.SLIDE -> {
            translationY = (1f - e) * size.height * 0.25f * (if (origin.pivotFractionY > 0.5f) 1f else -1f)
            alpha = 0.2f + 0.8f * e
        }
        PopupMotion.FADE -> alpha = 0.1f + 0.9f * e
    }
}

// ---- folders -------------------------------------------------------------------------------------------------------

/** A folder [p] of the way in, for every style but GROW, which the folder draws itself (it knows what opened it). */
internal fun GraphicsLayerScope.panelPose(style: PanelMotion, p: Float) {
    if (p >= 1f) return
    alpha = p.coerceIn(0f, 1f)
    when (style) {
        PanelMotion.GROW, PanelMotion.FADE -> Unit
        PanelMotion.SLIDE -> translationY = size.height * 0.3f * (1f - p)
        PanelMotion.ZOOM -> {
            scaleX = 1f - 0.3f * (1f - p)
            scaleY = scaleX
        }
        PanelMotion.FLIP -> {
            rotationY = PANEL_TURN_DEG * (1f - p)
            cameraDistance = PANEL_CAMERA
            transformOrigin = PageOrigin
        }
    }
}


private const val PANEL_TURN_DEG = 75f
private val PageOrigin = TransformOrigin(0f, 0.5f)

/** How far off the eye is, in Compose's camera units (its default is 8), for an app, a flipping row and a folder. */
private const val TURN_CAMERA = 12f
private const val FLIP_CAMERA = 24f
private const val PANEL_CAMERA = 30f

// ---- the curves ----------------------------------------------------------------------------------------------------

private fun stage(t: Float, start: Float, window: Float): Float = ((t - start) / window).coerceIn(0f, 1f)

/** Android's OvershootInterpolator as an ease out: [tension] 1.3 passes the mark by 6 %, 2.4 by 18 %. */
internal fun overshootOut(x: Float, tension: Float): Float {
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    val y = x - 1f
    return y * y * ((tension + 1f) * y + tension) + 1f
}

internal fun quintOut(p: Float): Float {
    val left = 1f - p.coerceIn(0f, 1f)
    return 1f - left * left * left * left * left
}

/** Apple's spring-like ease out, cubic-bezier(0.16, 1, 0.28, 1). */
private val SoftOut = CubicBezierEasing(0.16f, 1f, 0.28f, 1f)

/** A damped spring from 0 to 1, [ms] after it is let go, for a mass of one. */
internal fun springAt(ms: Float, damping: Float, stiffness: Float): Float {
    if (ms <= 0f) return 0f
    val s = ms / 1000f
    val w = sqrt(stiffness)
    if (damping >= 1f) return 1f - exp(-w * s) * (1f + w * s)
    val wd = w * sqrt(1f - damping * damping)
    val decay = exp(-damping * w * s)
    return 1f - decay * (cos(wd * s) + damping * w / wd * sin(wd * s))
}
