package dev.liquid.launcher.feature.home

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.data.ColourFamily
import dev.liquid.launcher.core.data.WallpaperItem
import dev.liquid.launcher.core.data.WallpaperLibraryOps
import dev.liquid.launcher.core.designsystem.WallpaperBlur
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
 * - Under the slices, one bar (0.20.0, D237, SlicesBar.kt): Recent, Filter (kind and colour), Shuffle, Library, Adjust.
 *   Adjust opens every number of the picker and what a tap does, saved as the real settings, which Settings › Wallpaper ›
 *   Slices picker shows with a live preview.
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

/** What a tap does, from the settings (read together so a change elsewhere never recomposes the picker). */
private data class SlicesTap(
    val blurDp: Int,
    val dim: Int,
    val applyTo: String,
    val mode: String,
    val transition: String,
    val list: List<String>,
    val speed: Int,
)

private fun SettingsStore.slicesTap(): SlicesTap {
    val s = LauncherSettings
    return SlicesTap(
        get(s.SlicesBlur), get(s.SlicesDim), get(s.SlicesApplyTo), get(s.SlicesTransitionMode),
        get(s.SlicesTransition), get(s.SlicesTransitionList), get(s.SlicesSpeed),
    )
}

/** The sliders of the Adjust panel, in the order shown (the same settings as Settings › Wallpaper › Slices picker). */
private val SizeSettings: List<IntSetting>
    get() = with(LauncherSettings) { listOf(SlicesHeight, SlicesCollapsed, SlicesOpen, SlicesSkew, SlicesSpacing, SlicesX, SlicesY, SlicesCurve) }

/** Every setting the Adjust panel's Reset puts back. */
private val AllSlicesSettings
    get() = with(LauncherSettings) {
        SizeSettings + listOf(
            SlicesWobble, SlicesBlur, SlicesDim, SlicesApplyTo, SlicesTransitionMode, SlicesTransition,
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
    LaunchedEffect(Unit) { data.wallpapers.refreshFolders(Wallpapers.layoutFolders(data)) }
    var filter by remember { mutableStateOf(SliceFilter()) }
    val all = remember(library) { WallpaperLibraryOps.all(library) }
    val recent = remember(library) { Wallpapers.recent(data, library) }
    val picks = remember(all, recent, folderPicks, filter) {
        filter.library(all, recent).map { SlicePick.Library(it) } +
            folderPicks.filter { filter.folder(it.second) }.map { (f, image) -> SlicePick.Folder(f, image.uri) }
    }
    val n = picks.size

    // The Adjust panel moves a slider without writing the setting on every frame: the value it is at, written on release.
    var draft by remember { mutableStateOf<Pair<IntSetting, Int>?>(null) }
    val saved by settings.derive { sliceSizes() }
    val tap by settings.derive { slicesTap() }
    val sizes = draft?.let { (s, v) -> withDraft(saved, s, v) } ?: saved
    val blurDp = draft?.takeIf { it.first == LauncherSettings.SlicesBlur }?.second ?: tap.blurDp
    val dim = draft?.takeIf { it.first == LauncherSettings.SlicesDim }?.second ?: tap.dim

    val camera = remember { SliceCamera() }
    // Start on the current wallpaper; again only when other pictures are shown, not when the library learns more about these.
    val shownKeys = remember(picks) { picks.map { it.key } }
    LaunchedEffect(shownKeys) {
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
                    // 0.21.0 (D243): a copy in the GPU's memory, made off the main thread: a picture's first frame sends nothing.
                    if (image != null) thumbs[pick.key] = withContext(Dispatchers.Default) {
                        runCatching { image.asAndroidBitmap().copy(Bitmap.Config.HARDWARE, false)?.asImageBitmap() }.getOrNull() ?: image
                    }
                }
            }
    }
    // 0.19.0 (D230): the frame bench turns the strip by a few slices.
    LaunchedEffect(controller.slicesBenchSpin) {
        if (controller.slicesBenchSpin != 0 && n > 0) camera.target = camera.x + controller.slicesBenchSpin
    }
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        DebugLog.event("Wallpaper", "Slices picker: ${all.size + folderPicks.size} pictures (${folderPicks.size} from folders)")
        entrance.animateTo(1f, Motion.Tokens.default())
    }
    var panel by remember { mutableStateOf<SlicesPanel?>(null) }
    fun show(next: SliceFilter) {
        filter = next
        DebugLog.event("Wallpaper", "Slices picker: shows ${next.label ?: "everything"}")
    }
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
            delay(MotionScale.ms(CLOSE_MS).toLong().coerceAtLeast(220L)) // the pill is back by then (its spring does not follow the speed setting)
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
                    .clickable(remember { MutableInteractionSource() }, null) { if (panel != null) panel = null else controller.wallpaperSlices = false },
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
                val where = when {
                    n == 0 && filter.active -> "No pictures here"
                    n == 0 -> "No pictures yet. Add some in the library."
                    centred is SlicePick.Folder -> "${camera.centred(n) + 1} / $n · ${centred.folder.name}"
                    centred is SlicePick.Library && centred.item.id == library.current -> "${camera.centred(n) + 1} / $n · on now"
                    centred is SlicePick.Library && centred.item.favourite -> "${camera.centred(n) + 1} / $n · favourite"
                    else -> "${camera.centred(n) + 1} / $n"
                }
                SlicesText(listOfNotNull(where, filter.label).joinToString(" · "), 13)
            }
            // Nothing passes the filter: say so where the slices would be, with the way out.
            if (n == 0 && filter.active && panel == null) {
                Box(Modifier.align(Alignment.Center)) { SlicesChip("Show all pictures", false, accent) { show(SliceFilter()) } }
            }
            SlicesControls(
                sizes, panel, accent, filter, { panel = null },
                onRecent = {
                    panel = null
                    show(if (filter.show == SliceShow.RECENT) SliceFilter() else SliceFilter(SliceShow.RECENT))
                },
                onPanel = { panel = if (panel == it) null else it },
                onShuffle = {
                    panel = null
                    if (n > 1) camera.target = camera.x + (2..minOf(n - 1, 40).coerceAtLeast(2)).random()
                },
                onLibrary = {
                    controller.wallpaperSlices = false
                    controller.wallpaperStudio = true
                },
            ) { shown ->
                when (shown) {
                    SlicesPanel.FILTER -> {
                        val counts = remember(all, recent, folderPicks) {
                            SliceShow.entries.associateWith { kind ->
                                val f = SliceFilter(kind)
                                f.library(all, recent).size + folderPicks.count { f.folder(it.second) }
                            }
                        }
                        val colours = remember(all, folderPicks) {
                            val present = (all.mapNotNull { it.colour } + folderPicks.mapNotNull { it.second.colour }).map { WallpaperLibraryOps.familyOf(it) }.toSet()
                            ColourFamily.entries.filter { it in present }
                        }
                        SlicesFilterPanel(filter, counts, colours, accent) { show(it) }
                    }
                    SlicesPanel.ADJUST -> AdjustPanel(settings, accent, draft) { draft = it }
                }
            }
        }
    }
}

/**
 * The bar and the panel over it. The bar sits close under the slices, wherever the settings put them; with a panel open it
 * goes down to the bottom, so the panel covers as little of the slices as it can.
 */
@Composable
internal fun SlicesControls(
    sizes: SliceSizes,
    panel: SlicesPanel?,
    accent: Color,
    filter: SliceFilter,
    onClosePanel: () -> Unit,
    onRecent: () -> Unit,
    onPanel: (SlicesPanel) -> Unit,
    onShuffle: () -> Unit,
    onLibrary: () -> Unit,
    content: @Composable ColumnScope.(SlicesPanel) -> Unit,
) {
    CompositionLocalProvider(LocalControls provides slicesControls(accent)) { BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        val lowest = maxHeight - SlicesBarHeight - 14.dp
        val underSlices = maxHeight * (sizes.centreY + sizes.heightShare / 2f)
        // In the middle of the space left, but never more than 40 dp from the slices.
        val free = (lowest + 14.dp - underSlices).coerceAtLeast(0.dp)
        val rest = (underSlices + minOf(free / 2, 40.dp)).coerceAtMost(lowest)
        val top by animateDpAsState(if (panel != null) lowest else rest, spring(0.86f, 420f), label = "slicesBar")
        Presence(panel, onClose = onClosePanel) { shown ->
            val surface = slicesSurface(panel = true)
            CompositionLocalProvider(LocalSlicesInk provides surface.ink) { Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 12.dp, end = 12.dp, bottom = SlicesBarHeight + 24.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .then(surface.modifier)
                        // Swallows taps beside its controls; not a button itself (to a screen reader it was one big one).
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) { content(shown) }
            } }
        }
        SlicesBar(
            filter, panel, accent, onRecent, { onPanel(SlicesPanel.FILTER) }, onShuffle, onLibrary, { onPanel(SlicesPanel.ADJUST) },
            Modifier.align(Alignment.TopCenter).offset { IntOffset(0, top.roundToPx()) }.padding(horizontal = 12.dp),
        )
    } }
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

/** Adjust: every number of the picker and what a tap does, saved as the real settings. */
@Composable
internal fun ColumnScope.AdjustPanel(
    settings: SettingsStore,
    accent: Color,
    draft: Pair<IntSetting, Int>?,
    setDraft: (Pair<IntSetting, Int>?) -> Unit,
) {
    // Read so the panel follows a reset, or a change made in Settings, at once.
    settings.values.collectAsState().value
    val color = LocalSlicesInk.current
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((i, name) in listOf("Slices", "Look", "Tap").withIndex()) {
            SlicesChip(name, i == tab, accent) { tab = i }
        }
        Spacer(Modifier.weight(1f))
        GlassButton("Reset", color, emphasis = ControlEmphasis.Secondary, contentDescription = "Put every Slices setting back") {
            AllSlicesSettings.forEach { settings.reset(it) }
            settings.reset(LauncherSettings.SlicesListAt)
            DebugLog.event("Wallpaper", "Slices picker: settings reset from Adjust")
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
                    SlicesText("My transitions (${list.size}): tap to add or take out", 13, FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    TransitionChips(list, accent, color) { settings.set(LauncherSettings.SlicesTransitionList, it) }
                    Spacer(Modifier.height(10.dp))
                }
                IntRow(LauncherSettings.SlicesSpeed, current(LauncherSettings.SlicesSpeed), accent, color, setDraft) { settings.set(LauncherSettings.SlicesSpeed, it) }
            }
        }
    }
}

@Composable
private fun IntRow(s: IntSetting, value: Int, accent: Color, color: Color, setDraft: (Pair<IntSetting, Int>?) -> Unit, save: (Int) -> Unit) {
    var dragged by remember(s) { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SlicesText(s.title, 13, FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            SlicesText("$value ${s.unit}".trim(), 13, color = color.copy(alpha = 0.85f))
        }
        val steps = ((s.max - s.min) / s.step - 1).coerceIn(0, 200)
        ThemeSlider(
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
            accent = accent,
            ink = color,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = s.title },
        )
    }
}

@Composable
private fun ChoiceRow(s: ChoiceSetting, value: String, accent: Color, color: Color, short: (String) -> String, save: (String) -> Unit) {
    SlicesText(s.title, 13, FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    val scroll = rememberScrollState()
    Row(Modifier.fadeSides(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((key, label) in s.options) {
            SlicesChip(short(key), key == value, accent, label) { save(key) }
        }
    }
    Spacer(Modifier.height(10.dp))
}

/** Every transition; those in the list are lit and numbered in their order. */
@Composable
private fun TransitionChips(list: List<String>, accent: Color, color: Color, save: (List<String>) -> Unit) {
    val styles = remember { WallpaperTransitions.styles.filter { it != "none" } }
    // Three rows that scroll together, so all of them fit in the panel.
    val scroll = rememberScrollState()
    Row(Modifier.fadeSides(scroll).horizontalScroll(scroll)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in styles.chunked((styles.size + 2) / 3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (style in row) {
                        val at = list.indexOf(style)
                        SlicesChip(
                            if (at >= 0) "${at + 1}. ${WallpaperTransitions.label(style)}" else WallpaperTransitions.label(style),
                            at >= 0, accent,
                        ) { save(if (at >= 0) list - style else list + style) }
                    }
                }
            }
        }
    }
}

private val APPLY_SHORT: (String) -> String = { when (it) { "auto" -> "As set"; "home" -> "Home"; "lock" -> "Lock"; else -> "Both" } }
private val MODE_SHORT: (String) -> String = { when (it) { "fixed" -> "One"; "list" -> "My list"; "shuffle" -> "Shuffled"; else -> "Any, random" } }

private const val PREFETCH = 6
private const val KEEP = 24
private const val STORM_SLICES_PER_SECOND = 8f

/** How long the picker takes to leave before the transition takes its picture of the screen. */
private const val CLOSE_MS = 260
