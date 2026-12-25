package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * 0.21.0 (D240): transitions that need both screens, the old one and the new one, as pictures: they turn, crop, frame and
 * fly past them. The home screen behind is not drawn while one plays (see HomeScreen), so a frame is a few pictures on
 * a canvas, whatever the wallpaper, glass and widgets cost.
 *
 * Ported from skwd-paper (liixini/skwd-paper, MIT, Copyright (c) 2025-2026 liixini; see THIRD_PARTY.md):
 * - "inkwell" from effects/resources/organic.rs (INKWELL_DROP_FRAG), as a shader reading both pictures;
 * - "cutout", "slatturn", "relay", "arcade" and "heart" from effects/resources/studio/ (photo_cutout, slat_turn, crop_relay,
 *   sunlit_arcade, paper_heart). He draws them pixel by pixel, casting rays at boxes and measuring the distance to a
 *   heart: far too much for a phone's GPU at this size. Here his timings, curves and scenes are kept, and the shapes are
 *   drawn as shapes: paths, clipped pictures, and quads in perspective.
 * "wall" flies over a wall of the library's pictures (the idea is gl-transitions' Mosaic); "guides" is a transition
 * Med sent as a video: four guide lines close on a spot, and the new screen opens between them, first as big blocks.
 */
internal class TransitionScene(
    val style: String,
    private val old: Bitmap,
    private val next: Bitmap,
    private val accent: Int,
    private val origin: Pair<Float, Float>?,
    /** Other pictures of the library, for the wall. */
    private val wall: List<Bitmap> = emptyList(),
    seed: Long = System.nanoTime(),
) {
    private val random = java.util.Random(seed)
    private val oldInk = Picture(old)
    private val nextInk = Picture(next)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val matrix = Matrix()

    /** The room the pictures hang in: paper around a light new screen, a dark tint of it around a dark one. */
    private val room: Int by lazy {
        val c = average(next)
        val light = (0.2126f * red(c) + 0.7152f * green(c) + 0.0722f * blue(c)) / 255f > 0.55f
        if (light) blend(IVORY, c, 0.12f) else blend(0xFF14141A.toInt(), c, 0.3f)
    }

    /** Draws the change at [progress] (0: the old screen as it was, 1: the new one as it is). */
    fun draw(canvas: Canvas, w: Float, h: Float, density: Float, progress: Float) {
        val t = progress.coerceIn(0f, 1f)
        if (t <= 0f) return oldInk.full(canvas, w, h)
        if (t >= 1f) return nextInk.full(canvas, w, h)
        when (style) {
            "inkwell" -> inkwell(canvas, w, h, t)
            "guides" -> guides(canvas, w, h, density, t)
            "cutout" -> cutout(canvas, w, h, t)
            "relay" -> relay(canvas, w, h, density, t)
            "slatturn" -> slatTurn(canvas, w, h, t)
            "arcade" -> arcade(canvas, w, h, t)
            "heart" -> heart(canvas, w, h, t)
            "wall" -> wall(canvas, w, h, density, t)
            else -> {
                oldInk.full(canvas, w, h)
                nextInk.full(canvas, w, h, alpha = ease(t))
            }
        }
    }

    // ---- inkwell drop ----

    private val inkwellShader: RuntimeShader? by lazy {
        runCatching {
            RuntimeShader(INKWELL).apply {
                setInputShader("before", BitmapShader(old, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
                setInputShader("after", BitmapShader(next, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            }
        }.getOrNull()
    }

    private fun inkwell(canvas: Canvas, w: Float, h: Float, t: Float) {
        val shader = inkwellShader
        if (shader == null || !canvas.isHardwareAccelerated) {
            oldInk.full(canvas, w, h)
            return nextInk.full(canvas, w, h, alpha = ease(t))
        }
        val o = origin ?: (w * 0.35f to h * 0.4f)
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("picture", old.width.toFloat(), old.height.toFloat())
        shader.setFloatUniform("impact", o.first, o.second)
        shader.setFloatUniform("progress", t)
        shader.setFloatUniform("crest", mixUnit(red(accent)), mixUnit(green(accent)), mixUnit(blue(accent)))
        fill.shader = shader
        fill.alpha = 255
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    /** The light on the wave: his pale blue, a little towards the accent. */
    private fun mixUnit(channel: Int): Float = 0.75f + 0.25f * channel / 255f

    // ---- guide lines (Med's video) ----

    /** Where the lines meet: where the change was tapped, else a spot off the middle. */
    private val spotX = origin?.first?.let { it / old.width.coerceAtLeast(1) }?.coerceIn(0.22f, 0.78f) ?: (0.28f + 0.44f * random.nextFloat())
    private val spotY = origin?.second?.let { it / old.height.coerceAtLeast(1) }?.coerceIn(0.22f, 0.78f) ?: (0.26f + 0.4f * random.nextFloat())

    /** The new screen as blocks, coarse to fine, for the first moments of the opening window. */
    private val blocks: List<Bitmap> by lazy {
        listOf(7, 13, 24, 44, 80).map { across ->
            Bitmap.createScaledBitmap(software(next), across, (across * next.height / next.width).coerceAtLeast(1), true)
        }
    }

    private fun guides(canvas: Canvas, w: Float, h: Float, density: Float, t: Float) {
        val close = out(span(t, 0f, 0.3f))
        val cx = w * spotX
        val cy = h * spotY
        // The lines first meet around a small window, then each eases out to its own edge, not quite together.
        val halfW = w * 0.06f
        val halfH = w * 0.075f
        val breathe = settle(span(t, 0.28f, 0.52f))
        val growW = halfW + w * 0.13f * breathe
        val growH = halfH + w * 0.17f * breathe
        fun edge(from: Float, near: Float, to: Float, late: Float): Float {
            val open = glide(span(t, 0.42f + late, 0.93f + late))
            return mix(mix(from, near, close), to, open)
        }
        val left = edge(-density * 2f, cx - growW, -density * 2f, 0f)
        val right = edge(w + density * 2f, cx + growW, w + density * 2f, 0.02f)
        val top = edge(-density * 2f, cy - growH, -density * 2f, 0.03f)
        val bottom = edge(h + density * 2f, cy + growH, h + density * 2f, 0.05f)

        val away = ease(span(t, 0.1f, 0.9f))
        oldInk.full(canvas, w, h, scale = 1f + 0.05f * away)
        // The old screen steps back a little, so the window reads as the thing to look at.
        canvas.drawColor(argb(0.3f * ease(span(t, 0.05f, 0.4f)), 0))

        val opened = span(t, 0.27f, 0.31f)
        if (opened > 0f) {
            canvas.save()
            // The window grows out of the point where the lines cross.
            val o = out(opened)
            canvas.clipRect(mix(cx, left, o), mix(cy, top, o), mix(cx, right, o), mix(cy, bottom, o))
            val scale = 1f + 0.14f * (1f - glide(span(t, 0.42f, 0.98f)))
            // Blocks that halve in size until the picture is sharp.
            val fine = span(t, 0.3f, 0.56f) * (blocks.size + 0.6f)
            val at = floor(fine).toInt()
            val pic = if (at < blocks.size) blocks[at] else null
            if (pic != null) {
                matrix.setScale(w / pic.width * scale, h / pic.height * scale)
                matrix.postTranslate((w - w * scale) / 2f, (h - h * scale) / 2f)
                fill.isFilterBitmap = false
                fill.alpha = 255
                canvas.drawBitmap(pic, matrix, fill)
                // The next, finer set comes in over it in the second half of each step, so the change never flickers.
                val over = ease((fine - at - 0.45f) / 0.55f)
                if (over > 0f) {
                    val finer = blocks.getOrNull(at + 1)
                    if (finer != null) {
                        matrix.setScale(w / finer.width * scale, h / finer.height * scale)
                        matrix.postTranslate((w - w * scale) / 2f, (h - h * scale) / 2f)
                        fill.alpha = (255 * over).toInt()
                        canvas.drawBitmap(finer, matrix, fill)
                        fill.alpha = 255
                    } else {
                        nextInk.full(canvas, w, h, scale = scale, alpha = over)
                    }
                }
                fill.isFilterBitmap = true
            } else {
                nextInk.full(canvas, w, h, scale = scale)
            }
            canvas.restore()
        }
        val gone = 1f - ease(span(t, 0.86f, 1f))
        line.strokeWidth = density
        line.color = argb(0.62f * min(1f, span(t, 0f, 0.06f)) * gone, 0xFFFFFF)
        canvas.drawLine(left, 0f, left, h, line)
        canvas.drawLine(right, 0f, right, h, line)
        canvas.drawLine(0f, top, w, top, line)
        canvas.drawLine(0f, bottom, w, bottom, line)
        if (opened > 0f) {
            line.strokeWidth = 1.6f * density
            line.color = argb(0.95f * opened * gone, 0xFFFFFF)
            canvas.drawRect(left, top, right, bottom, line)
        }
    }

    // ---- photo cutout ----

    private fun cutout(canvas: Canvas, w: Float, h: Float, t: Float) {
        val enter = ease(span(t, 0.025f, 0.17f))
        val shift = settle(span(t, 0.32f, 0.44f))
        val release = ease(span(t, 0.68f, 0.965f))
        val media = ease(span(t, 0.31f, 0.37f))
        val colour = ease(span(t, 0.51f, 0.57f))
        val unit = min(w, h)
        oldInk.full(canvas, w, h)
        fill.color = argb(enter, IVORY)
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.color = argb(enter, 0xB9C8FF)
        canvas.drawRect(w * (1f - media), 0f, w, h, fill)
        fill.color = argb(enter, 0xFF542E)
        canvas.drawRect(0f, h * (1f - colour), w, h, fill)
        fill.color = -1

        val radius = mix(unit * 0.455f, hypot(w, h), release)
        val cx = mix(w * (0.44f + 0.12f * shift), w * 0.5f, release)
        val cy = mix(h * (0.52f - 0.04f * shift), h * 0.5f, release)
        val turn = (-0.095f + 0.155f * shift) * (1f - release) * enter
        // His shape is wide for a monitor; on a tall screen it stands up instead.
        val sx = mix(1f, 0.86f, enter) * (1f - 0.035f * shift) * (1f - release) + release
        val sy = mix(1f, min(h / unit * 0.62f, 1.5f), enter)
        path.rewind()
        val steps = 216
        for (i in 0 until steps) {
            val a = 2f * PI.toFloat() * i / steps
            val r = radius * (1f + 0.075f * cos(a * 12f))
            val x = cos(a) * r * sx
            val y = sin(a) * r * sy
            val px = cx + cos(turn) * x - sin(turn) * y
            val py = cy + sin(turn) * x + cos(turn) * y
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        val cropX = (-0.025f + 0.045f * shift) * enter * (1f - release) * w
        val cropY = 0.015f * enter * (1f - release) * h
        val newScale = mix(1.11f, 1f, release)
        if (media < 1f && colour < 1f) oldInk.into(canvas, path, w, h, 1f + 0.11f * enter, cropX, cropY, mono = enter, contrast = 1.3f)
        if (media > 0f && colour < 1f) {
            canvas.save()
            canvas.clipRect(w * (1f - media), 0f, w, h)
            nextInk.into(canvas, path, w, h, newScale, cropX, cropY, mono = 1f, contrast = 1.25f)
            canvas.restore()
        }
        if (colour > 0f) {
            canvas.save()
            canvas.clipRect(0f, h * (1f - colour), w, h)
            nextInk.into(canvas, path, w, h, newScale, cropX, cropY)
            canvas.restore()
        }
        val end = ease(span(t, 0.91f, 0.985f))
        if (end > 0f) nextInk.full(canvas, w, h, alpha = end)
    }

    // ---- crop relay ----

    private fun relay(canvas: Canvas, w: Float, h: Float, density: Float, t: Float) {
        val enter = settle(span(t, 0.04f, 0.27f))
        val reframe = settle(span(t, 0.36f, 0.5f))
        val breath = ease(span(t, 0.55f, 0.68f))
        val release = ease(span(t, 0.73f, 0.97f))
        val presence = ease(span(t, 0.04f, 0.23f)) * (1f - release)
        val seam = w * mix(1f, 0.5f, enter) * (1f - release)
        val scale = 1f + presence * (0.075f + 0.09f * reframe - 0.025f * breath)
        val align = 1f - ease(span(t, 0.19f, 0.29f))
        val ox = presence * (0.045f * align - 0.025f * reframe + 0.008f * breath) * w
        val oy = -0.018f * presence * reframe * h
        if (seam > 0.5f) oldInk.full(canvas, w, h, scale, ox, oy)
        canvas.save()
        canvas.clipRect(seam, 0f, w, h)
        nextInk.full(canvas, w, h, scale, -ox, oy)
        canvas.restore()
        line.strokeWidth = density
        line.color = argb(presence * 0.55f, IVORY)
        canvas.drawLine(seam, 0f, seam, h, line)
        if (t > 0.29f && t < 0.73f) {
            val carry = settle(span(t, 0.29f, 0.49f))
            val handoff = ease(span(t, 0.49f, 0.57f))
            val depart = ease(span(t, 0.59f, 0.73f))
            val bw = w * 0.64f
            val bh = h * 0.48f
            val x = mix(-bw, w * 0.18f, carry) + depart * w * 1.15f
            val y = h * 0.26f
            // A soft shadow lifts the strip off the two screens.
            fill.color = argb(0.16f, 0)
            for (i in 1..4) canvas.drawRect(x - i * 2f * density, y - i * density, x + bw + i * 2f * density, y + bh + i * 3f * density, fill)
            fill.color = -1
            val crop = x + bw * 0.5f - w * 0.5f
            canvas.save()
            canvas.clipRect(x, y, x + bw, y + bh)
            if (handoff < 1f) oldInk.full(canvas, w, h, 1.22f, crop, 0.035f * h)
            if (handoff > 0f) {
                canvas.clipRect(x, y, x + bw * handoff, y + bh)
                nextInk.full(canvas, w, h, 1.22f, crop, 0.035f * h)
            }
            canvas.restore()
        }
    }

    // ---- slat turn ----

    private fun slatTurn(canvas: Canvas, w: Float, h: Float, t: Float) {
        if (t <= 0.06f) return oldInk.full(canvas, w, h)
        if (t >= 0.9f) return nextInk.full(canvas, w, h)
        val u = span(t, 0.06f, 0.9f)
        val n = 7
        val width = WORLD * w / h
        val slat = width / n
        val depth = 0.045f
        val split = if (u < 0.32f) 1f - (1f - span(u, 0f, 0.32f)).pow(4) else 1f - quart(span(u, 0.32f, 1f))
        val turn = quart(span(u, 0.13f, 0.95f))
        val lift = sin(PI.toFloat() * u)
        val drift = sin(PI.toFloat() * span(u, 0.1f, 0.98f))
        val whole = rotation(-0.17f * lift, PI.toFloat() * turn, 0.12f * drift)
        val at = floatArrayOf(width * 0.075f * sin(2f * PI.toFloat() * u) * split, 0.13f * lift, 0.18f * lift)
        val cam = Camera(w, h, 0f, 0f, eyeDistance + depth / 2f + 0.37f * split * 1.6f)

        canvas.drawColor(room or OPAQUE)
        // The floor's light: a glow behind the slats, so they stand in a room and not on a flat colour.
        glow(canvas, w / 2f, h * 0.46f, h * 0.55f, argb(0.3f * split, blend(room, 0xFFFFFF, 0.5f)))

        class Slat(val index: Int, val z: Float, val corners: FloatArray)
        val slats = (0 until n).map { i ->
            val home = (i + 0.5f) * slat - width * 0.5f
            val phase = (i - (n - 1) * 0.5f) / (n - 1)
            val spin = quart(span(u, 0.06f + i * 0.014f, 0.84f + i * 0.014f))
            val own = rotation(phase * 0.14f * split, 2f * PI.toFloat() * spin, phase * 0.085f * split)
            val centre = floatArrayOf(home * (1f + 0.3f * split), sin(i * 2.35f) * 0.16f * split, sin(i * 1.89f) * 0.24f * split)
            // Eight corners: x −/+, y −/+, z back/front.
            val c = FloatArray(24)
            for (k in 0 until 8) {
                val p = floatArrayOf((if (k and 1 == 0) -0.5f else 0.5f) * slat, (if (k and 2 == 0) -0.5f else 0.5f) * WORLD, (if (k and 4 == 0) -0.5f else 0.5f) * depth)
                turnBy(own, p)
                for (j in 0..2) p[j] += centre[j]
                turnBy(whole, p)
                for (j in 0..2) c[k * 3 + j] = p[j] + at[j]
            }
            val mid = (c[2] + c[23]) / 2f
            Slat(i, mid, c)
        }.sortedBy { it.z }
        for (s in slats) {
            val c = s.corners
            // Front (z+): the old screen; back: the new one, which reads the right way round once it has turned.
            quad(canvas, cam, c, 6, 7, 5, 4) { light ->
                oldInk.quad(canvas, projected, old.width * s.index / n.toFloat(), old.width * (s.index + 1f) / n, 0.72f + 0.28f * light)
            }
            quad(canvas, cam, c, 3, 2, 0, 1) { light ->
                nextInk.quad(canvas, projected, next.width * (n - 1f - s.index) / n, next.width * (n.toFloat() - s.index) / n, 0.72f + 0.28f * light)
            }
            for (side in SLAT_SIDES) quad(canvas, cam, c, side[0], side[1], side[2], side[3]) { light -> solid(canvas, shade(PAPER_EDGE, 0.55f + 0.45f * light)) }
        }
        // The last hairlines between the slats close under the finished picture.
        val closed = span(u, 0.93f, 1f)
        if (closed > 0f) nextInk.full(canvas, w, h, alpha = closed)
    }

    // ---- sunlit arcade ----

    private fun arcade(canvas: Canvas, w: Float, h: Float, t: Float) {
        val width = WORLD * w / h
        val gap = 5f
        val distance = width + gap
        val p = quart(t)
        val swoop = sin(p * PI.toFloat())
        val cam = Camera(w, h, distance * p, swoop * 0.25f, eyeDistance - swoop * 1.7f, roll = -sin(p * 2f * PI.toFloat()) * 0.035f)
        val dark = 0.2126f * red(room) + 0.7152f * green(room) + 0.0722f * blue(room) < 128f
        val column = blend(room, accent, if (dark) 0.42f else 0.3f)
        val stone = blend(column, 0xFFFFFF, if (dark) 0.22f else 0.45f)

        // The far wall, lighter towards the ground, and the polished floor.
        canvas.drawColor(room or OPAQUE)
        val horizon = cam.y(0f, FLOOR, -40f)
        fill.shader = android.graphics.LinearGradient(0f, 0f, 0f, horizon, shade(room, 0.86f), blend(room, 0xFFFFFF, 0.18f) or OPAQUE, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        val front = cam.z - 1.2f
        floor(canvas, cam, distance, front, w, h)
        // The two pictures, and their reflections in the floor.
        for ((ink, x) in listOf(oldInk to 0f, nextInk to distance)) {
            val l = x - width / 2f
            val r = x + width / 2f
            if (cam.x(r, 0f, 0f) < -w * 0.2f || cam.x(l, 0f, 0f) > w * 1.2f) continue
            val low = -WORLD / 2f
            corners(cam, l, WORLD / 2f, r, WORLD / 2f, r, low, l, low, 0f)
            ink.quad(canvas, projected, 0f, ink.bitmap.width.toFloat(), 1f)
        }
        // The colonnade between them, in front.
        val z = 3f
        val boxes = ArrayList<FloatArray>()
        for (i in 0 until 3) {
            val x = width * 0.5f + 1f + i * 1.5f
            // Slimmer than his: a tall screen is narrow, and his columns would fill it.
            boxes += floatArrayOf(x, 0f, z, 0.4f, 12f, 0.8f, 0f)
            boxes += floatArrayOf(x, -1.75f, z, 0.62f, 0.3f, 1f, 1f)
            boxes += floatArrayOf(x, 1.62f, z, 0.62f, 0.24f, 1f, 1f)
        }
        val cornice = width * 0.5f + 2.5f
        // Farther from the camera first, so the near ones cover them.
        boxes.sortByDescending { abs(it[0] - cam.x) }
        for (b in boxes) box(canvas, cam, b, if (b[6] == 0f) column else stone)
        box(canvas, cam, floatArrayOf(cornice, 3.74f, z, 5f, 4f, 1.3f, 0f), column)
        for (i in 0 until 12) box(canvas, cam, floatArrayOf(cornice + (i - 5.5f) * 0.42f, 1.86f, 3.72f, 0.16f, 0.22f, 0.12f, 1f), stone)
        // Sunlight leaning in as the camera passes.
        if (swoop > 0.02f) {
            path.rewind()
            val sx = cam.x(width * 0.5f + 2.5f, 0f, 0f)
            path.moveTo(sx - w * 0.5f, -h * 0.1f); path.lineTo(sx + w * 0.15f, -h * 0.1f)
            path.lineTo(sx + w * 0.95f, h * 1.1f); path.lineTo(sx - w * 0.05f, h * 1.1f); path.close()
            fill.color = argb(0.1f * swoop, 0xFFF1D0)
            canvas.drawPath(path, fill)
            fill.color = -1
        }
    }

    private fun floor(canvas: Canvas, cam: Camera, distance: Float, front: Float, w: Float, h: Float) {
        corners(cam, -30f, FLOOR, distance + 30f, FLOOR, distance + 30f, FLOOR, -30f, FLOOR, -40f, front)
        path.rewind()
        path.moveTo(projected[0], projected[1])
        for (i in 1..3) path.lineTo(projected[i * 2], projected[i * 2 + 1])
        path.close()
        val top = min(projected[1], projected[3])
        fill.shader = android.graphics.LinearGradient(0f, top, 0f, max(h, top + 1f), blend(room, 0xFFFFFF, 0.22f) or OPAQUE, shade(room, 0.7f), Shader.TileMode.CLAMP)
        canvas.drawPath(path, fill)
        fill.shader = null
        // The pictures shine back out of it, squeezed towards the ground.
        canvas.save()
        canvas.clipPath(path)
        val width = WORLD * w / h
        for ((ink, x) in listOf(oldInk to 0f, nextInk to distance)) {
            val low = 2f * FLOOR + WORLD / 2f
            corners(cam, x - width / 2f, low - WORLD, x + width / 2f, low - WORLD, x + width / 2f, low, x - width / 2f, low, 0f)
            ink.quad(canvas, projected, 0f, ink.bitmap.width.toFloat(), 0.8f, alpha = 0.22f)
        }
        canvas.restore()
    }

    // ---- paper heart ----

    private fun heart(canvas: Canvas, w: Float, h: Float, t: Float) {
        val unit = min(w, h)
        val p = span(t, 0.08f, 0.78f)
        val rise = out(span(t, 0.02f, 0.22f))
        val expand = ease(span(t, 0.47f, 0.94f))
        val radius = mix(unit * mix(0.25f, 0.47f, out(span(t, 0.1f, 0.48f))), hypot(w, h) * 1.5f, expand)
        val cx = w * (0.4f + 0.1f * out(span(t, 0.12f, 0.48f))) + (1f - rise) * w * 0.35f
        val cy = h * (0.5f - 0.045f * sin(p * PI.toFloat())) + (1f - rise) * h * 0.9f
        val turn = (-0.14f + sin(p * 7f) * 0.11f) * (1f - expand)
        val print = ease(span(t, 0.265f, 0.345f))
        val colour = ease(span(t, 0.435f, 0.515f))
        val visible = ease(span(t, 0.03f, 0.16f))

        oldInk.full(canvas, w, h, 1f + 0.09f * p * (1f - expand))
        val wash = (if (t < 0.43f) out(span(t, 0.15f, 0.43f)) else 1f - ease(span(t, 0.43f, 0.94f))) * 0.44f
        canvas.drawColor(argb(wash, 0x1B1824))

        val paper = 1f - print
        fun shape(scale: Float, dx: Float, dy: Float) {
            matrix.setScale(radius * scale, radius * scale)
            matrix.postTranslate(dx, dy)
            matrix.postRotate(Math.toDegrees(turn.toDouble()).toFloat())
            matrix.postTranslate(cx, cy)
            HEART.transform(matrix, path)
        }
        if (visible > 0f) {
            if (paper > 0f) {
                shape(1f, unit * 0.015f, unit * 0.025f)
                fill.color = argb(visible * paper / 3f, 0)
                canvas.drawPath(path, fill)
            }
            shape(1f, 0f, 0f)
            if (print < 1f) {
                fill.color = argb(visible, 0xE94B42)
                canvas.drawPath(path, fill)
            }
            fill.color = -1
            if (print > 0f && colour < 1f) nextInk.into(canvas, path, w, h, 1f, 0f, 0f, mono = 1f, contrast = 1.15f, alpha = visible * print)
            if (colour > 0f) nextInk.into(canvas, path, w, h, 1f, 0f, 0f, alpha = visible * colour)
            if (paper > 0f) {
                line.strokeWidth = unit * 0.006f
                line.color = argb(visible * paper, 0xFFBEB3)
                canvas.drawPath(path, line)
                shape(0.87f, -radius * 0.02f, -radius * 0.02f)
                line.color = argb(visible * paper * 0.22f, 0xFFFFFF)
                canvas.drawPath(path, line)
            }
            if (print > 0f) {
                shape(1f, 0f, 0f)
                line.strokeWidth = unit * 0.012f
                line.color = argb(visible * print, IVORY)
                canvas.drawPath(path, line)
                // A pen line drawn around it.
                shape(1.045f, 0f, 0f)
                val measure = PathMeasure(path, false)
                val drawn = Path()
                measure.getSegment(0f, measure.length * out(span(t, 0.28f, 0.43f)), drawn, true)
                line.strokeWidth = max(2f, unit * 0.0035f)
                line.color = argb(visible * print, 0x20201E)
                canvas.drawPath(drawn, line)
            }
        }
        val end = ease(span(t, 0.94f, 0.985f))
        if (end > 0f) nextInk.full(canvas, w, h, alpha = end)
    }

    // ---- the wall ----

    private val wallInks: List<Picture> by lazy { wall.map { Picture(it) } }

    /** The new screen hangs two along and one up, or its mirror. */
    private val goalX = if (random.nextBoolean()) 2 else -2
    private val goalY = if (random.nextBoolean()) 1 else -1

    private fun wall(canvas: Canvas, w: Float, h: Float, density: Float, t: Float) {
        val travel = quart(t)
        val back = sin(PI.toFloat() * ease(t)).coerceAtLeast(0f)
        val zoom = 1f / (1f + 1.75f * back)
        val gap = 14f * density * back.coerceAtMost(0.35f) / 0.35f
        val corner = 34f * density * back.coerceAtMost(0.35f) / 0.35f
        val cx = goalX * travel
        val cy = goalY * travel
        val stepX = w + gap * 2f
        val stepY = h + gap * 2f
        canvas.drawColor(shade(room, 0.8f))
        canvas.save()
        canvas.translate(w / 2f, h / 2f)
        // Banks into the move, like a camera swung across the wall.
        canvas.rotate(-goalX * 4.5f * sin(2f * PI.toFloat() * ease(t)) * back)
        canvas.scale(zoom, zoom)
        val reachX = 0.5f / zoom + 1f
        val reachY = 0.5f / zoom + 1f
        for (gx in floor(cx - reachX).toInt()..floor(cx + reachX + 1f).toInt()) {
            for (gy in floor(cy - reachY).toInt()..floor(cy + reachY + 1f).toInt()) {
                val px = (gx - cx) * stepX - w / 2f
                val py = (gy - cy) * stepY - h / 2f
                if (abs(gx - cx) > reachX || abs(gy - cy) > reachY) continue
                val ink = when {
                    gx == 0 && gy == 0 -> oldInk
                    gx == goalX && gy == goalY -> nextInk
                    wallInks.isEmpty() -> if ((gx + gy) and 1 == 0) oldInk else nextInk
                    else -> wallInks[Math.floorMod(gx * 7 + gy * 13, wallInks.size)]
                }
                canvas.save()
                canvas.translate(px, py)
                val dim = if (ink === oldInk && gx == 0 && gy == 0 || ink === nextInk && gx == goalX) 1f else 0.86f
                ink.card(canvas, w, h, corner, dim)
                canvas.restore()
            }
        }
        canvas.restore()
    }

    // ---- three dimensions, just enough ----

    /** A camera looking along −z, as skwd-paper's world.glsl: 20° to each side of the middle, up and down. */
    private class Camera(private val w: Float, private val h: Float, val x: Float, val y: Float, val z: Float, roll: Float = 0f) {
        private val c = cos(roll)
        private val s = sin(roll)
        fun x(px: Float, py: Float, pz: Float): Float = w / 2f + (c * (px - x) - s * (py - y)) * eyeDistance / (z - pz) * h / WORLD
        fun y(px: Float, py: Float, pz: Float): Float = h / 2f - (s * (px - x) + c * (py - y)) * eyeDistance / (z - pz) * h / WORLD
    }

    /** Four projected corners, x and y in turn: top left, top right, bottom right, bottom left. */
    private val projected = FloatArray(8)

    private fun corners(cam: Camera, x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, z: Float, nearZ: Float = z) {
        projected[0] = cam.x(x0, y0, z); projected[1] = cam.y(x0, y0, z)
        projected[2] = cam.x(x1, y1, z); projected[3] = cam.y(x1, y1, z)
        projected[4] = cam.x(x2, y2, nearZ); projected[5] = cam.y(x2, y2, nearZ)
        projected[6] = cam.x(x3, y3, nearZ); projected[7] = cam.y(x3, y3, nearZ)
    }

    /** Calls [draw] with how much light the face [a]-[b]-[c]-[d] of [p] catches, when it faces the camera. */
    private inline fun quad(canvas: Canvas, cam: Camera, p: FloatArray, a: Int, b: Int, c: Int, d: Int, draw: (Float) -> Unit) {
        var i = 0
        for (k in intArrayOf(a, b, c, d)) {
            projected[i++] = cam.x(p[k * 3], p[k * 3 + 1], p[k * 3 + 2])
            projected[i++] = cam.y(p[k * 3], p[k * 3 + 1], p[k * 3 + 2])
        }
        // Clockwise on screen: it faces us.
        val area = (projected[2] - projected[0]) * (projected[5] - projected[1]) - (projected[4] - projected[0]) * (projected[3] - projected[1])
        if (area <= 0.5f) return
        val ux = p[b * 3] - p[a * 3]; val uy = p[b * 3 + 1] - p[a * 3 + 1]; val uz = p[b * 3 + 2] - p[a * 3 + 2]
        val vx = p[d * 3] - p[a * 3]; val vy = p[d * 3 + 1] - p[a * 3 + 1]; val vz = p[d * 3 + 2] - p[a * 3 + 2]
        val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
        val length = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        // The light stands up and to the left, in front.
        val light = abs((-0.36f * nx + 0.42f * ny + 0.83f * nz) / length)
        draw(min(1f, light * 1.2f))
    }

    private fun solid(canvas: Canvas, colour: Int) {
        path.rewind()
        path.moveTo(projected[0], projected[1])
        for (i in 1..3) path.lineTo(projected[i * 2], projected[i * 2 + 1])
        path.close()
        fill.color = colour or OPAQUE
        canvas.drawPath(path, fill)
        fill.color = -1
    }

    /** A box: centre x, y, z and its width, height, depth. Its sides, top or bottom, then the front. */
    private fun box(canvas: Canvas, cam: Camera, b: FloatArray, colour: Int) {
        val l = b[0] - b[3] / 2f; val r = b[0] + b[3] / 2f
        val lo = b[1] - b[4] / 2f; val hi = b[1] + b[4] / 2f
        val back = b[2] - b[5] / 2f; val front = b[2] + b[5] / 2f
        if (cam.x < l) { side(canvas, cam, l, lo, hi, back, front, shade(colour, 0.72f)) }
        if (cam.x > r) { side(canvas, cam, r, lo, hi, back, front, shade(colour, 0.5f)) }
        if (cam.y < lo) { flat(canvas, cam, l, r, lo, back, front, shade(colour, 0.42f)) }
        if (cam.y > hi) { flat(canvas, cam, l, r, hi, back, front, blend(colour, 0xFFFFFF, 0.2f)) }
        corners(cam, l, hi, r, hi, r, lo, l, lo, front)
        val x0 = projected[0]
        val x1 = max(projected[2], x0 + 1f)
        // Lit from the left: a round-looking shaft without drawing one.
        fill.shader = android.graphics.LinearGradient(x0, 0f, x1, 0f, blend(colour, 0xFFFFFF, 0.16f) or OPAQUE, shade(colour, 0.84f), Shader.TileMode.CLAMP)
        path.rewind()
        path.moveTo(projected[0], projected[1])
        for (i in 1..3) path.lineTo(projected[i * 2], projected[i * 2 + 1])
        path.close()
        canvas.drawPath(path, fill)
        fill.shader = null
    }

    private fun side(canvas: Canvas, cam: Camera, x: Float, lo: Float, hi: Float, back: Float, front: Float, colour: Int) {
        projected[0] = cam.x(x, hi, back); projected[1] = cam.y(x, hi, back)
        projected[2] = cam.x(x, hi, front); projected[3] = cam.y(x, hi, front)
        projected[4] = cam.x(x, lo, front); projected[5] = cam.y(x, lo, front)
        projected[6] = cam.x(x, lo, back); projected[7] = cam.y(x, lo, back)
        solid(canvas, colour)
    }

    private fun flat(canvas: Canvas, cam: Camera, l: Float, r: Float, y: Float, back: Float, front: Float, colour: Int) {
        corners(cam, l, y, r, y, r, y, l, y, back, front)
        solid(canvas, colour)
    }

    private fun glow(canvas: Canvas, x: Float, y: Float, radius: Float, colour: Int) {
        fill.shader = android.graphics.RadialGradient(x, y, radius, colour, colour and 0xFFFFFF, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, x * 2f, y + radius, fill)
        fill.shader = null
    }

    // ---- pictures ----

    /** A picture that fills the screen, drawn whole, zoomed, inside a shape or as a face in space. */
    private class Picture(val bitmap: Bitmap) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        private val matrix = Matrix()
        private val from = FloatArray(8)
        private val rect = RectF()

        /** skwd-paper's studio_camera: [scale] about the middle, then moved by [ox], [oy] pixels; its edges run on outside it. */
        private fun place(w: Float, h: Float, scale: Float, ox: Float, oy: Float) {
            matrix.setScale(w / bitmap.width * scale, h / bitmap.height * scale)
            matrix.postTranslate(w / 2f - w * scale / 2f + ox, h / 2f - h * scale / 2f + oy)
            shader.setLocalMatrix(matrix)
            paint.shader = shader
        }

        fun full(canvas: Canvas, w: Float, h: Float, scale: Float = 1f, ox: Float = 0f, oy: Float = 0f, alpha: Float = 1f) {
            place(w, h, scale, ox, oy)
            paint.colorFilter = null
            paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
            canvas.drawRect(0f, 0f, w, h, paint)
        }

        fun into(canvas: Canvas, path: Path, w: Float, h: Float, scale: Float, ox: Float, oy: Float, mono: Float = 0f, contrast: Float = 1f, alpha: Float = 1f) {
            place(w, h, scale, ox, oy)
            paint.colorFilter = if (mono > 0f) mono(mono, contrast) else null
            paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
            canvas.drawPath(path, paint)
            paint.colorFilter = null
        }

        /** The picture cropped to a w × h card with round corners, [bright] of its light. */
        fun card(canvas: Canvas, w: Float, h: Float, corner: Float, bright: Float) {
            val s = max(w / bitmap.width, h / bitmap.height)
            matrix.setScale(s, s)
            matrix.postTranslate((w - bitmap.width * s) / 2f, (h - bitmap.height * s) / 2f)
            shader.setLocalMatrix(matrix)
            paint.shader = shader
            paint.alpha = 255
            paint.colorFilter = dimmed(bright)
            rect.set(0f, 0f, w, h)
            if (corner > 0.5f) canvas.drawRoundRect(rect, corner, corner, paint) else canvas.drawRect(rect, paint)
            paint.colorFilter = null
        }

        /** The columns [left]..[right] of the picture on the face with corners [to]. */
        fun quad(canvas: Canvas, to: FloatArray, left: Float, right: Float, bright: Float, alpha: Float = 1f) {
            val b = bitmap.height.toFloat()
            from[0] = left; from[1] = 0f
            from[2] = right; from[3] = 0f
            from[4] = right; from[5] = b
            from[6] = left; from[7] = b
            if (!matrix.setPolyToPoly(from, 0, to, 0, 4)) return
            canvas.save()
            canvas.concat(matrix)
            shader.setLocalMatrix(null)
            paint.shader = shader
            paint.colorFilter = dimmed(bright)
            paint.alpha = (255 * alpha).toInt()
            canvas.drawRect(left, 0f, right, b, paint)
            canvas.restore()
            paint.colorFilter = null
        }

        private fun dimmed(bright: Float) = if (bright >= 0.995f) null else ColorMatrixColorFilter(
            ColorMatrix(floatArrayOf(bright, 0f, 0f, 0f, 0f, 0f, bright, 0f, 0f, 0f, 0f, 0f, bright, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        )

        /** Black and white with more contrast, [amount] of the way there. */
        private fun mono(amount: Float, contrast: Float): ColorMatrixColorFilter {
            val k = amount.coerceIn(0f, 1f)
            val r = 0.2126f * contrast * k
            val g = 0.7152f * contrast * k
            val b = 0.0722f * contrast * k
            val o = (0.5f - 0.5f * contrast) * 255f * k
            val own = 1f - k
            return ColorMatrixColorFilter(ColorMatrix(floatArrayOf(r + own, g, b, 0f, o, r, g + own, b, 0f, o, r, g, b + own, 0f, o, 0f, 0f, 0f, 1f, 0f)))
        }
    }

    companion object {
        /** The styles drawn here. */
        val styles = setOf("inkwell", "guides", "cutout", "slatturn", "relay", "arcade", "heart", "wall")

        private const val OPAQUE = 0xFF shl 24
        private const val IVORY = 0xF1EBDC
        private const val PAPER_EDGE = 0xE9E4D8
        private const val WORLD = 6f
        private const val FLOOR = -3.18f
        private val eyeDistance = WORLD * 0.5f / tan(PI.toFloat() / 9f)
        private val SLAT_SIDES = arrayOf(
            intArrayOf(7, 3, 1, 5), // right
            intArrayOf(2, 6, 4, 0), // left
            intArrayOf(2, 3, 7, 6), // top
            intArrayOf(4, 5, 1, 0), // bottom
        )

        /** His heart, one unit wide to each side: tip, left curve, cleft, right curve. */
        private val HEART = Path().apply {
            moveTo(0f, 0.83f)
            cubicTo(-1.55f, -0.05f, -0.87f, -1.22f, 0f, -0.48f)
            cubicTo(0.87f, -1.22f, 1.55f, -0.05f, 0f, 0.83f)
            close()
        }

        /**
         * Inkwell drop: a drop hits the screen, and the new screen spreads behind the first ring of the wave. His shader,
         * with the wave measured to the farthest corner so it always clears a tall screen, and pixels in place of 0..1.
         */
        internal const val INKWELL = """
            uniform shader before;
            uniform shader after;
            uniform float2 size;
            uniform float2 picture;
            uniform float2 impact;
            uniform float progress;
            uniform float3 crest;
            float ring(float d, float fade) { return sin(d * 70.0) * exp(-abs(d) * fade); }
            half4 main(float2 p) {
                float2 c = p - impact;
                float reach = length(max(impact, size - impact));
                float d = length(c) / reach * 1.25;
                float front = progress * 1.42;
                float calm = 1.0 - progress;
                float x = d - front;
                float ripple = (ring(x, 6.0) + ring(x + 0.08, 8.0) * 0.6 + ring(x + 0.16, 10.0) * 0.4) * calm;
                // The splash itself: the surface dips where the drop went in, and closes again.
                float dip = exp(-d * d * 60.0) * sin(min(progress * 9.0, 3.14159)) * 0.9;
                float2 dir = c / max(length(c), 0.001);
                float2 q = clamp(p + dir * (ripple * 0.034 - dip * 0.05) * size.y, float2(0.0), size - 1.0) * picture / size;
                float reveal = smoothstep(0.045, -0.02, x);
                half4 colour = mix(before.eval(q), after.eval(q), half(reveal));
                float light = exp(-abs(x) * 25.0) * calm;
                // The slope of the wave catches light on one side and loses it on the other, so it looks wet.
                float slope = ripple * dot(dir, float2(-0.5, -0.86));
                colour.rgb += half3(crest * light * 0.42 + slope * 0.16);
                return half4(clamp(colour.rgb, half3(0.0), half3(1.0)), 1.0);
            }
        """

        // His curves (common.glsl, world.glsl).
        private fun span(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

        private fun ease(x: Float): Float {
            val p = x.coerceIn(0f, 1f)
            return if (p < 0.5f) 4f * p * p * p else 1f - (-2f * p + 2f).pow(3) / 2f
        }

        private fun out(x: Float): Float = 1f - (1f - x.coerceIn(0f, 1f)).pow(3)

        private fun settle(x: Float): Float {
            val p = x.coerceIn(0f, 1f)
            return if (p < 0.72f) out(p / 0.72f) * 1.025f else mix(1.025f, 1f, ease((p - 0.72f) / 0.28f))
        }

        private fun quart(x: Float): Float {
            val p = x.coerceIn(0f, 1f)
            return if (p < 0.5f) 8f * p.pow(4) else 1f - (-2f * p + 2f).pow(4) / 2f
        }

        /** Starts softly and takes its time to arrive (the guides' window). */
        private fun glide(x: Float): Float {
            val p = x.coerceIn(0f, 1f)
            return if (p < 0.3f) 0.3f * (p / 0.3f).pow(2.4f) * GLIDE else {
                val from = 0.3f * GLIDE
                from + (1f - from) * (1f - (1f - (p - 0.3f) / 0.7f).pow(2.6f))
            }
        }
        private const val GLIDE = 0.86f

        private fun mix(a: Float, b: Float, k: Float): Float = a + (b - a) * k
        private fun red(c: Int) = (c shr 16) and 0xFF
        private fun green(c: Int) = (c shr 8) and 0xFF
        private fun blue(c: Int) = c and 0xFF
        private fun argb(alpha: Float, rgb: Int): Int = ((255 * alpha.coerceIn(0f, 1f)).toInt() shl 24) or (rgb and 0xFFFFFF)
        private fun blend(a: Int, b: Int, k: Float): Int =
            (mix(red(a).toFloat(), red(b).toFloat(), k).toInt() shl 16) or (mix(green(a).toFloat(), green(b).toFloat(), k).toInt() shl 8) or mix(blue(a).toFloat(), blue(b).toFloat(), k).toInt()

        private fun shade(c: Int, k: Float): Int = blend(0, c, k.coerceIn(0f, 1f)) or OPAQUE

        private fun software(b: Bitmap): Bitmap = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

        private fun average(b: Bitmap): Int {
            val small = Bitmap.createScaledBitmap(software(b), 8, 8, true)
            var r = 0; var g = 0; var bl = 0
            for (y in 0 until 8) for (x in 0 until 8) {
                val c = small.getPixel(x, y)
                r += red(c); g += green(c); bl += blue(c)
            }
            return ((r / 64) shl 16) or ((g / 64) shl 8) or (bl / 64)
        }

        /** Turned about z, then y, then x (world_rotation), as rows. */
        private fun rotation(ax: Float, ay: Float, az: Float): FloatArray {
            val cx = cos(ax); val sx = sin(ax); val cy = cos(ay); val sy = sin(ay); val cz = cos(az); val sz = sin(az)
            return floatArrayOf(
                cy * cz, -cy * sz, sy,
                cx * sz + sx * sy * cz, cx * cz - sx * sy * sz, -sx * cy,
                sx * sz - cx * sy * cz, sx * cz + cx * sy * sz, cx * cy,
            )
        }

        private fun turnBy(m: FloatArray, p: FloatArray) {
            val x = m[0] * p[0] + m[1] * p[1] + m[2] * p[2]
            val y = m[3] * p[0] + m[4] * p[1] + m[5] * p[2]
            val z = m[6] * p[0] + m[7] * p[1] + m[8] * p[2]
            p[0] = x; p[1] = y; p[2] = z
        }
    }

    /** Does the slow parts (blocks, the room's colour) before the first frame. */
    fun prepare() {
        when (style) {
            "guides" -> blocks
            "slatturn", "arcade", "wall" -> room
        }
        if (style == "inkwell") inkwellShader
    }
}
