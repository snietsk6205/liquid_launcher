package dev.liquid.launcher.core.data

import dev.liquid.launcher.core.common.DebugLog
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore

/**
 * 0.17.0 (D219): giving a layout its pictures, the same from the wallpaper library (a chip's menu) and from Settings
 * (Layouts, "Wallpapers from").
 */
object LayoutPictures {
    fun use(data: LauncherData, layoutId: String, source: String?): String =
        use(data.layouts, data.wallpapers.get(), data.settings, layoutId, source)

    /**
     * Layout [layoutId] takes its pictures from [source] ([LayoutSource]; null: none of its own). Its automatic changes go
     * through them from now on ("This layout's pictures"): in its saved settings, and live when it is the current layout.
     * Stopping leaves its automatic changes as they are (with no source they go through its favourites). Returns the
     * words of the notice.
     */
    fun use(layouts: LayoutsRepository, library: WallpaperLibraryState, settings: SettingsStore, layoutId: String, source: String?): String {
        val layout = layouts.find(layoutId) ?: return "That layout is gone"
        layouts.setSource(layoutId, source)
        val resolved = LayoutSource.resolve(source, library) ?: return "\"${layout.name}\" has no pictures of its own now"
        val current = layouts.state.value.current == layoutId
        val pool = LauncherSettings.WallpaperRotationPool
        layouts.setSaved(layoutId, pool.key, "s:" + LayoutSource.POOL)
        if (current) settings.set(pool, LayoutSource.POOL)
        val rotation = LauncherSettings.WallpaperRotation
        val rotating = (if (current) settings.get(rotation) else layout.settings[rotation.key]?.removePrefix("s:") ?: rotation.default) != "off"
        DebugLog.event("Wallpaper", "\"${layout.name}\" takes its pictures from the ${resolved.kind} \"${resolved.name}\"; its automatic changes go through them")
        return "\"${layout.name}\" takes its pictures from \"${resolved.name}\"" + if (rotating) "; automatic changes go through them" else ""
    }
}
