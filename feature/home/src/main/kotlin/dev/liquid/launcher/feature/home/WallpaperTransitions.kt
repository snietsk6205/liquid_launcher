package dev.liquid.launcher.feature.home

import android.graphics.RuntimeShader
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.unit.dp

/**
 * Wallpaper and layout transitions (0.4.1, D59; 0.7.0, D103). The old screen is a picture laid over
 * the new one, which is already live underneath. The picture leaves (faded, blurred, or through a
 * GPU shader for ripple, ink, shine and melt) while the new screen settles into place, so both
 * halves move and the change reads as one motion rather than a picture fading off.
 *
 * Shaders are AGSL (Android 13+, the launcher's minimum), applied to the picture's layer only.
 */
internal object WallpaperTransitions {
    /** Every style, in the order the setting lists them. */
    val styles = listOf(
        "liquid", "ripple", "pill", "ink", "shine", "melt",
        // 0.18.0 (Phase 5): ported from gl-transitions (MIT; see below), and the launcher's own shatter and sand.
        "burn", "glitch", "crosswarp", "pixelate", "iris", "slats", "wipe", "perlin", "zoomblur", "shatter", "sand",
        // 0.21.0 (D240): ported from skwd-paper, a wall of the library's pictures and Med's guide lines (TransitionScenes.kt).
        "inkwell", "guides", "wall", "slatturn", "arcade", "cutout", "relay", "heart",
        "zoom", "depth", "slide", "fade", "none",
    )

    /** 0.21.0: the styles drawn from pictures of both screens (TransitionScenes.kt, SandTransition.kt), over a home screen that waits. */
    val scenes: Set<String> = TransitionScene.styles + "sand"

    /** 0.18.0: the styles drawn by a shader with the common uniforms (image, size, progress, origin, density). */
    private val ported = setOf("burn", "glitch", "crosswarp", "pixelate", "iris", "slats", "wipe", "perlin", "zoomblur", "shatter")

    /** 0.18.0: a short name for a chip (the Slices picker's apply sheet). */
    fun label(style: String): String = when (style) {
        "random" -> "Random"
        "pill" -> "Liquid wipe"
        "fade" -> "Cross-fade"
        "crosswarp" -> "Cross warp"
        "zoomblur" -> "Zoom blur"
        "perlin" -> "Noise"
        "inkwell" -> "Inkwell drop"
        "guides" -> "Guide lines"
        "wall" -> "Picture wall"
        "slatturn" -> "Slat turn"
        "arcade" -> "Sunlit arcade"
        "cutout" -> "Photo cutout"
        "relay" -> "Crop relay"
        "heart" -> "Paper heart"
        else -> style.replaceFirstChar { it.uppercase() }
    }

    /** 0.18.0: "random" as one of the styles (never None), anything else as it is. */
    fun resolve(style: String): String = if (style == "random") styles.filter { it != "none" }.random() else style

    /** The curve progress follows: shader styles sweep at a steady pace, the others decelerate softly. */
    fun easing(style: String): Easing = when (style) {
        // The scenes carry their own curves.
        in TransitionScene.styles -> if (style == "inkwell") CubicBezierEasing(0.3f, 0.1f, 0.45f, 1f) else androidx.compose.animation.core.LinearEasing
        "ripple", "pill", "ink", "shine", "melt", "burn", "iris", "slats", "wipe", "perlin", "shatter", "sand" -> CubicBezierEasing(0.35f, 0f, 0.25f, 1f)
        "glitch", "crosswarp", "pixelate", "zoomblur" -> CubicBezierEasing(0.45f, 0f, 0.35f, 1f)
        else -> CubicBezierEasing(0.2f, 0f, 0f, 1f)
    }

    /** How long a style takes relative to the "Transition length" setting: the shader sweeps need a little more. */
    fun lengthFactor(style: String): Float = when (style) {
        "ripple", "ink", "melt" -> 1.35f
        "pill" -> 1.25f
        "shine" -> 1.2f
        "burn", "perlin", "shatter" -> 1.4f
        "sand" -> 3.2f
        // 0.21.0: whole little films; at the default 520 ms these are 1.6 to 3 seconds (a tap skips to the end).
        "inkwell" -> 3f
        "guides" -> 3.9f
        "wall" -> 4f
        "relay" -> 4.8f
        "slatturn", "arcade" -> 5f
        "cutout" -> 5.4f
        "heart" -> 5.8f
        "slats", "iris", "wipe", "crosswarp" -> 1.15f
        else -> 1f
    }

    private const val NOISE = """
        float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
        float noise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), u.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), u.x), u.y);
        }
        float fbm(float2 p) {
            float v = 0.0;
            float a = 0.5;
            for (int i = 0; i < 4; i++) { v += a * noise(p); p *= 2.03; a *= 0.5; }
            return v;
        }
    """

    /** A ring wave from [origin]: the old picture bends outward on the crest and is gone behind it. */
    private const val RIPPLE = """
        uniform shader image;
        uniform float2 size;
        uniform float progress;
        uniform float2 origin;
        uniform float density;
        half4 main(float2 p) {
            float2 far = max(origin, size - origin);
            float r = progress * length(far) * 1.12;
            float d = distance(p, origin);
            float width = 70.0 * density;
            float k = (d - r) / width;
            float crest = exp(-k * k * 3.0);
            float2 dir = (p - origin) / max(d, 0.001);
            float2 q = p - dir * crest * 26.0 * density * (1.0 - progress * 0.6);
            half4 c = image.eval(q);
            c.rgb += half(crest * 0.12) * c.a;
            float a = smoothstep(-0.7, 0.7, k);
            return c * half(a);
        }
    """

    /**
     * 0.16.0 (D202): a liquid wipe out of the pill. The new screen grows from [origin] (the pill) as a drop with a slowly
     * wobbling rim; just outside the rim the old picture bends outward, as glass does at the edge of a drop.
     */
    private const val PILL = """
        uniform shader image;
        uniform float2 size;
        uniform float progress;
        uniform float2 origin;
        uniform float density;
        half4 main(float2 p) {
            float2 far = max(origin, size - origin);
            float r = progress * length(far) * 1.1;
            float2 d = p - origin;
            float dist = length(d);
            float ang = atan(d.y, d.x);
            float wob = (sin(ang * 5.0 + progress * 6.0) * 0.55 + sin(ang * 9.0 - progress * 4.0) * 0.3) * 16.0 * density * (0.35 + progress);
            float k = (dist - (r + wob)) / (36.0 * density);
            float rim = exp(-k * k * 2.2) * step(-0.6, k);
            float2 dir = d / max(dist, 0.001);
            float2 q = p + dir * rim * 28.0 * density * (1.0 - progress * 0.5);
            half4 c = image.eval(q);
            c.rgb += half(rim * 0.1) * c.a;
            return c * half(smoothstep(-0.5, 0.5, k));
        }
    """

    /** The old picture dissolves through soft, cloudy patches with a faint glow at the edge. */
    private const val INK = NOISE + """
        uniform shader image;
        uniform float2 size;
        uniform float progress;
        half4 main(float2 p) {
            float n = clamp((fbm(p / size.y * 5.0) - 0.12) / 0.72, 0.0, 1.0);
            float edge = 0.09;
            float t = progress * (1.0 + edge * 2.0) - edge;
            float a = smoothstep(t - edge, t + edge, n);
            float glow = clamp(1.0 - abs(n - t) / edge, 0.0, 1.0);
            half4 c = image.eval(p);
            c.rgb += half(glow * 0.22) * c.a;
            return c * half(a);
        }
    """

    /** A diagonal sweep with a bright pane of glass at its edge that bends what it passes over. */
    private const val SHINE = """
        uniform shader image;
        uniform float2 size;
        uniform float progress;
        uniform float density;
        half4 main(float2 p) {
            float2 uv = p / size;
            float s = (uv.x * 0.55 + (1.0 - uv.y) * 0.45);
            float w = 0.07;
            float front = mix(-w * 2.0, 1.0 + w * 2.0, progress);
            float a = smoothstep(front - w, front + w, s);
            float z = (s - front) / w * 1.4;
            float sheen = exp(-z * z);
            float2 q = p + float2(0.55, -0.45) * sheen * 22.0 * density;
            half4 c = image.eval(q);
            c.rgb += half(sheen * 0.32) * c.a;
            return c * half(a);
        }
    """

    /** The old picture runs down in uneven streams, like paint, and thins out as it goes. */
    private const val MELT = NOISE + """
        uniform shader image;
        uniform float2 size;
        uniform float progress;
        half4 main(float2 p) {
            float x = p.x / size.x;
            float speed = 0.35 + 0.65 * noise(float2(x * 14.0, 3.7));
            float t = clamp(progress * 1.3 - (1.0 - speed) * 0.3, 0.0, 1.0);
            float drop = t * t * size.y * (0.45 + 0.55 * speed);
            float2 q = float2(p.x + (noise(float2(x * 30.0, p.y / size.y * 4.0)) - 0.5) * 10.0 * t, p.y - drop);
            half4 c = q.y < 0.0 ? half4(0.0) : image.eval(q);
            float a = 1.0 - smoothstep(0.45, 1.0, progress * (0.85 + 0.3 * speed));
            return c * half(a);
        }
    """

    /*
     * 0.18.0 (Phase 5): transitions ported from gl-transitions (github.com/gl-transitions/gl-transitions, MIT, "Copyright
     * (c) 2017-present gl-transitions contributors"; each file's header names its author and says MIT too, kept below).
     * There a shader mixes the old and the new picture; here only the old screen's picture is drawn, over the new screen
     * that is already live, so each one is rewritten as what happens to the old picture: where gl-transitions shows the
     * new one, this one is transparent. Where both pictures moved (Pixelize, CrossZoom), only the old one does.
     */
    private const val COMMON = """
        uniform shader image;
        uniform float2 size;
        uniform float progress;
        uniform float2 origin;
        uniform float density;
    """

    /** BurnThrough.glsl. Author: liubailin2020@gmail.com. License: MIT. The old picture burns away in glowing patches. */
    private const val BURN = NOISE + COMMON + """
        half4 main(float2 p) {
            float2 uv = p / size.y;
            float n = fbm(uv * 4.0);
            float e = progress * 1.05 - 0.05;
            float l = smoothstep(e, e + 0.05, n);
            float edge = (1.0 - l) * l * 5.0;
            half4 c = image.eval(p) * half(l);
            // The glowing edge, over both pictures.
            return c + half4(1.0, 0.5, 0.0, 1.0) * half(clamp(edge, 0.0, 1.0) * 0.9);
        }
    """

    /** GlitchMemories.glsl. Author: Gunnar Roth, based on work from natewave. License: MIT. Colour-shifted blocks, fading. */
    private const val GLITCH = COMMON + """
        half4 main(float2 p) {
            float2 uv = p / size;
            float2 block = floor(p / (16.0 * density));
            float2 uvNoise = block / 64.0 + floor(float2(progress) * float2(1200.0, 3500.0)) / 64.0;
            float2 dist = (fract(uvNoise) - 0.5) * 0.3 * (1.0 - progress) * smoothstep(0.0, 0.05, progress);
            half4 r = image.eval((uv + dist * 0.2) * size);
            half4 g = image.eval((uv + dist * 0.3) * size);
            half4 b = image.eval((uv + dist * 0.5) * size);
            return half4(r.r, g.g, b.b, g.a) * half(1.0 - progress);
        }
    """

    /** CrossWarp.glsl. Author: Eke Péter. License: MIT. The old picture zooms in and away, sweeping from right to left. */
    private const val CROSSWARP = COMMON + """
        half4 main(float2 p) {
            float2 uv = p / size;
            float x = smoothstep(0.0, 1.0, progress * 2.0 + uv.x - 1.0);
            float2 q = (uv - 0.5) * (1.0 - x) + 0.5;
            return image.eval(q * size) * half(1.0 - x);
        }
    """

    /** Pixelize.glsl. Author: gre. License: MIT. The old picture breaks into squares as it fades (only it pixelates here). */
    private const val PIXELATE = COMMON + """
        half4 main(float2 p) {
            float2 uv = p / size;
            float d = min(progress, 0.5);
            float dist = ceil(d * 50.0) / 50.0;
            float2 squares = float2(20.0, 20.0 * size.y / size.x);
            float2 square = 2.0 * dist / squares;
            float2 q = dist > 0.0 ? (floor(uv / square) + 0.5) * square : uv;
            return image.eval(q * size) * half(1.0 - smoothstep(0.25, 1.0, progress));
        }
    """

    /** CircleOpen.glsl. Author: gre. License: MIT. A soft circle opens from where you tapped (the middle) onto the new one. */
    private const val IRIS = COMMON + """
        half4 main(float2 p) {
            float smoothness = 0.3;
            float far = length(max(origin, size - origin)) / length(size);
            float d = distance(p, origin) / length(size) / max(far, 0.001);
            float m = smoothstep(-smoothness, 0.0, d - progress * (1.0 + smoothness));
            return image.eval(p) * half(m);
        }
    """

    /** WindowSlices.glsl. Author: gre. License: MIT. The new picture shows through slats that widen, left to right. */
    private const val SLATS = COMMON + """
        half4 main(float2 p) {
            float2 uv = p / size;
            float smoothness = 0.5;
            float pr = smoothstep(-smoothness, 0.0, uv.x - progress * (1.0 + smoothness));
            float s = step(pr, fract(10.0 * uv.x));
            return image.eval(p) * half(1.0 - s);
        }
    """

    /** DirectionalWipe.glsl. Author: gre. License: MIT. A soft diagonal wipe from the bottom left. */
    private const val WIPE = COMMON + """
        half4 main(float2 p) {
            float2 uv = float2(p.x / size.x, 1.0 - p.y / size.y);
            float2 v = normalize(float2(1.0, -1.0));
            v /= abs(v.x) + abs(v.y);
            float d = v.x * 0.5 + v.y * 0.5;
            float smoothness = 0.5;
            float m = (1.0 - step(progress, 0.0)) * (1.0 - smoothstep(-smoothness, 0.0, v.x * uv.x + v.y * uv.y - (d - 0.5 + progress * (1.0 + smoothness))));
            return image.eval(p) * half(1.0 - m);
        }
    """

    /** PerlinDissolve.glsl. Author: Rich Harris. License: MIT. The new picture appears through blobs of noise. */
    private const val PERLIN = COMMON + """
        float rnd(float2 co) {
            float dt = dot(co, float2(12.9898, 78.233));
            float sn = mod(dt, 3.14);
            return fract(sin(sn) * 43758.5453);
        }
        float pnoise(float2 st) {
            float2 i = floor(st);
            float2 f = fract(st);
            float a = rnd(i);
            float b = rnd(i + float2(1.0, 0.0));
            float c = rnd(i + float2(0.0, 1.0));
            float d = rnd(i + float2(1.0, 1.0));
            float2 u = f * f * (3.0 - 2.0 * f);
            return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
        }
        half4 main(float2 p) {
            float2 uv = p / size.x;
            float n = pnoise(uv * 4.0);
            float smoothness = 0.01;
            float pr = mix(-smoothness, 1.0 + smoothness, progress);
            float q = smoothstep(pr - smoothness, pr + smoothness, n);
            return image.eval(p) * half(q);
        }
    """

    /**
     * CrossZoom.glsl. Author: rectalogic, ported by gre; based on evanw/glfx.js's zoomblur. License: MIT. The old picture
     * streaks into a zoom blur as it dissolves (20 samples instead of 40: a phone's whole screen, at 90 Hz).
     */
    private const val ZOOMBLUR = COMMON + """
        float rnd(float2 co) { return fract(sin(dot(co, float2(12.9898, 78.233))) * 43758.5453); }
        float expoInOut(float t) {
            if (t <= 0.0) return 0.0;
            if (t >= 1.0) return 1.0;
            t = t * 2.0;
            if (t < 1.0) return 0.5 * pow(2.0, 10.0 * (t - 1.0));
            return 0.5 * (-pow(2.0, -10.0 * (t - 1.0)) + 2.0);
        }
        half4 main(float2 p) {
            float2 uv = p / size;
            float2 center = float2(0.25 + 0.5 * progress, 0.5);
            float dissolve = expoInOut(progress);
            float strength = -0.4 * 0.5 * (cos(3.14159265 * progress / 0.5) - 1.0);
            half4 color = half4(0.0);
            float total = 0.0;
            float2 toCenter = center - uv;
            float offset = rnd(p);
            for (int i = 0; i <= 20; i++) {
                float percent = (float(i) + offset) / 20.0;
                float weight = 4.0 * (percent - percent * percent);
                color += image.eval((uv + toCenter * percent * strength) * size) * half(weight);
                total += weight;
            }
            return color / half(total) * half(1.0 - dissolve);
        }
    """

    /**
     * The launcher's own: the old screen breaks into tiles that shrink, drop and fade, starting where you tapped. Each
     * pixel looks for the tile it now shows among its own and the eight around it. 0.21.0: it reads the picture twice at most
     * (the falling tile that has faded least, over the one still in place), not once per tile: the phone's log had a
     * frame of 1240 ms in this transition.
     */
    private const val SHATTER = COMMON + """
        float h1(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
        half4 main(float2 p) {
            float cell = 72.0 * density;
            float2 home = floor(p / cell);
            float reach = length(size);
            float still = 0.0;
            float least = 2.0;
            float2 from = p;
            for (int j = -1; j <= 1; j++) {
                for (int i = -1; i <= 1; i++) {
                    float2 c = home + float2(float(i), float(j));
                    float2 centre = (c + 0.5) * cell + (float2(h1(c), h1(c + 7.3)) - 0.5) * cell * 0.3;
                    float start = 0.55 * distance(centre, origin) / reach + 0.12 * h1(c + 3.1);
                    float t = clamp((progress - start) / 0.4, 0.0, 1.0);
                    if (t <= 0.0) {
                        if (i == 0 && j == 0) still = 1.0;
                        continue;
                    }
                    float s = 1.0 - 0.55 * t;
                    float2 fall = float2((h1(c + 1.7) - 0.5) * 40.0, 220.0 * t) * density * t;
                    float2 q = centre + (p - centre - fall) / s;
                    if (t < least && floor(q / cell) == c) {
                        least = t;
                        from = q;
                    }
                }
            }
            half4 falling = image.eval(from) * half(clamp(1.0 - least, 0.0, 1.0));
            return falling + image.eval(p) * half(still) * (1.0 - falling.a);
        }
    """

    private val sources = mapOf(
        "ripple" to RIPPLE, "pill" to PILL, "ink" to INK, "shine" to SHINE, "melt" to MELT,
        "burn" to BURN, "glitch" to GLITCH, "crosswarp" to CROSSWARP, "pixelate" to PIXELATE, "iris" to IRIS,
        "slats" to SLATS, "wipe" to WIPE, "perlin" to PERLIN, "zoomblur" to ZOOMBLUR, "shatter" to SHATTER,
    )
    private val compiled = HashMap<String, RuntimeShader?>()

    /** The shader of [style], compiled once; null when it does not compile here (that style then falls back to liquid). */
    @Synchronized
    private fun shader(style: String): RuntimeShader? {
        if (compiled.containsKey(style)) return compiled[style]
        val source = sources[style] ?: return null
        val shader = try {
            RuntimeShader(source)
        } catch (e: Throwable) {
            dev.liquid.launcher.core.common.DebugLog.error("Wallpaper", "transition shader \"$style\" unavailable: $e")
            null
        }
        compiled[style] = shader
        return shader
    }

    private var warmed = false

    /** Compiles every shader ahead of the first change (off the main thread) and says which work, once per process. */
    @Synchronized
    fun warmUp() {
        if (warmed) return
        warmed = true
        val ok = sources.keys.filter { shader(it) != null }.toMutableList()
        val failed = (sources.keys - ok.toSet()).toMutableList()
        // 0.18.0: sand's cut shader too (made per transition in SandTransition), so the emulator test checks it.
        if (runCatching { RuntimeShader(SAND_CUT_SHADER) }.isSuccess) ok += "sand" else failed += "sand"
        if (runCatching { RuntimeShader(TransitionScene.INKWELL) }.isSuccess) ok += "inkwell" else failed += "inkwell"
        // 0.21.0: the grains' own programs, one a pattern.
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            val bad = SandPattern.entries.mapNotNull { p -> runCatching { SandMesh.specification(p) }.exceptionOrNull()?.let { "${p.id}: ${it.message}" } }
            if (bad.isEmpty()) ok += "sand grains" else failed += "sand grains (${bad.joinToString("; ").take(300)})"
        }
        dev.liquid.launcher.core.common.DebugLog.event(
            "Wallpaper",
            "transition shaders ready: " + ok.joinToString(", ") + if (failed.isEmpty()) "" else "; failed: " + failed.joinToString(", "),
        )
    }

    /** The old screen's picture leaving, at progress [p] (0 = all there, 1 = gone). [origin] is where a ripple starts. */
    fun GraphicsLayerScope.oldScreenLeaving(p: Float, style: String, origin: Offset?) {
        val pc = p.coerceIn(0f, 1f)
        val density = density
        fun shaderStyle(setUp: RuntimeShader.() -> Unit): Boolean {
            val shader = shader(style) ?: return false
            shader.setUp()
            renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "image").asComposeRenderEffect()
            return true
        }
        val done = when (style) {
            "ripple" -> shaderStyle {
                run {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("progress", pc)
                    val o = origin ?: Offset(size.width / 2f, size.height * 0.8f)
                    setFloatUniform("origin", o.x, o.y)
                    setFloatUniform("density", density)
                }
            }
            "pill" -> shaderStyle {
                run {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("progress", pc)
                    val o = origin ?: Offset(size.width / 2f, size.height * 0.93f)
                    setFloatUniform("origin", o.x, o.y)
                    setFloatUniform("density", density)
                }
            }
            "ink" -> shaderStyle {
                run {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("progress", pc)
                }
            }
            "shine" -> shaderStyle {
                run {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("progress", pc)
                    setFloatUniform("density", density)
                }
            }
            "melt" -> shaderStyle {
                run {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("progress", pc)
                }
            }
            in ported -> shaderStyle {
                run {
                    setFloatUniform("size", size.width, size.height)
                    setFloatUniform("progress", pc)
                    val o = origin ?: Offset(size.width / 2f, size.height / 2f)
                    setFloatUniform("origin", o.x, o.y)
                    setFloatUniform("density", density)
                }
            }
            "slide" -> {
                translationX = -pc * size.width
                true
            }
            "depth" -> {
                alpha = (1f - pc * 1.1f).coerceIn(0f, 1f)
                val scale = 1f - 0.1f * pc
                scaleX = scale
                scaleY = scale
                true
            }
            "zoom" -> {
                // You pass through the old screen: it grows towards you, blurs and fades.
                alpha = (1f - pc * 1.25f).coerceIn(0f, 1f)
                val scale = 1f + 0.16f * pc
                scaleX = scale
                scaleY = scale
                val radius = 22.dp.toPx() * pc
                renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                true
            }
            "fade" -> {
                alpha = 1f - pc
                true
            }
            else -> false
        }
        if (!done) {
            // Liquid: blurs as it fades, swelling very slightly.
            alpha = (1f - pc * 1.15f).coerceIn(0f, 1f)
            val radius = 26.dp.toPx() * pc
            renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
            val scale = 1f + 0.025f * pc
            scaleX = scale
            scaleY = scale
        }
    }

    /**
     * The new screen's part (pages and widgets): it settles into place while the old picture leaves.
     * Multiplies into what the layer already has (the drawer and search transitions).
     */
    fun GraphicsLayerScope.newScreenArriving(p: Float, style: String) {
        val rest = 1f - p.coerceIn(0f, 1f)
        if (rest <= 0f) return
        when (style) {
            "liquid", "ripple", "pill" -> {
                val scale = 1f + 0.025f * rest
                scaleX *= scale
                scaleY *= scale
            }
            "depth" -> {
                // Comes forward as the old one sinks back.
                val scale = 1f + 0.06f * rest
                scaleX *= scale
                scaleY *= scale
            }
            "zoom" -> {
                // Was behind the old screen and comes into focus.
                val scale = 1f - 0.08f * rest
                scaleX *= scale
                scaleY *= scale
            }
            "slide" -> translationX += rest * size.width * 0.3f
            "shine" -> translationX += rest * size.width * 0.04f
            "melt" -> translationY -= rest * size.height * 0.03f
        }
    }

    /** The new wallpaper's part: a slight settle for the styles that move the new screen (never smaller than the screen). */
    fun GraphicsLayerScope.newWallpaperArriving(p: Float, style: String) {
        val rest = 1f - p.coerceIn(0f, 1f)
        if (rest <= 0f) return
        val grow = when (style) {
            "liquid", "ripple", "pill" -> 0.03f
            "depth" -> 0.06f
            "ink" -> 0.02f
            else -> 0f
        }
        if (grow == 0f) return
        val scale = 1f + grow * rest
        scaleX *= scale
        scaleY *= scale
    }
}
