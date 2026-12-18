package dev.liquid.launcher.feature.home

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import dev.liquid.launcher.core.settings.LauncherSettings
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

/*
 * 0.18.0 (Phase 4): the Slices wallpaper picker, skwd-wall's Slices view (liixini/skwd-wall, MIT, Copyright (c)
 * 2025-2026 liixini; the strip is SliceStrip.kt) over a blurred, live picture of the slice in the middle. Opened from
 * the home menu's Wallpaper (Settings › Wallpaper › "Wallpaper from the home menu": Slices or the strip) and from
 * Settings › Wallpaper.
 *
 * - Every picture of the library and the newest of the linked folders (the Vault's too), the current one in the middle.
 * - Colour chips at the top filter by the picture's main colour (the library already knows it, 0.16.0).
 * - Thumbnails come from the library's own cache (memory and disk), loaded six either side of the middle and dropped
 *   past 24, so 200 pictures hold about 49 thumbnails at most. While the strip flies (over 8 slices a second: skwd's
 *   STORM_CUTOFF) nothing is loaded; it catches up when it slows.
 * - Tap the slice in the middle: the apply sheet, with Home, Lock or Both, the transition (or Random) and its speed.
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

/** The colour chips: a hue range each (degrees), and grey for the pictures with little colour. */
private enum class HueChip(val label: String, val from: Float, val to: Float, val swatch: Color) {
    ALL("All", 0f, 360f, Color.Transparent),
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
}

/** How a picture is applied from the sheet. */
internal enum class SliceTarget(val label: String) { HOME("Home"), LOCK("Lock"), BOTH("Both") }

private val SpeedChoices = listOf("Fast" to 0.6f, "Standard" to 1f, "Slow" to 1.6f)

@Composable
internal fun SlicesPicker(glass: GlassConfig, lightBackground: Boolean, backdrop: Backdrop, controller: HomeController) {
    val data = controller.data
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
                    if (image != null) thumbs[pick.key] = image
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
    var sheetFor by remember { mutableStateOf<SlicePick?>(null) }
    val wobble = data.settings.get(LauncherSettings.PressWobble) > 0

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = entrance.value.coerceIn(0f, 1f) },
    ) {
        // The live preview: the picture in the middle, blurred, filling the screen; a darker veil keeps the text legible.
        val centreKey = if (n == 0) null else picks[camera.centred(n)].key
        Crossfade(centreKey?.let { thumbs[it] }, animationSpec = tween(MotionScale.ms(260)), label = "slicesPreview") { image ->
            if (image != null) {
                Image(image, null, Modifier.fillMaxSize().blur(36.dp), contentScale = ContentScale.Crop)
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)).clickable(remember { MutableInteractionSource() }, null) { controller.wallpaperSlices = false })
        SliceStrip(
            n, { i -> picks.getOrNull(i)?.let { thumbs[it.key] } }, camera, SliceSizes(), accent, wobble, if (wobble) 0.45f else 1f,
            { entrance.value }, "Wallpapers, $n pictures; swipe to slide, tap the middle one to apply it",
            onFocusTap = { i -> sheetFor = picks.getOrNull(i) },
            modifier = Modifier.fillMaxSize(),
        )
        // Top: the colour chips and where you are.
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (chips.size > 2) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in chips) HueChipView(c, c == chip, accent, color) { chip = c }
                }
                Spacer(Modifier.height(10.dp))
            }
            val centred = if (n == 0) null else picks[camera.centred(n)]
            Text2(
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
        // Bottom: shuffle and the library.
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassButton("Shuffle", color, Modifier.weight(1f), icon = LauncherIcons.Shuffle) {
                if (n > 0) camera.target = camera.x + (2..minOf(n - 1, 40).coerceAtLeast(2)).random()
            }
            GlassButton("Library and more", color, Modifier.weight(1.4f), icon = LauncherIcons.Image) {
                controller.wallpaperSlices = false
                controller.wallpaperStudio = true
            }
        }
        // The apply sheet.
        Presence(sheetFor, onClose = { sheetFor = null }) { pick ->
            ApplySheet(pick, glass, lightBackground, backdrop, controller, accent) { sheetFor = null }
        }
    }
}

@Composable
private fun ApplySheet(
    pick: SlicePick,
    glass: GlassConfig,
    lightBackground: Boolean,
    backdrop: Backdrop,
    controller: HomeController,
    accent: Color,
    close: () -> Unit,
) {
    val data = controller.data
    val color = sheetContentColor(glass, lightBackground)
    var target by remember { mutableStateOf(if (Wallpapers.lockToo(data)) SliceTarget.BOTH else SliceTarget.HOME) }
    val styles = remember { listOf("random") + WallpaperTransitions.styles.filter { it != "none" } }
    var style by remember { mutableStateOf(data.settings.get(LauncherSettings.WallpaperTransition)) }
    var speed by remember { mutableStateOf(1f) }
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { close() }) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(12.dp)
                .sheetSurface(backdrop, shape, glass, lightBackground)
                .clip(shape)
                .clickable(remember { MutableInteractionSource() }, null) { }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text2("Apply to", color, 13, FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in SliceTarget.entries) ChoiceChip(t.label, t == target, accent, color) { target = t }
            }
            if (target != SliceTarget.LOCK) {
                Text2("Transition", color, 13, FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (s in styles) ChoiceChip(WallpaperTransitions.label(s), s == style, accent, color) { style = s }
                }
                Text2("Speed", color, 13, FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, factor) in SpeedChoices) ChoiceChip(label, factor == speed, accent, color) { speed = factor }
                }
            }
            GlassButton("Apply", color, Modifier.fillMaxWidth(), icon = LauncherIcons.Check, emphasis = ControlEmphasis.Main, accent = accent) {
                close()
                controller.wallpaperSlices = false
                val wallpaperPick = when (pick) {
                    is SlicePick.Library -> WallpaperPick.Library(pick.item)
                    is SlicePick.Folder -> {
                        if (pick.folder.vault && dev.liquid.launcher.core.data.VaultLink.paused(controller.context)) {
                            controller.notice(dev.liquid.launcher.core.common.NoticeKind.Wallpaper, "Liquid Vault is paused", "This picture comes back when the Vault does")
                            return@GlassButton
                        }
                        WallpaperPick.External(android.net.Uri.parse(pick.uri), pick.folder.name)
                    }
                }
                DebugLog.event("Wallpaper", "Slices picker: apply to ${target.label}, transition $style, speed ×$speed")
                when (target) {
                    SliceTarget.LOCK -> controller.applyLockWallpaper(wallpaperPick)
                    else -> controller.applyWallpaper(
                        wallpaperPick, style = WallpaperTransitions.resolve(style), lengthScale = speed, lock = target == SliceTarget.BOTH,
                    )
                }
            }
        }
    }
}

@Composable
private fun HueChipView(chip: HueChip, on: Boolean, accent: Color, color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (on) accent.copy(alpha = 0.32f) else Color.Black.copy(alpha = 0.38f))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on; contentDescription = "Colour: ${chip.label}" }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (chip != HueChip.ALL) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(chip.swatch))
            Spacer(Modifier.size(6.dp))
        }
        Text2(chip.label, color, 13, if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun ChoiceChip(label: String, on: Boolean, accent: Color, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (on) accent.copy(alpha = 0.32f) else color.copy(alpha = 0.10f))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text2(label, color, 14, if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Text2(text: String, color: Color, size: Int, weight: FontWeight = FontWeight.Normal) {
    androidx.compose.material3.Text(
        text,
        style = TextStyle(
            fontFamily = HomeTheme.font, color = color, fontSize = size.sp, fontWeight = weight,
            // A soft shadow keeps white text legible over a bright picture.
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), blurRadius = 6f),
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private const val PREFETCH = 6
private const val KEEP = 24
private const val STORM_SLICES_PER_SECOND = 8f
