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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as onClickAction
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquid.launcher.core.data.ColourFamily
import dev.liquid.launcher.core.data.PictureKind
import dev.liquid.launcher.core.data.WallpaperItem
import dev.liquid.launcher.core.data.WallpaperLibraryOps
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons

/*
 * 0.20.0 (D237): the Slices picker's controls: one bar under the slices (Recent, Filter, Shuffle, Library, Adjust) and
 * the filter's panel. Nothing here reads the controller, so the picture tests draw it alone.
 *
 * A dark tint, not live glass: the strip moves right behind it, and on the phone the full glass had 12 % of its frames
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

    /** Pictures of linked folders are not described (no colour, not known as videos), so only these two show them. */
    val folders: Boolean get() = colour == null && (show == SliceShow.ALL || show == SliceShow.FOLDERS)
}

internal enum class SlicesPanel { FILTER, ADJUST }

private val BarTint = Color.Black.copy(alpha = 0.72f)

/** Denser than the bar: the frame of the slice in the middle showed through the text. */
private val PanelTint = Color.Black.copy(alpha = 0.88f)
private val PanelEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.08f)))

/** The bar and the panels: black at 72 % or more (white text over 4.5:1 on any picture) with a lit top edge. */
internal fun Modifier.slicesSurface(shape: Shape, panel: Boolean = false): Modifier =
    clip(shape).background(if (panel) PanelTint else BarTint, shape).border(1.dp, PanelEdge, shape)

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
    Row(
        modifier.widthIn(max = 420.dp).fillMaxWidth().height(SlicesBarHeight).slicesSurface(RoundedCornerShape(34.dp)).padding(6.dp),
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
    }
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
    val shape = RoundedCornerShape(28.dp)
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .height(SlicesBarHeight - 12.dp)
            .clip(shape)
            .background(if (on) accent.copy(alpha = 0.55f) else Color.Transparent, shape)
            .clickable(interaction, androidx.compose.material3.ripple(color = Color.White), onClick = onClick)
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
            LauncherIcon(icon, contentDescription = null, tint = Color.White, size = 22.dp)
            // The colour being shown, as a small dot on the icon.
            if (mark != null) {
                Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(Color(mark.swatch), CircleShape).border(1.dp, Color.White, CircleShape))
            }
        }
        SlicesText(label, 11, if (on) FontWeight.SemiBold else FontWeight.Medium)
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
                            .border(2.5.dp, if (on) Color.White else Color.Transparent, CircleShape)
                            .padding(5.dp)
                            .background(Color(c.swatch), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SlicesChip(label: String, on: Boolean, accent: Color, description: String? = null, onClick: () -> Unit) {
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
internal fun SlicesText(text: String, size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Color.White) {
    Text(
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
