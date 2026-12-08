package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import dev.liquid.launcher.core.data.LauncherData
import dev.liquid.launcher.core.data.WallpaperLibrary
import dev.liquid.launcher.core.designsystem.LiquidCapsule
import dev.liquid.launcher.core.designsystem.LiquidCard
import dev.liquid.launcher.core.designsystem.LocalLiquid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

private class SliceCamera {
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
private fun sampleWallpapers(count: Int): List<ImageBitmap> = List(count) { i ->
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

@Composable
internal fun LabSlices(backdrop: Backdrop, say: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val look = LocalLiquid.current
    val motion = LocalLabMotion.current
    val view = LocalView.current
    val ink = look.ink
    var pictures by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var fromLibrary by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        val library: WallpaperLibrary = LauncherData.get(context).wallpapers
        val items = dev.liquid.launcher.core.data.WallpaperLibraryOps.all(library.state.value).take(30)
        val thumbs = withContext(Dispatchers.IO) { items.mapNotNull { runCatching { library.thumbnail(it) }.getOrNull() } }
        fromLibrary = thumbs.size
        pictures = thumbs + if (thumbs.size < 10) withContext(Dispatchers.Default) { sampleWallpapers(12 - thumbs.size) } else emptyList()
    }
    // skwd's settings, scaled for a portrait phone (the brief's values).
    var heightShare by remember { mutableFloatStateOf(0.55f) }
    var collapsedDp by remember { mutableFloatStateOf(64f) }
    var expandedShare by remember { mutableFloatStateOf(0.7f) }
    var skewDp by remember { mutableFloatStateOf(24f) }
    var spacingDp by remember { mutableFloatStateOf(0f) }
    var showSizes by remember { mutableStateOf(false) }

    val camera = remember { SliceCamera() }
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(pictures.size) { if (pictures.isNotEmpty()) entrance.animateTo(1f, motion.gentle()) }
    // The camera's spring (skwd: k = ω² with ω = 6.64 / 0.25 s; c = 2√k·ζ), stepped every frame until it rests.
    LaunchedEffect(camera.target, camera.dragging, motion.cameraZeta) {
        if (camera.dragging) return@LaunchedEffect
        val omega = 6.64f / 0.25f
        val k = omega * omega
        val c = 2f * sqrt(k) * motion.cameraZeta
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            var dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            // Small steps: the spring is stiff.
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

    Box(modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val n = pictures.size
            val density = androidx.compose.ui.platform.LocalDensity.current
            val sliceH = h * heightShare.coerceIn(0.3f, 0.8f)
            val collapsed = with(density) { collapsedDp.dp.toPx() }
            val expanded = max(w * expandedShare, collapsed + 1f)
            val skew = with(density) { skewDp.dp.toPx() }
            val spacing = with(density) { spacingDp.dp.toPx() }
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
            Canvas(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Wallpaper slices, $n pictures; swipe to slide, tap to focus" }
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
                    .pointerInput(n, perSlice, w) {
                        detectTapGestures { pos ->
                            if (n == 0) return@detectTapGestures
                            // The slice under the finger: the one whose centre is nearest.
                            var best = 0
                            var bestD = Float.MAX_VALUE
                            for (i in 0 until n) {
                                val cx = w / 2f + centerOffset(wrapped(i, camera.x))
                                val dd = abs(cx - pos.x)
                                if (dd < bestD) { bestD = dd; best = i }
                            }
                            val d = wrapped(best, camera.x)
                            if (abs(d) < 0.5f) {
                                say("Phase 4: the apply sheet opens here (Home / Lock / Both, transition, speed)")
                            } else {
                                camera.target = camera.x + d
                                Haptics.tick(view)
                            }
                        }
                    },
            ) {
                if (n == 0) return@Canvas
                val cx = w / 2f
                val cy = h * 0.46f
                val halfView = w / 2f
                val bendPx = if (motion.wobble) wobbleBend(camera.v * perSlice, expanded) else 0f
                val enter = entrance.value
                // Far slices first, the focused one last (skwd's slice_order).
                val order = (0 until n).sortedByDescending { abs(wrapped(it, camera.x)) }
                for (i in order) {
                    val d = wrapped(i, camera.x)
                    if (abs(d) > n / 2f) continue
                    val itemX = cx + centerOffset(d)
                    val focus = (1f - abs(d)).coerceIn(0f, 1f)
                    val sw = collapsed + (expanded - collapsed) * focus
                    // Roll-in from the centre: each slice opens from its middle, the outer ones later.
                    val roll = ((enter * 1.6f - abs(d) * 0.08f)).coerceIn(0f, 1f)
                    val opacity = sliceOpacity(itemX, cx, halfView, le, stride) * roll
                    if (opacity <= 0.01f || itemX + sw < -sw || itemX - sw > w + sw) continue
                    val hw = sw / 2f
                    val hh = sliceH / 2f * roll
                    // The outline: a parallelogram (top leaning right by skew/2, bottom left), its ends bent with speed.
                    val path = Path()
                    val steps = 8
                    val shift = bendPx * hw * 0.5f
                    fun edgeX(side: Float, yn: Float): Float = itemX + side * hw - yn * skew / 2f + shift * yn * yn
                    for (s in 0..steps) {
                        val yn = -1f + 2f * s / steps
                        val px = edgeX(-1f, yn)
                        val py = cy + yn * hh
                        if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    for (s in steps downTo 0) {
                        val yn = -1f + 2f * s / steps
                        path.lineTo(edgeX(1f, yn), cy + yn * hh)
                    }
                    path.close()
                    val current = abs(d) < 0.5f
                    // skwd's shadow under each slice, darker under the focused one.
                    translate(if (current) 4f else 2f, if (current) 10f else 5f) {
                        drawPath(path, Color.Black.copy(alpha = (if (current) 0.5f else 0.3f) * opacity))
                    }
                    clipPath(path) {
                        val img = pictures[i]
                        // Cover-crop to the open slice's box, the picture shifted against the slice's place (±12 %).
                        val boxW = expanded + abs(skew) + abs(shift) * 2f
                        val boxH = sliceH
                        val scale = max(boxW / img.width, boxH / img.height)
                        val srcW = boxW / scale
                        val srcH = boxH / scale
                        val position = ((itemX - cx) / (halfView * 1.2f)).coerceIn(-1f, 1f)
                        val left = ((img.width - srcW) / 2f - position * 0.12f * img.width).coerceIn(0f, max(0f, img.width - srcW))
                        val top = (img.height - srcH) / 2f
                        drawImage(
                            img,
                            srcOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            srcSize = IntSize(srcW.roundToInt().coerceAtLeast(1), srcH.roundToInt().coerceAtLeast(1)),
                            dstOffset = IntOffset((itemX - boxW / 2f).roundToInt(), (cy - boxH / 2f).roundToInt()),
                            dstSize = IntSize(boxW.roundToInt(), boxH.roundToInt()),
                            alpha = opacity,
                        )
                        // skwd dims the slices that are not focused (tint 0.4 · (1 − selection)).
                        drawRect(Color.Black.copy(alpha = 0.4f * (1f - focus) * opacity), Offset(itemX - boxW, cy - boxH), Size(boxW * 2f, boxH * 2f))
                    }
                    // The border: dark on the others, the accent on the focused one (skwd: primary, 1 + 2·selection px).
                    val border = androidx.compose.ui.graphics.lerp(Color.Black.copy(alpha = 0.6f), look.accent, focus)
                    drawPath(path, border.copy(alpha = border.alpha * opacity), style = Stroke(width = (1f + 2f * focus) * 1.dp.toPx()))
                }
            }
            val shownIndex = if (n == 0) 0 else ((camera.x.roundToInt() % n) + n) % n
            Text(
                if (n == 0) "Loading pictures…" else "${shownIndex + 1} / $n · $fromLibrary from your library" + if (fromLibrary < 10) " + samples" else "",
                style = labText(ink, 12),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showSizes) {
                LiquidCard(backdrop, Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        SizeSlider("Slice height", "${(heightShare * 100).roundToInt()} % of the screen", heightShare, 0.3f..0.8f) { heightShare = it }
                        SizeSlider("Collapsed width", "${collapsedDp.roundToInt()} dp", collapsedDp, 32f..140f) { collapsedDp = it }
                        SizeSlider("Open width", "${(expandedShare * 100).roundToInt()} % of the screen", expandedShare, 0.4f..0.95f) { expandedShare = it }
                        SizeSlider("Skew", "${skewDp.roundToInt()} dp", skewDp, 0f..60f) { skewDp = it }
                        SizeSlider("Spacing", "${spacingDp.roundToInt()} dp", spacingDp, 0f..24f) { spacingDp = it }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidCapsule(backdrop, onClick = { showSizes = !showSizes }, label = if (showSizes) "Hide the sizes" else "Show the sizes") {
                    Text(if (showSizes) "Hide sizes" else "Sizes", style = labText(ink, 14))
                }
                LiquidCapsule(backdrop, onClick = {
                    heightShare = 0.55f; collapsedDp = 64f; expandedShare = 0.7f; skewDp = 24f; spacingDp = 0f
                }, label = "Reset the sizes") {
                    Text("Reset", style = labText(ink, 14))
                }
            }
        }
    }
}

@Composable
private fun SizeSlider(title: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val look = LocalLiquid.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = labText(look.ink, 13, FontWeight.SemiBold), modifier = Modifier.weight(1f))
            Text(value, style = labText(look.ink, 12))
        }
        Slider(
            value = current, onValueChange = onChange, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = look.accent, activeTrackColor = look.accent, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
            modifier = Modifier.semantics { contentDescription = "$title, $value" },
        )
    }
}
