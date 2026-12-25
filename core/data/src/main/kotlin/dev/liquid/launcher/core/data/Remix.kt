package dev.liquid.launcher.core.data

import dev.liquid.launcher.core.settings.ChoiceSetting
import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore
import kotlin.random.Random

/**
 * Remix (0.21.0, D245): one tap rolls a whole look: the glass, buttons and touch effects of a [Looks] preset, a wallpaper
 * transition, and how the apps, menus and folders move. Not at random from everything: each roll is a mood whose
 * parts suit each other, and another mood than the last. Colours, fonts, the theme and the wallpaper stay as they are.
 */
object Remix {
    private val S = LauncherSettings

    class Mood(
        val name: String,
        val looks: List<String>,
        val transitions: List<String>,
        val arrivals: List<String>,
        val menus: List<String>,
        val folders: List<String>,
        val results: List<String>,
        val feel: String,
        val charge: String,
    )

    val moods = listOf(
        Mood("Ocean", listOf("Water drop", "Liquid"), listOf("ripple", "inkwell", "melt"), listOf("rain", "spring"), listOf("drop"), listOf("grow"), listOf("wave"), "liquid", "liquid"),
        Mood("Paper", listOf("Calm", "Frosted ice"), listOf("cutout", "heart", "relay", "slatturn"), listOf("origami", "curtain"), listOf("slide", "drop"), listOf("flip", "slide"), listOf("slideWave", "off"), "calm", "liquid"),
        Mood("Neon", listOf("Neon"), listOf("glitch", "guides", "crosswarp", "zoomblur"), listOf("shockwave", "domino"), listOf("zoom", "bounce"), listOf("zoom"), listOf("zoomPop"), "lively", "ring"),
        Mood("Fizz", listOf("Bubble"), listOf("iris", "shatter", "sand"), listOf("spring", "shockwave"), listOf("bounce"), listOf("grow", "zoom"), listOf("bounce", "wobble"), "lively", "liquid"),
        Mood("Gallery", listOf("Nice liquid", "Liquid"), listOf("wall", "arcade", "slatturn", "perlin"), listOf("rows", "curtain"), listOf("drop"), listOf("grow", "slide"), listOf("wave"), "liquid", "ring"),
        Mood("Quiet night", listOf("Calm"), listOf("ink", "depth", "fade"), listOf("zoom", "fade"), listOf("fade"), listOf("fade"), listOf("off"), "calm", "ring"),
    )

    /** What a roll sets; everything else stays. */
    val keys: Set<String> by lazy {
        Looks.keys + listOf(
            S.WallpaperTransition, S.AnimDrawerApps, S.AnimFolderApps, S.AnimMenu, S.AnimFolder, S.AnimResults, S.MotionStyle, S.MagicCharge, S.MagicUnlock,
        ).map { it.key }
    }

    fun canUndo(settings: SettingsStore): Boolean = settings.get(S.RemixBefore).isNotEmpty()

    /** Rolls another mood; what was there before the first roll is kept for [undo]. Returns the mood's name. */
    fun roll(settings: SettingsStore, random: Random = Random.Default): String {
        val last = settings.get(S.RemixName)
        val mood = moods.filter { it.name != last }.random(random)
        if (!canUndo(settings)) settings.set(S.RemixBefore, encode(settings.exportValues(keys)))
        val look = Looks.presets.first { it.name == mood.looks.random(random) }
        val arrival = mood.arrivals.random(random)
        fun set(setting: ChoiceSetting, value: String) = setting.key to "s:$value"
        val values = look.values + mapOf(
            set(S.WallpaperTransition, mood.transitions.random(random)),
            set(S.AnimDrawerApps, arrival),
            set(S.AnimFolderApps, arrival),
            set(S.MagicUnlock, arrival.takeIf { a -> S.MagicUnlock.options.any { it.first == a } } ?: "off"),
            set(S.AnimMenu, mood.menus.random(random)),
            set(S.AnimFolder, mood.folders.random(random)),
            set(S.AnimResults, mood.results.random(random)),
            set(S.MotionStyle, mood.feel),
            set(S.MagicCharge, mood.charge),
        )
        settings.importValues(values, keys)
        settings.set(S.RemixName, mood.name)
        return mood.name
    }

    /** Everything as it was before the first roll. */
    fun undo(settings: SettingsStore) {
        if (!canUndo(settings)) return
        settings.importValues(decode(settings.get(S.RemixBefore)), keys)
        keep(settings)
    }

    /** Keeps the look as it is: the next roll starts from here. */
    fun keep(settings: SettingsStore) {
        settings.reset(S.RemixBefore)
        settings.reset(S.RemixName)
    }

    // One "key=value" a line. A look that is all defaults has no values: the first line says that something is kept.
    private fun encode(values: Map<String, String>): String = (listOf("before") + values.map { (k, v) -> "$k=${v.replace("\n", " ")}" }).joinToString("\n")

    private fun decode(text: String): Map<String, String> =
        text.lines().drop(1).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
}
