package dev.liquid.launcher.feature.home

import android.content.Context
import android.os.Bundle
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.data.HomeItem
import dev.liquid.launcher.core.data.MedHq

/**
 * The Med HQ icon (0.18.0, D221): a tile in the icons' shape, in the accent from the wallpaper, with "HQ" in the
 * launcher's font and the label under it like an app's. A tap opens Claude's Artifacts ([HomeController.openMedHq]).
 */
@Composable
internal fun MedHqIcon(item: HomeItem, env: PageEnv, controller: HomeController) {
    val iconShape = controller.folderConfig.iconShape
    val shape = remember(iconShape) { medHqShape(iconShape) }
    val accent = HomeTheme.accent
    val ink = if (accent.luminance() > 0.5f) Color(0xFF111316) else Color.White
    Column(Modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .squareFraction(env.grid.iconFraction)
                    .clip(shape)
                    .background(Brush.linearGradient(listOf(lerp(accent, Color.White, 0.18f), lerp(accent, Color.Black, 0.28f)))),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "HQ",
                    style = TextStyle(fontFamily = HomeTheme.font, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
                    maxLines = 1,
                )
            }
        }
        if (env.grid.labels) {
            Text(
                item.name ?: "Med HQ",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                style = TextStyle(fontFamily = HomeTheme.font, color = env.contentColor, fontSize = env.grid.labelSizeSp.sp, textAlign = TextAlign.Center, shadow = env.shadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The icons' shape (as folders draw it): "system" and "rounded" are a rounded square. */
private fun medHqShape(id: String): Shape {
    if (id == "system" || id == "rounded") return RoundedCornerShape(28)
    return GenericShape { size, _ ->
        dev.liquid.launcher.core.data.IconShapes.path(id, size.minDimension)?.let { addPath(it.asComposePath()) }
    }
}

/**
 * Claude's widget, bound for Med HQ and kept in the view tree but never seen (D221): a 1 × 1 px slot at alpha 0
 * (attached and VISIBLE, not GONE), inside which the widget's own view is laid out at its home-screen size
 * (274 × 184 dp). The size matters twice: it is reported to Claude as the widget's size options, and Android 12+
 * picks which of a widget's layouts to show from the view's real size, so a 1 px view would get Glance's smallest
 * layout, without the button. The slot takes no touches and is hidden from accessibility (and so from the
 * launcher's own accessibility service). Only on the live home screen, and only once a widget is bound.
 */
@Composable
internal fun HiddenClaudeWidget(controller: HomeController) {
    val medHq = controller.data.medHq
    val id by medHq.widgetId.collectAsState()
    val bound = id ?: return
    key(bound) {
        val info = remember(bound) { medHq.boundInfo() }
        if (info != null) AndroidView(
            factory = { ctx ->
                HiddenWidgetFrame(ctx).apply {
                    val view = controller.data.widgets.host.createView(ctx, bound, info)
                    view.setPadding(0, 0, 0, 0)
                    addView(view)
                    try {
                        view.updateAppWidgetSize(Bundle(), listOf(SizeF(MedHq.WIDTH_DP, MedHq.HEIGHT_DP)))
                    } catch (e: Exception) {
                        DebugLog.error(MedHq.TAG, "size report failed: $e")
                    }
                    medHq.view = view
                    DebugLog.event(MedHq.TAG, "hidden widget $bound on the home screen (${info.provider.shortClassName})")
                }
            },
            onRelease = { frame ->
                if (medHq.view?.parent === frame) medHq.view = null
            },
            modifier = Modifier.layout { measurable, _ ->
                val p = measurable.measure(Constraints.fixed(1, 1))
                layout(1, 1) { p.place(0, 0) }
            },
        )
    }
}

/**
 * The 1 × 1 px slot of the hidden widget: transparent, untouchable, hidden from accessibility, and laying its one
 * child out at the widget's full size (beyond its own bounds, clipped, never drawn at alpha 0).
 */
private class HiddenWidgetFrame(context: Context) : FrameLayout(context) {
    init {
        alpha = 0f
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipChildren = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        val w = MeasureSpec.makeMeasureSpec((MedHq.WIDTH_DP * d).toInt(), MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec((MedHq.HEIGHT_DP * d).toInt(), MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(w, h)
        setMeasuredDimension(1, 1)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (i in 0 until childCount) getChildAt(i).let { it.layout(0, 0, it.measuredWidth, it.measuredHeight) }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean = false
}
