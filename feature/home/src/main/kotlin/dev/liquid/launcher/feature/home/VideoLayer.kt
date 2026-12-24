package dev.liquid.launcher.feature.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.AnimatedImageDrawable
import android.os.BatteryManager
import android.os.PowerManager
import android.view.TextureView
import android.widget.ImageView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.data.VideoRules
import dev.liquid.launcher.core.data.VideoSpec
import dev.liquid.launcher.core.data.WallpaperItem
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.derive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 0.16.0 (D207): a video (or animated) wallpaper playing on the home screen, over its poster (the still picture the rest
 * of the launcher uses, which shows until the first frame and whenever it rests). It plays only while the home screen is
 * in front, the screen is on, nothing covers it and the battery rules allow ([VideoRules.pauseReason]); with the screen
 * off it rests where the next unlock starts. [canvasWidth] is the wallpaper's width (wider than the screen with
 * parallax) and [offset] where the pages are (0..1), as for the picture. [onStill] gets a frame every few seconds while
 * it plays, for the glass when it does not bend the video ([VideoRules.glassBendsVideo]); [measure] says the glass bends
 * it now and its cost has not been measured yet.
 */
@Composable
internal fun VideoWallpaperLayer(
    item: WallpaperItem,
    controller: HomeController,
    canvasWidth: Float,
    canvasHeight: Float,
    offset: () -> Float,
    saturation: Float,
    stillEverySeconds: Int,
    onStill: ((ImageBitmap) -> Unit)?,
    measure: String?,
) {
    val spec = item.video ?: return
    val context = LocalContext.current
    val data = controller.data
    val file = remember(item.id, spec.file) { data.wallpapers.videoFileOf(item)?.takeIf { it.exists() } } ?: return
    val battery by data.settings.derive {
        VideoRules.Battery(get(LauncherSettings.VideoPauseSaver), get(LauncherSettings.VideoPauseBelow), get(LauncherSettings.VideoOnlyCharging))
    }

    // What the phone is doing, as far as playing goes.
    // In front: the launcher's window has the focus (as for the moving wallpaper): not behind an app, the shade or recents.
    val inFront = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    var screenOn by remember { mutableStateOf(context.getSystemService(PowerManager::class.java)?.isInteractive != false) }
    var saver by remember { mutableStateOf(context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) }
    var level by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    var playedMs by remember { mutableLongStateOf(0L) }
    var playedThrough by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> screenOn = false
                    Intent.ACTION_SCREEN_ON -> {
                        screenOn = true
                        // A new unlock: "once per unlock" and "for a few seconds" start again.
                        playedMs = 0L
                        playedThrough = false
                    }
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> saver = c.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                        level = if (raw < 0) -1 else raw * 100 / scale
                        charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        // The battery broadcast is sticky: the state comes at once.
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)?.let { receiver.onReceive(context, it) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    val covered = controller.drawer.value > 0.98f || controller.searchAmount > 0.98f
    val reason = VideoRules.pauseReason(
        spec,
        VideoRules.Situation(inFront, screenOn, covered, saver, level, charging, playedMs, playedThrough),
        battery,
    )
    LaunchedEffect(reason) {
        DebugLog.event("Wallpaper", if (reason.isEmpty()) "video wallpaper: playing" else "video wallpaper: resting ($reason)")
    }
    val playing = reason.isEmpty()

    if (spec.kind == "animated") {
        AnimatedWallpaper(file, spec, playing, canvasWidth, canvasHeight, controller.screenWidth, offset)
        return
    }

    // 0.17.0 (D218): the player lives on its own thread (one for the home screen, used again from video to video); every
    // call below is posted there, so stopping it or letting go of its surface never holds the screen.
    val host = controller.videoHost()
    var videoSize by remember { mutableStateOf(VideoSize.UNKNOWN) }
    var firstFrame by remember(file) { mutableStateOf(false) }
    // A cross-fade where the loop starts again: the last frame, laid over the first ones and fading away.
    var loopFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    val loopFade = remember { Animatable(0f) }
    var restarted by remember { mutableIntStateOf(0) }
    var textureView by remember { mutableStateOf<TextureView?>(null) }
    // 0.17.0 (D218): a still of the frame on screen, drawn over the video while the screen's picture is taken for a
    // transition (the picture cannot see into a TextureView), so the transition starts from the frame you saw.
    var frozen by remember { mutableStateOf<ImageBitmap?>(null) }
    // Where the player is, mirrored from its thread (for the cross-fade before the loop starts again).
    val position = remember { longArrayOf(0L, 0L) }
    // Boomerang steps back frame by frame; when the phone cannot keep up, it becomes a loop with a cross-fade.
    var boomerangFailed by remember(item.id) { mutableStateOf(false) }
    val loop = if (spec.loop == "boomerang" && boomerangFailed) "loop" else spec.loop
    DisposableEffect(host, file) {
        val listener = object : Player.Listener {
            // Called on the player's thread: what the screen shows goes to the main thread.
            override fun onVideoSizeChanged(size: VideoSize) {
                host.main.post { videoSize = size }
            }

            override fun onRenderedFirstFrame() {
                host.main.post {
                    if (!firstFrame) DebugLog.event("Wallpaper", "video wallpaper: first frame drawn")
                    firstFrame = true
                }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) host.main.post { restarted++ }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) host.main.post { playedThrough = true }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                DebugLog.error("Wallpaper", "video wallpaper cannot play: ${error.errorCodeName} ${error.message}")
            }
        }
        host.post { it.addListener(listener) }
        onDispose {
            host.post { it.removeListener(listener) }
            // A still picture took over, or the wallpaper screen opened over it: the decoder goes, off the main thread.
            host.stop("the video left the screen")
        }
    }
    val (clipStart, clipEnd) = remember(spec) { VideoRules.clip(spec) }
    LaunchedEffect(host, file, clipStart, clipEnd, loop) {
        val media = MediaItem.Builder()
            .setUri(android.net.Uri.fromFile(file))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clipStart)
                    .apply { if (clipEnd > clipStart) setEndPositionMs(clipEnd) }
                    .build(),
            )
            .build()
        val repeat = if (loop == "loop") Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        host.post { p ->
            p.setMediaItem(media)
            p.repeatMode = repeat
            p.prepare()
        }
    }
    LaunchedEffect(host, file, spec.speed) {
        val speed = spec.speed.coerceIn(0.25f, 2f)
        host.post { it.playbackParameters = PlaybackParameters(speed) }
    }
    LaunchedEffect(host, file, playing, loop) {
        val rewind = !screenOn && spec.plays == "unlock"
        host.post { p ->
            if (loop != "boomerang") p.playWhenReady = playing
            // The screen off: back to the start for "once per unlock", ready before the screen shows (D195: nothing late).
            if (rewind) p.seekTo(0)
        }
    }
    // While it plays: the time played (for "for a few seconds"), and the last frame just before the loop starts again.
    LaunchedEffect(playing, loop, spec.crossfadeMs) {
        if (!playing) return@LaunchedEffect
        val crossfade = loop == "loop" && spec.crossfadeMs > 0
        // The player's place, read on its thread a few times a frame's length (never from the main thread).
        val follow = if (crossfade) launch {
            host.withPlayer { p ->
                while (isActive) {
                    position[0] = p.currentPosition
                    position[1] = p.duration
                    delay(12)
                }
            }
        } else null
        var last = System.nanoTime()
        try {
            while (isActive) {
                withFrameNanos { }
                val now = System.nanoTime()
                playedMs += (now - last) / 1_000_000
                last = now
                if (crossfade && loopFrame == null) {
                    val duration = position[1]
                    val remaining = duration - position[0]
                    if (duration > 0 && remaining in 0..(90 * spec.speed).toLong()) {
                        textureView?.let { tv -> loopFrame = tv.getBitmap(tv.width / 2, tv.height / 2)?.asImageBitmap() }
                    }
                }
            }
        } finally {
            follow?.cancel()
        }
    }
    LaunchedEffect(restarted) {
        if (restarted == 0 || loopFrame == null) return@LaunchedEffect
        loopFade.snapTo(1f)
        loopFade.animateTo(0f, tween(spec.crossfadeMs))
        loopFrame = null
    }
    // Boomerang: forward, then back frame by frame (seeking, smooth after "Re-encode" makes every frame a key frame). It
    // runs on the player's thread; only its verdict comes back.
    LaunchedEffect(playing, loop) {
        if (loop != "boomerang" || !playing) return@LaunchedEffect
        val step = (1000f / 30f * spec.speed).toLong().coerceAtLeast(10)
        val tooSlow = host.withPlayer { player ->
            var slow: Float? = null
            while (isActive && slow == null) {
                player.playWhenReady = true
                while (isActive && player.playbackState != Player.STATE_ENDED) delay(40)
                player.playWhenReady = false
                var position = player.currentPosition
                var steps = 0
                val started = System.nanoTime()
                while (isActive && position > 0) {
                    position = (position - step).coerceAtLeast(0)
                    player.seekTo(position)
                    // Wait for the frame (READY again) before the next step.
                    var waited = 0
                    while (isActive && player.playbackState != Player.STATE_READY && waited < 400) {
                        delay(8)
                        waited += 8
                    }
                    steps++
                    val seconds = (System.nanoTime() - started) / 1e9f
                    if (seconds > 1.5f && steps / seconds < 15f) {
                        slow = steps / seconds
                        break
                    }
                }
            }
            slow
        }
        if (tooSlow != null) {
            DebugLog.event(
                "Wallpaper",
                "video wallpaper: Boomerang too slow on this phone (${tooSlow.roundToInt()} frames a second back" +
                    (if (!spec.allKeyFrames) "; Re-encode makes every frame a key frame" else "") + "): plays as a loop with a cross-fade",
            )
            boomerangFailed = true
        }
    }
    // The glass's still frame, every few seconds while it plays (when the glass does not bend the video).
    LaunchedEffect(playing, onStill != null, stillEverySeconds) {
        val give = onStill ?: return@LaunchedEffect
        if (!playing) return@LaunchedEffect
        while (isActive) {
            delay(if (firstFrame) stillEverySeconds * 1000L else 400L)
            val tv = textureView ?: continue
            if (!firstFrame) continue
            tv.getBitmap((tv.width / 2).coerceAtLeast(1), (tv.height / 2).coerceAtLeast(1))?.let { give(it.asImageBitmap()) }
        }
    }
    // 0.17.0 (D218): the transition's picture of the screen is about to be taken: the frame on screen, as a still.
    DisposableEffect(controller) {
        controller.freezeVideo = {
            textureView?.takeIf { firstFrame && it.width > 0 }?.let { tv -> frozen = tv.getBitmap((tv.width / 2).coerceAtLeast(1), (tv.height / 2).coerceAtLeast(1))?.asImageBitmap() }
        }
        controller.unfreezeVideo = { frozen = null }
        onDispose {
            controller.freezeVideo = null
            controller.unfreezeVideo = null
        }
    }
    // What the glass costs over it: frames measured for 6 s of playing, logged and kept (D207).
    if (measure != null) {
        LaunchedEffect(playing, measure) {
            if (!playing) return@LaunchedEffect
            delay(1500)
            val budgetNs = 1_000_000_000L / 90 * 3 / 2
            var frames = 0
            var late = 0
            var worst = 0L
            var last = withFrameNanos { it }
            val end = last + 6_000_000_000L
            while (isActive) {
                val now = withFrameNanos { it }
                val delta = now - last
                last = now
                frames++
                if (delta > budgetNs) late++
                worst = maxOf(worst, delta)
                if (now > end) break
            }
            if (frames == 0) return@LaunchedEffect
            val share = late.toFloat() / frames
            DebugLog.event(
                "Wallpaper",
                "Frames: video wallpaper, the glass $measure: ${(share * 100).roundToInt()} % of $frames frames late (worst ${worst / 1_000_000} ms)",
            )
            val before = data.settings.get(LauncherSettings.VideoMeasured)
            val keep = (before.split(';').filter { it.isNotBlank() && !it.startsWith("$measure=") } + "$measure=${"%.3f".format(java.util.Locale.ROOT, share)}").joinToString(";")
            data.settings.set(LauncherSettings.VideoMeasured, keep)
        }
    }

    // The video, as wide as the wallpaper (parallax), sliding with the pages; placed as its settings say.
    val alpha = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(firstFrame) { if (firstFrame) Animatable(0f).animateTo(1f, tween(MotionScale.ms(220))) { alpha.floatValue = value } }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.floatValue },
    ) {
        Box(
            Modifier
                .layout { measurable, constraints ->
                    val w = canvasWidth.roundToInt().coerceAtLeast(1)
                    val h = canvasHeight.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                }
                // 0.17.0: slides by the part wider than the screen (the layer is as wide as the wallpaper, so measuring
                // from its own width slid it by nothing: the video stayed at the left while the pages moved).
                .graphicsLayer { translationX = -offset() * (canvasWidth - controller.screenWidth).coerceAtLeast(0f) },
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        // 0.17.0 (D218): the surface is handed to the player on its thread; when it goes, the player lets go
                        // of it there first (false: the texture is released by the player's thread, not here).
                        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            private var surface: android.view.Surface? = null

                            override fun onSurfaceTextureAvailable(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {
                                val s = android.view.Surface(texture)
                                surface = s
                                host.attach(s)
                            }

                            override fun onSurfaceTextureSizeChanged(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {}

                            override fun onSurfaceTextureDestroyed(texture: android.graphics.SurfaceTexture): Boolean {
                                host.detach(surface, texture)
                                surface = null
                                return false
                            }

                            override fun onSurfaceTextureUpdated(texture: android.graphics.SurfaceTexture) {}
                        }
                        textureView = tv
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { tv ->
                    val size = videoSize
                    if (size.width > 0 && size.height > 0 && tv.width > 0) tv.setTransform(videoMatrix(spec, size, tv.width.toFloat(), tv.height.toFloat()))
                    tv.setLayerPaint(
                        if (kotlin.math.abs(saturation - 1f) < 0.01f) null
                        else Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(saturation) }) },
                    )
                },
            )
            loopFrame?.let { frame ->
                Image(
                    frame, contentDescription = null, contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = loopFade.value },
                )
            }
            frozen?.let { still ->
                Image(still, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Where the decoded frames go in a TextureView of [w] × [h], which stretches them to its size by itself: undo that,
 * turn them upright, then scale and place them as [VideoRules.place] says.
 */
private fun videoMatrix(spec: VideoSpec, size: VideoSize, w: Float, h: Float): Matrix {
    val cw = size.width.toFloat()
    val ch = size.height.toFloat()
    val rotation = size.unappliedRotationDegrees
    val turned = rotation == 90 || rotation == 270
    val dw = if (turned) ch else cw
    val dh = if (turned) cw else ch
    val (scale, x, y) = VideoRules.place(spec, dw.toInt(), dh.toInt(), w, h)
    return Matrix().apply {
        setScale(cw / w, ch / h)
        postRotate(rotation.toFloat(), cw / 2f, ch / 2f)
        postTranslate((dw - cw) / 2f, (dh - ch) / 2f)
        postScale(scale, scale)
        postTranslate(x, y)
    }
}

/** A GIF or an animated WebP wallpaper (Android's animated image; it plays at its own pace, forward). */
@Composable
private fun AnimatedWallpaper(file: java.io.File, spec: VideoSpec, playing: Boolean, canvasWidth: Float, canvasHeight: Float, screenWidth: Float, offset: () -> Float) {
    var drawable by remember(file) { mutableStateOf<AnimatedImageDrawable?>(null) }
    LaunchedEffect(file) {
        drawable = withContext(Dispatchers.IO) {
            try {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) as? AnimatedImageDrawable
            } catch (e: Throwable) {
                DebugLog.error("Wallpaper", "animated wallpaper cannot play: $e")
                null
            }
        }
    }
    val d = drawable ?: return
    val playingNow by rememberUpdatedState(playing)
    LaunchedEffect(d, spec.loop) { d.repeatCount = if (spec.loop == "once") 0 else AnimatedImageDrawable.REPEAT_INFINITE }
    LaunchedEffect(d, playingNow) { if (playingNow) d.start() else d.stop() }
    // 0.17.0 (D218): stopped as soon as it leaves the screen (a picture taking over), before anything else happens.
    DisposableEffect(d) { onDispose { d.stop() } }
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.MATRIX } },
        onRelease = { it.setImageDrawable(null) },
        modifier = Modifier
            .layout { measurable, constraints ->
                val w = canvasWidth.roundToInt().coerceAtLeast(1)
                val h = canvasHeight.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
            .graphicsLayer { translationX = -offset() * (canvasWidth - screenWidth).coerceAtLeast(0f) },
        update = { view ->
            if (view.drawable !== d) view.setImageDrawable(d)
            val (scale, x, y) = VideoRules.place(spec, d.intrinsicWidth, d.intrinsicHeight, canvasWidth, canvasHeight)
            view.imageMatrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(x, y)
            }
        },
    )
}
