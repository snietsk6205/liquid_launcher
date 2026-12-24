package dev.liquid.launcher.feature.settings

import android.Manifest
import android.app.AppOpsManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.asAndroidBitmap
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.common.KeyboardBand
import dev.liquid.launcher.core.common.KeyboardLine
import dev.liquid.launcher.core.common.NoticeKind
import dev.liquid.launcher.core.common.Notices
import dev.liquid.launcher.core.common.WallpaperPalette
import dev.liquid.launcher.core.common.WallpaperTones
import dev.liquid.launcher.core.data.KeyboardPicturePlace
import dev.liquid.launcher.core.data.KeyboardPicturePlace.Place
import dev.liquid.launcher.core.data.KeyboardTheme
import dev.liquid.launcher.core.data.KeyboardWallpaperThemes
import dev.liquid.launcher.core.data.LauncherAction
import dev.liquid.launcher.core.data.ThemeDoc
import dev.liquid.launcher.core.data.ThemeStore
import dev.liquid.launcher.core.data.ThemedColors
import dev.liquid.launcher.core.data.WmKeyboard
import dev.liquid.launcher.core.designsystem.WallpaperBlur
import dev.liquid.launcher.core.designsystem.WallpaperStore
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * 0.13.1 (D180, Med: "a setting I can turn on so that when the wallpaper changes, the background of my keyboard also
 * changes"). WM Keyboard follows the wallpaper's colours by itself, but on Android 13 and later no app may read the
 * wallpaper's picture (WM Keyboard paints soft fields of its colours instead). The launcher has the picture: it cuts the
 * part behind the keyboard, in the look chosen (as search shows it, or sharp), and writes it where WM Keyboard can read
 * it, Pictures/Liquid Launcher (it needs its "Photos" permission).
 *
 * WM Keyboard reads a theme's picture once per theme it shows, so a picture rewritten in place would wait until the
 * keyboard restarts. Hence two themes, "Liquid wallpaper 1" and "2", each on its own picture, added once: at every
 * wallpaper change the launcher writes the picture of the theme NOT on screen and switches WM Keyboard to it with its
 * SET_THEME command (it needs "Let other apps control the keyboard"). Every step and WM Keyboard's answer are logged.
 *
 * 0.17.0 (D220): where the two pictures go is a setting ([KeyboardPicturePlace]): Pictures/Liquid Launcher as before,
 * Pictures/.Liquid Launcher, hidden from galleries (only for a WM Keyboard with All files access, and tested before it
 * is trusted: [applyPlace]), or another folder of Pictures. A move writes the pictures in the new place first, then
 * deletes the old ones (the launcher's own).
 */
object KeyboardWallpaper {
    const val SLOTS = 2
    private val lock = Mutex()
    private var started = false

    /** 0.17.0 (D220): where the pictures are now (Settings may ask for another place: [applyPlace] moves them). */
    fun place(settings: SettingsStore): Place = KeyboardPicturePlace.decode(settings.get(LauncherSettings.KeyboardWallpaperPlaceNow))

    /** Slot [slot]'s theme in WM Keyboard, for the place the pictures are in. */
    fun themeName(settings: SettingsStore, slot: Int) = KeyboardPicturePlace.themeName(slot, place(settings))

    private fun fileName(slot: Int) = "keyboard-wallpaper-${slot + 1}.jpg"

    @Suppress("DEPRECATION")
    private fun folderOf(place: Place): File = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), place.folder)

    /** Where WM Keyboard reads slot [slot]'s picture from, in [place]. */
    fun path(slot: Int, place: Place): String = File(folderOf(place), fileName(slot)).absolutePath

    /** WM Keyboard may read the pictures: it holds "Photos" (all of them, not only some). */
    fun keyboardCanRead(context: Context): Boolean {
        val permission = if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        return context.packageManager.checkPermission(permission, WmKeyboard.PACKAGE) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * 0.17.0 (D220): WM Keyboard holds "All files access" (it may read any file, a hidden folder's too); null when Android
     * does not say.
     */
    private fun keyboardReadsAllFiles(context: Context): Boolean? = runCatching {
        val uid = context.packageManager.getApplicationInfo(WmKeyboard.PACKAGE, 0).uid
        val ops = context.getSystemService(AppOpsManager::class.java)
        // AppOpsManager.OPSTR_MANAGE_EXTERNAL_STORAGE is not in the public SDK; its value is.
        ops.unsafeCheckOpNoThrow("android:manage_external_storage", uid, WmKeyboard.PACKAGE) == AppOpsManager.MODE_ALLOWED
    }.getOrNull()

    /** 0.17.0 (D220): WM Keyboard asks for All files access in its manifest (Android offers it only then); null: unknown. */
    private fun keyboardAsksAllFiles(context: Context): Boolean? = runCatching {
        val info = context.packageManager.getPackageInfo(WmKeyboard.PACKAGE, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        info.requestedPermissions?.contains(Manifest.permission.MANAGE_EXTERNAL_STORAGE) == true
    }.getOrNull()

    /**
     * 0.17.0 (D220): why the hidden folder cannot work for WM Keyboard (null: it can, Android does not say, or WM Keyboard
     * is not on the phone). Android counts nothing in a hidden folder as a photo, and WM Keyboard reads the pictures as
     * photos: only All files access lets an app read there.
     */
    private fun hiddenRefused(context: Context): String? {
        if (!WmKeyboard.installed(context) || keyboardReadsAllFiles(context) != false) return null
        return "Android shows nothing in a hidden folder to apps that read photos, and WM Keyboard reads the pictures as photos: its keys would lose the picture. " +
            when (keyboardAsksAllFiles(context)) {
                true -> "It can read there with All files access: give WM Keyboard All files access (button below), then choose this again"
                false -> "Only All files access would let it read there, and WM Keyboard does not ask for it, so Android cannot give it"
                null -> "Only All files access (Android's Settings › Apps › Special app access) would let it read there"
            }
    }

    /** 0.17.0 (D220): Android's All files access screen for WM Keyboard (it asks for it, and does not have it yet). */
    fun allFilesScreen(context: Context): android.content.Intent? =
        if (WmKeyboard.installed(context) && keyboardReadsAllFiles(context) == false && keyboardAsksAllFiles(context) == true) {
            android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${WmKeyboard.PACKAGE}"))
        } else {
            null
        }

    /** The keyboard's height to cut for: the lowest height it opened at lately in search (its own picture's, else a guess). */
    fun keyboardPx(settings: SettingsStore, screenH: Int): Int {
        val openings = settings.get(LauncherSettings.SearchKeyboardOpenings).mapNotNull { it.toIntOrNull() }
        return KeyboardLine.guess(openings, screenH.toFloat()).roundToInt()
    }

    /** The picture for the keyboard from the launcher's wallpaper now, in the look chosen; null without a wallpaper. */
    suspend fun picture(context: Context, settings: SettingsStore, look: String = settings.get(LauncherSettings.KeyboardWallpaperLook)): Bitmap? =
        withContext(Dispatchers.Default) {
            val image = WallpaperStore.get(context).image.value ?: return@withContext null
            val canvas = image.asAndroidBitmap()
            val (screenW, screenH) = WallpaperStore.get(context).screen()
            val r = KeyboardBand.rect(canvas.width, canvas.height, screenW, screenH, keyboardPx(settings, screenH)) ?: return@withContext null
            val readable = if (canvas.config == Bitmap.Config.HARDWARE) canvas.copy(Bitmap.Config.ARGB_8888, false) else canvas
            val band = Bitmap.createBitmap(readable, r.left, r.top, r.width, r.height)
            val density = context.resources.displayMetrics.density
            val blurPx = KeyboardBand.blur(look, settings.get(LauncherSettings.SearchBlur) * density)
            // Blurred at a quarter of its size (search's own copy is made the same way), then back to the band's size.
            val soft = if (blurPx > 0.5f) {
                val small = WallpaperBlur.blur(band, blurPx)
                Bitmap.createScaledBitmap(small, band.width, band.height, true).also { if (it !== small) small.recycle() }
            } else {
                band.copy(Bitmap.Config.ARGB_8888, true)
            }
            if (band !== readable && band !== soft) band.recycle()
            val dim = KeyboardBand.dim(look, settings.get(LauncherSettings.SearchDim))
            if (dim > 0f) Canvas(soft).drawColor(android.graphics.Color.argb((dim * 255).roundToInt(), 0, 0, 0))
            soft
        }

    /**
     * Slot [slot]'s picture in [place] as a MediaStore row of the launcher's (null: none). Looked for among the photos,
     * then among all the launcher's files: in a hidden folder Android does not count it as a photo.
     */
    private fun row(context: Context, place: Place, slot: Int): Uri? {
        val resolver = context.contentResolver
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val args = arrayOf(fileName(slot), place.relative)
        for (collection in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL))) {
            val found = runCatching {
                resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), selection, args, null)?.use { c ->
                    if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    /** 0.17.0 (D220): Android lists slot [slot]'s picture in [place] among the phone's photos (null: it could not say). */
    private fun listedAsPhoto(context: Context, place: Place, slot: Int): Boolean? = runCatching {
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
            arrayOf(fileName(slot), place.relative), null,
        )?.use { it.count > 0 }
    }.getOrNull()

    /**
     * Writes [bitmap] as slot [slot]'s picture in [place] (0.17.0: the place chosen; Pictures/Liquid Launcher until then),
     * the launcher's own file (no permission needed to write it). Null when written, else what went wrong.
     */
    suspend fun write(context: Context, slot: Int, bitmap: Bitmap, place: Place): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = fileName(slot)
        // 0.17.0 (D220): the hidden folder through its path. MediaStore would rename it "_.Liquid Launcher" (no app may
        // make a hidden file through it); Android lets an app make a folder of Pictures and pictures in it by their path,
        // the launcher owns them, and Android counts nothing in a folder whose name starts with a dot as a photo.
        if (place.hidden) {
            return@withContext runCatching {
                val file = File(path(slot, place))
                file.parentFile?.let { if (!it.isDirectory) it.mkdirs() }
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
                null
            }.getOrElse { "the picture could not be written in ${place.relative.trimEnd('/')}: $it" }
        }
        runCatching {
            val uri = row(context, place, slot) ?: resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, place.relative)
            }) ?: return@runCatching "the picture could not be created in ${place.relative.trimEnd('/')}"
            resolver.openOutputStream(uri, "wt")?.use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out) }
                ?: return@runCatching "the picture could not be written"
            // Android may have named it otherwise (a file of that name left by an earlier install): the themes would
            // read the old one.
            @Suppress("DEPRECATION")
            val actual = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            if (actual != null && !actual.equals(path(slot, place), ignoreCase = true)) {
                DebugLog.error("Keyboard", "wallpaper behind the keys: the picture went to $actual instead of ${path(slot, place)}")
                return@runCatching "the picture was saved as ${File(actual).name}: delete ${place.relative}$name in your files, then try again"
            }
            null
        }.getOrElse { "the picture could not be written: $it" }
    }

    /** The launcher's base theme for the keyboard (the one in Settings › Keyboard), in the wallpaper's colours now. */
    fun theme(context: Context, settings: SettingsStore, slot: Int): ThemeDoc? {
        val base = baseKeyboardTheme(context) ?: return null
        val place = place(settings)
        val palette: WallpaperPalette? = WallpaperTones.tone.value?.roles
            ?: runCatching { WallpaperPalette.fromSeed(ThemedColors.seed(context)) }.getOrNull()
        val built = KeyboardTheme.build(base, ThemeStore.doc(settings), palette, KeyboardPicturePlace.themeName(slot, place), System.currentTimeMillis() + slot)
        // Its other pictures (key textures) travel inside the file; the background is the path WM Keyboard reads.
        return KeyboardTheme.withPicture(ThemeStore.embed(built), path(slot, place))
    }

    /**
     * The hand-over now: the picture of the theme not on screen is rewritten and WM Keyboard switches to it. [why] is
     * for the log. Returns what happened, in words (also kept for Settings).
     */
    suspend fun follow(context: Context, settings: SettingsStore, why: String): String = lock.withLock {
        val result = followLocked(context, settings, why)
        settings.set(LauncherSettings.KeyboardWallpaperLast, result)
        result
    }

    private suspend fun followLocked(context: Context, settings: SettingsStore, why: String): String {
        if (!WmKeyboard.installed(context)) return "WM Keyboard is not on this phone"
        // 0.17.0 (D220): a place asked for and not moved to yet (a backup restored, the app stopped meanwhile): moved first.
        val before = place(settings)
        val asked = KeyboardPicturePlace.chosen(settings.get(LauncherSettings.KeyboardWallpaperPlace), settings.get(LauncherSettings.KeyboardWallpaperFolder), before).place
        if (asked != null && asked != before) applyPlaceLocked(context, settings, "before a hand-over", test = false, handOver = false)
        val place = place(settings)
        val picture = picture(context, settings) ?: return "no picture: the wallpaper is not the launcher's own (set one in the launcher's wallpaper screen)"
        val shown = settings.get(LauncherSettings.KeyboardWallpaperSlot).coerceIn(0, SLOTS - 1)
        val next = (shown + 1) % SLOTS
        val nextName = KeyboardPicturePlace.themeName(next, place)
        val shownName = KeyboardPicturePlace.themeName(shown, place)
        val error = write(context, next, picture, place)
        if (error != null) {
            picture.recycle()
            DebugLog.error("Keyboard", "wallpaper behind the keys ($why): $error")
            return error
        }
        val answer = WmKeyboard.send(context, "SET_THEME", mapOf("theme" to nextName))
        val said = WmKeyboard.describe(answer)
        // 0.17.0 (D220): WM Keyboard says it could not load the picture. From a hidden folder: back to the visible one.
        if (KeyboardWallpaperThemes.backgroundFailed(answer.text)) {
            picture.recycle()
            if (answer.ok) settings.set(LauncherSettings.KeyboardWallpaperSlot, next)
            DebugLog.error("Keyboard", "wallpaper behind the keys ($why): WM Keyboard could not load the picture from ${place.describe()}: $said")
            if (place.hidden) return fallBack(context, settings, "WM Keyboard could not read its picture from the hidden folder (it said: $said)")
            Notices.post(NoticeKind.Info, "Keyboard wallpaper: WM Keyboard could not read its picture", said, LauncherAction.Section("keyboard").encode())
            return "WM Keyboard could not read the picture in ${place.describe()}: $said"
        }
        if (answer.ok) {
            picture.recycle()
            settings.set(LauncherSettings.KeyboardWallpaperSlot, next)
            remember(settings, next, true)
            DebugLog.event("Keyboard", "wallpaper behind the keys ($why): \"$nextName\" on its new picture in ${place.describe()}; WM Keyboard: $said")
            return if (KeyboardWallpaperThemes.automaticWins(answer.text)) {
                "WM Keyboard took \"$nextName\", but its automatic light and dark theme is on and shows another one: turn it off in WM Keyboard › Themes"
            } else {
                "Done: WM Keyboard shows \"$nextName\" on the new picture"
            }
        }
        if (!KeyboardWallpaperThemes.missing(answer.text)) {
            picture.recycle()
            DebugLog.event("Keyboard", "wallpaper behind the keys ($why): picture written, but WM Keyboard did not switch to \"$nextName\": $said")
            return "The picture is ready, but WM Keyboard did not switch to \"$nextName\": $said"
        }
        // 0.15.0 (D189): that theme is not in WM Keyboard. Med's log: "no theme is called \"Liquid wallpaper 2\"" at every
        // change, so nothing changed on his keyboard. The theme that is there gets the new picture as well (WM Keyboard
        // shows it the next time it loads that theme), and the launcher says what is missing.
        remember(settings, next, false)
        val other = write(context, shown, picture, place)
        picture.recycle()
        val back = if (other == null) WmKeyboard.send(context, "SET_THEME", mapOf("theme" to shownName)) else null
        if (back?.ok == true) remember(settings, shown, true) else if (back != null && KeyboardWallpaperThemes.missing(back.text)) remember(settings, shown, false)
        val have = KeyboardWallpaperThemes.parse(settings.get(LauncherSettings.KeyboardWallpaperThemes))
        DebugLog.event(
            "Keyboard",
            "wallpaper behind the keys ($why): WM Keyboard has no theme \"$nextName\" ($said); " +
                if (back?.ok == true) "the picture went into \"$shownName\" too, shown once WM Keyboard reloads it" else "nor \"$shownName\"",
        )
        Notices.post(
            NoticeKind.Info,
            "Keyboard wallpaper: add \"$nextName\" in WM Keyboard",
            if (have.isEmpty()) "Neither theme is in WM Keyboard yet. Tap to set it up" else "With both themes, every wallpaper reaches the keys at once. Tap to add it",
            LauncherAction.Section("keyboard").encode(),
        )
        return if (have.isEmpty()) {
            "WM Keyboard has neither \"${KeyboardPicturePlace.themeName(0, place)}\" nor \"${KeyboardPicturePlace.themeName(1, place)}\" yet: add them below (step 3)"
        } else {
            "WM Keyboard has \"$shownName\" but not \"$nextName\": add it below (step 3). Until then the new picture shows once WM Keyboard reloads its theme"
        }
    }

    /** What WM Keyboard answered about slot [slot]'s theme: there ([has]) or not. */
    private fun remember(settings: SettingsStore, slot: Int, has: Boolean) {
        val now = KeyboardWallpaperThemes.parse(settings.get(LauncherSettings.KeyboardWallpaperThemes))
        val next = if (has) now + slot else now - slot
        settings.set(LauncherSettings.KeyboardWallpaperThemes, KeyboardWallpaperThemes.encode(next))
    }

    /**
     * Both pictures written now (before the themes are added, so each has its picture from the start). 0.17.0: under the
     * lock, so a move to another place never finds them written behind it in the old one.
     */
    suspend fun writeBoth(context: Context, settings: SettingsStore): String? = lock.withLock {
        val place = place(settings)
        val picture = picture(context, settings) ?: return@withLock "no picture: the wallpaper is not the launcher's own"
        var error: String? = null
        for (slot in 0 until SLOTS) error = error ?: write(context, slot, picture, place)
        picture.recycle()
        if (error == null) DebugLog.event("Keyboard", "wallpaper behind the keys: both pictures written in ${place.describe()}")
        error
    }

    // ---- 0.17.0 (D220): where the pictures go ----

    /**
     * Moves the pictures where Settings › Keyboard › "Where the keyboard's pictures go" says, when that is not where they
     * are: the pictures written in the new folder first (while the switch is on), then the old ones deleted (the
     * launcher's own). Every place is a folder of its own, so its themes have names of their own; a hand-over right after
     * the move tells which of them WM Keyboard has (step 3 shows it). The hidden folder is refused while WM Keyboard cannot
     * read there (no All files access), and tested before it is trusted: a hand-over from it, what Android lists as photos,
     * what WM Keyboard answers, and Med's answer in Settings; a failure puts the pictures back in Pictures/Liquid Launcher,
     * with a notice. Returns what happened (null: nothing to do). [why] is for the log.
     */
    suspend fun applyPlace(context: Context, settings: SettingsStore, why: String): String? =
        lock.withLock { applyPlaceLocked(context, settings, why, test = true) }

    private suspend fun applyPlaceLocked(
        context: Context, settings: SettingsStore, why: String, test: Boolean, notify: Boolean = true, handOver: Boolean = true,
    ): String? {
        val from = place(settings)
        val chosen = KeyboardPicturePlace.chosen(settings.get(LauncherSettings.KeyboardWallpaperPlace), settings.get(LauncherSettings.KeyboardWallpaperFolder), from)
        val to = chosen.place ?: run {
            val text = "The keyboard's pictures stay in ${from.describe()}: ${chosen.why}"
            if (settings.get(LauncherSettings.KeyboardWallpaperPlaceCheck) != text) {
                DebugLog.event("Keyboard", "pictures' place ($why): ${chosen.why}; they stay in ${from.describe()}")
                settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, text)
            }
            return text
        }
        if (!KeyboardPicturePlace.moves(from, to)) {
            if (to != from) settings.set(LauncherSettings.KeyboardWallpaperPlaceNow, to.encode())
            return null
        }
        // Hidden while WM Keyboard cannot read there: refused before anything moves.
        if (to.hidden) hiddenRefused(context)?.let { reason ->
            stayIn(settings, from)
            val text = "The keyboard's pictures stay in ${from.describe()}: $reason"
            settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, text)
            DebugLog.event("Keyboard", "pictures' place ($why): hidden from galleries refused: $reason")
            if (notify) Notices.post(NoticeKind.Info, "Keyboard pictures: not hidden", reason, LauncherAction.Section("keyboard").encode())
            return text
        }
        val t = System.nanoTime()
        val on = settings.get(LauncherSettings.KeyboardWallpaper)
        DebugLog.event("Keyboard", "pictures' place ($why): from ${from.describe()} to ${to.describe()} (the switch is ${if (on) "on" else "off"})")
        val done = ArrayList<String>()
        // 1. The pictures in the new folder first: nothing is lost when that fails.
        if (on) {
            val picture = picture(context, settings)
            if (picture == null) {
                done += "no picture to write (the wallpaper is not the launcher's own)"
            } else {
                var error: String? = null
                for (slot in 0 until SLOTS) error = error ?: write(context, slot, picture, to)
                picture.recycle()
                if (error != null) {
                    // Settings shows where they are again; a picture written before the failure goes.
                    stayIn(settings, from)
                    val cleaned = deleteAll(context, to)
                    val text = "The keyboard's pictures stay in ${from.describe()}: ${to.describe()} did not take them ($error)"
                    settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, text)
                    DebugLog.error("Keyboard", "pictures' place: $text; $cleaned")
                    if (notify) Notices.post(NoticeKind.Info, "Keyboard pictures: not moved", text, LauncherAction.Section("keyboard").encode())
                    return text
                }
                done += "both pictures written in ${to.relative.trimEnd('/')}"
            }
        }
        // 2. The old pictures go (the launcher's own), and their folder when nothing else is in it.
        done += deleteAll(context, from)
        settings.set(LauncherSettings.KeyboardWallpaperPlaceNow, to.encode())
        // The themes WM Keyboard has read the old folder: the new place's themes have names of their own.
        settings.set(LauncherSettings.KeyboardWallpaperThemes, "")
        settings.set(LauncherSettings.KeyboardWallpaperSlot, 0)
        if (to.hidden) settings.set(LauncherSettings.KeyboardWallpaperHiddenSeen, "")
        val ms = (System.nanoTime() - t) / 1_000_000
        DebugLog.event("Keyboard", "pictures' place: now ${to.describe()} in $ms ms: " + done.joinToString("; "))
        val since = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date())
        val summary = "In ${to.describe()} since $since. WM Keyboard reads them through \"${KeyboardPicturePlace.themeName(0, to)}\" and " +
            "\"${KeyboardPicturePlace.themeName(1, to)}\"; \"${KeyboardPicturePlace.themeName(0, from)}\" and \"${KeyboardPicturePlace.themeName(1, from)}\" " +
            "read the old folder: delete them in WM Keyboard › Themes if you keep this place"
        settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, summary)
        // 3. Hidden: tested now, from the hidden folder. Elsewhere a hand-over says which themes WM Keyboard has.
        if (to.hidden && test) return checkHidden(context, settings, to, why)
        if (on && handOver && WmKeyboard.installed(context)) {
            settings.set(LauncherSettings.KeyboardWallpaperLast, followLocked(context, settings, "after the move"))
        }
        return summary
    }

    /** The choice in Settings set back to where the pictures are (a move refused or failed). */
    private fun stayIn(settings: SettingsStore, from: Place) {
        settings.set(LauncherSettings.KeyboardWallpaperPlace, from.kind)
        if (from.kind == KeyboardPicturePlace.CUSTOM) settings.set(LauncherSettings.KeyboardWallpaperFolder, from.folder)
    }

    /**
     * 0.17.0 (D220): the test of the hidden folder. A hand-over now (WM Keyboard reads a picture from it, once it has the
     * folder's two themes), then the evidence: does Android count the pictures as photos (galleries list only photos),
     * does WM Keyboard hold All files access (it reads the pictures as photos otherwise, which Android refuses there), and
     * what it answered. All of it is logged and kept for Settings, where Med says whether the keys show the picture.
     */
    private suspend fun checkHidden(context: Context, settings: SettingsStore, hidden: Place, why: String): String {
        val canHandOver = settings.get(LauncherSettings.KeyboardWallpaper) && WmKeyboard.installed(context)
        val handOver = if (canHandOver) followLocked(context, settings, "a test of the hidden folder") else null
        if (handOver != null) settings.set(LauncherSettings.KeyboardWallpaperLast, handOver)
        // WM Keyboard said it could not read the picture: followLocked went back already.
        if (!place(settings).hidden) return handOver ?: settings.get(LauncherSettings.KeyboardWallpaperPlaceCheck)
        val listed = withContext(Dispatchers.IO) {
            (0 until SLOTS).mapNotNull { slot -> if (File(path(slot, hidden)).exists()) listedAsPhoto(context, hidden, slot) else null }
        }
        val installed = WmKeyboard.installed(context)
        val allFiles = if (installed) keyboardReadsAllFiles(context) else null
        val listedText = when {
            listed.isEmpty() -> "no picture written yet (the switch is off)"
            listed.none { it } -> "galleries cannot list the pictures (Android does not count them as photos)"
            else -> "Android still counts ${listed.count { it }} of the ${listed.size} pictures as photos: galleries may show them"
        }
        val keyboardText = when {
            !installed -> "WM Keyboard is not on this phone"
            allFiles == true -> "WM Keyboard has All files access, so it may read them"
            else -> "the launcher cannot tell whether WM Keyboard may read them"
        }
        val doubtful = installed && allFiles != true
        val text = "Hidden from galleries: $listedText; $keyboardText" + (handOver?.let { "; hand-over: $it" } ?: "") +
            if (doubtful) ". Check the keys" else ""
        settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, text)
        DebugLog.event("Keyboard", "pictures' place ($why): test of the hidden folder: $text")
        if (doubtful && canHandOver) {
            Notices.post(
                NoticeKind.Info, "Keyboard pictures hidden: check the keys",
                "The launcher cannot tell whether WM Keyboard may read the hidden folder. No picture on the keys? Answer in Settings › Keyboard",
                LauncherAction.Section("keyboard").encode(),
            )
        }
        return text
    }

    /** 0.17.0 (D220): Med's answer in Settings: the keys show the picture from the hidden folder ([seen]) or not (then back). */
    suspend fun answerHidden(context: Context, settings: SettingsStore, seen: Boolean): String = lock.withLock {
        settings.set(LauncherSettings.KeyboardWallpaperHiddenSeen, if (seen) "yes" else "no")
        DebugLog.event("Keyboard", "pictures' place: Med says the keys ${if (seen) "show" else "do not show"} the picture from the hidden folder")
        if (seen) {
            val text = "Hidden from galleries, and the keys show the picture (you checked)"
            settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, text)
            text
        } else {
            fallBack(context, settings, "the keys showed no picture from the hidden folder (you checked)")
        }
    }

    /** Hidden did not work (WM Keyboard or Med said so): the pictures go back to Pictures/Liquid Launcher. */
    private suspend fun fallBack(context: Context, settings: SettingsStore, reason: String): String {
        settings.set(LauncherSettings.KeyboardWallpaperPlace, KeyboardPicturePlace.PICTURES)
        val moved = applyPlaceLocked(context, settings, "back from the hidden folder", test = false, notify = false, handOver = false)
        val now = place(settings)
        val text = if (now.hidden) {
            "Hidden from galleries did not work ($reason), and the pictures could not go back: $moved"
        } else {
            "Back in ${now.describe()}: $reason"
        }
        settings.set(LauncherSettings.KeyboardWallpaperPlaceCheck, text)
        DebugLog.error("Keyboard", "pictures' place: hidden from galleries did not work ($reason); now in ${now.describe()}")
        Notices.post(NoticeKind.Info, "Keyboard pictures: back in ${now.relative.trimEnd('/')}", reason, LauncherAction.Section("keyboard").encode())
        return text
    }

    /** The pictures in [place] deleted: the launcher's own rows (and files), then the folder when it is empty. In words. */
    private suspend fun deleteAll(context: Context, place: Place): String = withContext(Dispatchers.IO) {
        var deleted = 0
        val left = ArrayList<String>()
        for (slot in 0 until SLOTS) {
            val uri = row(context, place, slot)
            val file = File(path(slot, place))
            val gone = when {
                uri != null -> runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false) || !file.exists()
                file.exists() -> runCatching { file.delete() }.getOrDefault(false)
                else -> continue
            }
            if (gone) deleted++ else left += fileName(slot)
        }
        val folderGone = runCatching { folderOf(place).let { it.isDirectory && it.list()?.isEmpty() == true && it.delete() } }.getOrDefault(false)
        "$deleted old picture(s) deleted from ${place.relative.trimEnd('/')}" + (if (folderGone) ", the empty folder too" else "") +
            if (left.isEmpty()) "" else "; left there (not the launcher's: delete them in your files): " + left.joinToString()
    }

    /**
     * Started once by the app: every wallpaper the launcher shows from now on is handed over while the switch is on
     * (after a moment of quiet, so a layout switch's quick changes cost one hand-over). 0.17.0 (D220): the place chosen
     * in Settings is moved to as soon as it changes, the switch on or not.
     */
    @OptIn(FlowPreview::class)
    fun start(context: Context, settings: SettingsStore, scope: CoroutineScope) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch(Dispatchers.Default) {
            WallpaperStore.get(app).image
                .filterNotNull()
                .distinctUntilChanged { a, b -> a === b }
                // The first one is the wallpaper already there when the launcher starts: nothing changed.
                .drop(1)
                .debounce(1_200)
                .collect {
                    if (!settings.get(LauncherSettings.KeyboardWallpaper)) return@collect
                    runCatching { follow(app, settings, "the wallpaper changed") }
                        .onFailure { DebugLog.error("Keyboard", "wallpaper behind the keys: $it") }
                }
        }
        scope.launch(Dispatchers.Default) {
            combine(settings.flow(LauncherSettings.KeyboardWallpaperPlace), settings.flow(LauncherSettings.KeyboardWallpaperFolder)) { choice, folder -> choice to folder }
                .distinctUntilChanged()
                // A folder typed in Settings is saved once; a choice made twice quickly costs one move.
                .debounce(400)
                .collect {
                    runCatching { applyPlace(app, settings, "Settings") }
                        .onFailure { DebugLog.error("Keyboard", "pictures' place: $it") }
                }
        }
    }
}

/** The base theme: a file chosen in Settings, else the one Med made in WM Keyboard (bundled). */
internal fun baseKeyboardTheme(context: Context): ThemeDoc? {
    val own = File(context.filesDir, "keyboard-base.wmtheme.json")
    val text = if (own.isFile) runCatching { own.readText() }.getOrNull()
    else runCatching { context.assets.open("wmkeyboard/template.wmtheme.json").bufferedReader().use { it.readText() } }.getOrNull()
    return text?.let { ThemeDoc.parse(it) }
}
