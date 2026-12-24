package dev.liquid.launcher.core.designsystem

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import dev.liquid.launcher.core.common.DebugLog
import kotlin.math.atan2

/*
 * Liquid that fills (0.18.0, Phase 1, D223): the exam countdown capsule is a glass tube with a liquid in it whose level
 * is the share of the wait already gone. Its surface is two sine waves that drift, and it tilts with the phone like
 * water in a glass (the accelerometer's roll, smoothed). One AGSL shader draws the liquid, its brighter meniscus and
 * a few rising specks; the capsule's glass sits on top.
 */
object LiquidFillShader {
    const val SOURCE = """
        uniform float2 size;
        uniform float level;
        uniform float tilt;
        uniform float time;
        uniform float wave;
        layout(color) uniform half4 liquid;
        layout(color) uniform half4 foam;

        float hash(float n) { return fract(sin(n) * 43758.5453); }

        half4 main(float2 coord) {
            float2 c = coord - size * 0.5;
            float base = size.y * (1.0 - level) - size.y * 0.5;
            float slope = tan(clamp(tilt, -0.6, 0.6));
            float k = 6.2831 / max(size.y * 2.2, 1.0);
            float surface = base + slope * c.x
                + wave * (sin(c.x * k + time * 2.1) + 0.5 * sin(c.x * k * 2.3 - time * 3.3));
            float d = c.y - surface;
            if (d < -1.0) {
                return half4(0.0);
            }
            float a = clamp(d + 1.0, 0.0, 1.0);
            float depth = clamp(d / max(size.y, 1.0), 0.0, 1.0);
            half4 col = liquid * (1.0 - 0.35 * depth);
            col = mix(col, foam, smoothstep(5.0, 0.0, d) * 0.75);
            for (int i = 0; i < 6; i++) {
                float fi = float(i);
                float x = (hash(fi * 7.1) - 0.5) * size.x * 0.9;
                float speed = 8.0 + 14.0 * hash(fi * 3.7);
                float y = size.y * 0.5 - mod(time * speed + hash(fi) * size.y, size.y + 8.0);
                float r = 1.2 + 1.4 * hash(fi * 1.9);
                float s = smoothstep(r, r - 1.0, length(c - float2(x, y)));
                col = mix(col, foam, s * 0.6 * step(surface + 2.0, y));
            }
            return col * a;
        }
    """

    internal val shared: android.graphics.RuntimeShader? by lazy {
        try {
            android.graphics.RuntimeShader(SOURCE).also { DebugLog.event("Liquid", "fill shader ready") }
        } catch (e: Throwable) {
            DebugLog.error("Liquid", "fill shader unavailable, flat fill instead: $e")
            null
        }
    }
}

/**
 * Draws the liquid behind the content: [level] 0..1, [tilt] radians, [time] seconds, all read while drawing. Without
 * the shader, a flat fill to the level.
 */
fun Modifier.liquidFill(color: Color, level: () -> Float, tilt: () -> Float, time: () -> Float, wave: Float = 2.5f): Modifier =
    drawWithCache {
        // Its own shader: the values are set while drawing, and two fills must not share them.
        val shader = if (LiquidFillShader.shared != null) android.graphics.RuntimeShader(LiquidFillShader.SOURCE) else null
        val foam = androidx.compose.ui.graphics.lerp(color, Color.White, 0.55f)
        onDrawBehind {
            val l = level().coerceIn(0f, 1f)
            if (shader == null) {
                val top = size.height * (1f - l)
                drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(0f, top), size = androidx.compose.ui.geometry.Size(size.width, size.height - top))
                return@onDrawBehind
            }
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("level", l)
            shader.setFloatUniform("tilt", tilt())
            shader.setFloatUniform("time", time())
            shader.setFloatUniform("wave", if (l <= 0f || l >= 1f) 0f else wave * density)
            shader.setColorUniform("liquid", color.toArgb())
            shader.setColorUniform("foam", foam.toArgb())
            drawRect(ShaderBrush(shader))
        }
    }

/** Seconds since this was first composed, ticking every frame while [running]; frozen otherwise (Lite, off screen). */
@Composable
fun rememberLiquidClock(running: Boolean): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val start = withFrameNanos { it } - (time.floatValue * 1e9f).toLong()
        while (true) {
            withFrameNanos { time.floatValue = (it - start) / 1e9f }
        }
    }
    return time
}

/**
 * The phone's roll, in radians (0 upright, positive leaning right), smoothed so the liquid swings rather than jitters.
 * Listens only while [enabled] (and while composed), at the UI rate; 0 when the phone has no accelerometer.
 */
@Composable
fun rememberGravityTilt(enabled: Boolean): State<Float> {
    val tilt = remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    DisposableEffect(enabled) {
        if (!enabled) {
            tilt.floatValue = 0f
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (manager == null || sensor == null) return@DisposableEffect onDispose { }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // The surface stays level with the ground: it leans against the phone's roll.
                val roll = atan2(event.values[0], event.values[1])
                tilt.floatValue += (roll - tilt.floatValue) * 0.12f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }
    return tilt
}

/**
 * Auto-Lite: watches frame times while liquid parts are on screen and says Lite when frames keep missing (more than a
 * fifth of the frames in two seconds took over 1.5 × the screen's frame time). It never switches back by itself in a
 * session: flicking between looks is worse than staying light. Logged with the numbers that decided it.
 */
@Composable
fun rememberAutoLite(watching: Boolean): State<Boolean> {
    val lite = remember { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(watching) {
        if (!watching || lite.value) return@LaunchedEffect
        @Suppress("DEPRECATION")
        val hz = (context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay?.refreshRate ?: 60f
        val budget = 1e9f / hz.coerceAtLeast(30f)
        var last = withFrameNanos { it }
        var windowStart = last
        var frames = 0
        var slow = 0
        var windows = 0
        while (true) {
            val now = withFrameNanos { it }
            val took = now - last
            last = now
            frames++
            if (took > budget * 1.5f) slow++
            if (now - windowStart >= 2_000_000_000L) {
                windows++
                // The first window holds the opening animation and shader warm-up: it does not count.
                if (windows > 1 && frames >= 20 && slow * 5 > frames) {
                    DebugLog.event("Liquid", "auto-Lite: $slow of $frames frames over ${(budget * 1.5f / 1e6f).toInt()} ms at ${hz.toInt()} Hz")
                    lite.value = true
                    return@LaunchedEffect
                }
                frames = 0
                slow = 0
                windowStart = now
            }
        }
    }
    return lite
}
