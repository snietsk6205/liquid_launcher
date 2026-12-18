package dev.liquid.launcher.feature.home

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import dev.liquid.launcher.core.common.CropSpec
import dev.liquid.launcher.core.common.ColourTiming
import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.common.WallpaperTone
import dev.liquid.launcher.core.common.WallpaperTones
import dev.liquid.launcher.core.data.LauncherData
import dev.liquid.launcher.core.data.LayoutSource
import dev.liquid.launcher.core.data.RotationRules
import dev.liquid.launcher.core.data.WallpaperLibraryState
import dev.liquid.launcher.core.data.WallpaperItem
import dev.liquid.launcher.core.data.WallpaperLibraryOps
import dev.liquid.launcher.core.designsystem.WallpaperStore
import dev.liquid.launcher.core.settings.LauncherSettings
import kotlin.random.Random

/** A picture a wallpaper can be made from: one in the library, or one in a linked phone folder. */
sealed interface WallpaperPick {
    data class Library(val item: WallpaperItem) : WallpaperPick
    data class External(val uri: Uri, val folder: String?) : WallpaperPick
}

/**
 * A wallpaper ready to show, what it was made from, and its colours (worked out before it is
 * shown, so themed icons change in the same frame as the wallpaper).
 */
class PreparedWallpaper(
    val bitmap: Bitmap,
    val pick: WallpaperPick,
    val crop: CropSpec,
    val parallax: Float,
    val tone: WallpaperTone? = null,
    val palette: Pair<Int, Int>? = null,
)

/**
 * Choosing, placing and applying wallpapers: shared by the wallpaper screen, the wallpaper
 * strip in the home menu, saved layouts and automatic changes.
 */
object Wallpapers {
    fun defaultParallax(data: LauncherData): Float = data.settings.get(LauncherSettings.WallpaperParallax) / 100f

    /** When the system gets a wallpaper the launcher shows (setting "Hand the wallpaper to the system"). */
    fun systemWrite(data: LauncherData): WallpaperStore.SystemWrite = when (data.settings.get(LauncherSettings.WallpaperSystemWrite)) {
        "screenoff" -> WallpaperStore.SystemWrite.ScreenOff
        "never" -> WallpaperStore.SystemWrite.Never
        else -> WallpaperStore.SystemWrite.Soon
    }

    /** 0.16.0 (D202): the layout a new wallpaper goes to: the current one, when each layout has its own (and one is current). */
    fun ownLayout(data: LauncherData): String? {
        if (!data.settings.get(LauncherSettings.LayoutsOwnWallpaper)) return null
        return data.layouts.state.value.current?.takeIf { data.layouts.find(it) != null }
    }

    /** 0.16.0 (D202): the layout whose recents Recent shows: the current one, when each layout has its own. */
    fun recentsLayout(data: LauncherData): String? {
        if (!data.settings.get(LauncherSettings.LayoutsOwnRecents)) return null
        return data.layouts.state.value.current?.takeIf { data.layouts.find(it) != null }
    }

    /** Recent as the library and the strip show it (0.16.0: the current layout's own, when each has its own). */
    fun recent(data: LauncherData, state: WallpaperLibraryState = data.wallpapers.get()): List<WallpaperItem> =
        recentsLayout(data)?.let { WallpaperLibraryOps.recentFor(state, it) } ?: WallpaperLibraryOps.recent(state)

    /** The layout the home screen is in, if any. */
    fun currentLayout(data: LauncherData): dev.liquid.launcher.core.data.SavedLayout? = data.layouts.state.value.current?.let { data.layouts.find(it) }

    /**
     * 0.17.0 (D219): where the current layout's pictures come from: a collection, a phone folder or a Vault folder (null:
     * none, or one that was removed or unlinked).
     */
    fun layoutSource(data: LauncherData, state: WallpaperLibraryState = data.wallpapers.get()): LayoutSource.Resolved? =
        LayoutSource.resolve(currentLayout(data)?.source, state)

    /** 0.16.0 (D202): the current layout's collection, when its pictures come from one (0.17.0: its source, D219). */
    fun layoutCollection(data: LauncherData): String? = (layoutSource(data) as? LayoutSource.Resolved.Collection)?.collection?.id

    /** 0.17.0 (D219): layout [layoutId] takes its pictures from [source] ([dev.liquid.launcher.core.data.LayoutPictures.use]). */
    fun useForLayout(data: LauncherData, layoutId: String, source: String?): String =
        dev.liquid.launcher.core.data.LayoutPictures.use(data, layoutId, source)

    /**
     * 0.16.0 (D202): how the current layout has picture [id] placed, when it is that layout's own picture (the same picture
     * can sit differently in another layout); null otherwise.
     */
    fun layoutPlacement(data: LauncherData, id: String): Pair<CropSpec, Float>? {
        val layout = data.layouts.state.value.current?.let { data.layouts.find(it) } ?: return null
        if (layout.wallpaperId != id) return null
        val p = layout.placement ?: return null
        return CropSpec(p.cx, p.cy, p.zoom) to (p.parallax.takeIf { it >= 0f } ?: defaultParallax(data))
    }

    /** A picture was made the wallpaper: its use, its placement, and (0.16.0) the current layout's recents. */
    fun markUsed(data: LauncherData, id: String, crop: CropSpec?, parallax: Float? = null) {
        data.wallpapers.markUsed(id, crop, parallax)
        recentsLayout(data)?.let { data.wallpapers.pushRecent(it, id, data.settings.get(LauncherSettings.WallpaperHistory)) }
    }

    /** "Remove from recent": from the current layout's recents when each has its own (0.16.0), else from all. */
    fun forget(data: LauncherData, ids: Set<String>) {
        val layout = recentsLayout(data)
        if (layout != null) data.wallpapers.forgetFor(layout, ids) else data.wallpapers.forget(ids)
    }

    /**
     * 0.16.0 (D202): a layout just saved gets what each layout has: a collection named after it (holding its wallpaper's
     * picture) and, as its recents, [recents] (those of the moment).
     */
    fun setUpLayout(data: LauncherData, layoutId: String, recents: List<String>) {
        val layout = data.layouts.find(layoutId) ?: return
        // 0.17.0 (D219): the collection made for it is where its pictures come from.
        if (data.settings.get(LauncherSettings.LayoutsOwnCollection) && layout.collection == null && layout.source == null) {
            val collection = data.wallpapers.addCollection(layout.name)
            layout.wallpaperId?.let { data.wallpapers.addToCollection(setOf(it), collection.id) }
            data.layouts.setCollection(layout.id, collection.id)
            data.layouts.setSource(layout.id, LayoutSource.ofCollection(collection.id))
        }
        if (data.settings.get(LauncherSettings.LayoutsOwnRecents)) data.wallpapers.setRecents(layoutId, recents)
    }

    /**
     * 0.16.0 (D202, D203): once, at the first start of 0.16.0; nothing a layout had is lost. The lock screen switch becomes
     * the three-way choice; the automatic changes (now part of each layout) are written into the layouts saved before with
     * today's values; layouts without a wallpaper of their own get the one on screen; every layout starts with today's
     * recents and a collection named after it.
     */
    suspend fun migrate0160(context: Context, data: LauncherData) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val settings = data.settings
        if (settings.get(LauncherSettings.Migrated0160)) return@withContext
        if (settings.get(LauncherSettings.WallpaperLockToo) && !settings.isChanged(LauncherSettings.WallpaperLockMode)) {
            settings.set(LauncherSettings.WallpaperLockMode, "same")
        }
        val carried = data.layouts.carryInto(settings.exportValues(LauncherSettings.rotationLayoutKeys))
        val layouts = data.layouts.state.value.layouts
        var given = 0
        val file = WallpaperStore.get(context).currentFile
        val current = data.wallpapers.get().current
        if (settings.get(LauncherSettings.LayoutsOwnWallpaper) && file != null) {
            for (layout in layouts.filter { it.wallpaper == null }) {
                val item = current?.let { data.wallpapers.find(it) }
                data.layouts.setWallpaper(layout.id, file, current, item?.let { placementOf(it.crop, it.parallax) })
                given++
            }
        }
        if (settings.get(LauncherSettings.LayoutsOwnRecents)) data.wallpapers.seedRecents(layouts.map { it.id }, settings.get(LauncherSettings.WallpaperHistory))
        var made = 0
        if (settings.get(LauncherSettings.LayoutsOwnCollection)) {
            for (layout in data.layouts.state.value.layouts.filter { it.collection == null }) {
                val collection = data.wallpapers.addCollection(layout.name)
                layout.wallpaperId?.let { data.wallpapers.addToCollection(setOf(it), collection.id) }
                data.layouts.setCollection(layout.id, collection.id)
                made++
            }
        }
        settings.set(LauncherSettings.Migrated0160, true)
        DebugLog.event(
            "Wallpaper",
            "0.16.0: ${layouts.size} layout(s): $given given the wallpaper on screen as their own, the automatic changes carried into " +
                "$carried, recents of their own, $made collection(s) made; lock screen: ${settings.get(LauncherSettings.WallpaperLockMode)}",
        )
    }

    /**
     * 0.17.0 (D219): once, at the first start of 0.17.0, after [migrate0160]: each layout's collection (D202) and the
     * folders it chose (D205) become its one source ([LayoutSource.migrate]); a layout whose automatic changes went
     * through its chosen folders now goes through its source. The old fields stay in the file (nothing is lost) and each
     * layout's outcome is logged.
     */
    suspend fun migrate0170(data: LauncherData) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val settings = data.settings
        if (settings.get(LauncherSettings.Migrated0170)) return@withContext
        val library = data.wallpapers.get()
        val collections = library.collections.map { it.id }.toSet()
        val folders = library.folders.map { it.uri }
        val current = data.layouts.state.value.current
        val poolSetting = LauncherSettings.WallpaperRotationPool
        val lines = ArrayList<String>()
        for (layout in data.layouts.state.value.layouts) {
            if (layout.source != null) continue
            // The current layout's live settings are its own; the others' are saved with them.
            val pool = if (layout.id == current) settings.get(poolSetting) else layout.settings[poolSetting.key]?.removePrefix("s:") ?: poolSetting.default
            val m = LayoutSource.migrate(layout.collection, layout.folders, pool, collections, folders)
            data.layouts.setSource(layout.id, m.source)
            val newPool = m.pool
            if (newPool != null && newPool != pool) {
                data.layouts.setSaved(layout.id, poolSetting.key, "s:$newPool")
                if (layout.id == current) settings.set(poolSetting, newPool)
            }
            val what = LayoutSource.resolve(m.source, library)?.let { "the ${it.kind} \"${it.name}\"" } ?: "none"
            lines += "\"${layout.name}\": $what (${m.note})"
        }
        val vaultFolders = library.folders.count { it.vault }
        settings.set(LauncherSettings.Migrated0170, true)
        DebugLog.event(
            "Wallpaper",
            "0.17.0: where each layout's pictures come from: " + lines.joinToString("; ").ifEmpty { "no layouts" } +
                if (vaultFolders > 0) "; $vaultFolders linked folder(s) of the work profile are Vault folders now" else "",
        )
    }

    /** The lock screen gets the home wallpaper too (0.16.0: "The same as the home screen", D203). */
    fun lockToo(data: LauncherData): Boolean = data.settings.get(LauncherSettings.WallpaperLockMode) == "same"

    /** The picture behind [pick], decoded for placing. */
    suspend fun source(context: Context, data: LauncherData, pick: WallpaperPick): Bitmap? {
        val store = WallpaperStore.get(context)
        return when (pick) {
            is WallpaperPick.Library -> store.decodeSource(data.wallpapers.fileOf(pick.item))
            is WallpaperPick.External -> store.decodeSource(pick.uri)
        }
    }

    /** Renders [pick] with its own placement (or [crop] / [parallax] when given). */
    suspend fun prepare(context: Context, data: LauncherData, pick: WallpaperPick, crop: CropSpec? = null, parallax: Float? = null): PreparedWallpaper? {
        val source = source(context, data, pick) ?: return null
        val item = (pick as? WallpaperPick.Library)?.item
        val placed = item?.let { layoutPlacement(data, it.id) }
        val useCrop = crop ?: placed?.first ?: item?.crop ?: CropSpec.Centre
        val useParallax = parallax ?: placed?.second ?: item?.parallax?.takeIf { it >= 0f } ?: defaultParallax(data)
        val bitmap = WallpaperStore.get(context).render(source, useCrop, useParallax)
        source.recycle()
        ColourTiming.mark("wallpaper decoded and placed")
        // 0.19.0 (D231): the colours were worked out on the main thread, from the full-size picture: Med's log showed the
        // switch's longest frame (67–156 ms) "getting the new picture ready". Now on a worker; and the picture is handed to
        // the GPU now (prepareToDraw starts the upload on the render thread), not in the frame that first shows it.
        val (tone, palette) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            bitmap.prepareToDraw()
            val tone = WallpaperTones.fromBitmap(bitmap)
            tone to tone?.let { data.paletteFor(it.primary) }
        }
        ColourTiming.mark("palette ready (from the picture)")
        return PreparedWallpaper(bitmap, pick, useCrop, useParallax, tone, palette)
    }

    /**
     * Writes a wallpaper that is already showing and records it in the library: pictures from
     * a phone folder are copied in when [keepFolderPicture] (picked by hand), not when an
     * automatic change used them.
     */
    suspend fun persist(
        context: Context,
        data: LauncherData,
        prepared: PreparedWallpaper,
        keepFolderPicture: Boolean = true,
        system: WallpaperStore.SystemWrite = systemWrite(data),
        /** 0.16.0 (D202): the layout this wallpaper becomes the own wallpaper of (null: none). */
        layout: String? = ownLayout(data),
        /** False when its use was already counted (the wallpaper screen counts it as it shows). */
        markUsed: Boolean = true,
        /** 0.18.0 (the Slices picker's Home or Both): the lock screen too or not; null: the setting's. */
        lock: Boolean? = null,
    ): String? {
        val store = WallpaperStore.get(context)
        // 0.16.0 (D207): a video meant for the phone's live wallpaper keeps it (its still is not handed over); anything
        // else replaces it, and the live wallpaper's service is told there is nothing more to play.
        val pickedItem = (prepared.pick as? WallpaperPick.Library)?.item
        val live = pickedItem?.video?.mode == "system"
        // 0.17.0 (D218): the live wallpaper's file and broadcast off the main thread, timed (the switch away from it is
        // one of the steps Med's lag could come from).
        val (keepLive, liveMs) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val t = System.nanoTime()
            val ours = VideoWallpapers.isOurLiveWallpaper(context)
            VideoWallpapers.writeLiveConfig(context, data, pickedItem.takeIf { live })
            (live && ours) to (System.nanoTime() - t) / 1_000_000
        }
        if (live || keepLive || liveMs > 20) DebugLog.event("Wallpaper", "live wallpaper: told what to play in $liveMs ms (off the main thread)" + if (live) ", a video for the phone's wallpaper" else ", nothing (a still picture now)")
        val error = store.persist(prepared.bitmap, lock ?: lockToo(data), system = if (keepLive) WallpaperStore.SystemWrite.Never else system)
        // A folder's picture picked by hand joins the library; one an automatic change used is kept as a saved copy
        // (0.16.0, D206: until then it was not kept at all), so recents, the layouts and Undo work while its folder cannot
        // be read (the Vault paused).
        val item = when (val pick = prepared.pick) {
            is WallpaperPick.Library -> pick.item.also { if (it.saved && keepFolderPicture) data.wallpapers.promote(it.id) }
            is WallpaperPick.External -> data.wallpapers.importUri(pick.uri, pick.folder, saved = !keepFolderPicture)
        }
        if (item != null) {
            if (markUsed) markUsed(data, item.id, prepared.crop, prepared.parallax)
        } else {
            data.wallpapers.clearCurrent()
        }
        pruneSaved(data)
        if (error == null && layout != null) {
            data.layouts.setWallpaper(layout, store.currentFile, item?.id, placementOf(prepared.crop, prepared.parallax))
        }
        return error
    }

    fun placementOf(crop: CropSpec, parallax: Float) = dev.liquid.launcher.core.data.LayoutPlacement(crop.cx, crop.cy, crop.zoom, parallax)

    /** 0.16.0 (D206): saved copies no layout's recents, the recents shown, the current picture or a layout needs, deleted. */
    fun pruneSaved(data: LauncherData) {
        val layouts = data.layouts.state.value.layouts.mapNotNull { it.wallpaperId }.toSet()
        data.wallpapers.pruneSaved(data.settings.get(LauncherSettings.WallpaperHistory), layouts)
    }

    /**
     * The linked folders the wallpaper strip shows of: 0.17.0 (D219), the current layout's folder when its pictures come
     * from one, else every linked folder (the phone's and the Vault's), as for a layout without a choice before.
     */
    fun layoutFolders(data: LauncherData): List<dev.liquid.launcher.core.data.LinkedFolder> {
        val state = data.wallpapers.get()
        return (layoutSource(data, state) as? LayoutSource.Resolved.Folder)?.let { listOf(it.folder) } ?: state.folders
    }

    /**
     * The pictures of a linked folder for automatic changes: as read now, or, when it cannot be read (the Vault paused or
     * refusing), the saved copies of its pictures used before (D206).
     */
    private suspend fun folderPool(data: LauncherData, state: WallpaperLibraryState, folder: dev.liquid.launcher.core.data.LinkedFolder): List<WallpaperPick> {
        val read = data.wallpapers.readFolder(folder)
        if (!read.unreachable) return read.images.map { WallpaperPick.External(it.uri, folder.name) }
        val saved = state.items.filter { it.folder == folder.name }
        DebugLog.event("Wallpaper", "automatic changes: \"${folder.name}\" cannot be read (${read.reason}), ${saved.size} saved cop${if (saved.size == 1) "y" else "ies"} instead")
        return saved.map { WallpaperPick.Library(it) }
    }

    /** The pictures automatic changes and "Shuffle" choose from. */
    suspend fun pool(data: LauncherData): List<WallpaperPick> {
        val state = data.wallpapers.get()
        val items = when (data.settings.get(LauncherSettings.WallpaperRotationPool)) {
            "recent" -> recent(data, state).take(data.settings.get(LauncherSettings.WallpaperHistory))
            "all" -> WallpaperLibraryOps.all(state)
            // 0.17.0 (D219): "This layout's pictures": its source, a collection or a folder (the phone's or the Vault's; one
            // that cannot be read gives its saved copies). None, or an empty collection: its favourites, as before.
            "collection" -> when (val source = layoutSource(data, state)) {
                is LayoutSource.Resolved.Folder -> return folderPool(data, state, source.folder)
                is LayoutSource.Resolved.Collection -> WallpaperLibraryOps.inCollection(state, source.collection.id).takeIf { it.isNotEmpty() }
                null -> null
            } ?: WallpaperLibraryOps.favourites(state)
            // 0.17.0 (D219): every linked folder, the phone's and the Vault's (0.16.0: the ones the layout chose).
            "folders" -> return state.folders.flatMap { folderPool(data, state, it) }
            else -> WallpaperLibraryOps.favourites(state)
        }
        return items.map { WallpaperPick.Library(it) }
    }

    /** The next picture from the pool, or null when there is nothing else to change to. */
    suspend fun next(data: LauncherData): WallpaperPick? {
        val pool = pool(data)
        if (pool.isEmpty()) return null
        val state = data.wallpapers.get()
        // In order: carry on after the current picture if it is in the pool.
        val currentIndex = pool.indexOfFirst { it is WallpaperPick.Library && it.item.id == state.current }
        val last = if (currentIndex >= 0) currentIndex else state.rotationIndex
        val index = WallpaperLibraryOps.nextInPool(pool.size, last, data.settings.get(LauncherSettings.WallpaperRotationShuffle)) { Random.nextInt(it) }
        if (index < 0) return null
        data.wallpapers.setRotation(index, System.currentTimeMillis())
        return pool[index]
    }

    /**
     * Automatic change, called when the screen turns off: every time ("unlock"), once a day, every few minutes or at set
     * times (0.16.0). The launcher is not on screen then, so the wallpaper changes without a transition.
     */
    suspend fun onScreenOff(context: Context, data: LauncherData) = rotateIfDue(context, data, RotationRules.Moment.SCREEN_OFF)

    /**
     * 0.16.0 (D204): an automatic change, if one is due at [moment] (the screen off, or the launcher gone to the back for
     * an app): never while the home screen is looked at. The current layout's own wallpaper changes with it.
     */
    suspend fun rotateIfDue(context: Context, data: LauncherData, moment: RotationRules.Moment) {
        val settings = data.settings
        val mode = settings.get(LauncherSettings.WallpaperRotation)
        if (mode == "off") return
        val due = RotationRules.due(
            mode, moment, data.wallpapers.get().lastRotation, System.currentTimeMillis(),
            settings.get(LauncherSettings.WallpaperRotationMinutes),
            RotationRules.parseTimes(settings.get(LauncherSettings.WallpaperRotationTimes)),
            java.time.ZoneId.systemDefault(),
        )
        if (!due) return
        val pick = next(data) ?: return
        val prepared = prepare(context, data, pick) ?: return
        WallpaperStore.get(context).show(prepared.bitmap, prepared.tone)
        // The screen off: nobody waits, so the system gets the picture right away. Away in an app: at the next screen off
        // (a hand-over makes MagicOS sluggish for seconds, D74). Never, when it never does.
        val system = when {
            systemWrite(data) == WallpaperStore.SystemWrite.Never -> WallpaperStore.SystemWrite.Never
            moment == RotationRules.Moment.SCREEN_OFF -> WallpaperStore.SystemWrite.Now
            else -> WallpaperStore.SystemWrite.ScreenOff
        }
        persist(context, data, prepared, keepFolderPicture = false, system = system)
        DebugLog.event("Wallpaper", "changed automatically ($mode, ${if (moment == RotationRules.Moment.SCREEN_OFF) "screen off" else "while away"})")
    }
}
