package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.SystemClock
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
 * Not OpenGL as the brief planned: 24 000 grains (about 7 px each on this phone) are one mesh, placed by the GPU
 * (0.21.0, D241, SandMesh), and the picture under them is cut away grain by grain by an AGSL shader reading each
 * grain's departure time from a small bitmap. That keeps it inside the launcher's window, with no GL surface to create.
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
internal class SandGrains(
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

private fun buildGrains(source: Bitmap, pattern: SandPattern): SandGrains {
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
    return SandGrains(n, columns, rows, cell, x0, y0, pixels, depart, seed, departMap)
}

/** Where grain [i] is on its pattern, [u] of the way through its flight (0..1), into [out]. */
private fun place(pattern: SandPattern, g: SandGrains, i: Int, u: Float, w: Float, h: Float, out: FloatArray) {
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
    uniform float2 picture;
    uniform float2 grid;
    uniform float progress;
    half4 main(float2 p) {
        float2 cell = floor(p / size * grid);
        float d = float(depart.eval(cell + 0.5).a) * (1.0 - 0.45);
        // A grain's spot empties as it leaves (a little before, so no hole shows behind a grain still there).
        return image.eval(p / size * picture) * half(1.0 - smoothstep(d - 0.004, d + 0.004, progress));
    }
"""

/**
 * 0.21.0 (D241): the grains on the GPU. The grains go up once, each a triangle with its place, colour, departure and
 * number; every frame only the time is sent, and the GPU works out where each grain is (the patterns of [place], in
 * the same words). Before, the processor placed 24 000 grains and sent 72 000 corners a frame: 100 ms a frame on the
 * phone. Needs Android 14; on Android 13, or where the program does not compile, the grains are drawn the old way.
 */
@androidx.annotation.RequiresApi(34)
internal object SandMesh {
    private const val HEAD = """
        uniform float2 size;
        uniform float2 scale;
        uniform float progress;
        uniform float grain;
        Varyings main(const Attributes a) {
            Varyings v;
            float2 home = a.home * scale;
            float s = a.seed;
            float u = clamp((progress - a.depart) / 0.45, 0.0, 1.0);
            v.position = home;
            v.tint = half4(0.0);
            if (u <= 0.0 || u >= 1.0) { return v; }
            float w = size.x;
            float h = size.y;
            float a0 = s * 6.2831853;
            float cx = w * 0.5;
            float cy = h * 0.45;
            float x = cx;
            float y = cy;
    """

    private const val TAIL = """
            float k = min(u / 0.35, 1.0);
            k = k * k * (3.0 - 2.0 * k);
            float f = clamp((u - 0.68) / 0.32, 0.0, 1.0);
            float fade = 1.0 - f * f * (3.0 - 2.0 * f);
            float2 at = mix(home, float2(x, y), k);
            float spin = s * 6.28 + u * 4.0 + a.corner * 2.0943951;
            v.position = at + float2(cos(spin), sin(spin)) * grain * (1.0 - 0.45 * u);
            v.tint = half4(half3(a.tint.rgb) * half(fade), half(fade));
            return v;
        }
    """

    private fun pattern(p: SandPattern): String = when (p) {
        SandPattern.TORNADO -> """
            y = h * (0.92 - 0.95 * u);
            float radius = w * (0.05 + 0.42 * pow(clamp(1.0 - y / h, 0.0, 1.0), 1.4)) * (0.6 + 0.4 * s);
            float ang = a0 + u * 16.0;
            x = cx + radius * cos(ang);
            y += radius * 0.14 * sin(ang);
        """
        SandPattern.GALAXY -> """
            float r = w * (0.12 + 0.38 * s) * (1.0 - 0.85 * u);
            float ang = a0 + u * (3.0 + 2.5 / (0.2 + r / w));
            x = cx + r * cos(ang);
            y = cy + r * 0.42 * sin(ang);
        """
        SandPattern.MOBIUS -> """
            float t = a0 + u * 7.0;
            float band = (s - 0.5) * 0.12 * w * cos(t * 0.5);
            x = cx + (w * 0.36 + band) * sin(t);
            y = cy + (w * 0.36 + band) * sin(t) * cos(t) + band * 0.6;
        """
        SandPattern.HELIX -> """
            float strand = s < 0.5 ? 0.0 : 3.14159265;
            y = h * (0.9 - 0.95 * u) + (fract(s * 2.0) - 0.5) * 60.0;
            x = cx + w * 0.26 * sin(u * 11.0 + strand + y / h * 6.0);
        """
        SandPattern.BLOOM -> """
            float r = w * (0.08 + 0.5 * abs(cos(4.0 * a0))) * u * 1.4;
            x = cx + r * cos(a0 + u * 0.6);
            y = cy + r * sin(a0 + u * 0.6);
        """
        SandPattern.DONUT -> """
            float tube = w * 0.08;
            float th = a0 + u * 5.0;
            float ph = s * 37.0 + u * 9.0;
            float rr = w * 0.3 + tube * cos(ph);
            x = cx + rr * cos(th);
            y = cy + rr * 0.42 * sin(th) + tube * sin(ph);
        """
        SandPattern.MAELSTROM -> """
            float r = w * (0.1 + 0.45 * s) * pow(max(1.0 - u, 0.0001), 1.3);
            float ang = a0 + u * (6.0 + 6.0 * (1.0 - s));
            x = cx + r * cos(ang);
            y = h * 0.82 + r * 0.3 * sin(ang) - (1.0 - u) * h * 0.08;
        """
        SandPattern.MURMURATION -> """
            float spread = w * 0.16 * (0.4 + 0.6 * s);
            x = cx + w * 0.32 * sin(u * 4.2 + 0.6) + spread * sin(a0 * 3.0 + u * 6.0) * cos(a0 + u * 2.0);
            y = h * 0.38 + h * 0.16 * sin(u * 3.1) + spread * 0.6 * cos(a0 * 2.0 + u * 5.0);
        """
    }

    private const val PIXEL = """
        float2 main(const Varyings v, out half4 color) {
            color = v.tint;
            return v.position;
        }
    """

    /** Bytes a corner takes: home (2 floats), corner, departure, seed (floats), colour (4 bytes). */
    private const val STRIDE = 24

    fun specification(p: SandPattern): android.graphics.MeshSpecification = android.graphics.MeshSpecification.make(
        arrayOf(
            android.graphics.MeshSpecification.Attribute(android.graphics.MeshSpecification.TYPE_FLOAT2, 0, "home"),
            android.graphics.MeshSpecification.Attribute(android.graphics.MeshSpecification.TYPE_FLOAT, 8, "corner"),
            android.graphics.MeshSpecification.Attribute(android.graphics.MeshSpecification.TYPE_FLOAT, 12, "depart"),
            android.graphics.MeshSpecification.Attribute(android.graphics.MeshSpecification.TYPE_FLOAT, 16, "seed"),
            android.graphics.MeshSpecification.Attribute(android.graphics.MeshSpecification.TYPE_UBYTE4, 20, "tint"),
        ),
        STRIDE,
        // A colour as four floats: the highest precision, so no driver has to convert it.
        arrayOf(android.graphics.MeshSpecification.Varying(android.graphics.MeshSpecification.TYPE_FLOAT4, "tint")),
        (HEAD + pattern(p) + TAIL).replace("half4", "float4").replace("half3", "float3").replace("half(", "float("),
        PIXEL.replace("half4", "float4"),
    )

    /** Every grain as three corners, in memory the GPU can take over. */
    fun make(g: SandGrains, p: SandPattern, w: Float, h: Float): android.graphics.Mesh {
        val data = java.nio.ByteBuffer.allocateDirect(g.n * 3 * STRIDE).order(java.nio.ByteOrder.nativeOrder())
        for (i in 0 until g.n) for (corner in 0..2) {
            data.putFloat(g.x0[i]).putFloat(g.y0[i]).putFloat(corner.toFloat()).putFloat(g.depart[i]).putFloat(g.seed[i])
            val c = g.colour[i]
            data.put((c shr 16).toByte()).put((c shr 8).toByte()).put(c.toByte()).put(-1)
        }
        data.rewind()
        return android.graphics.Mesh(
            specification(p), android.graphics.Mesh.TRIANGLES, data, g.n * 3,
            android.graphics.RectF(-w, -h * 0.5f, w * 2f, h * 1.5f),
        )
    }
}

/** 0.21.0: the old screen coming apart into sand over the new one; drawn from pictures of both, like [TransitionScene]. */
internal class SandScene(private val old: Bitmap, private val next: Bitmap, patternId: String, private val w: Float, private val h: Float) {
    private val pattern = SandPattern.pick(patternId)
    private val grains = buildGrains(old, pattern)
    private val cut: RuntimeShader? = runCatching {
        RuntimeShader(SAND_CUT_SHADER).apply {
            val map = BitmapShader(grains.departMap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            map.filterMode = BitmapShader.FILTER_MODE_NEAREST
            setInputShader("depart", map)
            setInputShader("image", BitmapShader(old, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            setFloatUniform("grid", grains.columns.toFloat(), grains.rows.toFloat())
            setFloatUniform("picture", old.width.toFloat(), old.height.toFloat())
            setFloatUniform("size", w, h)
        }
    }.onFailure { DebugLog.error("Wallpaper", "sand: the cut shader is unavailable ($it); the picture fades instead") }.getOrNull()
    private val mesh: android.graphics.Mesh? = if (android.os.Build.VERSION.SDK_INT < 34) null else runCatching { SandMesh.make(grains, pattern, w, h) }
        .onFailure { DebugLog.error("Wallpaper", "sand: the GPU grains are unavailable ($it); drawn by the processor instead") }.getOrNull()
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)
    private val hole = Paint()
    /** White, times the grains' own colours: a mesh counts the paint's colour in, and a new paint is black. */
    private val dust = Paint().apply { isAntiAlias = false; color = -1 }
    private val screen = android.graphics.RectF(0f, 0f, w, h)

    init {
        DebugLog.event("Wallpaper", "sand: ${pattern.label}, ${grains.n} grains (${grains.columns}×${grains.rows}), " + if (mesh != null) "on the GPU" else "by the processor")
    }

    fun draw(canvas: android.graphics.Canvas, progress: Float) {
        val t = progress.coerceIn(0f, 1f)
        canvas.drawBitmap(next, null, screen, picture.apply { alpha = 255 })
        val gpu = canvas.isHardwareAccelerated
        if (cut != null && gpu) {
            cut.setFloatUniform("progress", t)
            hole.shader = cut
            canvas.drawRect(screen, hole)
        } else {
            canvas.drawBitmap(old, null, screen, picture.apply { alpha = (255 * (1f - t)).toInt() })
        }
        val sx = w / (grains.columns * grains.cell)
        val sy = h / (grains.rows * grains.cell)
        val m = mesh
        if (m != null && gpu && android.os.Build.VERSION.SDK_INT >= 34) {
            m.setFloatUniform("size", w, h)
            m.setFloatUniform("scale", sx, sy)
            m.setFloatUniform("progress", t)
            m.setFloatUniform("grain", grains.cell * max(sx, sy) * 1.35f)
            canvas.drawMesh(m, android.graphics.BlendMode.MODULATE, dust)
        } else {
            drawByHand(canvas, t, sx, sy)
        }
    }

    private val verts by lazy { FloatArray(grains.n * 6) }
    private val colours by lazy { IntArray(grains.n * 3) }
    private val point = FloatArray(2)

    /** One grain in four, bigger: what a processor can place in a frame. */
    private fun drawByHand(canvas: android.graphics.Canvas, t: Float, sx: Float, sy: Float) {
        val stride = 4
        val base = grains.cell * max(sx, sy) * 1.35f * sqrt(stride.toFloat())
        var v = 0
        var c = 0
        for (i in 0 until grains.n step stride) {
            val u = (t - grains.depart[i]) / FLIGHT
            if (u <= 0f || u >= 1f) continue
            place(pattern, grains, i, u, w, h, point)
            // From its spot onto the pattern, smoothly.
            val k = smooth(min(u / 0.35f, 1f))
            val x = grains.x0[i] * sx + (point[0] - grains.x0[i] * sx) * k
            val y = grains.y0[i] * sy + (point[1] - grains.y0[i] * sy) * k
            val fade = 1f - smooth(((u - 0.68f) / 0.32f).coerceIn(0f, 1f))
            val r = base * (1f - 0.45f * u)
            val argb = ((255 * fade).toInt().coerceIn(0, 255) shl 24) or (grains.colour[i] and 0xFFFFFF)
            // A small triangle turning a little as it flies.
            val spin = grains.seed[i] * 6.28f + u * 4f
            val ca = cos(spin) * r
            val sa = sin(spin) * r
            verts[v++] = x + ca; verts[v++] = y + sa
            verts[v++] = x - 0.5f * ca - 0.866f * sa; verts[v++] = y - 0.5f * sa + 0.866f * ca
            verts[v++] = x - 0.5f * ca + 0.866f * sa; verts[v++] = y - 0.5f * sa - 0.866f * ca
            colours[c++] = argb; colours[c++] = argb; colours[c++] = argb
        }
        if (v > 0) canvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, v, verts, 0, null, 0, colours, 0, null, 0, 0, dust)
    }
}

private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
