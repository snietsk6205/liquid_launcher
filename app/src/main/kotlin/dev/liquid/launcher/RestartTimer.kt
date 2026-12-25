package dev.liquid.launcher

import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.common.RestartPlan
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.feature.home.RestartGate
import dev.liquid.launcher.feature.redirect.LauncherAccessibilityService
import dev.liquid.launcher.feature.redirect.RedirectStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * 0.19.0 (D232), Settings › System › Restart timer: the launcher restarts itself regularly (every 6, 12 or 24 hours, or
 * every night at a chosen time), so a launcher that has run for days starts afresh. Only while the screen is off and
 * another app was in front when it went off, never while a transition plays or a screen of the launcher is open.
 *
 * What is kept: the layout, the library and the other data files are written first ([LauncherData.flush]), the
 * settings' last writes are waited for, and the debug log is written to a file and read back at the next start (it
 * lives in memory). The process then ends with [Process.killProcess]: the system brings back the redirect's
 * accessibility service by itself (it is a bound service, restarted when its process dies, as after a crash; a
 * `force-stop` would instead unbind it), and an alarm a few seconds later starts the process in case it has not.
 * The next start logs whether the service came back ("restart: back …").
 */
internal object RestartTimer {
    private const val PREFS = "restart_timer"
    private const val KEY_STARTED = "startedAt"
    private const val KEY_RESTARTED = "restartedAt"
    private const val KEY_REASON = "reason"
    private const val LOG_FILE = "log-before-restart.txt"
    private const val ACTION_CHECK = "dev.liquid.launcher.RESTART_CHECK"
    private const val ACTION_WAKE = "dev.liquid.launcher.RESTART_WAKE"

    /** True when the screen went off (or is off) with one of the launcher's screens in front. */
    @Volatile
    private var inFront = false
    private var started = 0

    @Volatile
    private var restarting = false

    /** At every start of the launcher's process: the log of before the restart back, the next check planned. */
    fun onStart(app: LauncherApp) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val restartedAt = prefs.getLong(KEY_RESTARTED, 0L)
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY_STARTED, now).remove(KEY_RESTARTED).apply()
        val saved = File(app.filesDir, LOG_FILE)
        if (saved.exists()) {
            runCatching { DebugLog.restore(DebugLog.decode(saved.readText())) }
            saved.delete()
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                started++
                inFront = true
            }

            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                // The last of the launcher's screens stopped: with the screen on, you went to another app; with the
                // screen off, the launcher was in front when it went off.
                if (started == 0) inFront = !app.getSystemService(PowerManager::class.java).isInteractive
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        if (restartedAt > 0L) {
            val reason = prefs.getString(KEY_REASON, "").orEmpty()
            prefs.edit().remove(KEY_REASON).apply()
            val back = (now - restartedAt) / 1000.0
            app.appScope.launch { reportBack(app, back, reason) }
        }
        schedule(app)
    }

    /** The service's state after a restart: connected again, or why not. */
    private suspend fun reportBack(app: LauncherApp, backSeconds: Double, reason: String) {
        val enabled = serviceEnabled(app)
        if (!enabled) {
            DebugLog.event("Restart", "restart: back %.1f s after it (%s); the redirect's accessibility service is off in Android's settings, nothing to wait for".format(backSeconds, reason))
            return
        }
        val t = SystemClock.elapsedRealtime()
        val connected = withTimeoutOrNull(30_000) { RedirectStatus.connected.first { it } } != null
        val waited = (SystemClock.elapsedRealtime() - t) / 1000.0
        DebugLog.event(
            "Restart",
            if (connected) "restart: back %.1f s after it (%s); the redirect's accessibility service connected by itself %.1f s after the start".format(backSeconds, reason, waited)
            else "restart: back %.1f s after it (%s); the redirect's accessibility service is enabled but has NOT connected within 30 s".format(backSeconds, reason),
        )
    }

    private fun serviceEnabled(context: Context): Boolean {
        val mine = ComponentName(context, LauncherAccessibilityService::class.java).flattenToString()
        val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return list.split(':').any { it.equals(mine, ignoreCase = true) }
    }

    private fun mode(app: LauncherApp) = app.settings.get(LauncherSettings.RestartEvery)
    private fun nightAt(app: LauncherApp) = app.settings.get(LauncherSettings.RestartNightAt).toIntOrNull() ?: 240

    private fun since(app: LauncherApp): Long =
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_STARTED, System.currentTimeMillis())

    /** Plans the next look (an inexact alarm: no exact-alarm permission); none while the timer is off. */
    fun schedule(context: Context) {
        val app = context.applicationContext as? LauncherApp ?: return
        val alarms = app.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            app, 1, Intent(app, RestartReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = RestartPlan.nextCheck(mode(app), nightAt(app), since(app), System.currentTimeMillis())
        if (next == null) {
            alarms.cancel(intent)
            return
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
    }

    /** The screen went off, or the planned time came: restarts if it is due and nothing is in the way. */
    fun check(app: LauncherApp, why: String) {
        val mode = mode(app)
        if (mode == "off" || restarting) return
        val now = System.currentTimeMillis()
        if (!RestartPlan.isDue(mode, nightAt(app), since(app), now)) {
            schedule(app)
            return
        }
        val waitFor = when {
            app.getSystemService(PowerManager::class.java).isInteractive -> "the screen is on"
            inFront -> "the launcher was in front when the screen went off"
            else -> RestartGate.busy?.invoke()
        }
        if (waitFor != null) {
            DebugLog.decision("Restart", "restart: due (${RestartPlan.describe(mode, nightAt(app))}), waiting: $waitFor")
            schedule(app)
            return
        }
        val hours = (now - since(app)) / 3_600_000.0
        restart(app, "%s, after %.1f h; %s".format(RestartPlan.describe(mode, nightAt(app)), hours, why))
    }

    /**
     * Saves everything, plans the wake-up and ends the process. [reason] goes to the log, before and after. [byHand]
     * (Restart now): the screen is on, as you are looking at it; what is open is closed first; only something still moving calls it off.
     */
    fun restart(app: LauncherApp, reason: String, byHand: Boolean = false) {
        if (restarting) return
        restarting = true
        // 0.21.0: asked by hand, it closes what is open, as Home does; it was called off without a word when, say, editing was on.
        if (byHand) RestartGate.close?.invoke()
        DebugLog.event("Restart", "restart: $reason; saving the data, the settings and the log first")
        app.appScope.launch {
            try {
                withContext(Dispatchers.IO) { app.data.flush() }
                // The settings' last writes (each takes milliseconds), at most two seconds.
                val until = SystemClock.elapsedRealtime() + 2000
                while (app.settings.writesPending && SystemClock.elapsedRealtime() < until) delay(50)
                // A last look: something may have opened meanwhile.
                val busy = if (!byHand && app.getSystemService(PowerManager::class.java).isInteractive) "the screen came on" else RestartGate.busy?.invoke()
                if (busy != null) {
                    DebugLog.event("Restart", "restart: called off ($busy)")
                    restarting = false
                    schedule(app)
                    return@launch
                }
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong(KEY_RESTARTED, System.currentTimeMillis())
                    .putString(KEY_REASON, reason)
                    .commit()
                withContext(Dispatchers.IO) {
                    File(app.filesDir, LOG_FILE).writeText(DebugLog.encode(DebugLog.snapshot()))
                }
                val alarms = app.getSystemService(AlarmManager::class.java)
                alarms.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 3000,
                    PendingIntent.getBroadcast(
                        app, 2, Intent(app, RestartReceiver::class.java).setAction(ACTION_WAKE),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
                Process.killProcess(Process.myPid())
            } catch (e: Throwable) {
                DebugLog.error("Restart", "restart: failed ($e); the launcher keeps running")
                restarting = false
            }
        }
    }
}

/** 0.19.0 (D232): the restart timer's alarms: a planned look, or the wake-up just after a restart (starting the process is all it does). */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? LauncherApp ?: return
        if (intent.action == "dev.liquid.launcher.RESTART_CHECK") RestartTimer.check(app, "the planned time came")
    }
}
