package dev.liquid.launcher.feature.home

import dev.liquid.launcher.core.settings.derive
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * 0.18.0: the small moving tiles of Settings › Animations, after WM Keyboard 0.6.9's AnimationTiles.kt (MIT, © 2026
 * Wasi Master). Each plays one motion on a toy drawer, results list, menu or folder, through the very arithmetic the
 * launcher plays it with (AnimationPoses.kt), at the picked speed: once, a rest, and again. [replay] (a tap) starts it
 * over. Between plays a tile asks for no frames.
 */

/** What a tile shows: "drawer", "tab" or "folderApps" (a grid of apps), "results", "menu" or "folder". */
@Composable
fun AnimationTile(kind: String, option: String, speed: Float, replay: Int, accent: Color, ink: Color, modifier: Modifier = Modifier) {
    var ms by remember { mutableFloatStateOf(0f) }
    // 0.19.0 (D234): the drawer's and the tabs' timing, so the tiles show what the sliders set.
    val store = dev.liquid.launcher.core.settings.SettingsStore.get(androidx.compose.ui.platform.LocalContext.current)
    val drawerTiming by store.derive { drawerTiming() }
    val tabTiming by store.derive { ArrivalTiming(stagger = get(dev.liquid.launcher.core.settings.LauncherSettings.AnimTabStagger) / 100f, curve = get(dev.liquid.launcher.core.settings.LauncherSettings.AnimTabCurve)) }
    val motionMs = arrivalMs(ArrivalMotion.of(option), opening = true).toFloat()
    // The drawer: the finger's part (as if the drawer opened at an even pace), then the finish.
    val followMs = motionMs * drawerTiming.share.coerceIn(0f, 1f)
    val drawerTotal = if (drawerTiming.share >= 1f || drawerTiming.finishMs <= 0f) motionMs else followMs + drawerTiming.finishMs
    val total = when (kind) {
        "drawer" -> drawerTotal
        "folderApps" -> arrivalMs(ArrivalMotion.of(option), opening = true).toFloat()
        "tab" -> arrivalMs(ArrivalMotion.of(option), opening = false).toFloat()
        "results" -> (wordMs(WordMotion.of(option)) + wordWaitMs(5)).toFloat()
        "menu" -> popupMs(PopupMotion.of(option)).toFloat().takeIf { it > 0f } ?: 420f
        else -> 360f
    }.coerceAtLeast(160f)
    LaunchedEffect(kind, option, speed, replay) {
        while (true) {
            ms = 0f
            var last = -1L
            while (ms < total) {
                withFrameMillis { now ->
                    if (last >= 0L) ms = (ms + (now - last).coerceIn(0L, 34L) * speed.coerceIn(0.25f, 4f)).coerceAtMost(total)
                    last = now
                }
            }
            delay(1100)
        }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ink.copy(alpha = 0.07f))
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (kind) {
            "drawer" -> ToyGrid(
                ArrivalMotion.of(option), opening = true,
                {
                    val t = ms
                    if (drawerTotal == motionMs || t <= followMs) t
                    else followMs + (t - followMs) / drawerTiming.finishMs * (motionMs - followMs)
                },
                accent, ink, from = Offset(0.5f, 1f), timing = drawerTiming,
            )
            "tab" -> ToyGrid(ArrivalMotion.of(option), opening = false, { ms }, accent, ink, from = Offset(0.5f, 0.5f), timing = tabTiming)
            "folderApps" -> ToyGrid(ArrivalMotion.of(option), opening = true, { ms }, accent, ink, from = Offset(0.5f, 0.5f))
            "results" -> ToyResults(WordMotion.of(option), { ms }, accent, ink)
            "menu" -> ToyMenu(PopupMotion.of(option), { ms / total }, accent, ink)
            else -> ToyFolder(PanelMotion.of(option), { ms / total }, accent, ink)
        }
    }
}

@Composable
internal fun ToyGrid(style: ArrivalMotion, opening: Boolean, ms: () -> Float, accent: Color, ink: Color, from: Offset, timing: ArrivalTiming = ArrivalTiming()) {
    val arrival = remember(style, opening, timing) {
        if (opening) GridArrival(GridBoard(), style, ms, from = from, openingTiming = timing)
        else GridArrival(GridBoard(), ArrivalMotion.OFF, { 0f }, style, ms, changeTiming = timing)
    }
    Column(Modifier.fillMaxSize().arrivalBoard(arrival), verticalArrangement = Arrangement.SpaceEvenly) {
        repeat(4) { r ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                repeat(3) { c ->
                    val tint = if ((r + c) % 3 == 0) accent else ink.copy(alpha = 0.55f)
                    Box(Modifier.size(16.dp).arrivalCell(arrival).clip(RoundedCornerShape(5.dp)).background(tint))
                }
            }
        }
    }
}

@Composable
private fun ToyResults(style: WordMotion, ms: () -> Float, accent: Color, ink: Color) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
        repeat(4) { i ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = ((ms() - wordWaitMs(i)) / wordMs(style).coerceAtLeast(1)).coerceIn(0f, 1f)
                        wordPose(style, if (style == WordMotion.OFF) 1f else p, i)
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(if (i == 0) accent else ink.copy(alpha = 0.5f)))
                Spacer(Modifier.width(6.dp))
                Box(Modifier.height(6.dp).fillMaxWidth(0.4f + 0.12f * ((i * 5) % 4)).clip(RoundedCornerShape(3.dp)).background(ink.copy(alpha = 0.35f)))
            }
        }
    }
}

@Composable
private fun ToyMenu(style: PopupMotion, p: () -> Float, accent: Color, ink: Color) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.8f)
                .graphicsLayer {
                    val t = p().coerceIn(0f, 1f)
                    if (style == PopupMotion.DROP) {
                        // The drop: wide and tall on two springs a little out of step (the launcher's own, D116).
                        val wide = springAt(t * 420f, 0.62f, 620f)
                        val tall = springAt(t * 420f, 0.72f, 430f)
                        transformOrigin = TransformOrigin(0.5f, 1.2f)
                        scaleX = 0.16f + 0.84f * wide
                        scaleY = 0.1f + 0.9f * tall
                        alpha = (t * 6f).coerceIn(0f, 1f)
                    } else {
                        popupPose(style, t, TransformOrigin(0.5f, 1.2f))
                    }
                }
                .clip(RoundedCornerShape(8.dp))
                .background(ink.copy(alpha = 0.18f))
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(3) { Box(Modifier.height(5.dp).fillMaxWidth(0.5f + 0.2f * it).clip(RoundedCornerShape(3.dp)).background(ink.copy(alpha = 0.45f))) }
        }
        Box(Modifier.align(Alignment.BottomCenter).size(18.dp).clip(RoundedCornerShape(6.dp)).background(accent))
    }
}

@Composable
private fun ToyFolder(style: PanelMotion, p: () -> Float, accent: Color, ink: Color) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxSize(0.86f)
                .graphicsLayer {
                    val t = p().coerceIn(0f, 1f)
                    if (style == PanelMotion.GROW) {
                        val s = springAt(t * 360f, 0.78f, 540f)
                        transformOrigin = TransformOrigin(0.2f, 0.9f)
                        scaleX = 0.25f + 0.75f * s
                        scaleY = scaleX
                        alpha = t.coerceIn(0f, 1f)
                    } else {
                        panelPose(style, FastOut(t))
                    }
                }
                .clip(RoundedCornerShape(10.dp))
                .background(ink.copy(alpha = 0.18f))
                .padding(6.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            repeat(2) { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    repeat(3) { c -> Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(if (r == 0 && c == 0) accent else ink.copy(alpha = 0.5f))) }
                }
            }
        }
    }
}

private fun FastOut(t: Float): Float = androidx.compose.animation.core.FastOutSlowInEasing.transform(t.coerceIn(0f, 1f))
