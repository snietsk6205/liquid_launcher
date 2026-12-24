package dev.liquid.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import dev.liquid.launcher.core.common.DebugLog

/**
 * 0.18.0: "Med HQ" as its own icon in any app list (the system launcher's too), so Claude's Artifacts is one tap away.
 *
 * It has no window. It hands "medhq" to the home screen and finishes. The home screen then does exactly what the Med HQ
 * pill and home-menu action already do (HomeController.openMedHq): it taps the Artifacts button of Claude's hidden
 * widget (performClick on the inflated RemoteViews), and if that fails it opens the Claude app.
 *
 * Honest note: this depends on Claude's UI. Claude has no public way to open Artifacts. The widget's button is the only
 * entry point, and it only works while Claude's widget keeps a button whose content description or text says
 * "Artifacts". If Claude changes or removes that widget, this icon opens the plain Claude app instead, and the debug
 * log says why. No Shizuku or uiautomator step: on MagicOS it needs a running Shizuku service after every reboot and
 * is too slow (seconds) for an icon; the hidden widget answers in about 100 ms.
 *
 * The home screen shows for a moment on the way (it is the splash): the widget has to be attached to a window to be
 * pressed, and it lives in the home screen.
 */
class HqActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DebugLog.event("Med HQ", "icon tapped: handing over to the home screen")
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_MED_HQ),
            )
        }.onFailure { DebugLog.error("Med HQ", "could not reach the home screen: $it") }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
