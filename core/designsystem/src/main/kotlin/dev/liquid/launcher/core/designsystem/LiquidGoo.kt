package dev.liquid.launcher.core.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.effect
import dev.liquid.launcher.core.common.DebugLog
import kotlin.math.cos
import kotlin.math.sin

/*
 * Gooey glass (0.18.0, Phase 1, D223): one glass body made of a capsule and up to two drops that melt into each other.
 *
 * The outline is a signed distance field: the capsule's and each drop's distance, joined by a smooth minimum (the
 * polynomial smooth-min, a formula Inigo Quilez describes in his article "smooth minimum"; written here from the
 * formula, no code copied; credited in THIRD_PARTY.md), so a drop
 * leaving the capsule stretches a neck that thins and snaps, like oil. Inside the field the shader bends what is behind
 * (the same Snell model as [LiquidShader], with the normal taken from the field's slope), tints it with the liquid
 * veil and lights the edge facing the light. Outside it draws nothing. Used by the Study sheet's input and its
 * "Study with Claude" drop.
 */
object LiquidGooShader {
    const val SOURCE = """
        uniform shader content;

        uniform float2 size;
        uniform float2 offset;
        uniform float4 capsule;
        uniform float3 dropA;
        uniform float3 dropB;
        uniform float k;
        uniform float bevel;
        uniform float ior;
        uniform float2 toLight;
        uniform float specular;
        layout(color) uniform half4 tint;
        layout(color) uniform half4 rimColor;

        float smin(float a, float b, float r) {
            float h = clamp(0.5 + 0.5 * (b - a) / r, 0.0, 1.0);
            return mix(b, a, h) - r * h * (1.0 - h);
        }

        float field(float2 p) {
            float2 hs = capsule.zw;
            float rr = min(hs.x, hs.y);
            float2 q = abs(p - capsule.xy) - hs + rr;
            float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rr;
            if (dropA.z > 0.0) {
                d = smin(d, length(p - dropA.xy) - dropA.z, k);
            }
            if (dropB.z > 0.0) {
                d = smin(d, length(p - dropB.xy) - dropB.z, k);
            }
            return d;
        }

        float2 bend(float3 N, float eta) {
            float cosi = N.z;
            float kk = 1.0 - eta * eta * (1.0 - cosi * cosi);
            float3 R = float3(0.0, 0.0, -eta) + (eta * cosi - sqrt(max(kk, 0.0))) * N;
            return R.xy / max(-R.z, 0.05);
        }

        half4 main(float2 coord) {
            float2 p = coord + offset;
            float d = field(p);
            float alpha = clamp(0.5 - d, 0.0, 1.0);
            if (alpha <= 0.0) {
                return half4(0.0);
            }
            float2 n = float2(
                field(p + float2(1.0, 0.0)) - field(p - float2(1.0, 0.0)),
                field(p + float2(0.0, 1.0)) - field(p - float2(0.0, 1.0))
            );
            n = length(n) > 0.0001 ? normalize(n) : float2(0.0, -1.0);
            float b = max(bevel, 1.0);
            float u = 1.0 - clamp(-d / b, 0.0, 1.0);
            float lift = sqrt(max(1.0 - u * u, 0.0));
            float slope = 2.0 * u / max(lift, 0.02);
            float3 N = normalize(float3(n * slope, 1.0));
            half4 color = content.eval(coord + bend(N, 1.0 / ior) * (2.0 * b * lift));
            float3 rgb = mix(color.rgb, tint.rgb, tint.a);
            float edge = 1.0 - N.z;
            float facing = dot(n, toLight);
            float toward = max(facing, 0.0);
            float away = max(-facing, 0.0);
            rgb += rimColor.rgb * specular * pow(edge, 3.0) * (toward * toward + 0.4 * away * away);
            rgb += rimColor.rgb * 0.35 * smoothstep(1.5, 0.0, abs(d));
            return half4(clamp(rgb, 0.0, 1.0), 1.0) * alpha;
        }
    """

    internal val shared: android.graphics.RuntimeShader? by lazy {
        try {
            android.graphics.RuntimeShader(SOURCE).also { DebugLog.event("Liquid", "goo shader ready") }
        } catch (e: Throwable) {
            DebugLog.error("Liquid", "goo shader unavailable, plain capsule instead: $e")
            null
        }
    }
}

/** The bodies of a goo, in the element's pixels: a capsule and up to two drops (radius 0: no drop). */
class GooBodies(
    val capsuleCenter: Offset,
    val capsuleHalfWidth: Float,
    val capsuleHalfHeight: Float,
    val dropA: Offset = Offset.Zero,
    val dropARadius: Float = 0f,
    val dropB: Offset = Offset.Zero,
    val dropBRadius: Float = 0f,
    /** How far apart bodies still melt together, in pixels (the neck). */
    val melt: Float = 24f,
)

/**
 * Gooey liquid glass over [backdrop]: [bodies] is read while drawing, so the drops can move every frame without
 * recomposing. Lite: the same outline, blurred and tinted, with no bending. Where the shader cannot run, the capsule
 * alone, as plain liquid capsule glass on the whole element.
 */
fun Modifier.liquidGoo(backdrop: Backdrop, look: LiquidLook, bodies: () -> GooBodies): Modifier {
    val style = liquidStyle(LiquidRole.Capsule, look)
    if (LiquidGooShader.shared == null) return liquid(backdrop, LiquidRole.Capsule, androidx.compose.foundation.shape.RoundedCornerShape(50), look)
    return drawPlainBackdrop(
        backdrop = backdrop,
        shape = { RectangleShape },
        effects = {
            look(style)
            blur(if (look.quality == LiquidQuality.Full) style.blur.toPx() else 14.dp.toPx())
            val shader = LiquidGooShader.shared ?: return@drawPlainBackdrop
            val g = bodies()
            val pad = padding
            val angle = Math.toRadians(style.lightAngle.toDouble())
            val made = with(shader) {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("offset", -pad, -pad)
                setFloatUniform("capsule", g.capsuleCenter.x, g.capsuleCenter.y, g.capsuleHalfWidth, g.capsuleHalfHeight)
                setFloatUniform("dropA", g.dropA.x, g.dropA.y, g.dropARadius)
                setFloatUniform("dropB", g.dropB.x, g.dropB.y, g.dropBRadius)
                setFloatUniform("k", g.melt.coerceAtLeast(0.5f))
                setFloatUniform("bevel", style.bevel.toPx())
                setFloatUniform("ior", if (look.quality == LiquidQuality.Full) 1f + 0.8f * style.refraction else 1f)
                setFloatUniform("toLight", -cos(angle).toFloat(), -sin(angle).toFloat())
                setFloatUniform("specular", style.specular)
                setColorUniform("tint", style.tint.toArgb())
                setColorUniform("rimColor", Color.White.toArgb())
                android.graphics.RenderEffect.createRuntimeShaderEffect(this, "content")
            }
            effect(made.asComposeRenderEffect())
        },
    )
}
