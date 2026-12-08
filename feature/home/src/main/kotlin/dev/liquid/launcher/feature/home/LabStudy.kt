package dev.liquid.launcher.feature.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.liquid.launcher.core.designsystem.GooBodies
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.designsystem.LiquidBead
import dev.liquid.launcher.core.designsystem.LiquidCapsule
import dev.liquid.launcher.core.designsystem.LiquidCard
import dev.liquid.launcher.core.designsystem.LiquidLook
import dev.liquid.launcher.core.designsystem.LiquidQuality
import dev.liquid.launcher.core.designsystem.LiquidRole
import dev.liquid.launcher.core.designsystem.LocalLiquid
import dev.liquid.launcher.core.designsystem.liquid
import dev.liquid.launcher.core.designsystem.liquidFill
import dev.liquid.launcher.core.designsystem.liquidGoo
import dev.liquid.launcher.core.designsystem.liquidMorph
import dev.liquid.launcher.core.designsystem.liquidStyle
import dev.liquid.launcher.core.designsystem.rememberGravityTilt
import dev.liquid.launcher.core.designsystem.rememberLiquidClock
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/*
 * The liquid Study sheet, in the Lab with sample data (0.18.0, Phase 1b, D223). Same sections and actions as today's
 * sheet (Phase 0 inventory), only shown and moving differently: one bulging liquid surface; the next exam as a capsule
 * of liquid; today's classes as a time river (tapping a class opens it, with "Study this", which picks it as today's
 * chips do); the study field and its "Study with Claude" drop that melt together while typing; the recommended tasks as
 * bubbles that flow into "x/3 done"; the cards as a glass deck; absences as beads on threads; Quiz me, Board and the
 * note field docked at the bottom, riding the keyboard. Its sections rise with the sheet's own progress.
 */

private object LabSample {
    data class Class(val subject: String, val start: Int, val end: Int, val room: String)
    enum class Kind { Claude, Exam, Cards }
    data class Task(val key: String, val text: String, val kind: Kind, val urgent: Boolean = false)
    data class Card(val front: String, val back: String)

    val classes = listOf(
        Class("Maths", 8 * 60 + 30, 10 * 60, "A112"),
        Class("Electronics", 10 * 60 + 15, 11 * 60 + 45, "B204"),
        Class("Signals", 13 * 60 + 30, 15 * 60, "Amphi 2"),
        Class("English", 15 * 60 + 15, 16 * 60 + 45, "C015"),
    )

    /** 11:05: during Electronics. */
    const val NOW = 11 * 60 + 5
    const val EXAM = "DS + Examens P2"
    const val EXAM_DAYS = 26

    /** Days since the previous exam (or the start of term): the capsule is 40 / 66 full. */
    const val SINCE = 40
    const val STUDIED = 45

    val tasks = listOf(
        Task("t1", "Fourier series: exercises 1 to 4", Kind.Claude),
        Task("t2", "Re-read lecture 5 on sampling", Kind.Claude),
        Task("t3", "TD 4 electronics: the op-amp part", Kind.Claude),
        Task("e1", "$EXAM in $EXAM_DAYS days: plan the revision", Kind.Exam),
        Task("c1", "12 flashcards due", Kind.Cards),
    )
    const val DUE = 12
    val cards = listOf(
        Card("Nyquist rate of a signal band-limited to 4 kHz?", "8 kHz"),
        Card("The Fourier series of an odd function has only…", "sine terms"),
        Card("Gain of an inverting amplifier?", "−Rf / Rin"),
        Card("Laplace transform of e^(−at)?", "1 / (s + a)"),
        Card("Impedance of an inductor at ω?", "Z = jωL"),
    )
    val absences = listOf("Signals" to 3, "English" to 2, "Maths" to 1)
    const val BOARD = "Signals"

    fun clock(minutes: Int) = "%d:%02d".format(minutes / 60, minutes % 60)
}

/** A section that rises and fades in with the sheet's progress (scrubbable: half open shows it half risen). */
private fun Modifier.riseWith(progress: () -> Float, index: Int): Modifier = graphicsLayer {
    val p = ((progress() - 0.12f - index * 0.07f) / 0.45f).coerceIn(0f, 1f)
    alpha = p
    translationY = (1f - p) * 36.dp.toPx()
}

/** The sheet's outline: a rounded top whose middle bulges up ([bulge] > 0) or sags (< 0), under [headroom]. */
private data class BulgeShape(private val headroom: Float, private val radius: Float, private val bulge: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val top = headroom
        val r = min(radius, w / 4f)
        val b = bulge.coerceIn(-headroom * 0.6f, headroom * 0.95f)
        val path = Path().apply {
            moveTo(0f, size.height)
            lineTo(0f, top + r)
            arcTo(Rect(0f, top, 2 * r, top + 2 * r), 180f, 90f, false)
            // A cubic whose middle reaches b above the edge: control points 4/3 · b up, at a quarter and three quarters.
            val span = w - 2 * r
            cubicTo(r + span * 0.25f, top - b * 4f / 3f, r + span * 0.75f, top - b * 4f / 3f, w - r, top)
            arcTo(Rect(w - 2 * r, top, w, top + 2 * r), 270f, 90f, false)
            lineTo(w, size.height)
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
internal fun LabStudySheet(backdrop: Backdrop, say: (String) -> Unit, modifier: Modifier) {
    val look = LocalLiquid.current
    val motion = LocalLabMotion.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val headroom = with(density) { 44.dp.toPx() }
        val fullH = constraints.maxHeight.toFloat()
        val peek = with(density) { 148.dp.toPx() }
        val travel = max(fullH - peek, 1f)
        // 0 closed (the header peeks), 0.5 half, 1 open. One value drives the sheet, its sections and its shape.
        val progress = remember { Animatable(0f) }
        val stretch = remember { Animatable(0f) }
        var anchor by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            progress.animateTo(1f, motion.default())
            anchor = 1f
        }
        val maxStretch = with(density) { 40.dp.toPx() }
        fun pull(deltaY: Float) {
            // deltaY > 0: the finger moves down.
            val next = progress.value - deltaY / travel
            when {
                next > 1f -> {
                    scope.launch { progress.snapTo(1f) }
                    val s = stretch.value
                    scope.launch { stretch.snapTo(s + (-deltaY) * 0.45f * (1f - abs(s) / maxStretch).coerceAtLeast(0f)) }
                }
                next < 0f -> {
                    scope.launch { progress.snapTo(0f) }
                    val s = stretch.value
                    scope.launch { stretch.snapTo(s + (-deltaY) * 0.45f * (1f - abs(s) / maxStretch).coerceAtLeast(0f)) }
                }
                else -> scope.launch { progress.snapTo(next) }
            }
        }
        fun settle(velocityY: Float) {
            val speed = -velocityY / travel
            val p = progress.value
            val anchors = floatArrayOf(0f, 0.5f, 1f)
            val target = if (abs(velocityY) > with(density) { 900.dp.toPx() }) {
                if (speed > 0) anchors.firstOrNull { it > p + 0.02f } ?: 1f else anchors.lastOrNull { it < p - 0.02f } ?: 0f
            } else {
                anchors.minByOrNull { abs(it - p) } ?: 1f
            }
            if (target != anchor) Haptics.tick(view)
            anchor = target
            scope.launch { progress.animateTo(target, motion.default(), initialVelocity = speed) }
            scope.launch { stretch.animateTo(0f, motion.wobbly(420f), initialVelocity = -velocityY * 0.08f) }
        }
        val dragState = rememberDraggableState { pull(it) }
        val scroll = rememberScrollState()
        val nested = remember(scroll) {
            object : NestedScrollConnection {
                var moving = false
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput) return Offset.Zero
                    // Undo a bulge or a lowered sheet first.
                    if (moving || (stretch.value > 0f && available.y > 0f) || (progress.value < 1f && available.y < 0f)) {
                        moving = true
                        pull(available.y)
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                    // Past the end of the content: at the top a pull lowers the sheet, at the bottom it bulges.
                    moving = true
                    pull(available.y)
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (!moving && stretch.value == 0f) return Velocity.Zero
                    moving = false
                    settle(available.y)
                    return available
                }
            }
        }
        val sheetLayer = rememberLayerBackdrop()
        val sheetStyle = liquidStyle(LiquidRole.Surface, look)
        val radius = with(density) { 30.dp.toPx() }
        val sheetHeight = with(density) { (fullH + headroom).toDp() }
        val ink = look.ink
        val open = { progress.value }
        val sheetShown by remember { androidx.compose.runtime.derivedStateOf { progress.value > 0.02f } }

        Box(
            Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .align(Alignment.BottomStart)
                .offset { IntOffset(0, ((1f - progress.value) * travel).roundToInt()) }
                .liquidMorph(backdrop, { BulgeShape(headroom, radius, stretch.value) }, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp), sheetStyle, sheetLayer, headroom),
        ) {
            Column(Modifier.fillMaxSize().padding(top = with(density) { headroom.toDp() })) {
                // The header drags the sheet; the content scrolls and hands what is left over to the sheet.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .draggable(dragState, Orientation.Vertical, onDragStopped = { settle(it) })
                        .padding(horizontal = 16.dp),
                ) {
                    Box(
                        Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 8.dp).size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(50)).liquid(sheetLayer, LiquidRole.Bead, RoundedCornerShape(50), look),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Today", style = labText(ink, 20, FontWeight.SemiBold))
                            val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
                            Text("$date · ${LabSample.STUDIED} min studied", style = labText(ink, 12), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ExamCapsule(sheetLayer, look, running = sheetShown)
                    Spacer(Modifier.height(6.dp))
                }
                var dockHeight by remember { mutableIntStateOf(0) }
                val ime = WindowInsets.ime
                val nav = WindowInsets.navigationBars
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            // The content fades out just above the docked bar (and the keyboard under it): nothing shows
                            // through or below the bar. Drawn in the viewport's place, so it stays put while scrolling.
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val lift = max(0, ime.getBottom(this) - nav.getBottom(this))
                                val edge = size.height - dockHeight - lift
                                drawRect(
                                    Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = edge - 28.dp.toPx(), endY = edge),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                            .nestedScroll(nested)
                            .verticalScroll(scroll)
                            .padding(horizontal = 16.dp),
                    ) {
                        var picked by remember { mutableStateOf(listOf<String>()) }
                        Box(Modifier.riseWith(open, 0)) {
                            TimeRiver(sheetLayer, look, running = sheetShown, onPick = { s ->
                                if (s !in picked) picked = picked + s
                                say("Picked $s as what to study (as today's class chips do)")
                            })
                        }
                        Box(Modifier.riseWith(open, 1)) {
                            StudyInput(sheetLayer, look, picked, onUnpick = { s -> picked = picked - s }, onStudy = { what ->
                                say("Would start a 45-minute session with Claude on: " + what.ifBlank { "today's plan" })
                                picked = emptyList()
                            })
                        }
                        Box(Modifier.riseWith(open, 2)) { Recommended(sheetLayer, look, say) }
                        Box(Modifier.riseWith(open, 3)) { Deck(sheetLayer, look, say) }
                        Box(Modifier.riseWith(open, 4)) { Absences(look) }
                        // Room for the docked bar and the keyboard, so the last section can scroll above them.
                        Spacer(
                            Modifier.fillMaxWidth().layout { m, c ->
                                val h = dockHeight + max(0, ime.getBottom(this) - nav.getBottom(this)) + 16.dp.roundToPx()
                                val p = m.measure(Constraints.fixed(c.maxWidth, h))
                                layout(p.width, h) { p.place(0, 0) }
                            },
                        )
                    }
                    Dock(
                        sheetLayer, look, say,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .onGloballyPositioned { dockHeight = it.size.height }
                            .riseWith(open, 5)
                            // Rides the keyboard frame by frame: the insets move with its animation (adjustResize, edge to edge).
                            .offset { IntOffset(0, -max(0, ime.getBottom(this) - nav.getBottom(this))) }
                            .layout { m, c ->
                                val p = m.measure(c)
                                val bottom = nav.getBottom(this)
                                layout(p.width, p.height + bottom) { p.place(0, 0) }
                            },
                    )
                }
            }
        }
    }
}

/** The next exam: a capsule filling with liquid as the wait goes by; its surface waves and tilts with the phone. */
@Composable
private fun ExamCapsule(backdrop: Backdrop, look: LiquidLook, running: Boolean) {
    val motion = LocalLabMotion.current
    val ink = look.ink
    val full = LabSample.SINCE.toFloat() / (LabSample.SINCE + LabSample.EXAM_DAYS)
    val level = remember { Animatable(0f) }
    LaunchedEffect(Unit) { level.animateTo(full, motion.gentle()) }
    val clock = rememberLiquidClock(running && look.quality == LiquidQuality.Full)
    val tilt = rememberGravityTilt(running)
    val liquid = lerp(look.accent, Color.Black, 0.3f).copy(alpha = 0.78f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .liquid(backdrop, LiquidRole.Capsule, RoundedCornerShape(50), look)
            .clip(RoundedCornerShape(50))
            .liquidFill(liquid, level = { level.value }, tilt = { (tilt.value * 0.5f).coerceIn(-0.3f, 0.3f) }, time = { clock.value })
            .semantics { contentDescription = "${LabSample.EXAM} in ${LabSample.EXAM_DAYS} days, ${(full * 100).roundToInt()} percent of the wait gone" }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${LabSample.EXAM} · ${LabSample.EXAM_DAYS} days", style = labText(ink, 15, FontWeight.SemiBold), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${(full * 100).roundToInt()} % of the wait", style = labText(ink, 12))
        }
    }
}

/**
 * Today's classes on a glass track from the first to the last: each a drop as long as it lasts, the current one swollen
 * and glowing, a bead at "now". Tapping a class opens it (time, room, "Study this").
 */
@Composable
private fun TimeRiver(backdrop: Backdrop, look: LiquidLook, running: Boolean, onPick: (String) -> Unit) {
    val motion = LocalLabMotion.current
    val view = LocalView.current
    val ink = look.ink
    val classes = LabSample.classes
    val first = classes.first().start
    val span = (classes.last().end - first).toFloat()
    var selected by remember { mutableStateOf<Int?>(null) }
    var shown by remember { mutableStateOf<Int?>(null) }
    val openness = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        val s = selected
        if (s != null) {
            shown = s
            openness.animateTo(1f, motion.bouncy())
        } else {
            openness.animateTo(0f, motion.default())
            shown = null
        }
    }
    val bead = remember { Animatable(0f) }
    LaunchedEffect(Unit) { bead.animateTo(1f, motion.wobbly(140f)) }
    val clock = rememberLiquidClock(running && look.quality == LiquidQuality.Full)
    val accent = look.accent
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("In class today", style = labText(ink, 12, FontWeight.SemiBold), modifier = Modifier.weight(1f))
            Text("now ${LabSample.clock(LabSample.NOW)}", style = labText(ink, 12))
        }
        Spacer(Modifier.height(6.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp)) {
            val width = maxWidth
            val pad = 14.dp
            val usable = width - pad * 2
            fun xOf(minute: Int): Dp = pad + usable * ((minute - first) / span)
            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(34.dp).liquid(backdrop, LiquidRole.Capsule, RoundedCornerShape(50), look))
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                classes.forEachIndexed { i, c ->
                    val x0 = xOf(c.start).toPx() + 2.dp.toPx()
                    val x1 = xOf(c.end).toPx() - 2.dp.toPx()
                    val current = LabSample.NOW in c.start until c.end
                    val pulse = if (current) 0.5f + 0.5f * sin(clock.value * 2.4f) else 0f
                    val h = if (current) 24.dp.toPx() + 2.dp.toPx() * pulse else 16.dp.toPx()
                    if (current) {
                        // The glow: a few widening, fading outlines in the accent.
                        for (k in 1..3) {
                            val g = k * 3.dp.toPx()
                            drawRoundRect(
                                accent.copy(alpha = (0.22f - k * 0.05f) * (0.7f + 0.3f * pulse)),
                                topLeft = Offset(x0 - g, cy - h / 2 - g), size = Size(x1 - x0 + 2 * g, h + 2 * g),
                                cornerRadius = CornerRadius(h / 2 + g),
                            )
                        }
                    }
                    drawRoundRect(
                        Brush.verticalGradient(
                            listOf(lerp(accent, Color.White, 0.35f).copy(alpha = if (current) 0.95f else 0.6f), accent.copy(alpha = if (current) 0.9f else 0.45f)),
                            startY = cy - h / 2, endY = cy + h / 2,
                        ),
                        topLeft = Offset(x0, cy - h / 2), size = Size(x1 - x0, h), cornerRadius = CornerRadius(h / 2),
                    )
                    // The drop's highlight along its top.
                    drawRoundRect(
                        Color.White.copy(alpha = 0.45f),
                        topLeft = Offset(x0 + h * 0.35f, cy - h / 2 + 2.dp.toPx()), size = Size((x1 - x0 - h * 0.7f).coerceAtLeast(1f), 2.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx()),
                    )
                    if (i == selected) {
                        drawRoundRect(Color.White.copy(alpha = 0.8f), topLeft = Offset(x0, cy - h / 2), size = Size(x1 - x0, h), cornerRadius = CornerRadius(h / 2), style = Stroke(1.5.dp.toPx()))
                    }
                }
                // The bead at "now", sliding in along the track.
                val nowX = pad.toPx() + bead.value * (xOf(LabSample.NOW) - pad).toPx()
                val r = 7.dp.toPx()
                drawCircle(Color.Black.copy(alpha = 0.25f), r + 1.5.dp.toPx(), Offset(nowX, cy + 1.dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(Color.White, lerp(accent, Color.White, 0.5f)), center = Offset(nowX - r * 0.3f, cy - r * 0.3f), radius = r * 1.4f), r, Offset(nowX, cy))
            }
            // One touch target per class (at least 48 dp high), read out by TalkBack.
            classes.forEachIndexed { i, c ->
                val x0 = xOf(c.start)
                val w = xOf(c.end) - x0
                Box(
                    Modifier
                        .offset(x = x0)
                        .width(w)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                            onClickLabel = if (selected == i) "Close" else "Open",
                        ) {
                            Haptics.tick(view)
                            selected = if (selected == i) null else i
                        }
                        .semantics { contentDescription = "${c.subject}, ${LabSample.clock(c.start)} to ${LabSample.clock(c.end)}, room ${c.room}" },
                )
            }
        }
        // The class, opened out of its drop: grows from the drop's place and width to the whole row.
        val index = shown
        if (index != null) {
            val c = classes[index]
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val full = constraints.maxWidth
                val pad = 14.dp
                val usable = maxWidth - pad * 2
                val dropX = pad + usable * ((c.start - first) / span)
                val dropW = usable * ((c.end - c.start) / span)
                val targetH = 104.dp
                Box(
                    Modifier
                        .layout { m, cons ->
                            val t = openness.value
                            val h = (targetH.toPx() * t.coerceIn(0f, 1.2f)).roundToInt().coerceAtLeast(0)
                            val w = (dropW.toPx() + (full - dropW.toPx()) * t).roundToInt().coerceIn(1, full)
                            val boxH = (24.dp.toPx() + (targetH.toPx() - 24.dp.toPx()) * t).roundToInt().coerceAtLeast(1)
                            val x = (dropX.toPx() * (1f - t)).roundToInt()
                            val p = m.measure(Constraints.fixed(w, boxH))
                            layout(full, h) { p.place(x, (6.dp.toPx() * t).roundToInt()) }
                        }
                        .liquid(backdrop, LiquidRole.Card, RoundedCornerShape(22.dp), look)
                        .clip(RoundedCornerShape(22.dp)),
                ) {
                    Row(
                        Modifier
                            .layout { m, _ ->
                                val p = m.measure(Constraints.fixed(full, targetH.roundToPx()))
                                layout(p.width, p.height) { p.place(0, 0) }
                            }
                            .graphicsLayer { alpha = ((openness.value - 0.45f) / 0.55f).coerceIn(0f, 1f) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.subject, style = labText(ink, 17, FontWeight.SemiBold))
                            val now = LabSample.NOW in c.start until c.end
                            Text("${LabSample.clock(c.start)} – ${LabSample.clock(c.end)} · Room ${c.room}" + if (now) " · now" else "", style = labText(ink, 13))
                        }
                        LiquidCapsule(backdrop, onClick = { onPick(c.subject); selected = null }, label = "Study ${c.subject}") {
                            Text("Study this", style = labText(ink, 14, FontWeight.SemiBold))
                        }
                    }
                }
            }
        }
    }
}

/**
 * What to study: a glass field and, beside it, the "Study with Claude" drop. While the field has the focus the drop
 * stretches and melts into it (one goo body, SDF smooth-min); when it loses it, the drop pulls away again.
 */
@Composable
private fun StudyInput(backdrop: Backdrop, look: LiquidLook, picked: List<String>, onUnpick: (String) -> Unit, onStudy: (String) -> Unit) {
    val motion = LocalLabMotion.current
    val view = LocalView.current
    val ink = look.ink
    var typed by remember { mutableStateOf("") }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val merge = remember { Animatable(0f) }
    LaunchedEffect(focused) { merge.animateTo(if (focused) 1f else 0f, motion.wobbly(260f)) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text("What would you like to study today?", style = labText(ink, 18, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().height(60.dp)) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val density = LocalDensity.current
            val r = with(density) { 27.dp.toPx() }
            val gap = with(density) { 12.dp.toPx() }
            val fieldRest = w - 2 * r - gap
            Box(
                Modifier.fillMaxSize().liquidGoo(backdrop, look) {
                    val m = merge.value.coerceIn(-0.25f, 1.25f)
                    val right = fieldRest + (w - r * 1.1f - fieldRest) * m
                    val half = h * 0.42f
                    val neck = sin(PI.toFloat() * m.coerceIn(0f, 1f))
                    GooBodies(
                        capsuleCenter = Offset(right / 2f, h / 2f),
                        capsuleHalfWidth = right / 2f,
                        capsuleHalfHeight = half,
                        dropA = Offset(w - r, h / 2f),
                        dropARadius = r * (1f - 0.08f * m),
                        // The neck: a small body between the two while they meet or part.
                        dropB = Offset((right + w - 2 * r) / 2f + r * 0.2f, h / 2f),
                        dropBRadius = r * 0.55f * neck,
                        melt = with(density) { (5.dp.toPx() + 16.dp.toPx() * m.coerceIn(0f, 1f)) },
                    )
                },
            )
            Row(
                Modifier.width(with(density) { fieldRest.toDp() }).fillMaxHeight().padding(start = 18.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                picked.forEach { s ->
                    Box(
                        Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50))
                            .clickable(onClickLabel = "Remove $s") { onUnpick(s) }
                            .liquid(backdrop, LiquidRole.Bead, RoundedCornerShape(50), look)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) { Text("$s ✕", style = labText(ink, 12)) }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (typed.isEmpty()) Text(if (picked.isEmpty()) "A chapter, a TD, a project…" else "Or type it…", style = labText(ink, 14, alpha = 0.85f), maxLines = 1)
                    BasicTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        singleLine = true,
                        interactionSource = interaction,
                        textStyle = TextStyle(fontFamily = HomeTheme.font, color = ink, fontSize = 14.sp),
                        cursorBrush = SolidColor(ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "What to study" },
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(with(density) { (2 * r).toDp() })
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClickLabel = "Study with Claude") {
                        Haptics.tick(view)
                        onStudy((picked + listOfNotNull(typed.trim().ifEmpty { null })).joinToString(", "))
                        typed = ""
                    }
                    .semantics { contentDescription = "Study with Claude" },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LauncherIcon(LauncherIcons.Sparkle, contentDescription = null, tint = ink, size = 20.dp)
                    Text("Study", style = labText(ink, 10, FontWeight.SemiBold))
                }
            }
        }
    }
}

private class RiverDrop(val from: Offset, val to: Offset) {
    val t = Animatable(0f)
}

/**
 * The recommended tasks as bubbles. Ticking one fills its bubble with liquid; a drop of it then flows into the
 * "x/3 done" capsule at the top. The tick itself works as today (kept for the day, untick by tapping again).
 */
@Composable
private fun Recommended(backdrop: Backdrop, look: LiquidLook, say: (String) -> Unit) {
    val motion = LocalLabMotion.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val ink = look.ink
    val tasks = LabSample.tasks
    val claude = tasks.filter { it.kind == LabSample.Kind.Claude }
    var done by remember { mutableStateOf(setOf("t1")) }
    val flights = remember { mutableStateListOf<RiverDrop>() }
    var capsule by remember { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val beads = remember { mutableStateOf(mapOf<String, Rect>()) }
    val bump = remember { Animatable(0f) }
    val shown = done.count { it in claude.map { c -> c.key } } - flights.size
    Box(Modifier.fillMaxWidth().padding(top = 16.dp).onGloballyPositioned { origin = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recommended", style = labText(ink, 12, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                Box(
                    Modifier
                        .onGloballyPositioned { capsule = it.boundsInRoot() }
                        .graphicsLayer {
                            val b = bump.value
                            scaleX = 1f + 0.12f * b
                            scaleY = 1f - 0.08f * b
                        },
                ) {
                    val level = shown.toFloat() / claude.size
                    Box(
                        Modifier.height(30.dp)
                            .liquid(backdrop, LiquidRole.Capsule, RoundedCornerShape(50), look)
                            .clip(RoundedCornerShape(50))
                            .liquidFill(lerp(look.accent, Color.Black, 0.3f).copy(alpha = 0.75f), level = { level }, tilt = { 0f }, time = { 0f }, wave = 0f)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("$shown/${claude.size} done", style = labText(ink, 12, FontWeight.SemiBold)) }
                }
            }
            Spacer(Modifier.height(4.dp))
            tasks.forEach { task ->
                val isDone = task.key in done
                Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.onGloballyPositioned { beads.value = beads.value + (task.key to it.boundsInRoot()) }) {
                        when (task.kind) {
                            LabSample.Kind.Claude -> TickBubble(backdrop, look, isDone) {
                                val now = !isDone
                                done = if (now) done + task.key else done - task.key
                                Haptics.tick(view)
                                if (now) {
                                    val from = beads.value[task.key]?.center ?: return@TickBubble
                                    val flight = RiverDrop(from - origin, capsule.center - origin)
                                    flights.add(flight)
                                    scope.launch {
                                        kotlinx.coroutines.delay(260)
                                        flight.t.animateTo(1f, motion.gentle())
                                        flights.remove(flight)
                                        bump.snapTo(1f)
                                        bump.animateTo(0f, motion.wobbly(500f))
                                    }
                                }
                            }
                            LabSample.Kind.Cards -> LiquidBead(backdrop, size = 30.dp) {
                                LauncherIcon(LauncherIcons.Layers, contentDescription = null, tint = ink, size = 16.dp)
                            }
                            LabSample.Kind.Exam -> LiquidBead(backdrop, size = 30.dp) {
                                LauncherIcon(LauncherIcons.Schedule, contentDescription = null, tint = Color(0xFFFFB74D), size = 16.dp)
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        task.text,
                        style = labText(if (task.kind == LabSample.Kind.Exam) Color(0xFFFFD08A) else ink, 14, alpha = if (isDone) 0.85f else 1f, struck = isDone),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable {
                            say(
                                when (task.kind) {
                                    LabSample.Kind.Cards -> "Would open the quick review"
                                    else -> "Would pick \"${task.text}\" as what to study"
                                },
                            )
                        }.padding(vertical = 6.dp),
                    )
                }
            }
        }
        // The drops flowing to the capsule: along an arc, shrinking.
        val accent = look.accent
        Canvas(Modifier.matchParentSize()) {
            for (f in flights) {
                val t = f.t.value.coerceIn(0f, 1f)
                val mid = Offset((f.from.x + f.to.x) / 2f, min(f.from.y, f.to.y) - 40.dp.toPx())
                val a = f.from + (mid - f.from) * t
                val b = mid + (f.to - mid) * t
                val p = a + (b - a) * t
                val r = (13.dp.toPx() * (1f - t) + 4.dp.toPx() * t)
                drawCircle(Brush.radialGradient(listOf(lerp(accent, Color.White, 0.5f), accent), center = p - Offset(r * 0.3f, r * 0.3f), radius = r * 1.3f), r, p)
            }
        }
    }
}

/** A round tick that fills with liquid when done (48 dp touch target). */
@Composable
private fun TickBubble(backdrop: Backdrop, look: LiquidLook, done: Boolean, onToggle: () -> Unit) {
    val motion = LocalLabMotion.current
    val fill = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(done) { fill.animateTo(if (done) 1f else 0f, motion.default()) }
    val clock = rememberLiquidClock(fill.value in 0.01f..0.99f)
    LiquidBead(backdrop, size = 30.dp, onClick = onToggle, label = if (done) "Done; tap for not done" else "Not done; tap for done") {
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(50))
                .liquidFill(lerp(look.accent, Color.Black, 0.2f).copy(alpha = 0.9f), level = { fill.value }, tilt = { 0f }, time = { clock.value }, wave = 1.2f),
            contentAlignment = Alignment.Center,
        ) {
            LauncherIcon(LauncherIcons.Check, contentDescription = null, tint = look.ink.copy(alpha = fill.value.coerceIn(0f, 1f)), size = 16.dp)
        }
    }
}

/** The cards as a fanned glass deck: swipe to cycle (spring and 3D tilt), tap to flip. The due count is a bead. */
@Composable
private fun Deck(backdrop: Backdrop, look: LiquidLook, say: (String) -> Unit) {
    val motion = LocalLabMotion.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val ink = look.ink
    val cards = LabSample.cards
    var top by remember { mutableIntStateOf(0) }
    val drag = remember { Animatable(0f) }
    val flip = remember { Animatable(0f) }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Flashcards", style = labText(ink, 12, FontWeight.SemiBold))
            Spacer(Modifier.width(8.dp))
            LiquidBead(backdrop, size = 30.dp) { Text("${LabSample.DUE}", style = labText(ink, 12, FontWeight.SemiBold)) }
            Text(" due", style = labText(ink, 12), modifier = Modifier.weight(1f))
            LiquidCapsule(backdrop, onClick = { say("Would open the quick review (${LabSample.DUE} cards)") }, label = "Review the due cards") {
                Text("Review", style = labText(ink, 13))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(196.dp).padding(top = 8.dp)) {
            val width = constraints.maxWidth.toFloat()
            fun next(direction: Int) {
                scope.launch {
                    drag.animateTo(direction * -width * 1.2f, motion.default())
                    top = (top + (if (direction > 0) 1 else cards.size - 1)) % cards.size
                    flip.snapTo(0f)
                    drag.snapTo(0f)
                    Haptics.tick(view)
                }
            }
            for (k in 2 downTo 0) {
                val i = (top + k) % cards.size
                val card = cards[i]
                val front = k == 0
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.84f)
                        .height(160.dp)
                        .graphicsLayer {
                            cameraDistance = 14f * density
                            if (front) {
                                val d = drag.value
                                translationX = d
                                rotationY = (d / width) * 22f + flip.value
                                rotationZ = (d / width) * 6f
                            } else {
                                // Fanned behind: rising with the front card's departure.
                                val lift = (abs(drag.value) / (width * 0.6f)).coerceIn(0f, 1f)
                                val depth = k - lift
                                translationY = depth * 10.dp.toPx()
                                translationX = (if (k % 2 == 0) 1 else -1) * depth * 10.dp.toPx()
                                rotationZ = (if (k % 2 == 0) 1 else -1) * depth * 3.5f
                                scaleX = 1f - 0.05f * depth
                                scaleY = 1f - 0.05f * depth
                            }
                        }
                        .then(
                            if (!front) Modifier else Modifier
                                .pointerInput(Unit) {
                                    val tracker = VelocityTracker()
                                    detectHorizontalDragGestures(
                                        onDragStart = { tracker.resetTracking() },
                                        onDragEnd = {
                                            val v = tracker.calculateVelocity().x
                                            val d = drag.value
                                            if (abs(d) > width * 0.28f || abs(v) > 1400f) next(if ((if (abs(v) > 1400f) v else d) < 0) 1 else -1)
                                            else scope.launch { drag.animateTo(0f, motion.bouncy(), initialVelocity = v) }
                                        },
                                        onDragCancel = { scope.launch { drag.animateTo(0f, motion.bouncy()) } },
                                    ) { change, amount ->
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        change.consume()
                                        scope.launch { drag.snapTo(drag.value + amount) }
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures {
                                        scope.launch { flip.animateTo(if (flip.targetValue >= 90f) 0f else 180f, motion.default()) }
                                    }
                                }
                                .semantics {
                                    contentDescription = "Flashcard: ${card.front}. Double tap to flip."
                                    customActions = listOf(
                                        CustomAccessibilityAction("Next card") { next(1); true },
                                        CustomAccessibilityAction("Previous card") { next(-1); true },
                                    )
                                },
                        ),
                ) {
                    LiquidCard(backdrop, Modifier.fillMaxSize()) {
                        val back = front && (flip.value % 360f) in 90f..270f
                        Column(
                            Modifier.fillMaxSize().graphicsLayer { if (back) rotationY = 180f }.padding(18.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(if (back) "Answer" else "Question", style = labText(look.accent, 11, FontWeight.SemiBold))
                            Spacer(Modifier.height(6.dp))
                            Text(if (back) card.back else card.front, style = labText(ink, if (back) 20 else 16, FontWeight.SemiBold), maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Absences: one thin glass thread per subject with a bead per absence; 2 or more glow in the accent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Absences(look: LiquidLook) {
    val ink = look.ink
    val accent = look.accent
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text("Absences", style = labText(ink, 12, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabSample.absences.sortedByDescending { it.second }.forEach { (subject, count) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$subject: $count absence" + if (count == 1) "" else "s" }) {
                    Text(subject, style = labText(ink, 13))
                    Spacer(Modifier.width(8.dp))
                    Canvas(Modifier.width((14 * count + 18).dp).height(20.dp)) {
                        val cy = size.height / 2f
                        drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, cy), Offset(size.width, cy), 1.5.dp.toPx())
                        val glow = count >= 2
                        for (b in 0 until count) {
                            val cx = 9.dp.toPx() + b * 14.dp.toPx()
                            val r = 5.dp.toPx()
                            if (glow) drawCircle(accent.copy(alpha = 0.35f), r * 1.9f, Offset(cx, cy))
                            drawCircle(
                                Brush.radialGradient(
                                    listOf(Color.White, if (glow) accent else Color.White.copy(alpha = 0.55f)),
                                    center = Offset(cx - r * 0.35f, cy - r * 0.35f), radius = r * 1.5f,
                                ),
                                r, Offset(cx, cy),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The bottom: Quiz me and the board as capsules, and the note field with "Ask Claude", docked above the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Dock(backdrop: Backdrop, look: LiquidLook, say: (String) -> Unit, modifier: Modifier) {
    val ink = look.ink
    var text by remember { mutableStateOf("") }
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LiquidCapsule(backdrop, onClick = { say("Would ask Claude with the \"Quiz me\" template, as today") }, label = "Quiz me") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LauncherIcon(LauncherIcons.Sparkle, contentDescription = null, tint = ink, size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Quiz me", style = labText(ink, 14))
                }
            }
            LiquidCapsule(backdrop, onClick = { say("Would take a photo of the ${LabSample.BOARD} board, into its folder") }, label = "Board photo, ${LabSample.BOARD}") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LauncherIcon(LauncherIcons.Camera, contentDescription = null, tint = ink, size = 16.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Board · ${LabSample.BOARD}", style = labText(ink, 14))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(52.dp).liquid(backdrop, LiquidRole.Capsule, RoundedCornerShape(50), look).padding(start = 18.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text("Note for tonight, or ask Claude…", style = labText(ink, 14, alpha = 0.85f), maxLines = 1)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = TextStyle(fontFamily = HomeTheme.font, color = ink, fontSize = 14.sp),
                        cursorBrush = SolidColor(ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (text.isNotBlank()) say("Would save \"$text\" as a note for tonight (nothing is saved in the Lab)")
                            text = ""
                        }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Note or question" },
                    )
                }
                if (text.isNotBlank()) {
                    LiquidBead(backdrop, size = 36.dp, onClick = {
                        say("Would save \"$text\" as a note for tonight (nothing is saved in the Lab)")
                        text = ""
                    }, label = "Save as a note for tonight") {
                        LauncherIcon(LauncherIcons.Add, contentDescription = null, tint = ink, size = 18.dp)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            LiquidBead(backdrop, size = 52.dp, onClick = {
                say(if (text.isBlank()) "Would open Ask Claude" else "Would ask Claude: \"$text\", with the day as context")
                text = ""
            }, label = "Ask Claude") {
                LauncherIcon(LauncherIcons.Sparkle, contentDescription = null, tint = ink, size = 22.dp)
            }
        }
    }
}
