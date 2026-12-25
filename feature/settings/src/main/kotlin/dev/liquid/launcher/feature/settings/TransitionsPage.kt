package dev.liquid.launcher.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore

/*
 * 0.21.0 (D244, D245): the two pages of Settings that are shown rather than told. Transitions: the picked one plays at the top
 * between two of your own wallpapers, and every other is a small picture held at its best moment; a tap picks it. Magic:
 * four small phones, each doing what its option does.
 */

/** Pages whose picture at the top is not the home screen but a stage of their own. */
internal val stagePages = setOf("transitions", "magic")

/** Options an editor draws itself, so they are not listed again under it. */
internal val drawnByEditor = setOf(LauncherSettings.WallpaperTransition.key)

@Composable
internal fun PageStage(surface: String, store: SettingsStore) {
    if (surface == "transitions") TransitionStage(store) else MagicRow(store)
}

@Composable
private fun TransitionStage(store: SettingsStore) {
    val values by store.values.collectAsStateCompat()
    values.size
    val style = store.get(LauncherSettings.WallpaperTransition)
    val label = LauncherSettings.WallpaperTransition.labelOf(style)
    val context = LocalContext.current
    Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        key(style) {
            SettingsPreviews.transitionTile?.invoke(style, true, Modifier.fillMaxHeight().aspectRatio(0.545f).clip(RoundedCornerShape(18.dp)))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label.substringBefore(": "), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
            val about = label.substringAfter(": ", "").replaceFirstChar { it.uppercase() }
            if (about.isNotEmpty()) BodyText(about, Modifier.padding(top = 4.dp))
            if (style != "none") {
                Spacer(Modifier.height(12.dp))
                val accent = screenAccent()
                Row(
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.22f))
                        .clickable(role = Role.Button) { openOnHome(context, "tryTransition") }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LauncherIcon(LauncherIcons.Home, contentDescription = null, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Play it full screen", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun MagicRow(store: SettingsStore) {
    val values by store.values.collectAsStateCompat()
    values.size
    val s = LauncherSettings
    val sun = store.get(s.MagicSun)
    val tilt = store.get(s.MagicTilt)
    val charge = store.get(s.MagicCharge)
    val unlock = store.get(s.MagicUnlock)
    val stages = listOf(
        Stage("sun", "Sun", if (sun) "on" else "off", store.get(s.MagicSunStrength) / 100f),
        Stage("tilt", "Tilt", if (tilt > 0) "on" else "off", tilt / 100f),
        Stage("charge", "Plug in", charge, 1f),
        Stage("unlock", "Unlock", unlock, 1f),
    )
    Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (stage in stages) {
            val on = stage.option != "off"
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    SettingsPreviews.magicTile?.invoke(
                        stage.kind, stage.option, stage.amount,
                        Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).semantics { contentDescription = stage.label + if (on) ": on" else ": off" },
                    )
                }
                Text(
                    stage.label + if (on) "" else " · off",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

private class Stage(val kind: String, val label: String, val option: String, val amount: Float)

/** Every transition as a small picture of itself; the picked one ringed (it plays at the top). */
@Composable
internal fun TransitionsEditor(store: SettingsStore) {
    val values by store.values.collectAsStateCompat()
    values.size
    val picked = store.get(LauncherSettings.WallpaperTransition)
    TransitionGrid(picked) { store.set(LauncherSettings.WallpaperTransition, it) }
}

@Composable
internal fun TransitionGrid(picked: String, pick: (String) -> Unit) {
    val tile = SettingsPreviews.transitionTile ?: return
    val accent = screenAccent()
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        val across = (maxWidth / 84.dp).toInt().coerceIn(3, 6)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in LauncherSettings.WallpaperTransition.options.chunked(across)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((id, label) in row) {
                        val on = id == picked
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(shape)
                                .clickable(role = Role.RadioButton) { pick(id) }
                                .semantics(mergeDescendants = true) {
                                    selected = on
                                    contentDescription = label
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(0.74f), contentAlignment = Alignment.Center) {
                                tile(id, false, Modifier.fillMaxSize().clip(shape))
                                if (id == "random") LauncherIcon(LauncherIcons.Shuffle, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, size = 30.dp)
                                if (on) Box(Modifier.fillMaxSize().border(3.dp, accent, shape))
                            }
                            Text(
                                label.substringBefore(": "),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center),
                                color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            )
                        }
                    }
                    repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
