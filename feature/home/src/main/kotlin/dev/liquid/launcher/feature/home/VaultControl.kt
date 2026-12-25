package dev.liquid.launcher.feature.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.liquid.launcher.core.common.Notice
import dev.liquid.launcher.core.common.NoticeKind
import dev.liquid.launcher.core.common.Notices
import dev.liquid.launcher.core.data.VaultDoor
import dev.liquid.launcher.core.data.WorkProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Vault from the home screen (0.21.0, D240): the "Pause or resume" and "Lock" actions of the pill, the home menu and
 * the gestures. [paused] is a Compose state, so a button showing it changes wherever it is on screen.
 */
internal object VaultControl {
    var paused by mutableStateOf(false)
        private set

    private var job: Job? = null

    /** Follows the Vault while the home screen lives, however it was paused (here, in Liquid Vault, Android's switch). */
    suspend fun follow(context: Context) {
        WorkProfile.changes.collect { paused = withContext(Dispatchers.IO) { WorkProfile.paused(context) } }
    }

    fun toggle(controller: HomeController, scope: CoroutineScope) = ask(controller, scope, null)

    fun resume(controller: HomeController, scope: CoroutineScope) = ask(controller, scope, VaultDoor.RESUME)

    fun lock(controller: HomeController, scope: CoroutineScope) = ask(controller, scope, VaultDoor.LOCK)

    /** [call] null: pause a running Vault, resume a paused one. A second press while one is under way does nothing. */
    private fun ask(controller: HomeController, scope: CoroutineScope, call: String?) {
        if (job?.isActive == true) return
        job = scope.launch {
            val now = withContext(Dispatchers.IO) { WorkProfile.paused(controller.context) }
            val what = call ?: if (now) VaultDoor.RESUME else VaultDoor.PAUSE
            when (what) {
                VaultDoor.PAUSE -> controller.notice(NoticeKind.Info, "Pausing the Vault…")
                VaultDoor.RESUME -> controller.notice(NoticeKind.Info, "Resuming the Vault…")
            }
            val answer = VaultDoor.ask(controller.context, what)
            paused = withContext(Dispatchers.IO) { WorkProfile.paused(controller.context) }
            val done = when (what) {
                VaultDoor.PAUSE -> "The Vault is paused"
                VaultDoor.RESUME -> "The Vault is running"
                else -> "The Vault is locked"
            }
            val not = when (what) {
                VaultDoor.PAUSE -> "The Vault was not paused"
                VaultDoor.RESUME -> "The Vault was not resumed"
                else -> "The Vault was not locked"
            }
            // What went wrong is always said, also with notices off.
            if (answer.ok) controller.notice(NoticeKind.Info, done) else controller.noticeOrToast(NoticeKind.Info, not, answer.message)
        }
    }
}

/** A Vault picture or folder cannot be read now: says so, with the way out as a button. */
internal fun HomeController.vaultPausedNotice(detail: String) =
    Notices.post(Notice(NoticeKind.Wallpaper, "Liquid Vault is paused", detail, buttonLabel = "Resume", button = { resumeVault() }))
