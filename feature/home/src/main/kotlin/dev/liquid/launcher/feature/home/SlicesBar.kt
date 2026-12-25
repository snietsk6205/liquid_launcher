package dev.liquid.launcher.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as onClickAction
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquid.launcher.core.data.ColourFamily
import dev.liquid.launcher.core.data.PictureKind
import dev.liquid.launcher.core.data.RememberedImage
import dev.liquid.launcher.core.data.WallpaperItem
import dev.liquid.launcher.core.data.WallpaperLibraryOps
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons

/*
 * 0.20.0 (D237): the Slices picker's controls: one bar under the slices (Recent, Filter, Shuffle, Library, Adjust) and
 * the filter's panel. Nothing here reads the controller, so the picture tests draw it alone.
 *
 * 0.21.0 (D242): in the Theme lab's colours, outlines, materials and font. A solid tint, not live glass: the strip moves right behind it, and on the phone the full glass had 12 % of its frames
 * late where the tint had none (diagnostics of 2026-12-24).
 */

/** Which pictures the picker shows. [RECENT] is in the order they were used, the others as the library has them. */
internal enum class SliceShow(val label: String) {
    ALL("All"), RECENT("Recent"), FAVOURITES("Favourites"), STILL("Pictures"), VIDEO("Videos"), FOLDERS("Folders")
}

internal data class SliceFilter(val show: SliceShow = SliceShow.ALL, val colour: ColourFamily? = null) {
    val active: Boolean get() = show != SliceShow.ALL || colour != null

    /** "Recent · Blue", or null when everything shows. */
    val label: String? get() = listOfNotNull(show.label.takeIf { show != SliceShow.ALL }, colour?.label).joinToString(" · ").ifEmpty { null }

    /** The library's pictures this filter keeps. [all] and [recent] come in their own order. */
    fun library(all: List<WallpaperItem>, recent: List<WallpaperItem>): List<WallpaperItem> {
        val from = when (show) {
            SliceShow.RECENT -> recent
            SliceShow.FAVOURITES -> all.filter { it.favourite }
            SliceShow.FOLDERS -> emptyList()
            else -> all
        }
        val kind = when (show) {
            SliceShow.STILL -> PictureKind.STILL
            SliceShow.VIDEO -> PictureKind.VIDEO
            else -> null
        }
        return WallpaperLibraryOps.filtered(from, colour, null, kind)
    }

    /** The linked folders' pictures this filter keeps: with "All" and "Folders", in its colour (known since 0.21.0). */
    fun folder(image: RememberedImage): Boolean =
        (show == SliceShow.ALL || show == SliceShow.FOLDERS) && (colour == null || image.colour?.let { WallpaperLibraryOps.familyOf(it) } == colour)
}

internal enum class SlicesPanel { FILTER, ADJUST }

private val BarTint = Color.Black.copy(alpha = 0.72f)

/** Denser than the bar: the frame of the slice in the middle showed through the text. */
private val PanelTint = Color.Black.copy(alpha = 0.88f)
private val PanelEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.08f)))

/** How solid a theme's colour is made here: nothing behind it is blurred, and any picture can be there. */
private const val ThemedBar = 0.9f
private const val ThemedPanel = 0.95f

/** 0.21.0 (D242): the colour of text and icons on the picker's bar and panels, from the theme; white without one. */
internal val LocalSlicesInk = androidx.compose.runtime.compositionLocalOf { Color.White }

/** The surface of the bar or a panel: how it is drawn, its outline, and the colour that reads on it. */
internal class SlicesSurface(val modifier: Modifier, val shape: Shape, val ink: Color)

/**
 * 0.21.0 (D242): the bar as the theme's pills and the panels as its sheets (the Theme lab's colours, gradient, material,
 * picture, outline and border), made solid instead of frosted: the strip moves right behind them. Without a theme,
 * black at 72 % or more (white text over 4.5:1 on any picture) with a lit top edge.
 */
@Composable
internal fun slicesSurface(panel: Boolean): SlicesSurface {
    val fallback = RoundedCornerShape(if (panel) 28.dp else 34.dp)
    val theme = currentTheme
    if (theme == null) {
        return SlicesSurface(Modifier.clip(fallback).background(if (panel) PanelTint else BarTint, fallback).border(1.dp, PanelEdge, fallback), fallback, Color.White)
    }
    val accent = HomeTheme.accent
    val board = theme.board
    val space = theme.space
    if (panel && board != null) {
        // Never narrower than a sheet's own corners, so chips stay inside them.
        val shape = themeOutline(board.shape, board.cornerDp.coerceIn(0, 34))
        val fill = Color(board.background).let { it.copy(alpha = maxOf(it.alpha, ThemedPanel)) }
        val ink = readsOn(Color(board.text), fill)
        val modifier = Modifier
            .clip(shape)
            .themedFace(theme, fill, ink, accent, shape)
            .then(board.gradient?.let { g -> Modifier.boardGradient(g, shape) } ?: Modifier)
            .boardPicture(shape)
            .border(1.dp, ink.copy(alpha = 0.14f), shape)
        return SlicesSurface(modifier, shape, ink)
    }
    val kind = if (panel) theme.card ?: theme.button else space ?: theme.button
    val shape = themeOutline(kind.shape, if (panel) kind.cornerDp.coerceIn(0, 34) else kind.cornerDp)
    val fill = Color(kind.fill).let { it.copy(alpha = maxOf(it.alpha, ThemedBar)) }
    val ink = readsOn(Color(kind.text), fill)
    var modifier = Modifier.clip(shape).themedFace(theme, fill, ink, accent, shape)
    val border = kind.border
    modifier = if (border != null && kind.borderWidthDp > 0.01f) modifier.border(kind.borderWidthDp.dp, Color(border), shape)
    else modifier.border(1.dp, ink.copy(alpha = 0.14f), shape)
    return SlicesSurface(modifier, shape, ink)
}

/** A button of the bar: the bar's own outline, 6 dp further in, so it never sticks out of a round end. */
private fun slicesItemShape(theme: dev.liquid.launcher.core.data.LiquidTheme): Shape =
    (theme.space ?: theme.button).let { themeOutline(it.shape, (it.cornerDp.coerceAtMost(34) - 6).coerceAtLeast(0)) }

/** [fill] with the grain and edge of the theme's material (paper, metal, ink…), flat: a bar has no key's skirt under it. */
private fun Modifier.themedFace(theme: dev.liquid.launcher.core.data.LiquidTheme, fill: Color, ink: Color, accent: Color, shape: Shape): Modifier {
    val material = theme.material?.takeIf { !it.plain }?.copy(bevelDp = 0f, topInsetDp = 0f, softShadow = 0f) ?: return background(fill)
    // The paper is drawn once and kept: the bar is drawn again on every frame the strip moves.
    return drawWithCache { onDrawBehind { drawMaterialFace(material, fill, ink, accent, shape, 0f) } }
}

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return if (x > y) x / y else y / x
}

/**
 * The controls of the bar and its panels: the theme's, but where its chosen chip is nearly the colour of the sheet it would
 * lie on (dark on dark, the default theme: on the wallpaper it stands out by its glass), it takes the accent, so what is
 * chosen and how far a slider is can be seen.
 */
@Composable
internal fun slicesControls(accent: Color): ControlEnv? {
    val env = LocalControls.current
    val theme = env?.theme ?: return env
    return remember(env, accent) {
        val under = listOfNotNull(theme.board?.background, (theme.space ?: theme.button).fill).map { Color(it).copy(alpha = 1f) }
        val active = Color(theme.chip.active).copy(alpha = 1f)
        if (under.all { contrast(active, it) >= 1.6f }) return@remember env
        val on = accent.copy(alpha = 1f)
        ControlEnv(env.look, env.glass, env.backdrop, env.redraw, theme.copy(chip = theme.chip.copy(active = on.toArgb().toLong() and 0xFFFFFFFFL, activeText = readsOn(Color.White, on).toArgb().toLong() and 0xFFFFFFFFL)))
    }
}

/** The theme's own text colour where it reads on [fill], else near-black or white. */
internal fun readsOn(text: Color, fill: Color): Color {
    val solid = fill.copy(alpha = 1f)
    val own = text.copy(alpha = 1f)
    if (contrast(own, solid) >= 4.5f) return own
    val dark = Color(0xFF16181C)
    return if (contrast(dark, solid) > contrast(Color.White, solid)) dark else Color.White
}

/** The sides of a scrolling row fade out where there is more to see, so chips are never cut off hard. */
internal fun Modifier.fadeSides(state: androidx.compose.foundation.ScrollState, width: androidx.compose.ui.unit.Dp = 22.dp): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val w = width.toPx()
        val left = (state.value / w).coerceIn(0f, 1f)
        val right = ((state.maxValue - state.value) / w).coerceIn(0f, 1f)
        if (left > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - left), Color.Black), endX = w), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        if (right > 0f) {
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - right)), startX = size.width - w, endX = size.width), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
    }

internal val SlicesBarHeight = 68.dp

@Composable
internal fun SlicesBar(
    filter: SliceFilter,
    panel: SlicesPanel?,
    accent: Color,
    onRecent: () -> Unit,
    onFilter: () -> Unit,
    onShuffle: () -> Unit,
    onLibrary: () -> Unit,
    onAdjust: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surface = slicesSurface(panel = false)
    CompositionLocalProvider(LocalSlicesInk provides surface.ink) { Row(
        modifier.widthIn(max = 420.dp).fillMaxWidth().height(SlicesBarHeight).then(surface.modifier).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val recent = filter.show == SliceShow.RECENT
        // Recent has its own button, so it alone does not light Filter.
        val filtered = filter.colour != null || (filter.active && !recent)
        val item = Modifier.weight(1f)
        BarItem(LauncherIcons.Schedule, "Recent", if (recent) "Recent, showing; tap for all pictures" else "Recent pictures", recent, accent, item, onClick = onRecent)
        BarItem(
            LauncherIcons.Filter, "Filter", if (filtered) "Filter, on: ${filter.label}" else "Filter by kind or colour",
            filtered || panel == SlicesPanel.FILTER, accent, item, mark = filter.colour, onClick = onFilter,
        )
        BarItem(LauncherIcons.Shuffle, "Shuffle", "Shuffle", false, accent, item, onClick = onShuffle)
        BarItem(LauncherIcons.Image, "Library", "Library and more", false, accent, item, onClick = onLibrary)
        BarItem(LauncherIcons.Tune, "Adjust", "Slices settings: sizes, place, blur and what a tap does", panel == SlicesPanel.ADJUST, accent, item, onClick = onAdjust)
    } }
}

@Composable
private fun BarItem(
    icon: Int,
    label: String,
    description: String,
    on: Boolean,
    accent: Color,
    modifier: Modifier,
    mark: ColourFamily? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val env = LocalControls.current
    val theme = env?.theme
    // 0.21.0: on, it is the theme's chosen chip, as a tag in the drawer; off, only its icon and name.
    val chip = if (theme != null && on) themedSurface(env, theme, theme.chip, themeShape(theme.chip), ControlEmphasis.Selected, null, false, slicesItemShape(theme)) else null
    val shape: Shape = if (theme != null) slicesItemShape(theme) else RoundedCornerShape(28.dp)
    val ink = chip?.content ?: LocalSlicesInk.current
    Column(
        modifier
            .height(SlicesBarHeight - 12.dp)
            .themePress(interaction, theme, env?.look ?: ControlLook())
            .then(chip?.modifier ?: Modifier)
            .clip(shape)
            .background(if (on && theme == null) accent.copy(alpha = 0.55f) else Color.Transparent, shape)
            .clickable(interaction, androidx.compose.material3.ripple(color = ink), onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                selected = on
                onClickAction { onClick(); true }
            },
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            LauncherIcon(icon, contentDescription = null, tint = ink, size = 22.dp)
            // The colour being shown, as a small dot on the icon.
            if (mark != null) {
                Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(Color(mark.swatch), CircleShape).border(1.dp, Color.White, CircleShape))
            }
        }
        SlicesText(label, 11, if (on) FontWeight.SemiBold else FontWeight.Medium, ink)
    }
}

/** What to show and in which colour. [counts]: how many pictures each kind has; a kind or colour with none is left out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.SlicesFilterPanel(
    filter: SliceFilter,
    counts: Map<SliceShow, Int>,
    colours: List<ColourFamily>,
    accent: Color,
    onChange: (SliceFilter) -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        SlicesText("Show", 14, FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        if (filter.active) {
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button) { onChange(SliceFilter()) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { SlicesText("Clear", 14, FontWeight.SemiBold) }
        }
    }
    // Large text wraps the chips onto more rows than the panel is tall.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (show in SliceShow.entries) {
                val count = counts[show] ?: 0
                if (count == 0 && show != SliceShow.ALL && show != filter.show) continue
                SlicesChip("${show.label}  $count", show == filter.show, accent, "${show.label}, $count") { onChange(filter.copy(show = show)) }
            }
        }
        if (colours.size > 1) {
            Spacer(Modifier.height(14.dp))
            SlicesText("Colour", 14, FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { // the dots line up with the chips
                for (c in colours) {
                    val on = c == filter.colour
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            // A second tap on the colour shows every colour again.
                            .clickable { onChange(filter.copy(colour = if (on) null else c)) }
                            .clearAndSetSemantics {
                                contentDescription = "Colour: ${c.label}"
                                role = Role.RadioButton
                                selected = on
                                onClickAction { onChange(filter.copy(colour = if (on) null else c)); true }
                            }
                            .padding(5.dp)
                            .border(2.5.dp, if (on) LocalSlicesInk.current else Color.Transparent, CircleShape)
                            .padding(5.dp)
                            .background(Color(c.swatch), CircleShape)
                            .border(1.dp, LocalSlicesInk.current.copy(alpha = 0.35f), CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SlicesChip(label: String, on: Boolean, accent: Color, description: String? = null, onClick: () -> Unit) {
    if (LocalControls.current?.theme != null) {
        // 0.21.0 (D242): the Theme lab's chip, in a row 48 dp high so it is as easy to hit.
        Box(
            Modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) { }.clearAndSetSemantics {
                contentDescription = description ?: label
                role = Role.RadioButton
                selected = on
                onClickAction { onClick(); true }
            },
            contentAlignment = Alignment.Center,
        ) { ThemeChip(label, on, height = 40.dp, onClick = onClick) }
        return
    }
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (on) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description ?: label
                role = Role.RadioButton
                selected = on
                onClickAction { onClick(); true }
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        SlicesText(label, 14, if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun SlicesText(text: String, size: Int, weight: FontWeight = FontWeight.Normal, color: Color = LocalSlicesInk.current) {
    val theme = currentTheme
    Text(
        text,
        style = TextStyle(
            fontFamily = theme?.fontId?.takeIf { it.isNotBlank() }?.let { HomeTheme.fontFor(it) } ?: HomeTheme.font,
            color = color, fontSize = (size * (theme?.fontScale ?: 1f)).sp, fontWeight = if (theme?.boldLabels == true) FontWeight.Bold else weight,
            // A soft shadow keeps light text legible over a bright picture; dark text sits on a light, solid bar.
            shadow = if (color.luminance() > 0.5f) androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f) else null,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
