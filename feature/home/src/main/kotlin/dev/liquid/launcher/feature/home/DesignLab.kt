package dev.liquid.launcher.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.common.WallpaperPalette
import dev.liquid.launcher.core.common.WallpaperTones
import dev.liquid.launcher.core.designsystem.GlassEngine
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.designsystem.LiquidBead
import dev.liquid.launcher.core.designsystem.LiquidCapsule
import dev.liquid.launcher.core.designsystem.LiquidLook
import dev.liquid.launcher.core.designsystem.LiquidQuality
import dev.liquid.launcher.core.designsystem.LocalLiquid
import dev.liquid.launcher.core.designsystem.WallpaperStore
import dev.liquid.launcher.core.designsystem.rememberAutoLite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * The Design Lab (0.18.0, Phase 1, D223): every new liquid part over the real wallpaper, with sample data, before any
 * of it is wired into the launcher. Reached from Settings › Diagnostics. Nothing here reads or writes Med's data: the
 * Study sheet shows made-up classes, tasks and cards, and its buttons only say what the real sheet would do.
 *
 * Toggles: glass quality (Full, Lite, Auto: Lite once frames keep missing), the engine that bends the light (the
 * launcher's own real glass, or Kyant's lens), Wobble (the springs that overshoot: the sheet's bulge, the goo, the
 * picker's camera) and Feel (the launcher's springs today, or the brief's tokens, to compare).
 */

/** Which springs the Lab uses: the launcher's "liquid" feel, or the brief's motion tokens (Phase 3), to compare. */
internal enum class LabFeel(val label: String) { Launcher("Launcher"), Brief("Brief tokens") }

/** The Lab's springs. Wobble: 0.45 damping for what wobbles (the bulge, the goo, the camera), 1 when off. */
@Immutable
internal data class LabMotion(val feel: LabFeel = LabFeel.Launcher, val wobble: Boolean = true) {
    /** Most movement. Launcher: Motion.enter's liquid values; brief: Default 0.8 / 380. */
    fun default(): SpringSpec<Float> =
        if (feel == LabFeel.Brief) spring(0.8f, MotionScale.stiffness(380f)) else spring(0.78f, MotionScale.stiffness(540f))

    /** Playful snaps. Launcher: Motion.pop's; brief: Bouncy 0.62 / 400. */
    fun bouncy(): SpringSpec<Float> =
        if (feel == LabFeel.Brief) spring(0.62f, MotionScale.stiffness(400f)) else spring(0.7f, MotionScale.stiffness(729f))

    /** Slow settles. Launcher: Motion.leave's; brief: Gentle 0.9 / 200. */
    fun gentle(): SpringSpec<Float> =
        if (feel == LabFeel.Brief) spring(0.9f, MotionScale.stiffness(200f)) else spring(1f, MotionScale.stiffness(420f))

    /** What wobbles: the brief's Wobble token (0.45) when Wobble is on, else no overshoot. */
    fun wobbly(stiffness: Float = 320f): SpringSpec<Float> = spring(if (wobble) 0.45f else 1f, MotionScale.stiffness(stiffness))

    /** The picker camera's damping ratio (skwd-wall: 0.45 with wobble, 1.0 without). */
    val cameraZeta: Float get() = if (wobble) 0.45f else 1f
}

internal val LocalLabMotion = staticCompositionLocalOf { LabMotion() }

/** Text over liquid glass: the launcher's font, at least 82 % opaque, with a soft dark halo (contrast, D223). */
@Composable
internal fun labText(color: Color, size: Int, weight: FontWeight = FontWeight.Normal, alpha: Float = 1f, struck: Boolean = false): TextStyle =
    studyText(color, size, weight, alpha.coerceAtLeast(0.82f), struck).copy(
        shadow = Shadow(Color.Black.copy(alpha = 0.45f), blurRadius = 6f),
    )

private enum class LabTab(val label: String) { Study("Study sheet"), Slices("Slices"), Parts("Parts") }

@Composable
fun DesignLab(onBack: () -> Unit, startTab: String? = null) {
    val context = LocalContext.current
    val wallpaper = remember { WallpaperStore.get(context) }
    val image by wallpaper.image.collectAsState()
    val tone by WallpaperTones.tone.collectAsState()
    // The palette the launcher keeps for the current wallpaper; worked out from the picture when it has none yet.
    var fromPicture by remember { mutableStateOf<WallpaperPalette?>(null) }
    LaunchedEffect(image, tone) {
        val picture = image
        fromPicture = if (tone == null && picture != null) withContext(Dispatchers.Default) { WallpaperTones.paletteOf(picture.asAndroidBitmap()) } else null
    }
    val palette = tone?.roles ?: fromPicture

    var tab by rememberSaveable { mutableStateOf(LabTab.entries.firstOrNull { it.name.equals(startTab, ignoreCase = true) } ?: LabTab.Study) }
    var quality by rememberSaveable { mutableStateOf("Auto") }
    var lens by rememberSaveable { mutableStateOf(false) }
    var wobble by rememberSaveable { mutableStateOf(true) }
    var feel by rememberSaveable { mutableStateOf(LabFeel.Launcher) }
    val autoLite by rememberAutoLite(watching = quality == "Auto")
    val lite = quality == "Lite" || (quality == "Auto" && autoLite)
    val engine = if (lens) GlassEngine.Lens else GlassEngine.Real
    val look = remember(palette, lite, engine) { LiquidLook.of(palette, if (lite) LiquidQuality.Lite else LiquidQuality.Full, engine) }
    val motion = remember(feel, wobble) { LabMotion(feel, wobble) }
    LaunchedEffect(look) {
        DebugLog.event(
            "Lab",
            "look: ${look.quality}, ${look.engine}, accent ${look.accentSource}, veil ${"%.2f".format(look.veil)} for luminance " +
                "${"%.2f".format(look.backgroundLuminance)}, contrast ${"%.1f".format(look.contrast)}:1",
        )
    }

    // A short notice at the top: what a sample button would do in the real sheet.
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeId by remember { mutableStateOf(0) }
    val say: (String) -> Unit = { text ->
        notice = text
        noticeId++
        DebugLog.event("Lab", text)
    }
    LaunchedEffect(noticeId) {
        if (notice != null) {
            delay(2800)
            notice = null
        }
    }

    BackHandler(onBack = onBack)
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            val picture = image
            if (picture != null) {
                Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF6A7A8C), Color(0xFF2B2F3A), Color(0xFFB0C46A)))))
            }
        }
        CompositionLocalProvider(LocalLiquid provides look, LocalLabMotion provides motion) {
            Column(Modifier.fillMaxSize()) {
                LabToolbar(
                    backdrop, look, tab, { tab = it }, onBack,
                    quality = quality, autoLite = autoLite, onQuality = { quality = it },
                    lens = lens, onLens = { lens = it },
                    wobble = wobble, onWobble = { wobble = it },
                    feel = feel, onFeel = { feel = it },
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        LabTab.Study -> LabStudySheet(backdrop, say, Modifier.fillMaxSize())
                        LabTab.Slices -> LabSlices(backdrop, say, Modifier.fillMaxSize())
                        LabTab.Parts -> LabParts(backdrop, say, Modifier.fillMaxSize())
                    }
                }
            }
            LabNotice(backdrop, notice, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 132.dp))
        }
    }
}

@Composable
private fun LabToolbar(
    backdrop: Backdrop,
    look: LiquidLook,
    tab: LabTab,
    onTab: (LabTab) -> Unit,
    onBack: () -> Unit,
    quality: String,
    autoLite: Boolean,
    onQuality: (String) -> Unit,
    lens: Boolean,
    onLens: (Boolean) -> Unit,
    wobble: Boolean,
    onWobble: (Boolean) -> Unit,
    feel: LabFeel,
    onFeel: (LabFeel) -> Unit,
) {
    val ink = look.ink
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiquidBead(backdrop, size = 40.dp, onClick = onBack, label = "Back") {
                LauncherIcon(LauncherIcons.ArrowBack, contentDescription = null, tint = ink, size = 20.dp)
            }
            Spacer(Modifier.width(4.dp))
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (t in LabTab.entries) {
                    val on = t == tab
                    LiquidCapsule(backdrop, onClick = { onTab(t) }, label = t.label + if (on) ", shown" else "") {
                        Text(t.label, style = labText(if (on) look.accent else ink, 14, if (on) FontWeight.SemiBold else FontWeight.Normal))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val qualityText = when (quality) {
                "Auto" -> "Glass · Auto (" + (if (autoLite) "Lite: frames dropped" else "Full") + ")"
                else -> "Glass · $quality"
            }
            LabToggle(backdrop, qualityText) { onQuality(when (quality) { "Auto" -> "Full"; "Full" -> "Lite"; else -> "Auto" }) }
            LabToggle(backdrop, "Wobble · " + if (wobble) "on" else "off") { onWobble(!wobble) }
            LabToggle(backdrop, "Engine · " + if (lens) "Kyant lens" else "Real glass") { onLens(!lens) }
            LabToggle(backdrop, "Feel · " + feel.label) { onFeel(if (feel == LabFeel.Launcher) LabFeel.Brief else LabFeel.Launcher) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(look.accent, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(
                "Accent: ${look.accentSource} · text ${"%.1f".format(look.contrast)}:1 over the glass" +
                    if (look.backgroundLuminance > 0.162f) " (darker tint, bright wallpaper)" else "",
                style = labText(ink, 11), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LabToggle(backdrop: Backdrop, text: String, onClick: () -> Unit) {
    val ink = LocalLiquid.current.ink
    LiquidCapsule(backdrop, onClick = onClick, label = "$text, tap to change") {
        Text(text, style = labText(ink, 13), maxLines = 1)
    }
}

@Composable
private fun LabNotice(backdrop: Backdrop, text: String?, modifier: Modifier) {
    val shown = remember { Animatable(0f) }
    var last by remember { mutableStateOf("") }
    val motion = LocalLabMotion.current
    LaunchedEffect(text) {
        if (text != null) {
            last = text
            shown.animateTo(1f, motion.bouncy())
        } else {
            shown.animateTo(0f, motion.gentle())
        }
    }
    if (last.isEmpty()) return
    val ink = LocalLiquid.current.ink
    Box(
        modifier
            .padding(horizontal = 24.dp)
            .graphicsLayer {
                val p = shown.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * -24.dp.toPx()
                scaleX = 0.9f + 0.1f * p
                scaleY = 0.9f + 0.1f * p
            },
    ) {
        LiquidCapsule(backdrop, minHeight = 44.dp) {
            Text(last, style = labText(ink, 13), modifier = Modifier.padding(vertical = 10.dp))
        }
    }
}

/** The four parts alone, with what decides their colours. */
@Composable
private fun LabParts(backdrop: Backdrop, say: (String) -> Unit, modifier: Modifier) {
    val look = LocalLiquid.current
    val ink = look.ink
    Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        dev.liquid.launcher.core.designsystem.LiquidSurface(backdrop, Modifier.fillMaxWidth().height(150.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("LiquidSurface", style = labText(ink, 17, FontWeight.SemiBold))
                Text("The big sheet: thick glass, wide bending edge, blur 18 dp.", style = labText(ink, 13))
                Text(
                    "Tint ${(look.veil * 100).toInt()} % dark for a wallpaper of luminance ${"%.2f".format(look.backgroundLuminance)}: " +
                        "white text at ${"%.1f".format(look.contrast)}:1 (goal 4.5:1).",
                    style = labText(ink, 12),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LiquidCapsule(backdrop, onClick = { say("A LiquidCapsule button: squashes when pressed") }, label = "Capsule button") {
                Text("LiquidCapsule", style = labText(ink, 14))
            }
            LiquidBead(backdrop, size = 48.dp, onClick = { say("A LiquidBead button") }, label = "Bead button") {
                LauncherIcon(LauncherIcons.Sparkle, contentDescription = null, tint = ink, size = 22.dp)
            }
            LiquidBead(backdrop, size = 32.dp) { Text("12", style = labText(ink, 12, FontWeight.SemiBold)) }
            LiquidBead(backdrop, size = 20.dp)
        }
        dev.liquid.launcher.core.designsystem.LiquidCard(backdrop, Modifier.fillMaxWidth().height(120.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("LiquidCard", style = labText(ink, 16, FontWeight.SemiBold))
                Text("Thin, sharp glass: the wallpaper stays visible through it.", style = labText(ink, 13))
            }
        }
        Text(
            "Accent from the wallpaper: ${look.accentSource}. Quality ${look.quality}, engine ${look.engine}.",
            style = labText(ink, 12),
        )
    }
}
