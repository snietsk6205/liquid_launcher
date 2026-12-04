package dev.liquid.launcher.feature.home

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import dev.liquid.launcher.core.common.DebugLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * 0.17.0 (D218): the video wallpaper's ExoPlayer, on a thread of its own.
 *
 * ExoPlayer makes the thread that owns it ([ExoPlayer.Builder.setLooper]) wait while its decoder stops, lets go of a
 * surface or is released. Owned by the main thread, as it was until 0.16.1, that wait froze the screen at the moment a
 * video wallpaper gave way to a picture (the layer left, its player was released there and then). Here the player
 * belongs to this host's thread: every call is posted there ([post], [withPlayer]), so the screen never waits for it.
 *
 * One host lives as long as the home screen. Its player is built the first time a video plays, used again for the next
 * video (a new media item), stopped when a still picture takes over (the decoder goes; the player stays, without one)
 * and released with the home screen. Its callbacks come on its thread: what the screen shows is posted to the main
 * thread ([main]).
 */
internal class VideoPlayerHost(private val context: Context) {
    private val thread = HandlerThread("video wallpaper").also { it.start() }
    private val handler = Handler(thread.looper)
    private val dispatcher = handler.asCoroutineDispatcher("video wallpaper")
    val main = Handler(Looper.getMainLooper())

    /** Touched on the host's thread only. */
    private var player: ExoPlayer? = null

    @Volatile
    private var released = false

    private fun ms(since: Long) = (System.nanoTime() - since) / 1_000_000

    private fun playerNow(): ExoPlayer = player ?: run {
        val t = System.nanoTime()
        ExoPlayer.Builder(context).setLooper(thread.looper).build().apply {
            volume = 0f
            setSeekParameters(SeekParameters.EXACT)
        }.also {
            player = it
            DebugLog.event("Wallpaper", "video wallpaper: player built on its own thread in ${ms(t)} ms")
        }
    }

    /** Runs [block] with the player, on its thread (it is built there the first time). Never waits. */
    fun post(block: (ExoPlayer) -> Unit) {
        if (released) return
        handler.post { if (!released) block(playerNow()) }
    }

    /**
     * Runs [block] with the player on its thread and gives back its result; the coroutine suspends meanwhile, the thread
     * it came from goes on. Null once the host is released. Cancelled with the coroutine (a loop inside should check).
     */
    suspend fun <T> withPlayer(block: suspend CoroutineScope.(ExoPlayer) -> T): T? {
        if (released) return null
        return withContext(dispatcher) { if (released) null else block(playerNow()) }
    }

    /** Gives the player the surface of a TextureView that just got one. */
    fun attach(surface: Surface) = post { it.setVideoSurface(surface) }

    /**
     * The TextureView lost its surface: the player lets go of it on its thread, then the surface and its texture are
     * released there (the TextureView was told not to release the texture itself, so the decoder never draws into a
     * released one). Done even after [release]; on the calling thread when the host's thread has ended.
     */
    fun detach(surface: Surface?, texture: SurfaceTexture) {
        val done = handler.post {
            if (surface != null) runCatching { player?.clearVideoSurface(surface) }
            surface?.release()
            texture.release()
        }
        if (!done) {
            surface?.release()
            texture.release()
        }
    }

    /** A still picture took over, or the video rests out of sight: it stops and its decoder goes; the player stays. */
    fun stop(why: String) = post { p ->
        val t = System.nanoTime()
        p.playWhenReady = false
        p.stop()
        p.clearMediaItems()
        DebugLog.event("Wallpaper", "video wallpaper: stopped on its own thread in ${ms(t)} ms ($why; the screen did not wait)")
    }

    /** The home screen goes: the player is released on its thread, then the thread ends. */
    fun release() {
        if (released) return
        released = true
        handler.post {
            val t = System.nanoTime()
            player?.release()
            if (player != null) DebugLog.event("Wallpaper", "video wallpaper: player released on its own thread in ${ms(t)} ms (the home screen went)")
            player = null
            thread.quitSafely()
        }
    }
}
