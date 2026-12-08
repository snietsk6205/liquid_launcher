package dev.liquid.launcher.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import dev.liquid.launcher.core.common.WallpaperPalette
import kotlin.math.max

/*
 * The redesign's liquid kit (0.18.0, Phase 1, D223): four glass parts and nothing opaque.
 *
 * Built on the launcher's own glass ([liquidGlass], [GlassStyle], the AGSL "real glass" of [LiquidShader]), so the
 * parts look like the glass already on the home screen; Kyant's lens is the other engine, for comparison. Every part
 * is see-through: text stays readable because the glass's dark tint and blur grow with how bright the wallpaper is
 * ([LiquidLook.veil]), never because a card turns opaque.
 *
 * - [LiquidSurface]: the big sheet.
 * - [LiquidCapsule]: pills, buttons and fields.
 * - [LiquidBead]: small round badges and drops.
 * - [LiquidCard]: a card the wallpaper is seen through.
 */

/** Full: refraction, blur and rim. Lite: blur and tint only (no bending), for slow frames or by choice. */
enum class LiquidQuality { Full, Lite }

/** What a liquid part is: it decides the thickness, bend and blur of its glass. */
enum class LiquidRole { Surface, Capsule, Bead, Card }

/**
 * How the liquid parts look right now: their quality, which engine bends the light, the accent from the wallpaper and
 * the dark veil that keeps white text at 4.5:1 or better over the glass.
 */
@Immutable
data class LiquidLook(
    val quality: LiquidQuality = LiquidQuality.Full,
    val engine: GlassEngine = GlassEngine.Real,
    val accent: Color = DefaultAccent,
    /** Where [accent] came from, for the Lab ("vibrant", "muted (fallback)", "default"). */
    val accentSource: String = "default",
    /** The text colour over liquid parts. */
    val ink: Color = Color.White,
    /** 0..1: how dark the glass's tint is; from the wallpaper's brightness ([veilFor]). */
    val veil: Float = 0.46f,
    /** The brightness (relative luminance, 0..1) the veil was worked out for. */
    val backgroundLuminance: Float = 0.3f,
) {
    /** The contrast of [ink] over the glass's tint, as a ratio (WCAG): 4.5 or more is the goal. */
    val contrast: Float get() = contrastOver(backgroundLuminance, veil)

    companion object {
        val DefaultAccent = Color(0xFF8AB4F8)

        /** WCAG's contrast of white text over a background of luminance [luminance] darkened by a black tint of [veil]. */
        fun contrastOver(luminance: Float, veil: Float): Float {
            val under = luminance * (1f - veil)
            return 1.05f / (under + 0.05f)
        }

        /**
         * The tint that keeps white text at 4.5:1 with a 10 % margin over a wallpaper of [palette]: the blur averages
         * what is behind, so the brightness taken is the average leaning towards the light colour (bright patches
         * pass under text too). At least 0.14, so glass always has some body; at most 0.78, so it stays glass.
         */
        fun veilFor(palette: WallpaperPalette?): Pair<Float, Float> {
            // Colours not known yet: a mid-bright wallpaper (luminance 0.3) and the tint that keeps 4.95:1 over it.
            if (palette == null) return 0.46f to 0.3f
            val average = Color(palette.average).luminance()
            val light = Color(palette.light).luminance()
            val l = average + (light - average) * 0.35f
            // Contrast 1.05 / (l·(1−v) + 0.05) ≥ 4.95  ⇔  l·(1−v) ≤ 0.162.
            val veil = if (l <= 0.162f) 0.14f else (1f - 0.162f / l).coerceIn(0.14f, 0.78f)
            return veil.coerceIn(0.14f, 0.78f) to l
        }

        /**
         * The accent from the wallpaper, as Android's Palette would give it: the vibrant colour when it is really
         * vivid, else the muted one, else the default blue. Returns the colour and where it came from.
         */
        fun accentFor(palette: WallpaperPalette?): Pair<Color, String> {
            if (palette == null) return DefaultAccent to "default (no wallpaper colours yet)"
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(palette.vibrant, hsv)
            if (hsv[1] >= 0.35f && hsv[2] in 0.3f..0.99f) return Color(palette.vibrant) to "vibrant"
            android.graphics.Color.colorToHSV(palette.muted, hsv)
            if (hsv[1] >= 0.12f && hsv[2] >= 0.25f) {
                // A muted colour is quiet by nature: lifted a little so it still reads as an accent on glass.
                hsv[1] = max(hsv[1], 0.3f)
                hsv[2] = max(hsv[2], 0.62f)
                return Color(android.graphics.Color.HSVToColor(hsv)) to "muted (fallback)"
            }
            return DefaultAccent to "default (the wallpaper has no colour)"
        }

        /** The look for a wallpaper of [palette]. */
        fun of(palette: WallpaperPalette?, quality: LiquidQuality, engine: GlassEngine): LiquidLook {
            val (accent, source) = accentFor(palette)
            val (veil, l) = veilFor(palette)
            return LiquidLook(quality, engine, accent, source, Color.White, veil, l)
        }
    }
}

/** The liquid look for the parts below; set once per screen (it changes with the wallpaper and the Lab's toggles). */
val LocalLiquid = staticCompositionLocalOf { LiquidLook() }

/** The glass of a liquid part of [role] in [look]. */
fun liquidStyle(role: LiquidRole, look: LiquidLook): GlassStyle {
    val quality = if (look.quality == LiquidQuality.Full) GlassQuality.Full else GlassQuality.Frosted
    // The tint: the veil in black with a breath of the accent, so the glass belongs to the wallpaper.
    fun tint(share: Float) = androidx.compose.ui.graphics.lerp(Color.Black, look.accent, 0.08f).copy(alpha = (look.veil * share).coerceIn(0.08f, 0.85f))
    return when (role) {
        LiquidRole.Surface -> GlassStyle(
            quality = quality, blur = 18.dp, refraction = 0.55f, tint = tint(1f), rim = 0.55f, saturation = 1.35f,
            dispersion = true, dispersionAmount = 0.3f, engine = look.engine, bevel = 26.dp, thickness = 2.2f,
            specular = 0.55f, shade = 0.35f, grain = 0.06f, shadow = 0.55f,
        )
        LiquidRole.Capsule -> GlassStyle(
            quality = quality, blur = 10.dp, refraction = 0.7f, tint = tint(0.85f), rim = 0.6f, saturation = 1.4f,
            dispersion = true, dispersionAmount = 0.35f, engine = look.engine, bevel = 14.dp, thickness = 2f,
            specular = 0.7f, shade = 0.35f, grain = 0.05f, shadow = 0.45f,
        )
        LiquidRole.Bead -> GlassStyle(
            quality = quality, blur = 6.dp, refraction = 0.9f, tint = tint(0.7f), rim = 0.7f, saturation = 1.5f,
            dispersion = true, dispersionAmount = 0.4f, depth = true, swell = 0.55f, engine = look.engine,
            bevel = 40.dp, thickness = 1.6f, specular = 0.85f, shade = 0.3f, grain = 0.04f, shadow = 0.5f, glow = 0.2f,
        )
        LiquidRole.Card -> GlassStyle(
            quality = quality, blur = 3.dp, refraction = 0.6f, tint = tint(0.7f), rim = 0.45f, saturation = 1.3f,
            dispersion = true, dispersionAmount = 0.3f, engine = look.engine, bevel = 18.dp, thickness = 2.4f,
            specular = 0.6f, shade = 0.4f, grain = 0.05f, shadow = 0.5f,
        )
    }
}

/** Liquid glass of [role] on any element. */
fun Modifier.liquid(backdrop: Backdrop, role: LiquidRole, shape: CornerBasedShape, look: LiquidLook, exported: LayerBackdrop? = null): Modifier =
    liquidGlass(backdrop, shape, liquidStyle(role, look), exported)

/**
 * Liquid glass whose outline is any [shape] (read while drawing, so it can morph every frame without recomposing),
 * for the sheet whose top edge bulges. The bending follows [radii]'s rounded rectangle under [headroom]; where the
 * outline leaves it (the bulge), the glass is blur and tint with the rim of light.
 */
fun Modifier.liquidMorph(
    backdrop: Backdrop,
    shape: () -> Shape,
    radii: CornerBasedShape,
    style: GlassStyle,
    exported: LayerBackdrop? = null,
    /** Room above the slab, in pixels, left for the bulge (the slab's refraction starts below it). */
    headroom: Float = 0f,
): Modifier =
    drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        highlight = rimOf(style),
        shadow = shadowOf(style),
        innerShadow = glowOf(style),
        exportedBackdrop = exported,
        effects = {
            look(style)
            if (style.quality == GlassQuality.Full) {
                if (style.blur > 0.dp) blur(style.blur.toPx())
                realGlass(radii, style, insetTop = headroom)
            } else {
                blur(maxOf(style.blur, 12.dp).toPx())
            }
        },
        onDrawSurface = { drawRect(style.tint) },
    )

/** A press that squashes like a drop and wobbles back (the launcher's press feel, for the kit). */
@Composable
private fun Modifier.squash(interaction: MutableInteractionSource, enabled: Boolean): Modifier {
    if (!enabled) return this
    val press = remember { Animatable(0f) }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { i ->
            val target = if (i is PressInteraction.Press) 1f else 0f
            press.animateTo(target, spring(dampingRatio = if (target > 0f) 0.8f else 0.42f, stiffness = if (target > 0f) 900f else 420f))
        }
    }
    return graphicsLayer {
        val p = press.value
        scaleX = 1f - 0.04f * p
        scaleY = 1f - 0.08f * p
    }
}

/** The big liquid sheet. [exported]: a layer its content can sample (glass on the sheet). */
@Composable
fun LiquidSurface(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    shape: CornerBasedShape = RoundedCornerShape(30.dp),
    exported: LayerBackdrop? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val look = LocalLiquid.current
    Box(modifier.liquid(backdrop, LiquidRole.Surface, shape, look, exported), content = content)
}

/**
 * A liquid pill: a button when [onClick] is set (at least 48 dp high, squashes when pressed, [label] read out by
 * TalkBack), or a field or badge when it is not.
 */
@Composable
fun LiquidCapsule(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    label: String? = null,
    minHeight: Dp = 48.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val look = LocalLiquid.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .squash(interaction, onClick != null)
            .defaultMinSize(minHeight = minHeight)
            .liquid(backdrop, LiquidRole.Capsule, shape, look)
            .then(
                if (onClick != null) Modifier.clickable(interaction, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
                else Modifier,
            )
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A small round liquid drop: a badge, a count, a round button (48 dp touch area when [onClick] is set). */
@Composable
fun LiquidBead(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    onClick: (() -> Unit)? = null,
    label: String? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val look = LocalLiquid.current
    val interaction = remember { MutableInteractionSource() }
    val touch = if (onClick != null) max(size.value, 48f).dp else size
    Box(
        modifier
            .size(touch)
            .then(
                if (onClick != null) Modifier.clickable(interaction, indication = null, role = Role.Button, onClickLabel = label, onClick = onClick)
                else Modifier,
            )
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .squash(interaction, onClick != null)
                .size(size)
                .liquid(backdrop, LiquidRole.Bead, CircleShape, look),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/** A liquid card: thin, sharp glass the wallpaper is seen through. */
@Composable
fun LiquidCard(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    shape: CornerBasedShape = RoundedCornerShape(24.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val look = LocalLiquid.current
    Box(modifier.liquid(backdrop, LiquidRole.Card, shape, look), content = content)
}
