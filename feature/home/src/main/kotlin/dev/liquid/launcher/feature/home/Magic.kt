package dev.liquid.launcher.feature.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.derive
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/*
 * 0.21.0 (D245): Settings › Motion and feel › Magic: things the home screen does by itself.
 * - The sun: the wallpaper takes the light of the hour (dawn, day, golden hour, dusk, night).
 * - Tilt: the wallpaper and the icons move against each other as the phone tilts, so the screen has depth.
 * - Plugging in: a liquid rises to the battery's level, or light runs round the edge to it.
 * - Unlocking: the icons fly in, with one of the drawer's motions.
 */

// ---- the sun ----

/** The light of an hour: how much of red, green and blue the wallpaper keeps, and its saturation (1, 1, 1, 1: as it is). */
internal data class SunGrade(val r: Float, val g: Float, val b: Float, val saturation: Float) {
    fun mix(to: SunGrade, t: Float) = SunGrade(r + (to.r - r) * t, g + (to.g - g) * t, b + (to.b - b) * t, saturation + (to.saturation - saturation) * t)

    val plain: Boolean get() = abs(r - 1f) + abs(g - 1f) + abs(b - 1f) + abs(saturation - 1f) < 0.01f

    companion object {
        val Day = SunGrade(1f, 1f, 1f, 1f)
    }
}

internal object SunLight {
    private val Night = SunGrade(0.62f, 0.68f, 0.86f, 0.82f)
    private val Blue = SunGrade(0.74f, 0.76f, 0.96f, 0.95f)
    private val Rose = SunGrade(1.02f, 0.86f, 0.84f, 1.06f)
    private val Morning = SunGrade(1.05f, 0.99f, 0.91f, 1.04f)
    private val Golden = SunGrade(1.09f, 0.95f, 0.76f, 1.12f)
    private val Sunset = SunGrade(1.03f, 0.77f, 0.70f, 1.12f)

    /**
     * Sunrise and sunset in hours of the clock on day [dayOfYear], for a middle latitude and the middle of the time zone
     * (the launcher asks for no location; a few minutes either way do not show). [offsetHours]: the zone's offset now,
     * [rawHours]: without summer time.
     */
    fun day(dayOfYear: Int, offsetHours: Float = 0f, rawHours: Float = 0f, latitude: Double = 36.0): Pair<Float, Float> {
        val tilt = Math.toRadians(23.44) * sin(2 * PI * (284 + dayOfYear) / 365.0)
        val half = acos((-tan(Math.toRadians(latitude)) * tan(tilt)).coerceIn(-1.0, 1.0)) * 12 / PI
        val noon = 12.0 + (offsetHours - rawHours)
        return (noon - half).toFloat() to (noon + half).toFloat()
    }

    /** The light at [hour] (0..24) between [rise] and [set]; [strength] 0..1. */
    fun at(hour: Float, rise: Float, set: Float, strength: Float = 1f): SunGrade {
        val marks = listOf(
            rise - 1.6f to Night, rise - 0.5f to Blue, rise + 0.2f to Rose, rise + 1.2f to Morning, rise + 2.8f to SunGrade.Day,
            set - 2.6f to SunGrade.Day, set - 0.9f to Golden, set to Sunset, set + 0.6f to Blue, set + 1.8f to Night,
        )
        val i = marks.indexOfLast { it.first <= hour }
        val grade = when {
            i < 0 -> marks.first().second
            i == marks.lastIndex -> marks.last().second
            else -> {
                val (from, a) = marks[i]
                val (to, b) = marks[i + 1]
                val t = ((hour - from) / (to - from).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                a.mix(b, t * t * (3 - 2 * t))
            }
        }
        return SunGrade.Day.mix(grade, strength.coerceIn(0f, 1f))
    }

    fun now(strength: Float, time: ZonedDateTime = ZonedDateTime.now()): SunGrade {
        val rules = time.zone.rules
        val offset = time.offset.totalSeconds / 3600f
        val raw = rules.getStandardOffset(time.toInstant()).totalSeconds / 3600f
        val (rise, set) = day(time.dayOfYear, offset, raw)
        return at(time.hour + time.minute / 60f, rise, set, strength)
    }
}

/** Keeps [HomeController.sun] on the light of the minute, easing when it is switched on or off. */
@Composable
internal fun SunOnWallpaper(controller: HomeController) {
    val sun by controller.data.settings.derive { if (get(LauncherSettings.MagicSun)) get(LauncherSettings.MagicSunStrength) / 100f else 0f }
    val tick = rememberMinuteTick()
    LaunchedEffect(sun, tick) {
        val to = if (sun <= 0f) SunGrade.Day else SunLight.now(sun, ZonedDateTime.now(ZoneId.systemDefault()))
        val from = controller.sun
        if (from == to) return@LaunchedEffect
        // A minute moves the light by a hair: set at once. A switch eases over a second.
        val jump = abs(from.r - to.r) + abs(from.g - to.g) + abs(from.b - to.b) + abs(from.saturation - to.saturation)
        if (jump < 0.05f) {
            controller.sun = to
        } else {
            Animatable(0f).animateTo(1f, tween(1100)) { controller.sun = from.mix(to, value) }
            controller.sun = to
        }
    }
}

// ---- tilt ----

/** How far the phone is tipped from how it was being held, −1..1 each way; read in layers only. */
internal class TiltDepth {
    val x = mutableFloatStateOf(0f)
    val y = mutableFloatStateOf(0f)

    /** The way the phone is held, which the rest follows within some seconds: any way of holding it is level. */
    private var holdX = Float.NaN
    private var holdY = 0f
    private var last = 0L

    fun feed(roll: Float, pitch: Float, nanos: Long) {
        if (holdX.isNaN()) {
            holdX = roll
            holdY = pitch
            last = nanos
            return
        }
        val dt = ((nanos - last) / 1e9f).coerceIn(0f, 0.1f)
        last = nanos
        fun turn(a: Float, b: Float): Float {
            var d = a - b
            while (d > PI) d -= (2 * PI).toFloat()
            while (d < -PI) d += (2 * PI).toFloat()
            return d
        }
        val dx = turn(roll, holdX)
        val dy = turn(pitch, holdY)
        val settle = 1f - exp(-dt / 2.6f)
        holdX += dx * settle
        holdY += dy * settle
        val follow = 1f - exp(-dt / 0.09f)
        move(x, (dx / REACH).coerceIn(-1f, 1f), follow)
        move(y, (dy / REACH).coerceIn(-1f, 1f), follow)
    }

    /** Lying still, nothing is written, so nothing is drawn. */
    private fun move(state: androidx.compose.runtime.MutableFloatState, to: Float, by: Float) {
        val v = state.floatValue + (to - state.floatValue) * by
        if (abs(v - state.floatValue) > 0.0025f) state.floatValue = v
    }

    fun rest() {
        holdX = Float.NaN
        x.floatValue = 0f
        y.floatValue = 0f
    }

    private companion object {
        /** The tilt that moves it all the way: about 20°. */
        const val REACH = 0.35f
    }
}

/**
 * The tilt sideways and towards you, in radians, from where "up" points in the phone's own axes. Not Android's roll and
 * pitch: those jump about when the phone is held upright, which is how it is mostly held.
 */
internal fun tiltAngles(upX: Float, upY: Float, upZ: Float): Pair<Float, Float> =
    -kotlin.math.asin(upX.coerceIn(-1f, 1f)) to -kotlin.math.atan2(upY, upZ)

/** Listens to the phone's rotation while the home screen is in front and nothing covers it. */
@Composable
internal fun TiltSensor(controller: HomeController, on: Boolean) {
    val context = LocalContext.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val run = on && focused && !controller.batterySaving && !controller.anyOverlay && !controller.editMode && controller.transitionShot == null
    DisposableEffect(run) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val listener = if (run && sensor != null) object : SensorEventListener {
            private val matrix = FloatArray(9)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                val (across, along) = tiltAngles(matrix[6], matrix[7], matrix[8])
                controller.tilt.feed(across, along, event.timestamp)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        } else null
        if (listener != null) manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            if (listener != null) manager?.unregisterListener(listener)
            controller.tilt.rest()
        }
    }
}

// ---- plugging in ----

/** Plays the plugged-in effect when the charger goes in while the home screen is in front. */
@Composable
internal fun ChargeEffect(controller: HomeController) {
    val style by controller.data.settings.derive { get(LauncherSettings.MagicCharge) }
    if (style == "off") return
    val context = LocalContext.current
    var level by remember { mutableIntStateOf(0) }
    var plays by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                level = (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(1, 100) ?: 50
                plays++
            }
        }
        val listening = runCatching { context.registerReceiver(receiver, IntentFilter(Intent.ACTION_POWER_CONNECTED), Context.RECEIVER_NOT_EXPORTED) }.isSuccess
        onDispose { if (listening) runCatching { context.unregisterReceiver(receiver) } }
    }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(plays) {
        if (plays == 0 || !focused) return@LaunchedEffect
        DebugLog.event("Magic", "charger in at $level %: $style")
        shown = true
        try {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(CHARGE_MS, easing = LinearEasing))
        } finally {
            shown = false
        }
    }
    if (!shown) return
    val accent = HomeTheme.accent.toArgb()
    val painter = remember { ChargePainter() }
    Canvas(Modifier.fillMaxSize()) {
        painter.draw(drawContext.canvas.nativeCanvas, size.width, size.height, density, style, progress.value, level, accent)
    }
}

internal const val CHARGE_MS = 3400

/** Draws the plugged-in effect; also the tile of Settings › Magic. */
internal class ChargePainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val path = Path()
    private val round = Path()
    private val piece = Path()
    private val measure = android.graphics.PathMeasure()

    private fun smooth(a: Float, b: Float, t: Float): Float {
        val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
        return x * x * (3 - 2 * x)
    }

    private fun alpha(colour: Int, a: Float) = (colour and 0xFFFFFF) or ((255 * a.coerceIn(0f, 1f)).toInt() shl 24)

    private fun lighter(colour: Int, by: Float): Int {
        fun ch(shift: Int): Int { val v = colour shr shift and 0xFF; return (v + (255 - v) * by).toInt() shl shift }
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    fun draw(canvas: android.graphics.Canvas, w: Float, h: Float, density: Float, style: String, t: Float, level: Int, accent: Int) {
        if (t <= 0f || t >= 1f) return
        val leave = 1f - smooth(0.8f, 1f, t)
        if (style == "ring") ring(canvas, w, h, density, t, leave, level, accent) else liquid(canvas, w, h, density, t, leave, level, accent)
        // The number counts up with it.
        val count = (level * smooth(0.04f, 0.5f, t)).toInt()
        val pop = smooth(0.06f, 0.2f, t)
        text.textSize = min(w, h) * 0.2f * (0.86f + 0.14f * pop)
        text.color = alpha(-1, pop * leave)
        text.setShadowLayer(12 * density, 0f, 2 * density, alpha(0, 0.4f * leave))
        canvas.drawText("$count %", w / 2f, h * 0.44f, text)
    }

    private fun liquid(canvas: android.graphics.Canvas, w: Float, h: Float, density: Float, t: Float, leave: Float, level: Int, accent: Int) {
        // Rises fast, passes its level and settles, as a glass being filled.
        val x = (t / 0.62f).coerceIn(0f, 1f)
        val rise = 1f - exp(-5.2f * x) * cos(7.5f * x)
        val top = h * (1f - level / 100f * 0.94f * rise.coerceAtLeast(0f)) + h * 0.05f * (1f - leave)
        val calm = 1f - smooth(0f, 0.7f, t)
        for (layer in 0..1) {
            val height = (4f + 16f * calm) * density * (if (layer == 0) 1f else 0.7f)
            val phase = t * (if (layer == 0) 15f else -11f) + layer * 1.9f
            path.rewind()
            path.moveTo(0f, h)
            val steps = 28
            for (i in 0..steps) {
                val px = w * i / steps
                val angle = i / steps.toFloat() * 2f * PI.toFloat()
                path.lineTo(px, top + layer * 9f * density + sin(angle * 1.25f + phase) * height + sin(angle * 2.6f - phase * 1.4f) * height * 0.35f)
            }
            path.lineTo(w, h)
            path.close()
            val light = lighter(accent, if (layer == 0) 0.45f else 0.12f)
            fill.shader = LinearGradient(0f, top, 0f, h, alpha(light, (if (layer == 0) 0.3f else 0.4f) * leave), alpha(accent, 0.6f * leave), Shader.TileMode.CLAMP)
            canvas.drawPath(path, fill)
        }
        fill.shader = null
        // Bubbles, each on its own way up, gone at the surface.
        for (i in 0 until 16) {
            val seed = i * 0.618f % 1f
            val life = (t * (1.3f + seed) + i * 0.137f) % 1f
            val y = h - (h - top) * life
            if (y < top + 14 * density) continue
            val r = (2f + 5f * ((i * 0.37f) % 1f)) * density
            fill.color = alpha(-1, 0.28f * leave * (1f - life))
            canvas.drawCircle(w * ((seed + 0.03f * sin(life * 9f + i)) % 1f), y, r, fill)
        }
    }

    private fun ring(canvas: android.graphics.Canvas, w: Float, h: Float, density: Float, t: Float, leave: Float, level: Int, accent: Int) {
        val inset = 5f * density
        val r = min(w * 0.12f, 34f * density)
        // From the bottom's middle up both sides, meeting at the top when full.
        val run = level / 100f * smooth(0.02f, 0.58f, t)
        for (side in intArrayOf(-1, 1)) {
            round.rewind()
            val cx = w / 2f
            val edge = if (side < 0) inset else w - inset
            round.moveTo(cx, h - inset)
            round.lineTo(edge - side * r, h - inset)
            round.quadTo(edge, h - inset, edge, h - inset - r)
            round.lineTo(edge, inset + r)
            round.quadTo(edge, inset, edge - side * r, inset)
            round.lineTo(cx, inset)
            measure.setPath(round, false)
            piece.rewind()
            measure.getSegment(0f, measure.length * run, piece, true)
            val breath = 0.85f + 0.15f * sin(t * 18f)
            for ((width, a) in listOf(26f to 0.10f, 15f to 0.18f, 7f to 0.5f, 3f to 1f)) {
                line.strokeWidth = width * density
                line.color = alpha(if (width <= 3f) lighter(accent, 0.6f) else accent, a * leave * breath)
                canvas.drawPath(piece, line)
            }
        }
    }
}

// ---- unlocking ----

/** Runs the icons in after an unlock; [HomeReturnState.arrival] is set to 0 before the first frame, by the activity. */
@Composable
internal fun UnlockArrival(controller: HomeController, returnState: HomeReturnState) {
    LaunchedEffect(returnState.tick) {
        val clock = returnState.arrival
        if (clock.floatValue < 0f) return@LaunchedEffect
        val total = arrivalMs(controller.arrivalStyle, opening = true).toFloat()
        try {
            if (Animations.phoneAllows && total > 0f) {
                // Counted in frames of at most 24 ms: a slow first frame after the screen was off does not eat the motion.
                var before = -1L
                while (clock.floatValue < total) {
                    androidx.compose.runtime.withFrameNanos { now ->
                        if (before >= 0) clock.floatValue += ((now - before) / 1e6f).coerceAtMost(24f) * MotionScale.speed
                        before = now
                    }
                }
            }
        } finally {
            clock.floatValue = -1f
        }
    }
}
