package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.data.LauncherData
import dev.liquid.launcher.core.data.WallpaperLibraryOps
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * 0.21.0 (D244, D245): the moving pictures of Settings › Transitions and › Magic: small phones wearing the library's own
 * wallpapers, played with the code the home screen plays. Only the picked transition moves; the others hold the moment
 * that shows them best, so a page of twenty-seven costs what one does.
 */

/** Small home screens made of the library's pictures: [plain] without icons, [dressed] with a clock and icons drawn on. */
internal class TilePictures(val plain: List<Bitmap>, val dressed: List<Bitmap>) {
    companion object {
        private const val W = 240
        private const val H = 440
        /** Let go when memory is short: four megabytes that only Settings needs. */
        private var kept = java.lang.ref.SoftReference<Pair<String?, TilePictures>>(null)

        fun ready(current: String?): TilePictures? = kept.get()?.takeIf { it.first == current }?.second

        /** The wallpaper on now, then up to four others (favourites first); gradients where the library has none. */
        suspend fun of(data: LauncherData): TilePictures {
            val library = data.wallpapers.get()
            ready(library.current)?.let { return it }
            val now = library.current?.let { data.wallpapers.find(it) }
            val others = WallpaperLibraryOps.all(library).filter { it.id != library.current }.sortedByDescending { it.favourite }
            val found = (listOfNotNull(now) + others).take(5).mapNotNull { runCatching { data.wallpapers.thumbnail(it)?.asAndroidBitmap() }.getOrNull() }
            return withContext(Dispatchers.Default) {
                make(found).also { kept = java.lang.ref.SoftReference(library.current to it) }
            }
        }

        fun make(found: List<Bitmap>): TilePictures {
            val plain = found.mapTo(ArrayList()) { cropped(it) }
            var i = 0
            while (plain.size < 4) plain += painted(i++)
            return TilePictures(plain, plain.mapIndexed { n, b -> dress(b, n) })
        }

        private fun cropped(from: Bitmap): Bitmap {
            val source = if (from.config == Bitmap.Config.HARDWARE) from.copy(Bitmap.Config.ARGB_8888, false) else from
            val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val scale = max(W / source.width.toFloat(), H / source.height.toFloat())
            val w = W / scale
            val h = H / scale
            val x = (source.width - w) / 2f
            val y = (source.height - h) / 2f
            Canvas(out).drawBitmap(source, Rect(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt()), RectF(0f, 0f, W.toFloat(), H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        }

        private val skies = listOf(
            intArrayOf(0xFF1B2A6B.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF8A80.toInt()),
            intArrayOf(0xFFFFD180.toInt(), 0xFFFF6E6E.toInt(), 0xFF6A1B9A.toInt()),
            intArrayOf(0xFF00695C.toInt(), 0xFF26C6DA.toInt(), 0xFFE0F7FA.toInt()),
            intArrayOf(0xFF263238.toInt(), 0xFF546E7A.toInt(), 0xFFFFCC80.toInt()),
        )

        private fun painted(i: Int): Bitmap {
            val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, W * 0.3f, H.toFloat(), skies[i % skies.size], null, Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0x55FFFFFF
            canvas.drawCircle(W * (0.3f + 0.13f * i), H * 0.34f, W * 0.16f, paint)
            paint.color = 0x33000000
            canvas.drawCircle(W * 0.2f, H * 1.1f, W * 0.8f, paint)
            canvas.drawCircle(W * 0.95f, H * 1.15f, W * 0.7f, paint)
            return out
        }

        /** A clock, some icons and a pill, so a transition shows a home screen changing, not a photo. */
        private fun dress(plain: Bitmap, n: Int): Bitmap {
            val out = plain.copy(Bitmap.Config.ARGB_8888, true)
            drawIcons(Canvas(out), W.toFloat(), H.toFloat(), n)
            return out
        }

        fun drawIcons(canvas: Canvas, w: Float, h: Float, n: Int = 0) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = 0xE6FFFFFF.toInt()
            canvas.drawRoundRect(w * 0.3f, h * 0.12f, w * 0.7f, h * 0.155f, w, w, paint)
            paint.color = 0x99FFFFFF.toInt()
            canvas.drawRoundRect(w * 0.38f, h * 0.175f, w * 0.62f, h * 0.19f, w, w, paint)
            val size = w * 0.14f
            for (row in 0 until 2) for (col in 0 until 4) {
                if ((row * 4 + col + n * 3) % 5 == 4) continue
                val cx = w * (0.17f + 0.22f * col)
                val cy = h * (0.6f + 0.1f * row)
                paint.color = 0xD9FFFFFF.toInt()
                canvas.drawRoundRect(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2, size * 0.32f, size * 0.32f, paint)
            }
            paint.color = 0x59FFFFFF
            canvas.drawRoundRect(w * 0.12f, h * 0.87f, w * 0.88f, h * 0.94f, w, w, paint)
        }
    }
}

@Composable
private fun tilePictures(): TilePictures? {
    val data = LauncherData.get(LocalContext.current)
    val pictures by produceState(TilePictures.ready(data.wallpapers.get().current)) { if (value == null) value = TilePictures.of(data) }
    return pictures
}

/** The moment that shows a style best while it holds still. */
private fun poster(style: String): Float = when (style) {
    "inkwell" -> 0.46f
    "guides" -> 0.6f
    "wall" -> 0.5f
    "slatturn" -> 0.3f
    "arcade" -> 0.38f
    "cutout" -> 0.66f
    "relay" -> 0.45f
    "heart" -> 0.55f
    "sand" -> 0.35f
    "shatter" -> 0.33f
    "glitch" -> 0.3f
    "liquid" -> 0.3f
    "zoom", "depth", "zoomblur" -> 0.35f
    "none" -> 1f
    else -> 0.45f
}

/** One transition between two small home screens: played over and over while [playing], else held at its best moment. */
@Composable
fun TransitionTile(style: String, playing: Boolean, modifier: Modifier = Modifier) {
    val pictures = tilePictures() ?: return Box(modifier)
    TransitionPlayer(pictures, style, playing, modifier)
}

@Composable
internal fun TransitionPlayer(pictures: TilePictures, style: String, playing: Boolean, modifier: Modifier = Modifier) {
    val all = pictures.dressed
    var round by remember(style, playing) { mutableIntStateOf(0) }
    // "Surprise me": another one each round.
    val shown = remember(style, round) { if (style == "random") WallpaperTransitions.styles.filter { it != "none" }.let { if (playing) it.random() else "iris" } else style }
    val old = all[round % all.size]
    val next = all[(round + 1) % all.size]
    val progress = remember(style, playing) { Animatable(if (playing) 0f else poster(style)) }
    // "Surprise me" picks another each round, and each has its own length.
    val current by androidx.compose.runtime.rememberUpdatedState(shown)
    LaunchedEffect(style, playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            progress.snapTo(0f)
            delay(450)
            progress.animateTo(1f, tween((520 * WallpaperTransitions.lengthFactor(current)).toInt().coerceAtLeast(420), easing = WallpaperTransitions.easing(current)))
            delay(850)
            round++
            progress.snapTo(0f)
        }
    }
    val accent = HomeTheme.accent.toArgb()
    if (shown in WallpaperTransitions.scenes) {
        val scene by produceState<((Canvas, Float, Float, Float, Float) -> Unit)?>(null, shown, old, next) {
            value = null
            value = withContext(Dispatchers.Default) { runCatching { tileScene(shown, old, next, accent, all) }.getOrNull() }
        }
        Canvas(modifier.clipToBounds()) {
            drawIntoCanvas {
                val draw = scene
                // Not made yet: the old screen, as it was.
                if (draw == null) it.nativeCanvas.drawBitmap(old, null, RectF(0f, 0f, size.width, size.height), filter)
                else draw(it.nativeCanvas, size.width, size.height, density * size.width / 360.dp.toPx(), progress.value)
            }
        }
        return
    }
    Box(modifier.clipToBounds()) {
        Image(
            next.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                with(WallpaperTransitions) {
                    newWallpaperArriving(progress.value, shown)
                    newScreenArriving(progress.value, shown)
                }
            },
        )
        if (shown != "none" || progress.value <= 0f) {
            Image(
                old.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().graphicsLayer { with(WallpaperTransitions) { oldScreenLeaving(progress.value, shown, null) } },
            )
        }
    }
}

private val filter = Paint(Paint.FILTER_BITMAP_FLAG)

private fun tileScene(style: String, old: Bitmap, next: Bitmap, accent: Int, all: List<Bitmap>): (Canvas, Float, Float, Float, Float) -> Unit {
    if (style == "sand") {
        val sand = SandScene(old, next, "galaxy", old.width.toFloat(), old.height.toFloat())
        return { canvas, w, h, _, p ->
            val at = canvas.save()
            canvas.scale(w / old.width, h / old.height)
            sand.draw(canvas, p)
            canvas.restoreToCount(at)
        }
    }
    val scene = TransitionScene(style, old, next, accent, null, all.filter { it !== old && it !== next }, seed = 7L).also { it.prepare() }
    return { canvas, w, h, density, p -> scene.draw(canvas, w, h, density, p) }
}

/** What an option of the Magic page does: "sun", "tilt", "charge" or "unlock", on a small home screen, over and over. */
@Composable
fun MagicTile(kind: String, option: String, amount: Float, modifier: Modifier = Modifier) {
    val pictures = tilePictures() ?: return Box(modifier)
    // 0..1 over [ms], a rest, and again; still while the option is off.
    val on = option != "off" && (kind != "tilt" || amount > 0f)
    val ms = when (kind) {
        "sun" -> 11_000
        "tilt" -> 5_200
        "charge" -> CHARGE_MS
        else -> 2_400
    }
    val clock = remember(kind, option) { Animatable(0f) }
    var round by remember(kind, option) { mutableIntStateOf(0) }
    LaunchedEffect(kind, option, on) {
        if (!on) {
            clock.snapTo(0f)
            return@LaunchedEffect
        }
        while (true) {
            clock.snapTo(0f)
            clock.animateTo(1f, tween(ms, easing = LinearEasing))
            if (kind == "charge") delay(700)
            round++
        }
    }
    MagicStage(pictures, kind, option, amount, { if (on) clock.value else if (kind == "sun") 0.54f else 0f }, round, modifier)
}

@Composable
internal fun MagicStage(pictures: TilePictures, kind: String, option: String, amount: Float, at: () -> Float, round: Int, modifier: Modifier = Modifier) {
    val wallpaper = remember(pictures) { pictures.plain[0].asImageBitmap() }
    val accent = HomeTheme.accent
    Box(modifier.clipToBounds()) {
        when (kind) {
            "sun" -> Canvas(Modifier.fillMaxSize()) {
                val hour = at() * 24f
                val grade = SunLight.at(hour, 6.2f, 19.2f, if (option == "off") 0f else amount)
                val matrix = ColorMatrix(floatArrayOf(grade.r, 0f, 0f, 0f, 0f, 0f, grade.g, 0f, 0f, 0f, 0f, 0f, grade.b, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
                matrix.timesAssign(ColorMatrix().apply { setToSaturation(grade.saturation) })
                drawImage(wallpaper, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt() + 1, size.height.toInt() + 1), colorFilter = ColorFilter.colorMatrix(matrix))
                drawIntoCanvas { TilePictures.drawIcons(it.nativeCanvas, size.width, size.height) }
                if (option != "off") {
                    // The sun crosses by day, the moon by night, on the same arc.
                    val day = hour in 6.2f..19.2f
                    val along = if (day) (hour - 6.2f) / 13f else ((hour + 24f - 19.2f) % 24f) / 11f
                    val angle = PI.toFloat() * (1f - along)
                    val c = Offset(size.width * (0.5f + 0.42f * cos(angle)), size.height * (0.46f - 0.2f * sin(angle)))
                    val r = size.width * 0.06f
                    if (day) drawCircle(Color(0x55FFE082), r * 1.9f, c)
                    drawCircle(if (day) Color(0xFFFFE082) else Color(0xFFDDE6FF), r, c)
                }
            }
            "tilt" -> {
                // The two layers against each other, and the phone turning with them.
                fun x() = sin(at() * 2f * PI.toFloat())
                fun y() = sin(at() * 4f * PI.toFloat()) * 0.5f
                Box(Modifier.fillMaxSize().graphicsLayer { rotationY = x() * 10f * amount; cameraDistance = 14f }) {
                    Image(
                        wallpaper, contentDescription = null, contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val reach = size.width * 0.07f * amount
                            scaleX = 1f + 0.18f * amount
                            scaleY = 1f + 0.18f * amount
                            translationX = -x() * reach
                            translationY = y() * reach
                        },
                    )
                    Canvas(
                        Modifier.fillMaxSize().graphicsLayer {
                            translationX = x() * size.width * 0.035f * amount
                            translationY = -y() * size.width * 0.035f * amount
                        },
                    ) { drawIntoCanvas { TilePictures.drawIcons(it.nativeCanvas, size.width, size.height) } }
                }
            }
            "charge" -> {
                val painter = remember { ChargePainter() }
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(wallpaper, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt() + 1, size.height.toInt() + 1))
                    drawIntoCanvas {
                        TilePictures.drawIcons(it.nativeCanvas, size.width, size.height)
                        if (option != "off") painter.draw(it.nativeCanvas, size.width, size.height, density * size.width / 360.dp.toPx(), option, at(), 76, accent.toArgb())
                    }
                }
            }
            else -> {
                Image(wallpaper, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                val style = remember(option, round) {
                    if (option == "random") ArrivalMotion.entries.filter { it != ArrivalMotion.OFF && it != ArrivalMotion.FADE }.random() else ArrivalMotion.of(option)
                }
                Box(Modifier.fillMaxSize().padding(8.dp)) {
                    ToyGrid(style, opening = true, { if (option == "off") 10_000f else (at() * 2_400f - 350f).coerceAtLeast(0f) }, Color.White, Color.White, from = Offset(0.5f, 0.5f))
                }
            }
        }
    }
}
