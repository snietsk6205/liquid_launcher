package dev.liquid.launcher.core.data

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Process
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import dev.liquid.launcher.core.common.DebugLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * "Med HQ" (0.17.0, D217): one tap opens the Claude app's Artifacts screen.
 *
 * That screen's activity is not exported, so the launcher cannot start it. Claude's home-screen widget (made with
 * Glance) has an "Artifacts" button whose PendingIntent can. So the launcher keeps that widget bound and on screen,
 * invisible (see `HiddenClaudeWidget` in feature/home), and a tap on Med HQ finds the button in the widget's views
 * and clicks it. When anything is missing it opens the Claude app normally and the debug log says why.
 *
 * The widget's id is kept in its own preferences file (not the layout), so no layout, undo or restore loses it, and
 * [LauncherData] keeps it out of the clean-up of unused widget ids.
 */
class MedHq(private val context: Context, private val widgets: AppWidgets) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _widgetId = MutableStateFlow(storedId())

    /** The bound widget's id, or null; the hidden widget is on screen while this is set. */
    val widgetId: StateFlow<Int?> = _widgetId

    /** The hidden widget's view, set while it is attached (by `HiddenClaudeWidget`). */
    @Volatile var view: AppWidgetHostView? = null

    private fun storedId(): Int? = prefs.getInt(KEY_ID, -1).takeIf { it >= 0 }

    /** True when the system's "allow" dialog was shown once already (D217: asked once, not on every tap). */
    val askedToBind: Boolean get() = prefs.getBoolean(KEY_ASKED, false)

    /** Adding Med HQ again from the widget list may ask again. */
    fun allowAskingAgain() = prefs.edit().putBoolean(KEY_ASKED, false).apply()

    /** The bound widget's info, or null (never bound, or the binding was lost: Claude uninstalled or cleared). */
    fun boundInfo(): AppWidgetProviderInfo? {
        val id = _widgetId.value ?: return null
        val info = widgets.info(id)
        if (info == null || info.provider.packageName != CLAUDE) {
            DebugLog.event(TAG, "widget $id is no longer bound to Claude" + (info?.let { " (it shows ${it.provider.flattenToShortString()})" } ?: "") + ", forgetting it")
            forget()
            return null
        }
        return info
    }

    private fun forget() {
        _widgetId.value?.let { widgets.delete(it) }
        prefs.edit().remove(KEY_ID).apply()
        _widgetId.value = null
        view = null
    }

    /** Claude's widget providers in this profile; the one whose name says "Artifacts" first (there may be several). */
    fun provider(): AppWidgetProviderInfo? {
        val list = try {
            widgets.manager.getInstalledProvidersForPackage(CLAUDE, Process.myUserHandle())
        } catch (e: Exception) {
            DebugLog.error(TAG, "listing Claude's widgets failed: $e")
            emptyList()
        }
        val pm = context.packageManager
        val labelled = list.map { it to (it.loadLabel(pm)?.toString().orEmpty()) }
        DebugLog.event(
            TAG,
            if (labelled.isEmpty()) "Claude offers no widget (is it installed, and in this profile?)"
            else "Claude's widgets: " + labelled.joinToString { (info, label) -> "\"$label\" (${info.provider.shortClassName})" },
        )
        return labelled.firstOrNull { it.second.contains("artifact", ignoreCase = true) }?.first ?: labelled.firstOrNull()?.first
    }

    /**
     * Binds Claude's widget when it is not bound: an id from the launcher's host, then the binding, silently when the
     * launcher was once allowed, else through the system's dialog ([ask]) at most once (D217). Calls [done] with
     * whether a widget is bound now.
     */
    fun bind(ask: (Intent, (Boolean) -> Unit) -> Unit, setUp: (Int, (Boolean) -> Unit) -> Unit, done: (Boolean) -> Unit) {
        if (boundInfo() != null) return done(true)
        val info = provider() ?: return done(false)
        val id = try {
            widgets.allocate()
        } catch (e: Exception) {
            DebugLog.error(TAG, "no widget id: $e")
            return done(false)
        }
        fun keep() {
            prefs.edit().putInt(KEY_ID, id).apply()
            _widgetId.value = id
            DebugLog.event(TAG, "Claude's widget bound as id $id")
            done(true)
        }
        fun setUpThenKeep() {
            if (!widgets.needsSetUp(info)) return keep()
            DebugLog.event(TAG, "Claude's widget has a set-up screen: opening it")
            setUp(id) { ok ->
                DebugLog.event(TAG, "set-up " + if (ok) "done" else "cancelled")
                if (ok) keep() else {
                    widgets.delete(id)
                    done(false)
                }
            }
        }
        if (widgets.bindIfAllowed(id, info)) {
            DebugLog.event(TAG, "bound without asking (the launcher may add widgets)")
            return setUpThenKeep()
        }
        if (askedToBind) {
            DebugLog.event(TAG, "binding needs the system's permission, which was asked once already and not given; add Med HQ again from the widget list to ask again")
            widgets.delete(id)
            return done(false)
        }
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        DebugLog.event(TAG, "asking the system for permission to bind Claude's widget")
        ask(widgets.bindIntent(id, info)) { ok ->
            DebugLog.event(TAG, "permission " + if (ok) "given" else "refused")
            if (ok) setUpThenKeep() else {
                widgets.delete(id)
                done(false)
            }
        }
    }

    /**
     * Clicks the widget's "Artifacts" button. Waits for the widget's first layout, at most [WAIT_MS], when it has not
     * drawn its button yet. Gives null when it clicked, else the reason it could not (for the log and the fallback).
     * Runs on the main thread.
     */
    suspend fun pressArtifacts(): String? {
        val started = android.os.SystemClock.uptimeMillis()
        fun attached(): AppWidgetHostView? = view?.takeIf { it.isAttachedToWindow }
        var host = attached()
        var target = host?.let { find(it) }
        if (target == null) {
            // Not drawn yet (or, just after binding, not even on screen): look again after each layout until it is.
            target = withTimeoutOrNull(WAIT_MS) {
                var found: View? = null
                while (found == null) {
                    val h = attached()
                    if (h == null) {
                        delay(16)
                    } else {
                        host = h
                        nextLayout(h)
                        found = find(h)
                    }
                }
                found
            }
            val waited = android.os.SystemClock.uptimeMillis() - started
            val shown = host
            if (shown == null) return "the hidden widget was not on screen after $waited ms"
            if (target == null) {
                val texts = texts(shown)
                return "no \"Artifacts\" button after waiting $waited ms (${shown.width}×${shown.height} px, " +
                    (if (texts.isEmpty()) "no text in it: the widget has not drawn" else "texts seen: " + texts.joinToString { "\"$it\"" }) + ")"
            }
            DebugLog.event(TAG, "the widget drew its button after $waited ms")
        }
        val root: View = host ?: return "the hidden widget is not on screen"
        val clickable = clickTarget(target, root)
            ?: return "found \"Artifacts\" (${target.javaClass.simpleName}) but neither it nor a view around it takes clicks"
        val ok = clickable.performClick()
        DebugLog.event(
            TAG,
            "pressed \"Artifacts\": " + (if (clickable === target) "the ${target.javaClass.simpleName} itself" else "its ${clickable.javaClass.simpleName} around it") +
                if (ok) "" else " (the click had no handler)",
        )
        return if (ok) null else "the click on \"Artifacts\" had no handler"
    }

    /** Waits for the next layout of the window (or 120 ms, in case views change without one). */
    private suspend fun nextLayout(host: View) {
        withTimeoutOrNull(120L) {
            suspendCancellableCoroutine { cont ->
                val observer = host.viewTreeObserver
                val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
                observer.addOnGlobalLayoutListener(listener)
                cont.invokeOnCancellation { host.post { if (observer.isAlive) observer.removeOnGlobalLayoutListener(listener) } }
            }
        }
    }

    companion object {
        const val CLAUDE = "com.anthropic.claude"
        const val TAG = "Med HQ"
        const val WAIT_MS = 1500L

        /** The widget's size as on a home screen (dp), so Glance draws its full layout with the button. */
        const val WIDTH_DP = 274f
        const val HEIGHT_DP = 184f

        private const val PREFS = "med_hq"
        private const val KEY_ID = "appWidgetId"
        private const val KEY_ASKED = "askedToBind"

        /** The widget id kept in [context]'s Med HQ preferences, for the clean-up of unused ids before [MedHq] exists. */
        fun storedId(context: Context): Int? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_ID, -1).takeIf { it >= 0 }

        /** A view's text or description is the button's: "Artifacts", any case, spaces around ignored. */
        fun isArtifacts(text: CharSequence?, description: CharSequence?): Boolean =
            text?.toString()?.trim().equals(LABEL, ignoreCase = true) ||
                description?.toString()?.trim().equals(LABEL, ignoreCase = true)

        private const val LABEL = "Artifacts"

        /** The first view, depth first, whose text or description is "Artifacts". */
        fun find(root: View): View? {
            val text = (root as? TextView)?.text
            if (isArtifacts(text, root.contentDescription)) return root
            if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i))?.let { return it }
            return null
        }

        /**
         * What to click: [found] when it has a click handler, else the nearest view around it that has one, up to
         * [root] (Glance puts the click on the box around the text).
         */
        fun clickTarget(found: View, root: View): View? {
            var v: View? = found
            while (v != null) {
                if (v.hasOnClickListeners()) return v
                if (v === root) break
                v = v.parent as? View
            }
            return null
        }

        /** Every text and description in the widget (for the log when the button is not found), at most 12. */
        fun texts(root: View): List<String> {
            val out = ArrayList<String>()
            fun walk(v: View) {
                if (out.size >= 12) return
                (v as? TextView)?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
                v.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += "[$it]" }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(root)
            return out
        }
    }
}
