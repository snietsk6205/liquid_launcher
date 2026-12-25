package dev.liquid.launcher.core.data

import android.content.Context
import android.net.Uri
import android.os.Bundle
import dev.liquid.launcher.core.common.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Liquid Vault's door for this launcher (0.21.0, D240): see whether the Vault is paused, pause or resume it, lock it.
 * Liquid Vault has it since its 0.7.0 (docs/LAUNCHER_API.md in its repository), behind a signature permission: Android
 * gives it to the launcher because both are signed with the same private key. It opens no files: the Vault's folders
 * still come through the file picker and Liquid Vault's access rules ([VaultLink]).
 */
object VaultDoor {
    const val STATE = "state"
    const val PAUSE = "pause"
    const val RESUME = "resume"
    const val LOCK = "lock"

    private val uri: Uri get() = Uri.parse("content://${VaultLink.PACKAGE}.launcher")

    /** [vault]: there is a Vault (only [STATE] says it); [paused] is null when the door did not say. */
    data class Answer(val ok: Boolean, val message: String, val vault: Boolean? = null, val paused: Boolean? = null)

    /** Asks at the door. Pausing and resuming take Android a few seconds; the answer comes when it is done. */
    suspend fun ask(context: Context, call: String): Answer = withContext(Dispatchers.IO) {
        val answer = if (!VaultLink.installed(context)) {
            Answer(false, "Liquid Vault is not on this phone")
        } else {
            try {
                read(context.contentResolver.call(uri, call, null, null))
            } catch (e: Exception) {
                Answer(false, problem(e))
            }
        }
        DebugLog.event("Vault", "$call: ${if (answer.ok) "ok" else "no"}" + (answer.vault?.let { ", vault=$it" } ?: "") + (answer.paused?.let { ", paused=$it" } ?: "") + (if (answer.message.isEmpty()) "" else ", ${answer.message}"))
        answer
    }

    private fun read(b: Bundle?): Answer {
        if (b == null) return Answer(false, OLD)
        fun flag(key: String) = if (b.containsKey(key)) b.getBoolean(key) else null
        return Answer(b.getBoolean("ok"), b.getString("message").orEmpty(), flag("vault"), flag("paused"))
    }

    /** Why the door did not open, in words that say what to do. */
    internal fun problem(e: Exception): String = when (e) {
        // Permission missing: Android decides it when an app is installed, so installing the launcher again asks anew.
        is SecurityException -> "Android has not let the launcher in: install this launcher version again, with Liquid Vault 0.7.0 or newer on the phone"
        // "Unknown authority": there is no door.
        is IllegalArgumentException -> OLD
        else -> "Liquid Vault did not answer (${e.javaClass.simpleName})"
    }

    private const val OLD = "This needs Liquid Vault 0.7.0 or newer, opened once"
}
