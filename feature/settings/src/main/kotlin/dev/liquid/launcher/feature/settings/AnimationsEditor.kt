package dev.liquid.launcher.feature.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquid.launcher.core.settings.ChoiceSetting
import dev.liquid.launcher.core.settings.IntSetting
import dev.liquid.launcher.core.settings.LauncherSettings as S
import dev.liquid.launcher.core.settings.SettingsStore

/*
 * 0.18.0: Settings › Motion and feedback › Animations, after WM Keyboard 0.6.9's Appearance › Animations (#1860; MIT,
 * © 2026 Wasi Master): every choice is a small tile that plays it, at the speed set below it; a tap picks it and plays
 * it again. The same choices are listed in words under More (and found by search).
 */

private class AnimationGroup(val kind: String, val setting: ChoiceSetting, val speed: IntSetting?, val note: String)

private val groups = listOf(
    AnimationGroup("drawer", S.AnimDrawerApps, null, "Follows your finger, then finishes once the drawer is open (Behaviour: how far, how long, one after another, the curve)"),
    AnimationGroup("tab", S.AnimTabApps, S.AnimTabSpeed, ""),
    AnimationGroup("results", S.AnimResults, S.AnimResultsSpeed, ""),
    AnimationGroup("menu", S.AnimMenu, S.AnimMenuSpeed, ""),
    AnimationGroup("folder", S.AnimFolder, S.AnimFolderSpeed, ""),
    AnimationGroup("folderApps", S.AnimFolderApps, S.AnimFolderSpeed, ""),
)

@Composable
internal fun AnimationsEditor(store: SettingsStore) {
    val values by store.values.collectAsStateCompat()
    val tile = SettingsPreviews.animationTile ?: return
    BodyText(
        "Each tile plays its motion at the speed below it; tap one to pick it. Everything starts off but the menu and " +
            "folders, which keep the motion they always had. A phone set to remove animations turns them all off.",
        Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
    )
    for (group in groups) {
        SectionHeader(group.setting.title)
        if (group.note.isNotEmpty()) BodyText(group.note, Modifier.padding(horizontal = 24.dp))
        @Suppress("UNUSED_VARIABLE") val tick = values
        val picked = store.get(group.setting)
        val speed = group.speed?.let { store.get(it) / 100f } ?: 1f
        TileGrid(group, picked, speed, tile) { store.set(group.setting, it) }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun TileGrid(
    group: AnimationGroup,
    picked: String,
    speed: Float,
    tile: @Composable (String, String, Float, Int, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color, Modifier) -> Unit,
    pick: (String) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        val across = (maxWidth / 96.dp).toInt().coerceIn(2, 5)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in group.setting.options.chunked(across)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((id, label) in row) {
                        var replay by remember(group.kind, id) { mutableIntStateOf(0) }
                        val on = id == picked
                        val short = label.substringBefore(':')
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .border(if (on) 2.dp else 1.dp, if (on) accent else ink.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                                .clickable(role = Role.RadioButton) {
                                    pick(id)
                                    replay++
                                }
                                .semantics {
                                    selected = on
                                    contentDescription = "${group.setting.title}: $label"
                                }
                                .padding(6.dp),
                        ) {
                            tile(group.kind, id, speed, replay, accent, ink, Modifier.fillMaxWidth().aspectRatio(1f))
                            Text(
                                short,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (on) accent else ink,
                                    textAlign = TextAlign.Center,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            )
                        }
                    }
                    repeat(across - row.size) { Spacer(Modifier.weight(1f).width(0.dp)) }
                }
            }
        }
    }
}
