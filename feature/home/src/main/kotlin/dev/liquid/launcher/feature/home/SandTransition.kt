package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import dev.liquid.launcher.core.common.DebugLog
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * 0.18.0 (Phase 5): the sand transition. The old screen comes apart into grains of its own colours that fly away
 * along one of eight patterns (Tornado, Galaxy, Möbius, Helix, Bloom, Donut, Maelstrom, Murmuration) and leave the
 * new screen behind. The launcher's own; no code ported.
 *
 * Not OpenGL as the brief planned: the grains are one Canvas.drawVertices call a frame (a triangle each, coloured per
 * vertex), which the phone's GPU draws like any other part of the screen, and the picture under them is cut away grain
 * by grain by an AGSL shader reading each grain's departure time from a small bitmap. That keeps it inside the
 * launcher's window and its transition overlay, with no GL surface to create, and lets it fall back to plain Compose.
 *
 * The grain count adapts: up to 24 000 (a grain about 7 px on this phone); when the first frames come too slowly it
 * draws one grain in two, then one in four, bigger, and says so in the debug log.
 */

internal enum class SandPattern(val id: String, val label: String) {
    TORNADO("tornado", "Tornado"),
    GALAXY("galaxy", "Galaxy"),
    MOBIUS("mobius", "Möbius"),
    HELIX("helix", "Helix"),
    BLOOM("bloom", "Bloom"),
    DONUT("donut", "Donut"),
    MAELSTROM("maelstrom", "Maelstrom"),
    MURMURATION("murmuration", "Murmuration"),
    ;

    companion object {
        /** [id], or one at random for "random" (or anything unknown). */
        fun pick(id: String): SandPattern = entries.firstOrNull { it.id == id } ?: entries.random()
    }
}

/** Every grain of one transition: where it starts, its colour, when it leaves, and a number of its own. */
private class Grains(
    val n: Int,
    val columns: Int,
    val rows: Int,
    val cell: Float,
    val x0: FloatArray,
    val y0: FloatArray,
    val colour: IntArray,
    val depart: FloatArray,
    val seed: FloatArray,
    /** The departure times as a picture, one pixel a grain, for the shader that cuts the old picture away. */
    val departMap: Bitmap,
)

private const val MAX_GRAINS = 24_000

/** How long a grain flies, as a share of the whole transition; the last ones leave at 1 − this. */
private const val FLIGHT = 0.45f

private fun buildGrains(shot: ImageBitmap, pattern: SandPattern): Grains {
    val source = shot.asAndroidBitmap()
    val w = source.width.toFloat()
    val h = source.height.toFloat()
    val columns = sqrt(MAX_GRAINS * w / h).toInt().coerceIn(24, 220)
    val rows = (columns * h / w).toInt().coerceAtLeast(24)
    val cell = w / columns
    val small = Bitmap.createScaledBitmap(
        if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source,
        columns, rows, true,
    )
    val pixels = IntArray(columns * rows)
    small.getPixels(pixels, 0, columns, 0, 0, columns, rows)
    val n = columns * rows
    val x0 = FloatArray(n)
    val y0 = FloatArray(n)
    val depart = FloatArray(n)
    val seed = FloatArray(n)
    val random = java.util.Random(SystemClock.uptimeMillis())
    val cx = w / 2f
    val cy = h * 0.45f
    val far = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
    val map = IntArray(n)
    for (r in 0 until rows) for (c in 0 until columns) {
        val i = r * columns + c
        val x = (c + 0.5f) * cell
        val y = (r + 0.5f) * cell
        x0[i] = x
        y0[i] = y
        val s = random.nextFloat()
        seed[i] = s
        val jitter = random.nextFloat() * 0.12f
        val dist = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)) / far
        // Which grains leave first: what each pattern takes in first.
        val order = when (pattern) {
            SandPattern.TORNADO, SandPattern.HELIX -> 1f - y / h
            SandPattern.GALAXY, SandPattern.MAELSTROM -> 1f - dist
            SandPattern.BLOOM -> dist
            SandPattern.MOBIUS -> x / w
            SandPattern.DONUT, SandPattern.MURMURATION -> s
        }
        val d = ((1f - FLIGHT - 0.12f) * order.coerceIn(0f, 1f) + jitter).coerceIn(0f, 1f - FLIGHT)
        depart[i] = d
        map[i] = ((d / (1f - FLIGHT) * 254f).toInt() + 1).coerceIn(1, 255) shl 24
    }
    if (small !== source) small.recycle()
    val departMap = Bitmap.createBitmap(map, columns, rows, Bitmap.Config.ARGB_8888)
    return Grains(n, columns, rows, cell, x0, y0, pixels, depart, seed, departMap)
}

/** Where grain [i] is on its pattern, [u] of the way through its flight (0..1), into [out]. */
private fun place(pattern: SandPattern, g: Grains, i: Int, u: Float, w: Float, h: Float, out: FloatArray) {
    val s = g.seed[i]
    val a0 = s * 2f * PI.toFloat()
    val cx = w / 2f
    val cy = h * 0.45f
    var x: Float
    var y: Float
    when (pattern) {
        SandPattern.TORNADO -> {
            // Up a funnel, wide at the top, turning as it rises.
            val rise = u
            y = h * (0.92f - 0.95f * rise)
            val radius = w * (0.05f + 0.42f * (1f - y / h).coerceIn(0f, 1f).pow(1.4f)) * (0.6f + 0.4f * s)
            val ang = a0 + u * 16f
            x = cx + radius * cos(ang)
            y += radius * 0.14f * sin(ang)
        }
        SandPattern.GALAXY -> {
            // Spiralling into the middle of a tilted disc, the inner ones faster.
            val r0 = w * (0.12f + 0.38f * s)
            val r = r0 * (1f - 0.85f * u)
            val ang = a0 + u * (3f + 2.5f / (0.2f + r / w))
            x = cx + r * cos(ang)
            y = cy + r * 0.42f * sin(ang)
        }
        SandPattern.MOBIUS -> {
            // Along a figure of eight whose band twists once around.
            val t = a0 + u * 7f
            val band = (s - 0.5f) * 0.12f * w * cos(t / 2f)
            x = cx + (w * 0.36f + band) * sin(t)
            y = cy + (w * 0.36f + band) * sin(t) * cos(t) + band * 0.6f
        }
        SandPattern.HELIX -> {
            // Two strands climbing around each other.
            val strand = if (s < 0.5f) 0f else PI.toFloat()
            y = h * (0.9f - 0.95f * u) + (s * 2f % 1f - 0.5f) * 60f
            x = cx + w * 0.26f * sin(u * 11f + strand + y / h * 6f)
        }
        SandPattern.BLOOM -> {
            // Out along the petals of a rose.
            val k = 4f
            val petal = abs(cos(k * a0))
            val r = w * (0.08f + 0.5f * petal) * u * 1.4f
            x = cx + r * cos(a0 + u * 0.6f)
            y = cy + r * sin(a0 + u * 0.6f)
        }
        SandPattern.DONUT -> {
            // Round a ring, wrapped round its tube.
            val ring = w * 0.3f
            val tube = w * 0.08f
            val th = a0 + u * 5f
            val ph = s * 37f + u * 9f
            val rr = ring + tube * cos(ph)
            x = cx + rr * cos(th)
            y = cy + rr * 0.42f * sin(th) + tube * sin(ph)
        }
        SandPattern.MAELSTROM -> {
            // Down a whirlpool towards a point low on the screen.
            val px = cx
            val py = h * 0.82f
            val r0 = w * (0.1f + 0.45f * s)
            val r = r0 * (1f - u).pow(1.3f)
            val ang = a0 + u * (6f + 6f * (1f - s))
            x = px + r * cos(ang)
            y = py + r * 0.3f * sin(ang) - (1f - u) * h * 0.08f
        }
        SandPattern.MURMURATION -> {
            // A flock drifting across the sky, each grain on its own loop around it.
            val fx = cx + w * 0.32f * sin(u * 4.2f + 0.6f)
            val fy = h * 0.38f + h * 0.16f * sin(u * 3.1f)
            val spread = w * 0.16f * (0.4f + 0.6f * s)
            x = fx + spread * sin(a0 * 3f + u * 6f) * cos(a0 + u * 2f)
            y = fy + spread * 0.6f * cos(a0 * 2f + u * 5f)
        }
    }
    out[0] = x
    out[1] = y
}

internal const val SAND_CUT_SHADER = """
    uniform shader image;
    uniform shader depart;
    uniform float2 size;
    uniform float2 grid;
    uniform float progress;
    half4 main(float2 p) {
        float2 cell = floor(p / size * grid);
        float d = float(depart.eval(cell + 0.5).a) * (1.0 - 0.45);
        // A grain's spot empties as it leaves (a little before, so no hole shows behind a grain still there).
        return image.eval(p) * half(1.0 - smoothstep(d - 0.004, d + 0.004, progress));
    }
"""

/** The old screen's picture coming apart into sand at [progress] (0..1), along [patternId] ("random": any). */
@Composable
internal fun SandTransition(shot: ImageBitmap, progress: () -> Float, patternId: String) {
    val pattern = remember(shot) { SandPattern.pick(patternId) }
    val grains = remember(shot) {
        val t = SystemClock.elapsedRealtimeNanos()
        buildGrains(shot, pattern).also {
            DebugLog.event("Wallpaper", "sand: ${pattern.label}, ${it.n} grains (${it.columns}×${it.rows}), made in ${(SystemClock.elapsedRealtimeNanos() - t) / 1_000_000} ms")
        }
    }
    val cut = remember(grains) {
        runCatching {
            RuntimeShader(SAND_CUT_SHADER).apply {
                val map = BitmapShader(grains.departMap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                map.filterMode = BitmapShader.FILTER_MODE_NEAREST
                setInputShader("depart", map)
                setFloatUniform("grid", grains.columns.toFloat(), grains.rows.toFloat())
            }
        }.onFailure { DebugLog.error("Wallpaper", "sand: the cut shader is unavailable ($it); the picture fades instead") }.getOrNull()
    }
    // Reused every frame: a triangle (three vertices) a grain.
    val verts = remember(grains) { FloatArray(grains.n * 6) }
    val colours = remember(grains) { IntArray(grains.n * 3) }
    val point = remember { FloatArray(2) }
    val paint = remember { Paint().apply { isAntiAlias = false } }
    // Frame watch for the adaptive count: 1 = every grain, 2 = one in two, 4 = one in four.
    val adapt = remember(grains) { intArrayOf(1, 0) }
    val lastFrame = remember(grains) { longArrayOf(0L, 0L) }

    Box(Modifier.fillMaxSize()) {
        Image(
            bitmap = shot,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val p = progress().coerceIn(0f, 1f)
                val shader = cut
                if (shader == null) {
                    alpha = 1f - p
                } else {
                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("progress", p)
                    renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "image").asComposeRenderEffect()
                }
            },
        )
        Canvas(Modifier.fillMaxSize()) {
            val t = progress().coerceIn(0f, 1f)
            val now = SystemClock.uptimeMillis()
            // The first frames tell how much the phone can draw: over 1.5 frames' time (at 90 Hz) on average, thin out.
            if (lastFrame[0] != 0L) {
                val dt = now - lastFrame[0]
                lastFrame[1] = (lastFrame[1] * 3 + dt) / 4
                adapt[1]++
                if (adapt[1] in 6..40 && lastFrame[1] > 17 && adapt[0] < 4) {
                    adapt[0] *= 2
                    adapt[1] = 0
                    DebugLog.event("Wallpaper", "sand: frames at ${lastFrame[1]} ms, drawing one grain in ${adapt[0]} (${grains.n / adapt[0]})")
                }
            }
            lastFrame[0] = now
            val stride = adapt[0]
            val w = size.width
            val h = size.height
            val sx = w / (grains.columns * grains.cell)
            val sy = h / (grains.rows * grains.cell)
            val base = grains.cell * max(sx, sy) * 1.35f * sqrt(stride.toFloat())
            var v = 0
            var c = 0
            var i = 0
            while (i < grains.n) {
                val d = grains.depart[i]
                if (t > d) {
                    val u = ((t - d) / FLIGHT).coerceIn(0f, 1f)
                    if (u < 1f) {
                        place(pattern, grains, i, u, w, h, point)
                        // From its spot onto the pattern, smoothly.
                        val k = smooth(min(u / 0.35f, 1f))
                        val x = grains.x0[i] * sx + (point[0] - grains.x0[i] * sx) * k
                        val y = grains.y0[i] * sy + (point[1] - grains.y0[i] * sy) * k
                        val fade = 1f - smooth(((u - 0.68f) / 0.32f).coerceIn(0f, 1f))
                        val r = base * (1f - 0.45f * u)
                        val col = grains.colour[i]
                        val alpha = (((col ushr 24) and 0xFF) * fade).toInt().coerceIn(0, 255)
                        if (alpha > 3) {
                            val argb = (alpha shl 24) or (col and 0xFFFFFF)
                            // A small triangle turning a little as it flies.
                            val spin = grains.seed[i] * 6.28f + u * 4f
                            val ca = cos(spin) * r
                            val sa = sin(spin) * r
                            verts[v++] = x + ca; verts[v++] = y + sa
                            verts[v++] = x - 0.5f * ca - 0.866f * sa; verts[v++] = y - 0.5f * sa + 0.866f * ca
                            verts[v++] = x - 0.5f * ca + 0.866f * sa; verts[v++] = y - 0.5f * sa - 0.866f * ca
                            colours[c++] = argb; colours[c++] = argb; colours[c++] = argb
                        }
                    }
                }
                i += stride
            }
            if (v > 0) {
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawVertices(
                        android.graphics.Canvas.VertexMode.TRIANGLES, v, verts, 0, null, 0, colours, 0, null, 0, 0, paint,
                    )
                }
            }
        }
    }
}

private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
