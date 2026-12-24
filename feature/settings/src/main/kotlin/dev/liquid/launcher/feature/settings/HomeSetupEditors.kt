package dev.liquid.launcher.feature.settings

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.data.LauncherAction
import dev.liquid.launcher.core.data.LauncherData
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.designsystem.WallpaperStore
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore
import dev.liquid.launcher.core.settings.StringListSetting
import dev.liquid.launcher.core.settings.observe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Brings the home screen to the front and asks it to open [what] ("wallpaper" or "layouts"). */
internal fun openOnHome(context: Context, what: String) {
    val intent = Intent()
        .setClassName(context.packageName, "dev.liquid.launcher.MainActivity")
        .putExtra("dev.liquid.launcher.OPEN", what)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    context.startActivity(intent)
}

/** The two pills of the home menu: items, order, and moving items between them. */
@Composable
internal fun HomeMenuEditor(store: SettingsStore) {
    val setup by store.observe(LauncherSettings.HomeMenuSetup)
    val actions by store.observe(LauncherSettings.HomeMenuActions)
    var adding by remember { mutableStateOf<StringListSetting?>(null) }

    InfoCard {
        Text("How it works", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "Hold empty space on the home screen: two glass pills rise at the bottom. Tap an item, or keep your finger down, " +
                "slide onto an item and let go. \"Long press on empty space\" in Gestures decides whether this menu opens."
        )
    }
    PillList("Set-up pill (upper)", LauncherSettings.HomeMenuSetup, setup, LauncherSettings.HomeMenuActions, store) { adding = it }
    PillList("Actions pill (lower)", LauncherSettings.HomeMenuActions, actions, LauncherSettings.HomeMenuSetup, store) { adding = it }
    adding?.let { target ->
        ActionPickerDialog(title = "Add to the pill", current = null, includeNone = false, onDismiss = { adding = null }) { action ->
            store.set(target, store.get(target) + action.encode())
            adding = null
        }
    }
}

@Composable
private fun PillList(
    title: String,
    setting: StringListSetting,
    items: List<String>,
    other: StringListSetting,
    store: SettingsStore,
    onAdd: (StringListSetting) -> Unit,
) {
    InfoCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (items.isEmpty()) BodyText("Empty: this pill is not shown.")
        items.forEachIndexed { index, encoded ->
            val action = LauncherAction.decode(encoded)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(actionLabel(action), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton(onClick = { store.set(setting, items.moved(index, -1)) }, enabled = index > 0) {
                    LauncherIcon(LauncherIcons.ArrowUp, contentDescription = "Move left", size = 20.dp)
                }
                IconButton(onClick = { store.set(setting, items.moved(index, 1)) }, enabled = index < items.lastIndex) {
                    LauncherIcon(LauncherIcons.ArrowDown, contentDescription = "Move right", size = 20.dp)
                }
                IconButton(onClick = {
                    store.set(setting, items.filterIndexed { i, _ -> i != index })
                    store.set(other, store.get(other) + encoded)
                }) {
                    LauncherIcon(LauncherIcons.Layers, contentDescription = "Move to the other pill", size = 20.dp)
                }
                IconButton(onClick = { store.set(setting, items.filterIndexed { i, _ -> i != index }) }) {
                    LauncherIcon(LauncherIcons.Close, contentDescription = "Remove", size = 20.dp)
                }
            }
        }
        Row {
            OutlinedButton(onClick = { onAdd(setting) }) { Text("Add item") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { store.reset(setting) }) { Text("Reset") }
        }
    }
}

private fun List<String>.moved(index: Int, by: Int): List<String> {
    val target = index + by
    if (target !in indices) return this
    val list = toMutableList()
    list.add(target, list.removeAt(index))
    return list
}

/** Entry to the live wallpaper screen; the values themselves are listed below it. */
@Composable
internal fun WallpaperEditor() {
    val context = LocalContext.current
    InfoCard {
        Text("Wallpaper screen", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "Your wallpaper library: recent wallpapers (each once), favourites, everything you added, and phone folders you link. " +
                "Place a picture with pinch and drag, give it parallax, and set blur and dim for the home screen, the drawer and " +
                "search, all seen live on the real screens before you apply."
        )
        Button(onClick = { openOnHome(context, "wallpaper") }, modifier = Modifier.padding(top = 8.dp)) { Text("Open the wallpaper screen") }
        // 0.18.0 (Phase 4): the Slices picker.
        Button(onClick = { openOnHome(context, "slices") }, modifier = Modifier.padding(top = 8.dp)) { Text("Open the Slices picker") }
        BodyText(
            "Quick switch: hold empty space on the home screen → Wallpaper shows your favourites and recent wallpapers in one row, with Shuffle. " +
                "A saved layout can bring its own wallpaper (\"Only for the layout\" in the wallpaper screen).",
            Modifier.padding(top = 8.dp),
        )
    }
}

/** The study companion's state: whether it may read the calendar, and which calendars it uses for what. */
@Composable
internal fun StudyEditor(store: SettingsStore) {
    val context = LocalContext.current
    val data = remember { LauncherData.get(context) }
    val enabled by store.observe(LauncherSettings.StudyEnabled)
    val blockWords by store.observe(LauncherSettings.StudyBlockCalendars)
    val taskWords by store.observe(LauncherSettings.StudyTaskCalendars)
    val calendars = remember(enabled) { data.study.calendars() }
    fun matches(name: String, words: String) = words.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.any { it in name.lowercase() }
    InfoCard {
        Text("How it works", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "Your assistant writes study blocks into a calendar (timed events) and tasks into another (all-day events). " +
                "A block's tasks are lines starting with [ ] in its description. The launcher shows them, and a tick changes the event " +
                "(✓ in front of the title, [x] in the line), which your phone syncs to Google, so the assistant sees what you finished. " +
                "No account and no network in the launcher. The exact format is in docs/05-study-integration.md."
        )
        BodyText(
            when {
                !data.study.canRead -> "Calendar access: not allowed yet."
                !data.study.canWrite -> "Calendar access: reading only (ticks stay on the phone)."
                else -> "Calendar access: allowed."
            } + if (enabled) "" else " The companion is switched off.",
            Modifier.padding(top = 8.dp),
        )
        Button(onClick = { openOnHome(context, if (enabled && data.study.canRead) "today" else "study") }, modifier = Modifier.padding(top = 8.dp)) {
            Text(if (enabled && data.study.canRead) "Open Today on the home screen" else "Switch on and allow the calendar")
        }
        if (calendars.isNotEmpty()) {
            Text("Calendars on this phone", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            calendars.forEach { calendar ->
                val use = when {
                    matches(calendar.name, blockWords) -> "study blocks"
                    matches(calendar.name, taskWords) -> "tasks"
                    else -> "not used"
                }
                BodyText("${calendar.name}: $use" + if (use != "not used" && !calendar.writable) " (read-only: ticks cannot be written)" else "")
            }
        }
        BodyText(
            "On the home screen, without a page of its own: a line under your clock shows the block running now (a ring fills " +
                "as the time goes), the next one, a block that ended without Done or Skip, the tasks left, then tomorrow's first block; " +
                "tap it for Today (\"Under the clock\" below). The pill can show the same: Pill → Items → Add item → Study block. " +
                "Today has every block: tap a block's title to open it (all steps, the notes in full), Done and Skip on the right, " +
                "and Tomorrow, which opens to the next day's blocks and tasks (\"Blocks in Today\", \"Done and Skip buttons\", " +
                "\"Tomorrow in Today\" below; the preview above shows them). Its buttons follow Settings → Buttons. " +
                "The launcher asks the phone to sync these calendars when it comes to the front and after each tick, so the " +
                "assistant sees your ticks and you see re-planned blocks. The Now card and the Today list are still in Home menu → " +
                "Widgets. \"Tell Claude\", \"Plan\" and \"Focus\" are also actions for gestures and the pill.",
            Modifier.padding(top = 8.dp),
        )
    }
    LauncherDataEditor(store)
    ContextLayoutsEditor(store)
    AnnalesFolderCard(store)
    QuietAccessCard(store)
}

/** C4 (0.9.19): the folder of past exam papers, one sub-folder per module, read through the documents provider. */
@Composable
private fun AnnalesFolderCard(store: SettingsStore) {
    val context = LocalContext.current
    val folder by store.observe(LauncherSettings.StudyAnnales)
    var summary by remember(folder) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(folder) {
        summary = if (folder.isBlank()) null else withContext(Dispatchers.IO) {
            val modules = dev.liquid.launcher.core.data.Annales.read(context, android.net.Uri.parse(folder))
            if (modules.isEmpty()) {
                "No PDFs found in it (or it cannot be read any more: choose it again)"
            } else {
                "${modules.size} module(s), ${modules.sumOf { it.docs.size }} PDF(s): " + modules.joinToString(", ") { it.name }
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        store.set(LauncherSettings.StudyAnnales, uri.toString())
    }
    InfoCard {
        Text("Annales for exam week", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "A folder with one sub-folder per module and its past papers as PDFs. In the seven days before an exam, the " +
                "search page lists them (card \"Annales\"), the module of the next exam first; a tap opens a paper.",
        )
        summary?.let { BodyText(it, Modifier.padding(top = 6.dp)) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pick.launch(null) }) { Text(if (folder.isBlank()) "Choose the folder…" else "Change…") }
            if (folder.isNotBlank()) TextButton(onClick = { store.reset(LauncherSettings.StudyAnnales) }) { Text("Forget it") }
        }
    }
}

/** Opens the system's notification access for the launcher's listener (its own page when the phone has one). */
private fun openNotificationAccess(context: android.content.Context) {
    val component = android.content.ComponentName(context.packageName, "dev.liquid.launcher.QuietService").flattenToString()
    val detail = Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS")
        .putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val list = Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(detail) }.recoverCatching { context.startActivity(list) }
}

/**
 * 0.13.0 (D178): the live item shows what is playing only with notification access (Android shows other apps' media
 * to a notification listener only). Shown on Pill → Layout while that option is on and the pill has a live item.
 */
@Composable
internal fun LiveMusicAccessCard(store: SettingsStore) {
    val music by store.observe(LauncherSettings.PillLiveMusic)
    val slots by store.observe(LauncherSettings.PillSlots)
    if (!music || "live" !in slots) return
    val context = LocalContext.current
    fun check(): Boolean = android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        ?.contains(context.packageName) == true
    var granted by remember { mutableStateOf(check()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            granted = check()
        }
    }
    if (granted) return
    InfoCard {
        Text("What's playing on the pill", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "Android shows what other apps play to a notification listener only. Allow \"Liquid Launcher\" in the system's " +
                "notification access (the same switch as Quiet during blocks; it is read on the phone only), or turn off " +
                "\"Live item: what's playing\".",
        )
        Button(onClick = { openNotificationAccess(context) }, modifier = Modifier.padding(top = 8.dp)) { Text("Open notification access") }
    }
}

/** C5 (0.9.16): whether "Quiet during blocks" may hold notifications, and the way to the system switch. */
@Composable
private fun QuietAccessCard(store: SettingsStore) {
    val quiet by store.observe(LauncherSettings.StudyQuiet)
    if (!quiet) return
    val context = LocalContext.current
    fun check(): Boolean = android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        ?.contains(context.packageName) == true
    var granted by remember { mutableStateOf(check()) }
    // Read again while shown: the switch is in the system's settings.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            granted = check()
        }
    }
    InfoCard {
        Text("Quiet during blocks", style = MaterialTheme.typography.titleMedium)
        if (granted) {
            BodyText("Notification access is on: during a study block, notifications that are not let through wait until it ends.")
        } else {
            BodyText(
                "Notification access is off, so nothing waits yet. Allow \"Liquid Launcher: quiet during study blocks\" " +
                    "in the system's notification access.",
            )
            Button(onClick = { openNotificationAccess(context) }, modifier = Modifier.padding(top = 8.dp)) { Text("Open notification access") }
        }
    }
}

/** A4 and C4 (0.9.11): which saved layout comes on by itself on the way home and in exam week. */
@Composable
private fun ContextLayoutsEditor(store: SettingsStore) {
    val context = LocalContext.current
    val data = remember { LauncherData.get(context) }
    val state by data.layouts.state.collectAsState()
    val commute by store.observe(LauncherSettings.StudyCommuteLayout)
    val exam by store.observe(LauncherSettings.StudyExamLayout)
    InfoCard {
        Text("Layouts that switch by themselves", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "On the way home, from the end of your last class until you are home (big targets, the trip card, music), and in the " +
                "seven days before an exam. The layout you had comes back afterwards, unless you switched by hand meanwhile. " +
                "Make these layouts first in Saved layouts.",
        )
        if (state.layouts.isEmpty()) {
            BodyText("No saved layout yet.", Modifier.padding(top = 6.dp))
        } else {
            LayoutChoice("While travelling home", commute, state.layouts) { store.set(LauncherSettings.StudyCommuteLayout, it) }
            LayoutChoice("In exam week", exam, state.layouts) { store.set(LauncherSettings.StudyExamLayout, it) }
        }
    }
}

@Composable
private fun LayoutChoice(title: String, chosen: String, layouts: List<dev.liquid.launcher.core.data.SavedLayout>, onPick: (String) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
    val options = listOf("" to "None") + layouts.map { it.id to it.name }
    options.forEach { (id, name) ->
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            androidx.compose.material3.RadioButton(selected = chosen == id || (id.isEmpty() && layouts.none { it.id == chosen }), onClick = { onPick(id) })
            Text(name, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** The example of docs/05 and the spec, to start a local copy from. */
private const val FEED_EXAMPLE = """{"v":1,"updated":"2026-11-16T20:50",
 "exams":[{"label":"DS + Examens P2","date":"2027-01-07","confirmed":false}],
 "absences":{"rule_confirmed":false,"limit":0.20,
   "modules":[{"name":"Intégration et Probabilité TD","absent":3,"total":null}]},
 "flashcards":[{"id":"proba2-fatou","module":"Proba 2","q":"Lemme de Fatou pour ${'$'}f_n \\ge 0${'$'} ?",
   "a":"${'$'}${'$'}\\int \\liminf f_n \\, d\\mu \\le \\liminf \\int f_n \\, d\\mu${'$'}${'$'}"}],
 "grades":[{"module":"Stat Des","type":"DS","mark":null,"coef":null}]}"""

/**
 * launcher-data (0.9.5): where it comes from right now, and the local copy used while the calendar has none
 * (edited here, checked before it is kept).
 */
@Composable
private fun LauncherDataEditor(store: SettingsStore) {
    val context = LocalContext.current
    val data = remember { LauncherData.get(context) }
    val day by data.study.day.collectAsState()
    val saved by store.observe(LauncherSettings.StudyFeedLocal)
    var text by remember(saved) { mutableStateOf(saved) }
    var message by remember { mutableStateOf<String?>(null) }
    InfoCard {
        Text("launcher-data", style = MaterialTheme.typography.titleMedium)
        BodyText(
            "Exams, absences, a flashcard and grades the evening check-in writes as JSON in an all-day event \"launcher-data\" " +
                "of the calendar named in \"Calendar with launcher-data\". Until it is there, the launcher reads the copy below.",
        )
        val feed = day.feed
        BodyText(
            when (day.feedSource) {
                "calendar" -> "Now read from the calendar" + (feed?.updated?.let { ", written $it" } ?: "") + ": " + dev.liquid.launcher.core.data.StudyFeedParser.describe(feed!!) + "."
                "local" -> "Not in the calendar: the local copy is used (" + dev.liquid.launcher.core.data.StudyFeedParser.describe(feed!!) + ")."
                else -> "None yet: exams come from your calendar's DS / Examen events, absences from your \"Note: absent\" records."
            },
            Modifier.padding(top = 6.dp),
        )
        androidx.compose.material3.OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                message = null
            },
            label = { Text("Local copy (JSON)") },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
            minLines = 4,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        message?.let { BodyText(it, Modifier.padding(top = 4.dp)) }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val parsed = dev.liquid.launcher.core.data.StudyFeedParser.parse(text)
                if (text.isNotBlank() && parsed == null) {
                    message = "Not valid JSON: nothing was kept."
                } else {
                    store.set(LauncherSettings.StudyFeedLocal, text.trim())
                    data.study.refresh()
                    message = if (parsed == null) "Local copy removed." else "Kept: " + dev.liquid.launcher.core.data.StudyFeedParser.describe(parsed) + "."
                }
            }) { Text("Check and keep") }
            OutlinedButton(onClick = {
                text = FEED_EXAMPLE
                message = null
            }) { Text("Start from the example") }
        }
    }
}

/** Saved layouts (list, export, import) and the full backup. */
@Composable
internal fun LayoutsAndBackupEditor() {
    val context = LocalContext.current
    val data = remember { LauncherData.get(context) }
    val state by data.layouts.state.collectAsState()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf<String?>(null) }
    // 0.17.0 (D219): the layout whose "Wallpapers from" is being chosen.
    var choosingFor by remember { mutableStateOf<String?>(null) }
    val library by data.wallpapers.state.collectAsState()

    val exportLayout = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exporting ?: return@rememberLauncherForActivityResult
        exporting = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { data.layouts.export(id, it) } ?: false }.getOrDefault(false)
            }
            message = if (ok) "Layout exported" else "Export failed"
        }
    }
    val importLayout = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { data.layouts.import(it) } }.getOrNull()
            }
            message = if (added != null) "Imported \"${added.name}\". Apps that are not installed stay empty." else "That file is not a saved layout"
        }
    }
    InfoCard {
        Text("Saved layouts", style = MaterialTheme.typography.titleMedium)
        BodyText("Switch between them from the home menu or the layouts sheet. Hold a layout there to rename, duplicate or give it a wallpaper.")
        if (state.layouts.isEmpty()) BodyText("None yet.", Modifier.padding(top = 8.dp))
        for (layout in state.layouts) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(layout.name + if (layout.id == state.current) "  (current)" else "", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${layout.layout.pages.size} page(s)" + if (layout.wallpaper != null) ", own wallpaper" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    // 0.17.0 (D219): where its pictures come from; tap to choose.
                    val from = dev.liquid.launcher.core.data.LayoutSource.resolve(layout.source, library)
                    Text(
                        "Wallpapers from: " + (from?.let { "${it.name} (${it.kind})" } ?: "none of its own (its favourites)"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { choosingFor = layout.id }.padding(vertical = 4.dp),
                    )
                }
                TextButton(onClick = {
                    exporting = layout.id
                    exportLayout.launch("${layout.name}.lllayout")
                }) { Text("Export") }
                IconButton(onClick = { data.layouts.delete(layout.id) }) {
                    LauncherIcon(LauncherIcons.Delete, contentDescription = "Delete", size = 20.dp)
                }
            }
        }
        // W8 (P8): a layout for a time of day (its hours and days are the options below, on the Behaviour tab).
        val settings = remember { SettingsStore.get(context) }
        val window by settings.observe(LauncherSettings.LayoutWindowLayout)
        if (state.layouts.isNotEmpty()) {
            LayoutChoice("For a time of day (hours and days: Behaviour tab)", window, state.layouts) {
                settings.set(LauncherSettings.LayoutWindowLayout, it)
            }
        }
        Row(Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = { openOnHome(context, "layouts") }) { Text("Open layouts") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { importLayout.launch(arrayOf("*/*")) }) { Text("Import a layout") }
        }
    }

    choosingFor?.let { id ->
        val layout = state.layouts.firstOrNull { it.id == id }
        if (layout == null) {
            choosingFor = null
            return@let
        }
        LayoutSourceDialog(layout, library, onDismiss = { choosingFor = null }) { source ->
            choosingFor = null
            message = dev.liquid.launcher.core.data.LayoutPictures.use(data, layout.id, source)
        }
    }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }
}

/**
 * 0.17.0 (D219): where [layout]'s pictures come from: none, one of the collections, a phone folder or a Vault folder (the
 * same choice as holding a chip in the wallpaper library). Its automatic changes go through what is chosen.
 */
@Composable
private fun LayoutSourceDialog(
    layout: dev.liquid.launcher.core.data.SavedLayout,
    library: dev.liquid.launcher.core.data.WallpaperLibraryState,
    onDismiss: () -> Unit,
    onChoose: (String?) -> Unit,
) {
    val LS = dev.liquid.launcher.core.data.LayoutSource
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("\"${layout.name}\": wallpapers from") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                @Composable
                fun line(label: String, source: String?) {
                    val on = layout.source == source || (source == null && LS.resolve(layout.source, library) == null)
                    Text(
                        (if (on) "✓  " else "     ") + label,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().clickable { onChoose(source) }.padding(vertical = 10.dp),
                    )
                }
                @Composable
                fun heading(text: String) {
                    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                }
                line("None of its own (its favourites)", null)
                if (library.collections.isNotEmpty()) heading("Collections")
                for (c in library.collections) line(c.name, LS.ofCollection(c.id))
                val phone = library.folders.filter { !it.vault }
                if (phone.isNotEmpty()) heading("Phone folders")
                for (f in phone) line(f.name, LS.ofFolder(f.uri))
                val vault = library.folders.filter { it.vault }
                if (vault.isNotEmpty()) heading("Vault folders")
                for (f in vault) line(f.name, LS.ofFolder(f.uri))
                Text(
                    "Its automatic changes go through what you choose. Folders are linked in the wallpaper library (Folders, Vault).",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Presets, font import and theme files. The theme's options are listed below this card. */
@Composable
internal fun ThemeEditor(store: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fontsDir = remember { java.io.File(context.filesDir, "fonts") }
    var message by remember { mutableStateOf<String?>(null) }
    val fontFile by store.observe(LauncherSettings.ThemeFontFile)

    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    val display = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "font.ttf"
                    val clean = display.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    fontsDir.mkdirs()
                    context.contentResolver.openInputStream(uri)?.use { input -> java.io.File(fontsDir, clean).outputStream().use { input.copyTo(it) } }
                    // Fails here, not later on the home screen, if the file is not a font.
                    android.graphics.Typeface.createFromFile(java.io.File(fontsDir, clean))
                    clean
                }.getOrNull()
            }
            if (name == null) {
                message = "That file could not be used as a font (TTF or OTF)"
            } else {
                store.set(LauncherSettings.ThemeFontFile, name)
                store.set(LauncherSettings.ThemeFont, "file")
                message = "Font imported and in use"
            }
        }
    }
    val exportTheme = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { dev.liquid.launcher.core.data.Themes.export(store, fontsDir, it) } != null }.getOrDefault(false)
            }
            message = if (ok) "Theme exported" else "Export failed"
        }
    }
    val importTheme = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { dev.liquid.launcher.core.data.Themes.import(store, fontsDir, it) } ?: false }.getOrDefault(false)
            }
            message = if (ok) "Theme applied" else "That file is not a theme"
        }
    }

    InfoCard {
        Text("Presets", style = MaterialTheme.typography.titleMedium)
        BodyText("A starting point: colours, fonts, icon shape and the glass look. Glass quality is not changed.")
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            for (preset in dev.liquid.launcher.core.data.Themes.presets) {
                OutlinedButton(onClick = { dev.liquid.launcher.core.data.Themes.apply(store, preset) }) { Text(preset.name) }
            }
        }
    }
    InfoCard {
        Text("Font file and theme files", style = MaterialTheme.typography.titleMedium)
        BodyText(if (fontFile.isBlank()) "No font imported." else "Imported font: $fontFile")
        Row(Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = { pickFont.launch(arrayOf("font/*", "application/octet-stream", "application/x-font-ttf", "*/*")) }) { Text("Import a font") }
        }
        Row(Modifier.padding(top = 8.dp)) {
            Button(onClick = { exportTheme.launch("my-theme.lltheme") }) { Text("Export theme") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { importTheme.launch(arrayOf("*/*")) }) { Text("Import theme") }
        }
    }
    message?.let { text ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(text) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
    }
}
