package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.data.WallpaperItem
import dev.liquid.launcher.core.data.WallpaperLibraryOps
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.designsystem.WallpaperBlur
import dev.liquid.launcher.core.settings.BoolSetting
import dev.liquid.launcher.core.settings.ChoiceSetting
import dev.liquid.launcher.core.settings.IntSetting
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore
import dev.liquid.launcher.core.settings.derive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * 0.18.0 (Phase 4): the Slices wallpaper picker, skwd-wall's Slices view (liixini/skwd-wall, MIT, Copyright (c)
 * 2025-2026 liixini; the strip is SliceStrip.kt). Opened from the home menu's Wallpaper (Settings › Wallpaper ›
 * "Wallpaper from the home menu": Slices or the strip) and from Settings › Wallpaper.
 *
 * 0.19.0 (D233), as Med asked:
 * - Tap the slice in the middle: the picker closes and the picture comes on at once, with a transition chosen by
 *   Settings › Wallpaper › Slices picker (one fixed, my list in order, my list shuffled, any at random). Where it goes
 *   (Home, Lock, Both, or as the wallpaper settings say) and the transition's length are settings too.
 * - Long press: the picture opens in the wallpaper studio's Place step (move, zoom), then applies.
 * - At the bottom: the colour filter as dots only, then round glass buttons (shuffle, the library, the gear). The gear
 *   opens every number of the picker (the Design lab's sliders plus position, curve and wobble) and what a tap does,
 *   saved as the real settings, which Settings › Wallpaper › Slices picker shows with a live preview.
 * - Nothing is blurred behind by default (the live 36 dp blur cost frames, D230); a blur strength above 0 blurs a copy
 *   of the picture in the middle once, off the main thread.
 *
 * Thumbnails come from the library's own cache (memory and disk), loaded six either side of the middle and dropped
 * past 24, so 200 pictures hold about 49 thumbnails at most. While the strip flies (over 8 slices a second: skwd's
 * STORM_CUTOFF) nothing is loaded; it catches up when it slows.
 */

/** One picture of the picker: from the library, or the newest of a linked folder. */
private sealed class SlicePick {
    abstract val key: String

    class Library(val item: WallpaperItem) : SlicePick() {
        override val key: String get() = item.id
    }

    class Folder(val folder: dev.liquid.launcher.core.data.LinkedFolder, val uri: String) : SlicePick() {
        override val key: String get() = "f:$uri"
    }
}

/** The colour dots: a hue range each (degrees), and grey for the pictures with little colour. */
private enum class HueChip(val label: String, val from: Float, val to: Float, val swatch: Color) {
    ALL("All colours", 0f, 360f, Color.Transparent),
    RED("Red", 345f, 15f, Color(0xFFE5484D)),
    ORANGE("Orange", 15f, 45f, Color(0xFFF76B15)),
    YELLOW("Yellow", 45f, 70f, Color(0xFFFFC53D)),
    GREEN("Green", 70f, 165f, Color(0xFF46A758)),
    CYAN("Cyan", 165f, 200f, Color(0xFF00A2C7)),
    BLUE("Blue", 200f, 255f, Color(0xFF3E63DD)),
    PURPLE("Purple", 255f, 300f, Color(0xFF8E4EC6)),
    PINK("Pink", 300f, 345f, Color(0xFFD6409F)),
    GREY("Grey", 0f, 0f, Color(0xFF8B8D98)),
    ;

    fun holds(argb: Int?): Boolean {
        if (this == ALL) return true
        argb ?: return false
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(argb, hsv)
        val grey = hsv[1] < 0.18f || hsv[2] < 0.12f
        if (this == GREY) return grey
        if (grey) return false
        val h = hsv[0]
        return if (from > to) h >= from || h < to else h >= from && h < to
    }

    val paint: Brush
        get() = if (this == ALL) {
            Brush.sweepGradient(listOf(RED.swatch, YELLOW.swatch, GREEN.swatch, CYAN.swatch, BLUE.swatch, PURPLE.swatch, PINK.swatch, RED.swatch))
        } else {
            Brush.linearGradient(listOf(swatch, swatch))
        }
}

/** What a tap does, from the settings (read together so a change elsewhere never recomposes the picker). */
private data class SlicesTap(
    val blurDp: Int,
    val dim: Int,
    val dots: Boolean,
    val applyTo: String,
    val mode: String,
    val transition: String,
    val list: List<String>,
    val speed: Int,
)

private fun SettingsStore.slicesTap(): SlicesTap {
    val s = LauncherSettings
    return SlicesTap(
        get(s.SlicesBlur), get(s.SlicesDim), get(s.SlicesDots), get(s.SlicesApplyTo), get(s.SlicesTransitionMode),
        get(s.SlicesTransition), get(s.SlicesTransitionList), get(s.SlicesSpeed),
    )
}

/** The sliders of the gear panel, in the order shown (the same settings as Settings › Wallpaper › Slices picker). */
private val SizeSettings: List<IntSetting>
    get() = with(LauncherSettings) { listOf(SlicesHeight, SlicesCollapsed, SlicesOpen, SlicesSkew, SlicesSpacing, SlicesX, SlicesY, SlicesCurve) }

/** Every setting the gear panel's Reset puts back. */
private val AllSlicesSettings
    get() = with(LauncherSettings) {
        SizeSettings + listOf(
            SlicesWobble, SlicesBlur, SlicesDim, SlicesDots, SlicesApplyTo, SlicesTransitionMode, SlicesTransition,
            SlicesTransitionList, SlicesSpeed,
        )
    }

/**
 * 0.19.0 (D233): the transition a tap plays, from the mode; null: the wallpaper's own (Settings › Wallpaper). "My list,
 * in order" moves on one each time; "shuffled" never plays the same one twice running.
 */
private fun slicesTransition(settings: SettingsStore, tap: SlicesTap): String? {
    val usable = tap.list.filter { it in WallpaperTransitions.styles && it != "none" }
    return when (tap.mode) {
        "random" -> WallpaperTransitions.resolve("random")
        "list", "shuffle" -> {
            if (usable.isEmpty()) return null
            val last = settings.get(LauncherSettings.SlicesListAt)
            val at = if (tap.mode == "list") {
                last % usable.size
            } else {
                usable.indices.filter { usable.size == 1 || it != last % usable.size }.random()
            }
            // In order: remember the next one; shuffled: remember this one, so it is not picked again next time.
            settings.set(LauncherSettings.SlicesListAt, if (tap.mode == "list") (at + 1) % usable.size else at)
            usable[at]
        }
        else -> tap.transition.takeIf { it != "same" }
    }
}

@Composable
internal fun SlicesPicker(glass: GlassConfig, lightBackground: Boolean, backdrop: Backdrop, controller: HomeController) {
    val data = controller.data
    val settings = data.settings
    val library by data.wallpapers.state.collectAsState()
    val color = Color.White
    val accent = HomeTheme.accent
    val folderPicks = remember(library) {
        Wallpapers.layoutFolders(data)
            .flatMap { folder -> folder.newest.map { folder to it } }
            .sortedByDescending { it.second.modified }
            .take(24)
    }
    LaunchedEffect(Unit) { Wallpapers.layoutFolders(data).forEach { data.wallpapers.readFolder(it) } }
    val all = remember(library, folderPicks) {
        WallpaperLibraryOps.all(library).map { SlicePick.Library(it) } + folderPicks.map { (f, image) -> SlicePick.Folder(f, image.uri) }
    }
    var chip by remember { mutableStateOf(HueChip.ALL) }
    val chips = remember(all) { HueChip.entries.filter { c -> c == HueChip.ALL || all.any { it is SlicePick.Library && c.holds(it.item.colour) } } }
    val picks = remember(all, chip) { all.filter { chip == HueChip.ALL || (it is SlicePick.Library && chip.holds(it.item.colour)) } }
    val n = picks.size

    // The gear panel moves a slider without writing the setting on every frame: the value it is at, written on release.
    var draft by remember { mutableStateOf<Pair<IntSetting, Int>?>(null) }
    val saved by settings.derive { sliceSizes() }
    val tap by settings.derive { slicesTap() }
    val sizes = draft?.let { (s, v) -> withDraft(saved, s, v) } ?: saved
    val blurDp = draft?.takeIf { it.first == LauncherSettings.SlicesBlur }?.second ?: tap.blurDp
    val dim = draft?.takeIf { it.first == LauncherSettings.SlicesDim }?.second ?: tap.dim

    val camera = remember { SliceCamera() }
    // Start on the current wallpaper.
    LaunchedEffect(picks) {
        val at = picks.indexOfFirst { it is SlicePick.Library && it.item.id == library.current }.coerceAtLeast(0)
        camera.x = at.toFloat()
        camera.target = at.toFloat()
        camera.v = 0f
    }
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    // Prefetch ±6 around the middle, drop past ±24; nothing while the strip flies (skwd's STORM_CUTOFF).
    LaunchedEffect(picks) {
        snapshotFlow { if (abs(camera.v) > STORM_SLICES_PER_SECOND) -1 else camera.centred(n) }
            .distinctUntilChanged()
            .collectLatest { centre ->
                if (centre < 0 || n == 0) return@collectLatest
                val keep = HashSet<String>()
                for (d in -KEEP..KEEP) keep.add(picks[((centre + d) % n + n) % n].key)
                thumbs.keys.retainAll(keep)
                for (d in listOf(0) + (1..PREFETCH).flatMap { listOf(it, -it) }) {
                    val pick = picks[((centre + d) % n + n) % n]
                    if (thumbs.containsKey(pick.key)) continue
                    val image = runCatching {
                        when (pick) {
                            is SlicePick.Library -> data.wallpapers.thumbnail(pick.item)
                            is SlicePick.Folder -> data.wallpapers.thumbnail(android.net.Uri.parse(pick.uri))
                        }
                    }.getOrNull()
                    // D231: start the upload to the GPU now, not on the frame that first draws the slice.
                    if (image != null) thumbs[pick.key] = image.also { runCatching { it.asAndroidBitmap().prepareToDraw() } }
                }
            }
    }
    // 0.19.0 (D230): the frame bench turns the strip by a few slices.
    LaunchedEffect(controller.slicesBenchSpin) {
        if (controller.slicesBenchSpin != 0 && n > 0) camera.target = camera.x + controller.slicesBenchSpin
    }
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        DebugLog.event("Wallpaper", "Slices picker: ${all.size} pictures (${folderPicks.size} from folders)")
        entrance.animateTo(1f, Motion.Tokens.default())
    }
    var gear by remember { mutableStateOf(false) }
    val pressWobble = settings.get(LauncherSettings.PressWobble) > 0
    val wobbles = pressWobble && sizes.wobble > 0f

    fun pickFor(i: Int): WallpaperPick? = when (val pick = picks.getOrNull(i)) {
        null -> null
        is SlicePick.Library -> WallpaperPick.Library(pick.item)
        is SlicePick.Folder -> {
            if (pick.folder.vault && dev.liquid.launcher.core.data.VaultLink.paused(controller.context)) {
                controller.notice(dev.liquid.launcher.core.common.NoticeKind.Wallpaper, "Liquid Vault is paused", "This picture comes back when the Vault does")
                null
            } else {
                WallpaperPick.External(android.net.Uri.parse(pick.uri), pick.folder.name)
            }
        }
    }

    // Tap: close, then play (Med's choice): the transition's picture of the screen is taken once the picker has gone.
    fun applyAt(i: Int) {
        if (!controller.live) return
        val wallpaperPick = pickFor(i) ?: return
        val now = settings.slicesTap()
        val target = when (now.applyTo) {
            "home", "lock", "both" -> now.applyTo
            else -> if (Wallpapers.lockToo(data)) "both" else "home"
        }
        val style = slicesTransition(settings, now)
        val length = now.speed / 100f
        controller.wallpaperSlices = false
        DebugLog.event("Wallpaper", "Slices picker: tap, to $target, transition ${style ?: "the wallpaper's own"} (${now.mode}), length ×$length")
        // The controller's scope: the picker's own ends with it, before the delay is over.
        controller.scope.launch {
            delay(MotionScale.ms(CLOSE_MS).toLong())
            when (target) {
                "lock" -> controller.applyLockWallpaper(wallpaperPick)
                else -> controller.applyWallpaper(wallpaperPick, style = style, lengthScale = length, lock = target == "both")
            }
        }
    }

    // Long press: the Place step (move, zoom), then apply.
    fun placeAt(i: Int) {
        if (!controller.live) return
        val wallpaperPick = pickFor(i) ?: return
        DebugLog.event("Wallpaper", "Slices picker: long press on ${i + 1} / $n")
        controller.wallpaperPlacePick = wallpaperPick
        controller.wallpaperSlices = false
        controller.wallpaperStudio = true
    }

    ProvideControls(controller, glass, null) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = entrance.value.coerceIn(0f, 1f) },
        ) {
            val centreKey = if (n == 0) null else picks[camera.centred(n)].key
            if (blurDp > 0) BlurredBehind(centreKey?.let { thumbs[it] }, blurDp)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dim / 100f))
                    .clickable(remember { MutableInteractionSource() }, null) { if (gear) gear = false else controller.wallpaperSlices = false },
            )
            SliceStrip(
                n, { i -> picks.getOrNull(i)?.let { thumbs[it.key] } }, camera, sizes, accent, wobbles,
                if (wobbles) sliceZeta(sizes.wobble) else 1f,
                { entrance.value }, "Wallpapers, $n pictures; swipe to slide, tap the middle one to apply it, hold it to place it first",
                onFocusTap = { i -> applyAt(i) },
                onLongPress = { i -> placeAt(i) },
                modifier = Modifier.fillMaxSize(),
            )
            // Top: where you are.
            val centred = if (n == 0) null else picks[camera.centred(n)]
            Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 14.dp)) {
                Label(
                    when {
                        n == 0 -> "No pictures yet. Add some in the library."
                        centred is SlicePick.Folder -> "${camera.centred(n) + 1} / $n · ${centred.folder.name}"
                        centred is SlicePick.Library && centred.item.id == library.current -> "${camera.centred(n) + 1} / $n · on now"
                        centred is SlicePick.Library && centred.item.favourite -> "${camera.centred(n) + 1} / $n · favourite"
                        else -> "${camera.centred(n) + 1} / $n"
                    },
                    color, 13,
                )
            }
            // Bottom: the colour dots, then shuffle, the library and the gear.
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tap.dots && chips.size > 2) {
                        WithoutBackdrop {
                            for (c in chips) {
                                GlassButton(
                                    null, color,
                                    Modifier.semantics {
                                        selected = c == chip
                                        stateDescription = if (c == chip) "Showing" else ""
                                    },
                                    emphasis = if (c == chip) ControlEmphasis.Selected else ControlEmphasis.Normal,
                                    contentDescription = "Colour: ${c.label}",
                                    dot = c.paint,
                                ) { chip = c }
                            }
                        }
                    }
                }
                GlassButton(null, color, icon = LauncherIcons.Shuffle, contentDescription = "Shuffle: jump to a picture at random") {
                    if (n > 0) camera.target = camera.x + (2..minOf(n - 1, 40).coerceAtLeast(2)).random()
                }
                GlassButton(null, color, icon = LauncherIcons.Image, contentDescription = "The wallpaper library and more") {
                    controller.wallpaperSlices = false
                    controller.wallpaperStudio = true
                }
                GlassButton(
                    null, color, icon = LauncherIcons.Settings,
                    emphasis = if (gear) ControlEmphasis.Selected else ControlEmphasis.Normal,
                    contentDescription = if (gear) "Close the Slices settings" else "Slices settings: sizes, place, blur and what a tap does",
                ) { gear = !gear }
            }
            Presence(if (gear) Unit else null, onClose = { gear = false }) {
                GearPanel(controller, accent, draft, { draft = it }) { gear = false }
            }
        }
    }
}

/** The sizes with one slider's value still being dragged. */
private fun withDraft(sizes: SliceSizes, s: IntSetting, v: Int): SliceSizes = with(LauncherSettings) {
    when (s) {
        SlicesHeight -> sizes.copy(heightShare = v / 100f)
        SlicesCollapsed -> sizes.copy(collapsedDp = v.toFloat())
        SlicesOpen -> sizes.copy(expandedShare = v / 100f)
        SlicesSkew -> sizes.copy(skewDp = v.toFloat())
        SlicesSpacing -> sizes.copy(spacingDp = v.toFloat())
        SlicesX -> sizes.copy(offsetXDp = v.toFloat())
        SlicesY -> sizes.copy(centreY = v / 100f)
        SlicesCurve -> sizes.copy(curveDp = v.toFloat())
        SlicesWobble -> sizes.copy(wobble = v / 100f)
        else -> sizes
    }
}

/**
 * D230: a blurred copy of the picture in the middle, made once per picture and strength off the main thread (a quarter
 * size box blur), then faded in. Nothing is blurred live.
 */
@Composable
private fun BlurredBehind(thumb: ImageBitmap?, blurDp: Int) {
    val density = LocalDensity.current
    val screenPx = with(density) { 400.dp.toPx() }
    val blurred by produceState<ImageBitmap?>(null, thumb, blurDp) {
        val source = thumb ?: return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bitmap = source.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
                // The thumbnail is smaller than the screen: scale the radius to its pixels (about 400 dp across).
                val radius = with(density) { blurDp.dp.toPx() } * bitmap.width / screenPx.coerceAtLeast(1f)
                WallpaperBlur.blur(bitmap, radius.coerceAtLeast(1f)).also { it.prepareToDraw() }.asImageBitmap()
            }.getOrNull()
        }
    }
    Crossfade(blurred, animationSpec = tween(MotionScale.ms(260)), label = "slicesBehind") { image ->
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/**
 * The gear: every number of the picker and what a tap does, saved as the real settings. A dark tint behind white text
 * (black at 72 %: over 4.5:1 on any picture), so it reads over bright wallpapers.
 */
@Composable
private fun GearPanel(
    controller: HomeController,
    accent: Color,
    draft: Pair<IntSetting, Int>?,
    setDraft: (Pair<IntSetting, Int>?) -> Unit,
    close: () -> Unit,
) {
    val settings = controller.data.settings
    // Read so the panel follows a reset, or a change made in Settings, at once.
    settings.values.collectAsState().value
    val color = Color.White
    var tab by remember { mutableStateOf(0) }
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 10.dp, end = 10.dp, bottom = 84.dp)
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.72f), shape)
                .clickable(remember { MutableInteractionSource() }, null) { }
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((i, name) in listOf("Slices", "Look", "Tap").withIndex()) {
                    GlassButton(name, color, emphasis = if (i == tab) ControlEmphasis.Selected else ControlEmphasis.Normal) { tab = i }
                }
                Spacer(Modifier.weight(1f))
                GlassButton("Reset", color, emphasis = ControlEmphasis.Secondary, contentDescription = "Put every Slices setting back") {
                    AllSlicesSettings.forEach { settings.reset(it) }
                    settings.reset(LauncherSettings.SlicesListAt)
                    DebugLog.event("Wallpaper", "Slices picker: settings reset from the gear")
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.verticalScroll(rememberScrollState())) {
                fun current(s: IntSetting): Int = draft?.takeIf { it.first == s }?.second ?: settings.get(s)
                when (tab) {
                    0 -> for (s in SizeSettings) IntRow(s, current(s), accent, color, setDraft) { settings.set(s, it) }
                    1 -> {
                        for (s in listOf(LauncherSettings.SlicesWobble, LauncherSettings.SlicesBlur, LauncherSettings.SlicesDim)) {
                            IntRow(s, current(s), accent, color, setDraft) { settings.set(s, it) }
                        }
                        BoolRow(LauncherSettings.SlicesDots, settings.get(LauncherSettings.SlicesDots), accent, color) { settings.set(LauncherSettings.SlicesDots, it) }
                    }
                    else -> {
                        ChoiceRow(LauncherSettings.SlicesApplyTo, settings.get(LauncherSettings.SlicesApplyTo), accent, color, short = APPLY_SHORT) { settings.set(LauncherSettings.SlicesApplyTo, it) }
                        val mode = settings.get(LauncherSettings.SlicesTransitionMode)
                        ChoiceRow(LauncherSettings.SlicesTransitionMode, mode, accent, color, short = MODE_SHORT) { settings.set(LauncherSettings.SlicesTransitionMode, it) }
                        if (mode == "fixed") {
                            ChoiceRow(LauncherSettings.SlicesTransition, settings.get(LauncherSettings.SlicesTransition), accent, color, short = { if (it == "same") "The wallpaper's" else WallpaperTransitions.label(it) }) {
                                settings.set(LauncherSettings.SlicesTransition, it)
                            }
                        }
                        if (mode == "list" || mode == "shuffle") {
                            val list = settings.get(LauncherSettings.SlicesTransitionList)
                            Label("My transitions (${list.size}): tap to add or take out", color, 13, FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            TransitionChips(list, accent, color) { settings.set(LauncherSettings.SlicesTransitionList, it) }
                            Spacer(Modifier.height(10.dp))
                        }
                        IntRow(LauncherSettings.SlicesSpeed, current(LauncherSettings.SlicesSpeed), accent, color, setDraft) { settings.set(LauncherSettings.SlicesSpeed, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun IntRow(s: IntSetting, value: Int, accent: Color, color: Color, setDraft: (Pair<IntSetting, Int>?) -> Unit, save: (Int) -> Unit) {
    var dragged by remember(s) { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(s.title, color, 13, FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Label("$value ${s.unit}".trim(), color.copy(alpha = 0.85f), 13)
        }
        val steps = ((s.max - s.min) / s.step - 1).coerceIn(0, 200)
        Slider(
            value = value.toFloat(),
            onValueChange = { f ->
                val v = (((f - s.min) / s.step).roundToInt() * s.step + s.min).coerceIn(s.min, s.max)
                dragged = v
                setDraft(s to v)
            },
            onValueChangeFinished = {
                dragged?.let(save)
                dragged = null
                setDraft(null)
            },
            valueRange = s.min.toFloat()..s.max.toFloat(),
            steps = if (steps > 60) 0 else steps,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = s.title },
        )
    }
}

@Composable
private fun BoolRow(s: BoolSetting, value: Boolean, accent: Color, color: Color, save: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Switch) { save(!value) }.semantics { selected = value },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(s.title, color, 13, FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        androidx.compose.material3.Switch(
            checked = value, onCheckedChange = null,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = accent),
        )
    }
}

@Composable
private fun ChoiceRow(s: ChoiceSetting, value: String, accent: Color, color: Color, short: (String) -> String, save: (String) -> Unit) {
    Label(s.title, color, 13, FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((key, label) in s.options) {
            ChoiceChip(short(key), key == value, accent, color, description = label) { save(key) }
        }
    }
    Spacer(Modifier.height(10.dp))
}

/** Every transition; those in the list are lit and numbered in their order. */
@Composable
private fun TransitionChips(list: List<String>, accent: Color, color: Color, save: (List<String>) -> Unit) {
    val styles = remember { WallpaperTransitions.styles.filter { it != "none" } }
    // Two rows that scroll together, so all twenty fit in the panel.
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in styles.chunked((styles.size + 1) / 2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (style in row) {
                        val at = list.indexOf(style)
                        ChoiceChip(
                            if (at >= 0) "${at + 1}. ${WallpaperTransitions.label(style)}" else WallpaperTransitions.label(style),
                            at >= 0, accent, color,
                        ) { save(if (at >= 0) list - style else list + style) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceChip(label: String, on: Boolean, accent: Color, color: Color, description: String? = null, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (on) accent.copy(alpha = 0.45f) else color.copy(alpha = 0.12f))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                selected = on
                if (description != null) contentDescription = description
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(label, color, 14, if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Label(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.Normal) {
    androidx.compose.material3.Text(
        text,
        style = TextStyle(
            fontFamily = HomeTheme.font, color = color, fontSize = size.sp, fontWeight = weight,
            // A soft shadow keeps white text legible over a bright picture.
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f),
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private val APPLY_SHORT: (String) -> String = { when (it) { "auto" -> "As set"; "home" -> "Home"; "lock" -> "Lock"; else -> "Both" } }
private val MODE_SHORT: (String) -> String = { when (it) { "fixed" -> "One"; "list" -> "My list"; "shuffle" -> "Shuffled"; else -> "Any, random" } }

private const val PREFETCH = 6
private const val KEEP = 24
private const val STORM_SLICES_PER_SECOND = 8f

/** How long the picker takes to leave before the transition takes its picture of the screen. */
private const val CLOSE_MS = 260
