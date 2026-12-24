package dev.liquid.launcher.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.data.LauncherData
import dev.liquid.launcher.core.data.LayoutSource
import dev.liquid.launcher.core.data.VaultLink
import dev.liquid.launcher.core.data.WorkProfile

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
