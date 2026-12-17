package dev.liquid.launcher.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import dev.liquid.launcher.core.settings.LauncherSettings as S
import dev.liquid.launcher.core.settings.SettingsStore

/*
 * 0.18.0: the Animations page (Settings › Motion and feedback › Animations), after WM Keyboard 0.6.9's (#1860; MIT,
 * © 2026 Wasi Master). The poses are in AnimationPoses.kt; here what picks them and what drives them.
 *
 * Every motion is a layer transform read in the layer block, so a frame of one moves what is already drawn and
 * recomposes nothing; while a motion is off it adds no modifier and no clock. A phone set to remove animations
 * (Developer options, or Accessibility › Remove animations) turns them all off: unlike WM Keyboard, which plays a
 * picked one anyway, the launcher leaves that choice to the phone.
 */

/** What the Animations page picked. */
internal data class AnimationsConfig(
    val drawerApps: ArrivalMotion = ArrivalMotion.OFF,
    val tabApps: ArrivalMotion = ArrivalMotion.OFF,
    val tabSpeed: Float = 1f,
    val results: WordMotion = WordMotion.OFF,
    val resultsSpeed: Float = 1f,
    val menu: PopupMotion = PopupMotion.DROP,
    val menuSpeed: Float = 1f,
    val folder: PanelMotion = PanelMotion.GROW,
    val folderApps: ArrivalMotion = ArrivalMotion.OFF,
    val folderSpeed: Float = 1f,
) {
    /** Everything off, for a phone set to remove animations. The menu and folder keep their usual motion (it follows the speed). */
    fun stilled(): AnimationsConfig = AnimationsConfig()
}

internal fun SettingsStore.animationsConfig() = AnimationsConfig(
    drawerApps = ArrivalMotion.of(get(S.AnimDrawerApps)),
    tabApps = ArrivalMotion.of(get(S.AnimTabApps)),
    tabSpeed = get(S.AnimTabSpeed) / 100f,
    results = WordMotion.of(get(S.AnimResults)),
    resultsSpeed = get(S.AnimResultsSpeed) / 100f,
    menu = PopupMotion.of(get(S.AnimMenu)),
    menuSpeed = get(S.AnimMenuSpeed) / 100f,
    folder = PanelMotion.of(get(S.AnimFolder)),
    folderApps = ArrivalMotion.of(get(S.AnimFolderApps)),
    folderSpeed = get(S.AnimFolderSpeed) / 100f,
)

/** The picked animations, as the home screen sees them (set by HomeScreen, read while composing). */
internal object Animations {
    var config by mutableStateOf(AnimationsConfig())

    /** Set from the phone's animator scale: false while the phone removes animations. */
    var phoneAllows by mutableStateOf(true)

    val current: AnimationsConfig get() = if (phoneAllows) config else config.stilled()
}

/**
 * One motion's clock: how far into it, at its own pace, advanced frame by frame at [start]'s speed. A frame that took
 * long moves it on by two frames' worth at most, so a stall shows the motion late rather than skipping it (WM
 * Keyboard's BoardMotionState.play). Far past its end while it rests.
 */
@Stable
internal class MotionClock {
    var ms by mutableFloatStateOf(RESTING)
        private set
    var totalMs = 0f
        private set
    private var speed = 1f
    private var run = 0

    val running: Boolean get() = ms < totalMs

    /** Starts over from the first frame; returns the run for [play]. */
    fun start(totalMs: Float, speed: Float): Int {
        this.totalMs = totalMs
        this.speed = speed.coerceIn(0.1f, 4f) * MotionScale.speed.coerceIn(0.25f, 4f)
        ms = 0f
        return ++run
    }

    suspend fun play(which: Int) {
        if (which != run) return
        try {
            var last = -1L
            while (which == run && ms < totalMs) {
                withFrameMillis { now ->
                    if (which != run) return@withFrameMillis
                    if (last >= 0L) ms = (ms + (now - last).coerceIn(0L, MAX_STEP_MS) * speed).coerceAtMost(totalMs)
                    last = now
                }
            }
        } finally {
            if (which == run) ms = RESTING
        }
    }

    private companion object {
        const val RESTING = 1e9f
        const val MAX_STEP_MS = 34L
    }
}

/** Where a grid is, for its cells to measure themselves against. A plain holder: read only while drawing. */
internal class GridBoard {
    var coordinates: LayoutCoordinates? = null
    var size: Rect = Rect.Zero
    val pose = ArrivalPose()
}

/**
 * How the cells of one grid come in: [opening] posed by [openingMs] (the drawer's progress, or a folder's clock), and
 * [change] by [changeMs] (a change of tab; past its end while nothing changes). [from] is where a shockwave starts, as
 * a share of the board.
 */
internal class GridArrival(
    val board: GridBoard,
    val opening: ArrivalMotion,
    val openingMs: () -> Float,
    val change: ArrivalMotion = ArrivalMotion.OFF,
    val changeMs: () -> Float = { Float.MAX_VALUE },
    val from: Offset = Offset(0.5f, 0.5f),
) {
    fun apply(scope: GraphicsLayerScope, cell: Rect) {
        val pose = board.pose
        if (opening != ArrivalMotion.OFF) {
            val om = openingMs()
            if (om < arrivalMs(opening, opening = true)) {
                pose.set(opening, om, true, cell, board.size, scope.density, from)
                with(scope) { wear(pose) }
                return
            }
        }
        if (change == ArrivalMotion.OFF) return
        val cm = changeMs()
        if (cm >= arrivalMs(change, opening = false)) return
        pose.set(change, cm, false, cell, board.size, scope.density)
        with(scope) { wear(pose) }
    }
}

/** The grid that [arrival]'s cells measure themselves against. */
internal fun Modifier.arrivalBoard(arrival: GridArrival?): Modifier = if (arrival == null) this else onPlaced {
    arrival.board.coordinates = it
    arrival.board.size = Rect(0f, 0f, it.size.width.toFloat(), it.size.height.toFloat())
}

/** One cell of a grid with [arrival]: posed as it comes in. Nothing at all while there is no motion. */
@Composable
internal fun Modifier.arrivalCell(arrival: GridArrival?): Modifier {
    if (arrival == null) return this
    val at = remember { floatArrayOf(0f, 0f, 0f, 0f) }
    return onPlaced { coords ->
        val board = arrival.board.coordinates
        val r = if (board != null && board.isAttached && coords.isAttached) board.localBoundingBoxOf(coords, clipBounds = false) else null
        if (r != null) {
            at[0] = r.left; at[1] = r.top; at[2] = r.right; at[3] = r.bottom
        }
    }.graphicsLayer { arrival.apply(this, Rect(at[0], at[1], at[2], at[3])) }
}

/**
 * How far into the drawer apps' opening motion the drawer at [progress] is: the drawer's travel is the motion's
 * time, so the apps follow the finger and are all in place a little before the drawer is (at 94 %).
 */
internal fun drawerArrivalMs(style: ArrivalMotion, progress: Float): Float =
    ((progress - 0.04f) / 0.9f).coerceIn(0f, 1f) * arrivalMs(style, opening = true)

/** How far into a result's motion it is, [slot] places along, on [clock]. 1 or more: in place. */
internal fun resultProgress(clock: MotionClock, style: WordMotion, slot: Int): Float {
    if (!clock.running) return 1f
    return ((clock.ms - wordWaitMs(slot)) / wordMs(style).coerceAtLeast(1)).coerceIn(0f, 1f)
}
