package dev.liquid.launcher.core.data

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

/**
 * 0.19.0 (D236): how icon-pack icons are finished (Settings › Look › Icons › Finish). Rendered once per icon on the
 * apps loading thread, never while drawing, so it costs nothing per frame.
 *
 * - [thickness]: thickens the lines (a dilation: the icon drawn around a small circle), for thin line packs such as
 *   Arcticons; the icon is not scaled.
 * - [tint]: one colour for the whole icon (its shape kept), null to keep the pack's colours.
 * - [edge]: "shadow" (a soft dark drop under it) or "outline" (a thin dark rim round it), else none.
 * - [shape]: the launcher's icon shape ([IconShapes] id) the pack icon is cut to, when [packShape]; "system" uses a
 *   rounded square of [cornerPercent].
 * - [plate]: "shape" (a solid plate of [plateColour] in that shape behind the icon, which then shrinks to sit on it),
 *   "glass" (a pane: a light gradient and a rim, drawn into the icon, no live blur), else none.
 */
data class IconFinish(
    val thickness: Int = 0,
    val tint: Int? = null,
    val edge: String = "none",
    val packShape: Boolean = false,
    val shape: String = "system",
    val cornerPercent: Int = 24,
    val plate: String = "none",
    val plateColour: Int? = null,
) {
    val isPlain: Boolean
        get() = thickness == 0 && tint == null && edge == "none" && !packShape && plate == "none"

    /** A new bitmap of [source] finished as set ([source] itself when there is nothing to do). */
    fun apply(source: Bitmap, density: Float): Bitmap {
        if (isPlain) return source
        val size = source.width
        val src = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        var icon = src
        if (thickness > 0) icon = thicken(icon, thickness * 0.25f * density)
        if (tint != null) icon = tinted(icon, tint)
        val outline = outlinePath(size.toFloat())
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val onPlate = plate == "shape" || plate == "glass"
        if (onPlate) {
            drawPlate(canvas, outline, size.toFloat(), density)
        }
        // On a plate the icon sits inside it, a little smaller, like an adaptive icon's foreground.
        val inset = if (onPlate) size * 0.16f else 0f
        val dst = RectF(inset, inset, size - inset, size - inset)
        if (edge == "shadow") {
            val shadow = icon.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(2.5f * density, BlurMaskFilter.Blur.NORMAL) }, null)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = 0x73000000 }
            val dy = 1.5f * density
            canvas.drawBitmap(shadow, null, RectF(dst.left, dst.top + dy, dst.right, dst.bottom + dy), p)
        } else if (edge == "outline") {
            val ring = thicken(tinted(icon, 0xB3000000.toInt()), 1.2f * density)
            canvas.drawBitmap(ring, null, dst, paint)
        }
        if (packShape && !onPlate) {
            canvas.save()
            canvas.clipPath(outline)
            canvas.drawBitmap(icon, null, dst, paint)
            canvas.restore()
        } else {
            canvas.drawBitmap(icon, null, dst, paint)
        }
        return out
    }

    private fun outlinePath(size: Float): Path =
        (if (shape != "system") IconShapes.path(shape, size) else null) ?: Path().apply {
            val r = size * cornerPercent.coerceIn(0, 50) / 100f
            addRoundRect(RectF(0f, 0f, size, size), r, r, Path.Direction.CW)
        }

    private fun drawPlate(canvas: Canvas, outline: Path, size: Float, density: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (plate == "glass") {
            paint.shader = LinearGradient(0f, 0f, 0f, size, 0x59FFFFFF, 0x1FFFFFFF, Shader.TileMode.CLAMP)
            canvas.drawPath(outline, paint)
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f * density
                shader = LinearGradient(0f, 0f, size, size, 0xCCFFFFFF.toInt(), 0x33FFFFFF, Shader.TileMode.CLAMP)
            }
            canvas.save()
            canvas.clipPath(outline)
            canvas.drawPath(outline, rim)
            canvas.restore()
        } else {
            paint.color = plateColour ?: 0xE62A2B30.toInt()
            canvas.drawPath(outline, paint)
        }
    }

    companion object {
        /** [source] drawn sixteen times around a circle of [radius] pixels: every line [radius] thicker on each side. */
        fun thicken(source: Bitmap, radius: Float): Bitmap {
            if (radius < 0.5f) return source
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val steps = 16
            // Rings from the inside out, so a wide radius stays filled.
            var r = radius
            while (r > 0.25f) {
                for (i in 0 until steps) {
                    val a = 2.0 * Math.PI * i / steps
                    canvas.drawBitmap(source, (r * cos(a)).toFloat(), (r * sin(a)).toFloat(), paint)
                }
                r -= 1f
            }
            canvas.drawBitmap(source, 0f, 0f, paint)
            return out
        }

        /** [source]'s shape in [colour]. */
        fun tinted(source: Bitmap, colour: Int): Bitmap {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(colour, PorterDuff.Mode.SRC_IN) })
            return out
        }
    }
}
