package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt


/*
 * The Slices strip (0.18.0, Phase 1c preview of Phase 4, D223): a port of skwd-wall's "Slices" view (liixini/skwd-wall,
 * MIT, Copyright (c) 2025-2026 liixini; see THIRD_PARTY.md) to Compose, for a portrait phone:
 *
 * - tall parallelogram slices; the focused one opens wide (skwd: view_slices.rs, rebuild_slices);
 * - the camera follows with a damped spring, k = ω², ω = 6.64 / 0.25 s, c = 2·√k·ζ, ζ = 0.45 with Wobble on and 1.0
 *   off (skwd: animation.rs Spring::for_duration_ms and set_zeta, view_slices.rs camera.set_zeta);
 * - slices bend with the strip's speed: bend = clamp(v / (expandedW · 2.2), −1.35, 1.35) (layout.rs wobble_bend), the
 *   top and bottom of each slice shifted by bend · halfWidth · 0.5 · y², as item.wgsl deforms them;
 * - they fade towards the edges (layout.rs slice_opacity), their picture shifts against their place (parallax), and
 *   they roll in from the centre;
 * - the strip wraps around for ever.
 *
 * Here the camera works in slice units (a float index), so the open width blends smoothly between neighbours as it
 * moves: the distance between two centres is the average of their layout widths (layout_width = width − |skew|).
 */

/** The strip's sizes (skwd's settings, scaled for a portrait phone; the brief's values by default). */
internal data class SliceSizes(
    val heightShare: Float = 0.55f,
    val collapsedDp: Float = 64f,
    val expandedShare: Float = 0.7f,
    val skewDp: Float = 24f,
    val spacingDp: Float = 0f,
    /** 0.19.0 (D233): the strip moved across (dp) and its middle's height (share of the screen from the top). */
    val offsetXDp: Float = 0f,
    val centreY: Float = 0.46f,
    /** 0.19.0: the outer slices lower (positive, dp at one slice from the middle, growing with the square) or higher. */
    val curveDp: Float = 0f,
    /** 0.19.0: how much the slices bend with the speed (1: skwd-wall's; 0: straight). */
    val wobble: Float = 1f,
)

/** 0.19.0 (D233): the Slices picker's sizes from Settings › Wallpaper › Slices picker (and its gear panel). */
internal fun dev.liquid.launcher.core.settings.SettingsStore.sliceSizes(): SliceSizes {
    val s = dev.liquid.launcher.core.settings.LauncherSettings
    return SliceSizes(
        heightShare = get(s.SlicesHeight) / 100f,
        collapsedDp = get(s.SlicesCollapsed).toFloat(),
        expandedShare = get(s.SlicesOpen) / 100f,
        skewDp = get(s.SlicesSkew).toFloat(),
        spacingDp = get(s.SlicesSpacing).toFloat(),
        offsetXDp = get(s.SlicesX).toFloat(),
        centreY = get(s.SlicesY) / 100f,
        curveDp = get(s.SlicesCurve).toFloat(),
        wobble = get(s.SlicesWobble) / 100f,
    )
}

/** The camera's damping for [wobble] (1: skwd-wall's 0.45; 0: 1, no bounce; more than 1: bouncier). */
internal fun sliceZeta(wobble: Float): Float = (1f - 0.55f * wobble).coerceIn(0.2f, 1f)

internal class SliceCamera {
    /** The camera, as a slice index (not wrapped). */
    var x by mutableFloatStateOf(0f)

    /** Its speed, slices per second. */
    var v by mutableFloatStateOf(0f)
    var target by mutableFloatStateOf(0f)
    var dragging by mutableStateOf(false)
}

/** skwd-wall's slice_opacity: full near the centre, fading to 0 at 1.2 × half the strip. */
private fun sliceOpacity(itemX: Float, centerX: Float, halfView: Float, expandedLayoutW: Float, stride: Float): Float {
    if (halfView <= 0f) return 1f
    val fullZone = min(0.6f, (expandedLayoutW / 2f + 2f * stride) / halfView)
    val dist = abs(itemX - centerX) / halfView
    return if (dist <= fullZone) 1f else max(0f, 1f - (dist - fullZone) / (1.2f - fullZone))
}

/** skwd-wall's wobble_bend. */
private fun wobbleBend(velocity: Float, scale: Float): Float = (velocity / max(scale * 2.2f, 1f)).coerceIn(-1.35f, 1.35f)

/** A few made-up wallpapers when the library has fewer than ten: soft two-colour gradients. */
internal fun sampleWallpapers(count: Int): List<ImageBitmap> = List(count) { i ->
    val w = 270
    val h = 480
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val hue = (i * 47f) % 360f
    val a = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.85f))
    val b = android.graphics.Color.HSVToColor(floatArrayOf((hue + 70f) % 360f, 0.7f, 0.35f))
    val paint = android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(0f, 0f, w * 0.6f, h.toFloat(), a, b, android.graphics.Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = null
    paint.color = android.graphics.Color.argb(70, 255, 255, 255)
    canvas.drawCircle(w * (0.3f + 0.4f * ((i * 13) % 7) / 7f), h * 0.35f, w * 0.28f, paint)
    bitmap.asImageBitmap()
}

/**
 * The strip itself: [count] slices, [picture] of each (null: not loaded yet, drawn as dark glass), the camera's spring,
 * drag, fling and tap. [onFocusTap] gets the slice that was tapped while centred; a tap on another one brings it to the
 * centre. [cameraZeta]: 0.45 with Wobble on, 1 off.
 */
@Composable
internal fun SliceStrip(
    count: Int,
    picture: (Int) -> ImageBitmap?,
    camera: SliceCamera,
    sizes: SliceSizes,
    accent: Color,
    wobble: Boolean,
    cameraZeta: Float,
    entrance: () -> Float,
    description: String,
    onFocusTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** 0.19.0 (D233): a long press on a slice (the Slices picker: place that picture). */
    onLongPress: ((Int) -> Unit)? = null,
) {
    val view = LocalView.current
    // The camera's spring (skwd: k = ω² with ω = 6.64 / 0.25 s; c = 2√k·ζ), stepped every frame until it rests.
    LaunchedEffect(camera.target, camera.dragging, cameraZeta) {
        if (camera.dragging) return@LaunchedEffect
        val omega = 6.64f / 0.25f
        val k = omega * omega
        val c = 2f * sqrt(k) * cameraZeta
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            var dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            while (dt > 0f) {
                val h = min(dt, 1f / 240f)
                val a = -k * (camera.x - camera.target) - c * camera.v
                camera.v += a * h
                camera.x += camera.v * h
                dt -= h
            }
            if (abs(camera.x - camera.target) < 0.0005f && abs(camera.v) < 0.01f) {
                camera.x = camera.target
                camera.v = 0f
                break
            }
        }
    }
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val n = count
        val density = androidx.compose.ui.platform.LocalDensity.current
        val sliceH = h * sizes.heightShare.coerceIn(0.3f, 0.8f)
        val collapsed = with(density) { sizes.collapsedDp.dp.toPx() }
        val expanded = max(w * sizes.expandedShare, collapsed + 1f)
        val skew = with(density) { sizes.skewDp.dp.toPx() }
        val spacing = with(density) { sizes.spacingDp.dp.toPx() }
        val offsetX = with(density) { sizes.offsetXDp.dp.toPx() }
        val curve = with(density) { sizes.curveDp.dp.toPx() }
        val lc = max(collapsed - abs(skew), 1f)
        val le = max(expanded - abs(skew), 1f)
        val stride = lc + spacing
        // Pixels the strip moves for one slice of camera travel, at the centre.
        val perSlice = (le + lc) / 2f + spacing
        fun centerOffset(d: Float): Float = d * (lc + spacing) + (le - lc) * d.coerceIn(-1f, 1f) / 2f
        fun wrapped(i: Int, x: Float): Float {
            if (n == 0) return 0f
            val d = i - x
            return d - n * (d / n).roundToInt()
        }
        val mesh = remember { SliceMesh() }
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(n, perSlice) {
                    val tracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            tracker.resetTracking()
                            camera.dragging = true
                        },
                        onDragEnd = {
                            val vx = tracker.calculateVelocity().x
                            val vSlices = -vx / perSlice
                            camera.v = vSlices
                            // Snap to the slice the fling would carry the strip to (a short projection).
                            camera.target = (camera.x + vSlices * 0.16f).roundToInt().toFloat()
                            camera.dragging = false
                            Haptics.tick(view)
                        },
                        onDragCancel = {
                            camera.target = camera.x.roundToInt().toFloat()
                            camera.dragging = false
                        },
                    ) { change, amount ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        val vx = tracker.calculateVelocity().x
                        camera.v = -vx / perSlice
                        camera.x -= amount / perSlice
                    }
                }
                .pointerInput(n, perSlice, w, offsetX, onLongPress != null) {
                    fun nearest(x: Float): Int {
                        var best = 0
                        var bestD = Float.MAX_VALUE
                        for (i in 0 until n) {
                            val cx = w / 2f + offsetX + centerOffset(wrapped(i, camera.x))
                            val dd = abs(cx - x)
                            if (dd < bestD) { bestD = dd; best = i }
                        }
                        return best
                    }
                    detectTapGestures(
                        onLongPress = if (onLongPress == null) null else { pos ->
                            if (n > 0) {
                                Haptics.tick(view)
                                onLongPress(nearest(pos.x))
                            }
                        },
                    ) { pos ->
                        if (n == 0) return@detectTapGestures
                        val best = nearest(pos.x)
                        val d = wrapped(best, camera.x)
                        if (abs(d) < 0.5f) {
                            onFocusTap(best)
                        } else {
                            camera.target = camera.x + d
                            Haptics.tick(view)
                        }
                    }
                },
        ) {
            if (n == 0) return@Canvas
            val canvas = drawContext.canvas.nativeCanvas
            val cx = w / 2f + offsetX
            val cy0 = h * sizes.centreY.coerceIn(0.1f, 0.9f)
            val halfView = w / 2f
            val bendPx = if (wobble) wobbleBend(camera.v * perSlice, expanded) * sizes.wobble else 0f
            val enter = entrance()
            // Far slices first, the focused one last (skwd's slice_order); only those near enough to be seen.
            val reach = (w / stride / 2f + 3f).coerceAtMost(n / 2f)
            val near = ArrayList<Int>()
            for (i in 0 until n) if (abs(wrapped(i, camera.x)) <= reach) near.add(i)
            near.sortByDescending { abs(wrapped(it, camera.x)) }
            for (i in near) {
                val d = wrapped(i, camera.x)
                val itemX = cx + centerOffset(d)
                // 0.19.0 (D233): the curve: each slice lower (or higher) with the square of its distance from the middle.
                val cy = cy0 + curve * d * d
                val focus = (1f - abs(d)).coerceIn(0f, 1f)
                val sw = collapsed + (expanded - collapsed) * focus
                // Roll-in from the centre: each slice opens from its middle, the outer ones later.
                val roll = ((enter * 1.6f - abs(d) * 0.08f)).coerceIn(0f, 1f)
                val opacity = sliceOpacity(itemX, cx, halfView, le, stride) * roll
                if (opacity <= 0.01f || itemX + sw < -sw || itemX - sw > w + sw) continue
                val hw = sw / 2f
                val hh = sliceH / 2f * roll
                val shift = bendPx * hw * 0.5f
                // The outline: a parallelogram (top leaning right by skew/2, bottom left), its ends bent with speed.
                val shape = SliceShape(itemX, cy, hw, hh, skew, shift)
                val current = abs(d) < 0.5f
                // skwd's shadow under each slice, darker under the focused one, soft at its edge.
                mesh.shadow(canvas, shape, if (current) 4f else 2f, if (current) 12f else 6f, (if (current) 14 else 8).dp.toPx(), (if (current) 0.5f else 0.32f) * opacity)
                val boxW = expanded + abs(skew) + abs(shift) * 2f
                val img = picture(i)
                // skwd dims the slices that are not focused (tint 0.4 · (1 − selection)).
                val light = 1f - 0.4f * (1f - focus)
                if (img == null || img.width <= 0 || img.height <= 0) {
                    mesh.plain(canvas, shape, 0xFF1B1E24.toInt(), light, opacity)
                } else {
                    // Cover-crop to the open slice's box, the picture shifted against the slice's place (±12 %).
                    val scale = max(boxW / img.width, sliceH / img.height)
                    val position = ((itemX - cx) / (halfView * 1.2f)).coerceIn(-1f, 1f)
                    val srcW = (boxW / scale).coerceAtMost(img.width.toFloat())
                    val srcH = (sliceH / scale).coerceAtMost(img.height.toFloat())
                    val left = ((img.width - srcW) / 2f - position * 0.12f * img.width).coerceIn(0f, max(0f, img.width - srcW))
                    val top = ((img.height - srcH) / 2f).coerceAtLeast(0f)
                    // Where the picture's pixel (left, top) lands: the corner of the box around the slice.
                    mesh.picture(canvas, shape, img, itemX - boxW / 2f, cy - sliceH / 2f, left, top, 1f / scale, light, opacity)
                }
                // The border: dark on the others, the accent on the focused one (skwd: primary, 1 + 2·selection px).
                val border = androidx.compose.ui.graphics.lerp(Color.Black.copy(alpha = 0.6f), accent, focus)
                mesh.border(canvas, shape, (1f + 2f * focus) * 1.dp.toPx(), border.copy(alpha = border.alpha * opacity).toArgb())
            }
        }
    }
}

/** The index of the slice in the centre, wrapped into 0 until [n]. */
internal fun SliceCamera.centred(n: Int): Int = if (n == 0) 0 else ((x.roundToInt() % n) + n) % n

/** The outline of one slice: [x], [y] its middle, [hw] and [hh] half its size, leaning by [skew], bent by [shift]. */
internal class SliceShape(val x: Float, val y: Float, val hw: Float, val hh: Float, val skew: Float, val shift: Float) {
    /** The edge at [yn] (−1 top … 1 bottom), on the left ([side] −1) or the right (1). */
    fun edge(side: Float, yn: Float): Float = x + side * hw - yn * skew / 2f + shift * yn * yn
}

/**
 * 0.21.0 (D243): slices as small textured meshes. Each was a picture clipped to a bent path, then dimmed, shaded and
 * outlined: twelve soft clips a frame, which the phone's GPU works out as masks (12 to 23 ms a frame, and 13 to 19 ms
 * to send them). A mesh is a few dozen corners and one read of the picture; its outermost corners fade to nothing, which is
 * the smooth edge.
 */
internal class SliceMesh {
    private val rows = 9
    private val xy = FloatArray(rows * 4 * 2 + 64)
    private val uv = FloatArray(xy.size)
    private val argb = IntArray(xy.size / 2)
    private val index = ShortArray((rows - 1) * 3 * 6).also { out ->
        var k = 0
        for (r in 0 until rows - 1) for (c in 0..2) {
            val a = (r * 4 + c).toShort()
            val b = (r * 4 + c + 1).toShort()
            val d = ((r + 1) * 4 + c).toShort()
            val e = ((r + 1) * 4 + c + 1).toShort()
            out[k++] = a; out[k++] = b; out[k++] = d; out[k++] = b; out[k++] = e; out[k++] = d
        }
    }
    // White: a mesh without a picture is its corners' colours times this.
    private val flat = android.graphics.Paint().apply { color = -1 }
    private val paints = java.util.WeakHashMap<ImageBitmap, android.graphics.Paint>()

    private fun paintOf(image: ImageBitmap) = paints.getOrPut(image) {
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            shader = android.graphics.BitmapShader(image.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        }
    }

    /** Four corners a row: just outside (clear), the edge, the other edge, just outside. */
    private fun lay(s: SliceShape, dx: Float, dy: Float, grow: Float, soft: Float, inner: Int, capped: Boolean) {
        for (r in 0 until rows) {
            val yn = -1f + 2f * r / (rows - 1)
            val y = s.y + dy + yn * (s.hh + grow)
            val left = s.edge(-1f, yn) + dx - grow
            val right = s.edge(1f, yn) + dx + grow
            val at = r * 8
            xy[at] = left - soft; xy[at + 1] = y
            xy[at + 2] = left; xy[at + 3] = y
            xy[at + 4] = right; xy[at + 5] = y
            xy[at + 6] = right + soft; xy[at + 7] = y
            // A soft shadow is clear along its top and bottom too.
            val solid = if (capped && (r == 0 || r == rows - 1)) 0 else inner
            argb[r * 4] = 0; argb[r * 4 + 1] = solid; argb[r * 4 + 2] = solid; argb[r * 4 + 3] = 0
        }
    }

    private fun draw(canvas: android.graphics.Canvas, paint: android.graphics.Paint, textured: Boolean) = canvas.drawVertices(
        android.graphics.Canvas.VertexMode.TRIANGLES, rows * 8, xy, 0, if (textured) uv else null, 0, argb, 0, index, 0, index.size, paint,
    )

    fun shadow(canvas: android.graphics.Canvas, s: SliceShape, dx: Float, dy: Float, soft: Float, alpha: Float) {
        lay(s, dx, dy, soft * 0.4f, soft, tone(0f, alpha), capped = true)
        draw(canvas, flat, textured = false)
    }

    fun plain(canvas: android.graphics.Canvas, s: SliceShape, colour: Int, light: Float, alpha: Float) {
        val c = ((255 * alpha).toInt() shl 24) or (((colour shr 16 and 0xFF) * light).toInt() shl 16) or (((colour shr 8 and 0xFF) * light).toInt() shl 8) or ((colour and 0xFF) * light).toInt()
        lay(s, 0f, 0f, 0f, 1.2f, c, capped = false)
        draw(canvas, flat, textured = false)
    }

    fun picture(canvas: android.graphics.Canvas, s: SliceShape, image: ImageBitmap, boxX: Float, boxY: Float, left: Float, top: Float, perPixel: Float, light: Float, alpha: Float) {
        lay(s, 0f, 0f, 0f, 1.2f, tone(light, alpha), capped = false)
        for (i in 0 until rows * 4) {
            uv[i * 2] = left + (xy[i * 2] - boxX) * perPixel
            uv[i * 2 + 1] = top + (xy[i * 2 + 1] - boxY) * perPixel
        }
        draw(canvas, paintOf(image), textured = true)
    }

    private val lineIndex = ShortArray((rows - 1) * 6)
    private val edge = FloatArray(rows * 2 * 2)
    private val ink = IntArray(rows * 2)

    fun border(canvas: android.graphics.Canvas, s: SliceShape, width: Float, colour: Int) {
        if (lineIndex[1].toInt() == 0) {
            var k = 0
            for (r in 0 until rows - 1) {
                val a = r * 2
                for (v in intArrayOf(a, a + 1, a + 2, a + 1, a + 3, a + 2)) lineIndex[k++] = v.toShort()
            }
        }
        ink.fill(colour)
        val half = width / 2f
        for (side in floatArrayOf(-1f, 1f)) {
            for (r in 0 until rows) {
                val yn = -1f + 2f * r / (rows - 1)
                val x = s.edge(side, yn)
                val y = s.y + yn * (s.hh + half)
                edge[r * 4] = x - half; edge[r * 4 + 1] = y
                edge[r * 4 + 2] = x + half; edge[r * 4 + 3] = y
            }
            canvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, rows * 4, edge, 0, null, 0, ink, 0, lineIndex, 0, lineIndex.size, flat)
        }
        flat.color = colour
        for (yn in floatArrayOf(-1f, 1f)) {
            val y = s.y + yn * s.hh
            canvas.drawRect(s.edge(-1f, yn), y - half, s.edge(1f, yn), y + half, flat)
        }
        flat.color = -1
    }

    private fun tone(light: Float, alpha: Float): Int {
        val v = (255 * light.coerceIn(0f, 1f)).toInt()
        return ((255 * alpha.coerceIn(0f, 1f)).toInt() shl 24) or (v shl 16) or (v shl 8) or v
    }
}
