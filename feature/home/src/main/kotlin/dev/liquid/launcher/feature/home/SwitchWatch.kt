package dev.liquid.launcher.feature.home

import androidx.compose.runtime.withFrameNanos
import dev.liquid.launcher.core.common.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 0.17.0 (D218): times one change of the whole screen (a wallpaper from the strip, Shuffle, a layout, Undo, Apply in the
 * wallpaper screen) from the tap to the files written, and watches every frame drawn meanwhile. One line in the debug
 * log, for example:
 *
 * "Wallpaper switch (strip, from a video): ready +140 ms, on screen +160 ms, transition done +700 ms, written +760 ms;
 * longest frame 31 ms (the transition), none over 100 ms"
 *
 * so the lag Med saw going from a video to a picture can be read in his log, before and after a fix. The frames are
 * those of the home screen's clock (the same as the transition's); a frame the main thread held up shows as one long
 * gap, with the step that was running then.
 */
internal class SwitchWatch(private val what: String) {
    private val start = System.nanoTime()
    private val marks = ArrayList<Pair<String, Long>>()

    /** The step running now, for the longest frame. */
    @Volatile
    var phase = "getting the new picture ready"

    private var worst = 0L
    private var worstPhase = ""
    private var over100 = 0
    private var frames = 0
    private var job: Job? = null
    private var done = false

    private fun sinceStart() = (System.nanoTime() - start) / 1_000_000

    /** Starts watching the frames (on the home screen's clock, which [scope] carries). */
    fun start(scope: CoroutineScope) {
        job = scope.launch {
            var last = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                val ms = (now - last) / 1_000_000
                last = now
                frames++
                if (ms > worst) {
                    worst = ms
                    worstPhase = phase
                }
                if (ms > 100) over100++
            }
        }
    }

    /** A step reached ("ready", "on screen", …), with the time since the tap. */
    fun mark(step: String) {
        marks += step to sinceStart()
    }

    /**
     * The change is over (or was given up: [outcome]). The frames are watched a little longer, since what the change
     * set off (the video layer leaving, its player released) lands in the frames right after it; then the line is logged.
     */
    fun finish(scope: CoroutineScope, outcome: String? = null) {
        if (done) return
        done = true
        phase = "just after (what the change set off)"
        scope.launch {
            delay(450)
            job?.cancel()
            val steps = marks.joinToString(", ") { (step, ms) -> "$step +$ms ms" }
            val longest = if (frames == 0) "no frame drawn" else "longest frame $worst ms ($worstPhase)"
            val slow = when (over100) {
                0 -> "none over 100 ms"
                1 -> "1 frame over 100 ms"
                else -> "$over100 frames over 100 ms"
            }
            DebugLog.event("Wallpaper", "Wallpaper switch ($what): " + listOfNotNull(outcome, steps.ifEmpty { null }).joinToString("; ") + "; $longest, $slow")
        }
    }

    /** Stops without a line (a newer change took over). */
    fun cancel() {
        done = true
        job?.cancel()
    }
}
