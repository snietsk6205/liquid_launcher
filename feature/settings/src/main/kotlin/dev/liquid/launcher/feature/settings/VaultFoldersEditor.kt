package dev.liquid.launcher.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.data.LauncherAction
import dev.liquid.launcher.core.data.LauncherData
import dev.liquid.launcher.core.data.LayoutSource
import dev.liquid.launcher.core.data.VaultDoor
import dev.liquid.launcher.core.data.VaultLink
import dev.liquid.launcher.core.data.WorkProfile
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.observe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings › Wallpaper and layouts › Folders and Vault › More (0.17.0, D219; Island's page until 0.16.1): what the
 * launcher sees of Liquid Vault from outside (installed, paused), the Vault folders linked and the layouts taking their
 * pictures from them, and the access rule Liquid Vault needs before the launcher may read them.
 */
@Composable
internal fun VaultFoldersEditor() {
    val context = LocalContext.current
    val data = remember { LauncherData.get(context) }
    val library by data.wallpapers.state.collectAsState()
    val layouts by data.layouts.state.collectAsState()
    val tick by WorkProfile.changes.collectAsState()
    val installed = remember(tick) { VaultLink.installed(context) }
    val paused = remember(tick) { VaultLink.paused(context) }
    var message by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val folder = data.wallpapers.addFolder(uri)
        message = when {
            folder == null -> "That folder could not be opened."
            !folder.vault -> "\"${folder.name}\" is a folder of the phone: it is linked under Folders."
            else -> "\"${folder.name}\" is linked: it shows under Vault in the wallpaper library."
        }
    }
    val vaultFolders = library.folders.filter { it.vault }
    VaultControls(data, installed, paused, tick)
    InfoCard {
        Text("Liquid Vault's folders", style = MaterialTheme.typography.titleMedium)
        BodyText(
            when {
                !installed -> "Liquid Vault is not on this phone."
                paused -> "Liquid Vault is paused: its folders cannot be read now. The library shows the pictures you used from them (saved copies) until it is back."
                else -> "Liquid Vault is on."
            },
        )
        if (vaultFolders.isEmpty()) {
            BodyText("No Vault folder linked yet.", Modifier.padding(top = 4.dp))
        } else {
            for (folder in vaultFolders) {
                val users = layouts.layouts.filter { it.source == LayoutSource.ofFolder(folder.uri) }.map { it.name }
                BodyText(
                    "• ${folder.name}" + if (users.isEmpty()) "" else ": the pictures of " + users.joinToString { "\"$it\"" },
                    Modifier.padding(top = 4.dp),
                )
            }
        }
        BodyText(
            "Liquid Vault decides which apps may read its files, the launcher too. " + VaultLink.RULE + ". Without that rule, " +
                "its place in the folder picker may not show, and a linked folder says Liquid Vault does not let the launcher read it.",
            Modifier.padding(top = 8.dp),
        )
        BodyText(
            "In the wallpaper library: Vault, then \"+ Vault folder\". Hold a folder's chip to give the layout you are in its " +
                "pictures; under Layouts, each layout's \"Wallpapers from\" does the same.",
            Modifier.padding(top = 4.dp),
        )
        // Paused, the Vault has no place in the folder picker: the button comes back with it.
        if (installed && !paused) {
            Row(Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = {
                    DebugLog.event("Wallpaper", "Settings: the folder picker opens on Liquid Vault's place")
                    runCatching { pick.launch(VaultLink.pickerStart()) }.onFailure {
                        DebugLog.event("Wallpaper", "Settings: no folder picker (${it.javaClass.simpleName})")
                        message = "This phone has no folder picker."
                    }
                }) { Text("Link a Vault folder") }
            }
        }
        message?.let { BodyText(it, Modifier.padding(top = 6.dp)) }
    }
}

/**
 * The Vault itself (0.21.0, D240): how it is, Pause or Resume and Lock through Liquid Vault's door, and its button for
 * the home menu. What keeps the door shut (no Vault, an old Liquid Vault, no permission) is said in its place.
 */
@Composable
private fun VaultControls(data: LauncherData, installed: Boolean, paused: Boolean, tick: Int) {
    if (!installed) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val door by produceState<VaultDoor.Answer?>(null, tick) {
        var answer = VaultDoor.ask(context, VaultDoor.STATE)
        // For a moment after Resume, Liquid Vault does not see its Vault yet: while there is a work profile, ask again.
        repeat(8) {
            if (!answer.ok || answer.vault != false || WorkProfile.profile(context) == null) return@repeat
            value = null
            delay(1_000)
            answer = VaultDoor.ask(context, VaultDoor.STATE)
        }
        value = answer
    }
    var busy by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    fun ask(call: String, doing: String) {
        scope.launch {
            busy = doing
            val answer = VaultDoor.ask(context, call)
            said = answer.message.replaceFirstChar { it.uppercase() }.ifEmpty { null }
            busy = null
        }
    }
    InfoCard {
        Text("The Vault", style = MaterialTheme.typography.titleMedium)
        val now = door
        BodyText(
            busy ?: when {
                now == null -> "Asking Liquid Vault…"
                !now.ok -> now.message + "."
                now.vault == false -> "Liquid Vault has made no Vault yet."
                paused -> "Paused: its apps are stopped and its files are locked away."
                else -> "Running."
            },
        )
        if (now?.ok == true && now.vault == true) {
            Row(Modifier.padding(top = 8.dp)) {
                Button(enabled = busy == null, onClick = { if (paused) ask(VaultDoor.RESUME, "Resuming…") else ask(VaultDoor.PAUSE, "Pausing…") }) {
                    Text(if (paused) "Resume" else "Pause")
                }
                if (!paused) {
                    OutlinedButton(enabled = busy == null, onClick = { ask(VaultDoor.LOCK, "Locking…") }, modifier = Modifier.padding(start = 8.dp)) { Text("Lock") }
                }
            }
            val setup by data.settings.observe(LauncherSettings.HomeMenuSetup)
            val actions by data.settings.observe(LauncherSettings.HomeMenuActions)
            val button = LauncherAction.VaultPower.encode()
            if (button in setup || button in actions) {
                BodyText("Its button is in the home menu. The pill and any gesture can have it too.", Modifier.padding(top = 8.dp))
            } else {
                BodyText("One tap from the home screen: put its button in the home menu, or choose \"Pause or resume the Vault\" for the pill or a gesture.", Modifier.padding(top = 8.dp))
                OutlinedButton(onClick = { data.settings.set(LauncherSettings.HomeMenuSetup, setup + button) }) { Text("Add to the home menu") }
            }
        }
        said?.let { BodyText(it, Modifier.padding(top = 6.dp)) }
    }
}
