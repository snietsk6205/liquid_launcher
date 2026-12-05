package dev.liquid.launcher.core.data

/**
 * 0.17.0 (D220): where the launcher writes the two pictures WM Keyboard reads behind its keys (D180), as chosen in
 * Settings › Keyboard › "Where the keyboard's pictures go". Pure, so the rules are tested:
 *
 * - [PICTURES]: Pictures/Liquid Launcher, as since 0.13.1 (galleries show the two pictures);
 * - [HIDDEN]: Pictures/.Liquid Launcher, a folder whose name starts with a dot. Android counts nothing in such a folder
 *   as a photo, so galleries leave it out, and so does every app that reads photos with the Photos permission: WM
 *   Keyboard can read it only with All files access (`KeyboardWallpaper.applyPlace` checks it first). Not a `.nomedia`
 *   in Pictures/Liquid Launcher, as the brief had it: Android refuses any file but a picture in Pictures, `.nomedia`
 *   included (MediaProvider, `insertFileIfNecessaryForFuse`: EPERM), and a `.nomedia` hides exactly as a dot does;
 * - [CUSTOM]: a folder of Pictures Med names.
 *
 * Every place is a folder of its own, and a WM Keyboard theme keeps the path it was added with, so each place's themes
 * have names of their own ([themeName]): WM Keyboard says it has no theme of that name until they are added, instead
 * of quietly reading a folder that is gone.
 */
object KeyboardPicturePlace {
    const val PICTURES = "pictures"
    const val HIDDEN = "hidden"
    const val CUSTOM = "custom"
    const val DEFAULT_FOLDER = "Liquid Launcher"
    const val HIDDEN_FOLDER = ".Liquid Launcher"

    private const val MAX_LENGTH = 100
    private val forbidden = Regex("[\\\\:*?\"<>|\\u0000-\\u001f]")

    data class Place(val kind: String, val folder: String) {
        val hidden: Boolean get() = kind == HIDDEN

        /** MediaStore's RELATIVE_PATH for the folder ("Pictures/<folder>/"). */
        val relative: String get() = "Pictures/$folder/"

        /** For the state setting ([decode] reads it back). */
        fun encode(): String = if (kind == CUSTOM) "$CUSTOM:$folder" else kind

        /** In words, for Settings, notices and the log. */
        fun describe(): String = if (hidden) "Pictures/$folder (hidden from galleries)" else "Pictures/$folder"
    }

    val Default = Place(PICTURES, DEFAULT_FOLDER)
    val Hidden = Place(HIDDEN, HIDDEN_FOLDER)

    /** The place the pictures are in, from the state setting (empty, as until 0.16.1: Pictures/Liquid Launcher). */
    fun decode(text: String): Place = when {
        text == HIDDEN -> Hidden
        text.startsWith("$CUSTOM:") -> folder(text.removePrefix("$CUSTOM:")).folder
            ?.takeUnless { it.equals(DEFAULT_FOLDER, ignoreCase = true) }
            ?.let { Place(CUSTOM, it) } ?: Default
        else -> Default
    }

    /** A typed folder, cleaned ([folder]), or why it will not do ([why]). */
    data class Typed(val folder: String?, val why: String?)

    /**
     * A folder of Pictures as typed: spaces around it and slashes at its ends go, "\" counts as "/", a "Pictures/" typed
     * in front is dropped. Refused: nothing, "." or "..", a folder starting with a dot (hidden: "Hidden from galleries" is
     * that choice), characters Android's storage refuses, or more than [MAX_LENGTH] characters.
     */
    fun folder(typed: String): Typed {
        var text = typed.trim().replace('\\', '/').replace(Regex("/{2,}"), "/").trim('/').trim()
        if (text.startsWith("Pictures/", ignoreCase = true)) text = text.substring("Pictures/".length).trim('/').trim()
        if (text.isEmpty()) return Typed(null, "type the name of a folder")
        val parts = text.split('/').map { it.trim() }
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return Typed(null, "a folder cannot be called \".\" or \"..\"")
        if (parts.any { it.startsWith(".") }) return Typed(null, "a folder starting with a dot is hidden: choose \"Hidden from galleries\" for that")
        if (forbidden.containsMatchIn(text)) return Typed(null, "a folder name cannot hold \\ : * ? \" < > |")
        val clean = parts.joinToString("/")
        if (clean.length > MAX_LENGTH) return Typed(null, "a folder name can be $MAX_LENGTH characters at most")
        return Typed(clean, null)
    }

    /** The place Settings asks for ([place]), or why the typed folder will not do ([why]: the pictures stay where they are). */
    data class Chosen(val place: Place?, val why: String?)

    /**
     * The place for [choice] (a [PICTURES], [HIDDEN] or [CUSTOM] option), with [typed] for [CUSTOM]. A typed folder that is
     * Liquid Launcher's is the default place; one that differs from [now]'s only in capitals is [now]'s (Android's storage
     * does not tell them apart).
     */
    fun chosen(choice: String, typed: String, now: Place): Chosen = when (choice) {
        HIDDEN -> Chosen(Hidden, null)
        CUSTOM -> {
            val t = folder(typed)
            when {
                t.folder == null -> Chosen(null, t.why)
                t.folder.equals(DEFAULT_FOLDER, ignoreCase = true) -> Chosen(Default, null)
                t.folder.equals(now.folder, ignoreCase = true) && now.kind == CUSTOM -> Chosen(now, null)
                else -> Chosen(Place(CUSTOM, t.folder), null)
            }
        }
        else -> Chosen(Default, null)
    }

    /**
     * Going from [from] to [to] moves the pictures: written in the new folder, the old ones deleted, the themes renamed
     * (to be added in WM Keyboard). Every place is its own folder, so a move is any change of folder; a typed name that
     * differs only in capitals is the same folder ([chosen] keeps it).
     */
    fun moves(from: Place, to: Place): Boolean = !from.folder.equals(to.folder, ignoreCase = true)

    /**
     * The name of slot [slot]'s theme in WM Keyboard for [place]: "Liquid wallpaper 1" and "2" in Liquid Launcher's
     * folder (as since 0.13.1), "Liquid wallpaper 1 (<last part of the folder>)" elsewhere: "(.Liquid Launcher)" for the
     * hidden folder, a name no typed folder can have (it cannot start with a dot).
     */
    fun themeName(slot: Int, place: Place): String {
        val base = "Liquid wallpaper ${slot + 1}"
        return if (place.folder.equals(DEFAULT_FOLDER, ignoreCase = true)) base else "$base (${place.folder.substringAfterLast('/')})"
    }
}
