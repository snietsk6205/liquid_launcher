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
 * The Design Lab's Slices tab (0.18.0, Phase 1c): the strip of SliceStrip.kt over sample pictures, with its sizes to
 * try. The real picker is SlicesPicker.kt.
 */

@Composable
internal fun LabSlices(backdrop: Backdrop, say: (String) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val look = LocalLiquid.current
    val motion = LocalLabMotion.current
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
    var sizes by remember { mutableStateOf(SliceSizes()) }
    var showSizes by remember { mutableStateOf(false) }
    val camera = remember { SliceCamera() }
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(pictures.size) { if (pictures.isNotEmpty()) entrance.animateTo(1f, motion.gentle()) }
    Box(modifier) {
        val n = pictures.size
        SliceStrip(
            n, { pictures.getOrNull(it) }, camera, sizes, look.accent, motion.wobble, motion.cameraZeta, { entrance.value },
            "Wallpaper slices, $n pictures; swipe to slide, tap to focus",
            onFocusTap = { say("The real picker: hold empty space › Wallpaper, or Settings › Wallpaper › Slices") },
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            if (n == 0) "Loading pictures…" else "${camera.centred(n) + 1} / $n · $fromLibrary from your library" + if (fromLibrary < 10) " + samples" else "",
            style = labText(ink, 12),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
        )
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showSizes) {
                LiquidCard(backdrop, Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        SizeSlider("Slice height", "${(sizes.heightShare * 100).roundToInt()} % of the screen", sizes.heightShare, 0.3f..0.8f) { sizes = sizes.copy(heightShare = it) }
                        SizeSlider("Collapsed width", "${sizes.collapsedDp.roundToInt()} dp", sizes.collapsedDp, 32f..140f) { sizes = sizes.copy(collapsedDp = it) }
                        SizeSlider("Open width", "${(sizes.expandedShare * 100).roundToInt()} % of the screen", sizes.expandedShare, 0.4f..0.95f) { sizes = sizes.copy(expandedShare = it) }
                        SizeSlider("Skew", "${sizes.skewDp.roundToInt()} dp", sizes.skewDp, 0f..60f) { sizes = sizes.copy(skewDp = it) }
                        SizeSlider("Spacing", "${sizes.spacingDp.roundToInt()} dp", sizes.spacingDp, 0f..24f) { sizes = sizes.copy(spacingDp = it) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidCapsule(backdrop, onClick = { showSizes = !showSizes }, label = if (showSizes) "Hide the sizes" else "Show the sizes") {
                    Text(if (showSizes) "Hide sizes" else "Sizes", style = labText(ink, 14))
                }
                LiquidCapsule(backdrop, onClick = { sizes = SliceSizes() }, label = "Reset the sizes") {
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
