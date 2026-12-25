package dev.liquid.launcher.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.settings.SettingsEntry

/*
 * 0.21.0 (D244): the first screen of Settings. It answers three questions, in this order: what does my phone look like now
 * (the small live home screen, with the things changed most beside it), is the redirect working (one line, more on a
 * tap), and where do I go (eight tiles that say how each place is set, not what it could hold).
 */

/** A place the hero links to. */
internal class HeroLink(val label: String, val icon: Int, val accent: Color, val open: () -> Unit)

/** The live home screen, and beside it Remix and the [links]. [remixed]: the name of the mood on now, until it is kept or undone. */
@Composable
internal fun HomeHero(
    look: String,
    detail: String,
    remixed: String?,
    links: List<HeroLink>,
    onPhone: () -> Unit,
    onRemix: () -> Unit,
    onUndo: () -> Unit,
    onKeep: () -> Unit,
    phone: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(lerp(scheme.surfaceContainer, scheme.primary, 0.20f), scheme.surfaceContainer)))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 112.dp, height = 244.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceContainerHighest)
                .border(2.dp, scheme.onSurface.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                .clickable(onClickLabel = "Go to the home screen", role = Role.Button, onClick = onPhone),
        ) { phone() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(look, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.primary)
                    .clickable(role = Role.Button, onClick = onRemix)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                LauncherIcon(LauncherIcons.Shuffle, contentDescription = null, tint = scheme.onPrimary, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(if (remixed == null) "Remix" else "Again", color = scheme.onPrimary, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            }
            AnimatedVisibility(remixed != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Undo", Modifier.weight(1f), onUndo)
                    SoftButton("Keep", Modifier.weight(1f), onKeep)
                }
            }
            Spacer(Modifier.height(8.dp))
            for (row in links.chunked(2)) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { LinkTile(it, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SoftButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
}

@Composable
private fun LinkTile(link: HeroLink, modifier: Modifier) {
    val dark = darkSettings()
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClick = link.open)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LauncherIcon(link.icon, contentDescription = null, tint = if (dark) link.accent else lerp(link.accent, Color.Black, 0.28f), size = 20.dp)
        Text(link.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The redirect in one line; a tap opens what it saw and its buttons ([more]). */
@Composable
internal fun StatusLine(ok: Boolean, title: String, note: String, startOpen: Boolean = false, more: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    val turn by animateFloatAsState(if (open) 90f else 0f, tween(200), label = "statusChevron")
    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClickLabel = if (open) "Show less" else "Show more") { open = !open }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(ok = ok)
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            LauncherIcon(
                LauncherIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = turn },
            )
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), content = more)
        }
    }
}

/** The eight places as tiles, two across: icon, name, and how it is set [now]. */
@Composable
internal fun EntryTiles(now: (SettingsEntry) -> String, open: (SettingsEntry) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsEntry.entries.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { c, entry ->
                    Box(Modifier.weight(1f).staggerIn(r * 2 + c)) { EntryTile(entry, now(entry)) { open(entry) } }
                }
            }
        }
    }
}

@Composable
private fun EntryTile(entry: SettingsEntry, now: String, open: () -> Unit) {
    val accent = entryAccent(entry)
    val base = MaterialTheme.colorScheme.surfaceContainer
    Column(
        Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(lerp(base, accent, if (darkSettings()) 0.20f else 0.14f), base)))
            .clickable(role = Role.Button, onClick = open)
            .padding(14.dp),
    ) {
        IconTile(entryIcon(entry), accent, Modifier.flight("entry:${entry.name}"))
        Spacer(Modifier.weight(1f))
        // The two long names in short: a tile has half the width of a row.
        val name = when (entry) {
            SettingsEntry.DRAWER -> "Drawer, search"
            SettingsEntry.WALLPAPER -> "Wallpaper"
            else -> entry.title
        }
        Text(name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(now, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The options changed last, one tap each. */
@Composable
internal fun RecentChips(items: List<Triple<String, Int, Color>>, open: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, (title, icon, accent) ->
            Row(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable(role = Role.Button) { open(i) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LauncherIcon(icon, contentDescription = null, tint = if (darkSettings()) accent else lerp(accent, Color.Black, 0.28f), size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}
