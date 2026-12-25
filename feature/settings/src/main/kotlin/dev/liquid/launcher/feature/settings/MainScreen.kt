package dev.liquid.launcher.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import dev.liquid.launcher.core.settings.SettingDependencies
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.liquid.launcher.core.designsystem.LauncherIcon
import dev.liquid.launcher.core.designsystem.LauncherIcons
import dev.liquid.launcher.core.designsystem.WallpaperStore
import dev.liquid.launcher.core.data.Looks
import dev.liquid.launcher.core.data.Remix
import dev.liquid.launcher.core.settings.ChoiceSetting
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsMap
import dev.liquid.launcher.core.settings.SettingsEntry
import dev.liquid.launcher.core.settings.SettingsStore
import dev.liquid.launcher.core.settings.observe
import dev.liquid.launcher.feature.redirect.RedirectStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun MainScreen(
    store: SettingsStore,
    wallpaper: WallpaperStore,
    open: (Screen) -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }

    ScreenScaffold(title = "Liquid Launcher", onBack = onBack) {
        // 0.15.0 (D191): WM Keyboard's search field, a pill on the page's own surface.
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search settings") },
            leadingIcon = { LauncherIcon(LauncherIcons.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else ({
                androidx.compose.material3.IconButton(onClick = { query = "" }) { LauncherIcon(LauncherIcons.Close, contentDescription = "Clear") }
            }),
            shape = RoundedCornerShape(50),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )

        UpdateBanner(store) { open(Screen.Updates) }

        if (query.isNotBlank()) {
            // W4: a result opens its page on its tab, with the option lit up.
            val results = remember(query) { LauncherSettings.search(query) }
            // 0.10.2: a page's own editors (the search page's cards, the pill's items…) are found too.
            val editors = remember(query) { SettingsMap.searchEditors(query) }
            if (results.isEmpty() && editors.isEmpty()) {
                BodyText("No option matches \"$query\"", Modifier.padding(20.dp))
            }
            GroupCards {
                editors.forEachIndexed { i, e ->
                    val surface = SettingsMap.surface(e.surfaceId)
                    Box(Modifier.staggerIn(i)) {
                        NavRow(
                            e.title,
                            listOfNotNull(surface?.entry?.title, surface?.title, e.tab.title).joinToString(" › ") + "\n" + e.summary,
                            icon = surface?.let { surfaceIcon(it.id, it.entry) },
                            accent = surface?.let { entryAccent(it.entry) },
                        ) {
                            open(Screen.Page(e.surfaceId, e.tab))
                        }
                    }
                }
                results.take(60).forEachIndexed { i, setting -> Box(Modifier.staggerIn(editors.size + i)) { SearchResultRow(setting, open, query) } }
            }
            return@ScreenScaffold
        }

        Hero(store, open)
        StatusCard(store, open)

        // What was changed last, to carry on where you were or to undo an experiment.
        val recent by store.observe(LauncherSettings.RecentlyChanged)
        val recentSettings = remember(recent) {
            recent.mapNotNull { key -> LauncherSettings.all.firstOrNull { it.key == key && !it.hidden } }.take(6)
        }
        if (recentSettings.isNotEmpty()) {
            SectionHeader("Changed last")
            RecentChips(
                recentSettings.map {
                    val surface = SettingsMap.surfaceOf(it)
                    Triple(it.title, surfaceIcon(surface.id, surface.entry), entryAccent(surface.entry))
                },
            ) { i ->
                val setting = recentSettings[i]
                open(Screen.Page(SettingsMap.surfaceOf(setting).id, SettingsMap.tabOf(setting), setting.key))
            }
        }

        // W4: the entries; the pages of each are one surface of the launcher. 0.15.0: each in its own hue, its tile
        // flying into the heading of the entry it opens. 0.21.0 (D244): tiles that say how each is set.
        SectionHeader("Everything")
        val context = LocalContext.current
        val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
        val values by store.values.collectAsStateCompat()
        val now = remember(values) { SettingsEntry.entries.associateWith { entryNow(it, store, version) } }
        EntryTiles({ now.getValue(it) }) { open(Screen.Entry(it)) }
    }
}

/** The live home screen and Remix (0.21.0, D244, D245). */
@Composable
private fun Hero(store: SettingsStore, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val values by store.values.collectAsStateCompat()
    val look = remember(values) { Looks.current(store)?.name }
    val remixed = remember(values) { if (Remix.canUndo(store)) store.get(LauncherSettings.RemixName) else null }
    // A whole home screen: made once this page has come to rest, so it never holds up opening Settings or coming back.
    val nav = LocalNavScope.current
    val settled = nav == null || (!nav.transition.isRunning && nav.transition.currentState == androidx.compose.animation.EnterExitState.Visible)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(settled) {
        if (settled) {
            delay(120)
            shown = true
        }
    }
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(260), label = "hero")
    HomeHero(
        look = remixed ?: look ?: "Your own mix",
        detail = short(LauncherSettings.WallpaperTransition, store) + " between wallpapers, " + short(LauncherSettings.MotionStyle, store).lowercase() + " motion",
        remixed = remixed,
        links = listOf(
            HeroLink("Theme lab", LauncherIcons.Palette, entryAccent(SettingsEntry.LOOK)) { open(Screen.ThemeLab) },
            HeroLink("Wallpaper", LauncherIcons.Image, entryAccent(SettingsEntry.WALLPAPER)) { openOnHome(context, "wallpaper") },
            HeroLink("Transitions", LauncherIcons.Layers, entryAccent(SettingsEntry.HOME)) { open(Screen.Page("transitions")) },
            HeroLink("Magic", LauncherIcons.Sparkle, entryAccent(SettingsEntry.MOTION)) { open(Screen.Page("magic")) },
        ),
        onPhone = { openOnHome(context, "home") },
        onRemix = { Remix.roll(store) },
        onUndo = { Remix.undo(store) },
        onKeep = { Remix.keep(store) },
    ) {
        if (shown) Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade }) { SettingsPreviews.provider?.invoke("home") }
    }
}

/** The name of a choice, without what it does. */
private fun short(setting: ChoiceSetting, store: SettingsStore): String = setting.labelOf(store.get(setting)).substringBefore(':')

/** How a place is set, in a few words. */
internal fun entryNow(entry: SettingsEntry, store: SettingsStore, version: String): String {
    val s = LauncherSettings
    fun on(value: Boolean, yes: String, no: String) = if (value) yes else no
    return when (entry) {
        SettingsEntry.HOME -> "${store.get(s.HomeColumns)} × ${store.get(s.HomeRows)} grid, " + on(store.get(s.PillEnabled), "pill with ${store.get(s.PillSlots).size}", "no pill")
        SettingsEntry.DRAWER -> "${store.get(s.DrawerColumns)} columns, letter ${short(s.IndexStyle, store).lowercase()}"
        SettingsEntry.STUDY -> on(store.get(s.StudyEnabled), "On" + on(store.get(s.StudyQuiet), ", quiet during blocks", ""), "Off")
        SettingsEntry.CALENDAR -> "${short(s.CalendarView, store)} view, week from " + on(store.get(s.CalendarMondayFirst), "Monday", "Sunday")
        SettingsEntry.LOOK -> (Looks.current(store)?.name ?: "Your own") + " glass" + on(store.get(s.ThemedIcons), ", icons in the wallpaper's colours", "")
        SettingsEntry.WALLPAPER -> short(s.WallpaperTransition, store) + on(store.get(s.WallpaperRotation) == "off", "", ", changes by itself")
        SettingsEntry.MOTION -> listOfNotNull(
            "sun".takeIf { store.get(s.MagicSun) }, "tilt".takeIf { store.get(s.MagicTilt) > 0 },
            "charging".takeIf { store.get(s.MagicCharge) != "off" }, "unlock".takeIf { store.get(s.MagicUnlock) != "off" },
        ).let { magic -> if (magic.isEmpty()) short(s.MotionStyle, store) else "Magic: " + magic.joinToString(", ") }
        SettingsEntry.SYSTEM -> on(store.get(s.RedirectEnabled), "Redirect on", "Redirect off") + if (version.isEmpty()) "" else ", version $version"
    }
}

@Composable
private fun StatusCard(store: SettingsStore, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val connected by RedirectStatus.connected.collectAsStateCompat()
    val state by RedirectStatus.engineState.collectAsStateCompat()
    val systemLauncher by RedirectStatus.systemLauncher.collectAsStateCompat()
    val version by RedirectStatus.systemLauncherVersion.collectAsStateCompat()
    val blocked by RedirectStatus.launchBlocked.collectAsStateCompat()
    val pausedUntil by RedirectStatus.pausedUntilWall.collectAsStateCompat()
    val enabled by store.observe(LauncherSettings.RedirectEnabled)
    val verified by store.observe(LauncherSettings.DetectorVerified)
    val pauseSeconds by store.observe(LauncherSettings.SystemHomePause)
    // Re-read counters and the pause countdown once a second while this screen is open.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val paused = pausedUntil > now

    val confirmed = RedirectStatus.launchesConfirmed.get()
    val requested = RedirectStatus.launchesRequested.get()
    StatusLine(
        ok = connected && enabled && !blocked,
        title = when {
            !connected -> "Redirect service is not running"
            !enabled -> "Redirect is switched off"
            blocked -> "Launches are being blocked"
            paused -> "Paused for ${((pausedUntil - now) / 1000).coerceAtLeast(0)} s"
            else -> "Redirect is active"
        },
        note = if (connected && requested > 0) "$confirmed of $requested" else "",
        startOpen = paused,
    ) {
        if (connected) {
            BodyText(
                buildString {
                    append("Watching: ").append(systemLauncher)
                    if (version.isNotEmpty()) append("\nVersion: ").append(version)
                    append("\nState: ").append(state.name.lowercase())
                    append("\nRecents detection: ").append(if (verified) "confirmed" else "not seen yet (open recents once)")
                    append("\nRedirects: ").append(RedirectStatus.launchesConfirmed.get())
                        .append(" confirmed of ").append(RedirectStatus.launchesRequested.get())
                    append("\nLaunch to first frame: ").append(RedirectStatus.launchLatency.summary())
                },
            )
            Row(Modifier.padding(top = 10.dp)) {
                if (paused) {
                    OutlinedButton(onClick = { RedirectStatus.resume() }) { Text("Resume") }
                } else {
                    // Pausing is for using the system launcher, so it opens it; the redirect comes back by itself.
                    OutlinedButton(onClick = { RedirectStatus.openSystemLauncher(context, 5 * 60_000L) }) {
                        Text("Pause 5 min")
                    }
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { RedirectStatus.openSystemLauncher(context, pauseSeconds * 1000L) }) {
                    Text("Open system launcher")
                }
            }
        } else {
            BodyText("Open the setup checklist to switch it on.")
            OutlinedButton(onClick = { open(Screen.Setup) }, modifier = Modifier.padding(top = 8.dp)) { Text("Setup checklist") }
        }
    }
}

@Composable
internal fun WallpaperRow(wallpaper: WallpaperStore) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val image by wallpaper.image.collectAsStateCompat()
    // The wallpaper screen lives on the home screen, where every change is seen on the real thing.
    NavRow(
        title = "Wallpaper",
        summary = if (image != null) {
            "Your library, placing, parallax, blur and dim, changing automatically. Opens on the home screen"
        } else {
            "The system wallpaper shows through. Tap to pick one from your library or photos"
        },
    ) { openOnHome(context, "wallpaper") }
    if (image != null) {
        NavRow("Stop managing the wallpaper", "The system wallpaper stays as it is") {
            scope.launch { wallpaper.clear() }
        }
    }
}
