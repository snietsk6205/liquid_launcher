package dev.liquid.launcher.core.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import dev.liquid.launcher.core.common.DebugLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The phone's work profile, as far as the launcher sees it from outside: whether there is one and whether it is paused.
 * Liquid Vault keeps its files there, so a Vault folder cannot be read while it is paused ([VaultLink]).
 *
 * 0.16.0 (D205) made this for Island and Insular; 0.17.0 (D219) took them out and kept the profile's part, renamed.
 */
object WorkProfile {
    private val _changes = MutableStateFlow(0)

    /** Ticks when the work profile is paused, resumed or unlocked (set by the app's broadcast receiver). */
    val changes: StateFlow<Int> = _changes

    fun changed(what: String) {
        DebugLog.event("Wallpaper", "work profile (Liquid Vault) $what")
        _changes.value++
    }

    /** The other profile of this phone (the work profile), or null. */
    fun profile(context: Context): UserHandle? = try {
        context.getSystemService(LauncherApps::class.java)?.profiles?.firstOrNull { it != Process.myUserHandle() }
    } catch (e: Exception) {
        null
    }

    /** True while the work profile is paused (its apps and files are off). */
    fun paused(context: Context): Boolean {
        val profile = profile(context) ?: return false
        return try {
            context.getSystemService(UserManager::class.java)?.isQuietModeEnabled(profile) == true
        } catch (e: Exception) {
            false
        }
    }
}
