package dev.liquid.launcher.core.data

/**
 * 0.17.0 (D219): where a layout's pictures come from: one collection of the library, or one linked folder (of the phone
 * or of Liquid Vault). Kept in [SavedLayout.source] as "col:<id>" or "folder:<uri>"; null: none (its favourites).
 *
 * Before 0.17.0 a layout had a collection (D202) and a list of folders (D205) side by side; [migrate] folds them into
 * one source, once. Kept free of Android so it is tested.
 */
object LayoutSource {
    private const val COLLECTION = "col:"
    private const val FOLDER = "folder:"

    /** The automatic changes' list that goes through the layout's source ("This layout's pictures"). */
    const val POOL = "collection"

    /** The automatic changes' list that went through the layout's chosen folders before 0.17.0 (now: all linked folders). */
    const val POOL_FOLDERS = "folders"

    fun ofCollection(id: String): String = COLLECTION + id

    fun ofFolder(uri: String): String = FOLDER + uri

    /** The collection [source] names, or null. */
    fun collection(source: String?): String? = source?.takeIf { it.startsWith(COLLECTION) }?.removePrefix(COLLECTION)

    /** The folder (its uri) [source] names, or null. */
    fun folder(source: String?): String? = source?.takeIf { it.startsWith(FOLDER) }?.removePrefix(FOLDER)

    /** A source, as it is in the library now. */
    sealed interface Resolved {
        val name: String

        /** "collection", "phone folder" or "Vault folder", for the screens and the log. */
        val kind: String

        data class Collection(val collection: WallpaperCollection) : Resolved {
            override val name get() = collection.name
            override val kind get() = "collection"
        }

        data class Folder(val folder: LinkedFolder) : Resolved {
            override val name get() = folder.name
            override val kind get() = if (folder.vault) "Vault folder" else "phone folder"
        }
    }

    /** [source] as it is in [state], or null when it names nothing that exists any more (removed, unlinked). */
    fun resolve(source: String?, state: WallpaperLibraryState): Resolved? {
        collection(source)?.let { id -> return state.collections.firstOrNull { it.id == id }?.let { Resolved.Collection(it) } }
        folder(source)?.let { uri -> return state.folders.firstOrNull { it.uri == uri }?.let { Resolved.Folder(it) } }
        return null
    }

    /** What [migrate] made of one layout: its source, its automatic changes' list (null: unchanged), and why, in words. */
    data class Migrated(val source: String?, val pool: String?, val note: String)

    /**
     * 0.17.0 (D219): the one source of a layout saved before 0.17.0, from its collection ([collection], D202) and the
     * folders it chose ([chosen], D205; null: all of them), with [pool] the list its automatic changes went through.
     * Only what still exists counts: [collections] (ids) and [folders] (uris, in the library's order).
     *
     * - Its automatic changes went through the folders it chose: the first of them (in the library's order) becomes its
     *   source, and its changes go through "This layout's pictures" (the same pictures when it chose one folder).
     * - Otherwise its collection, else the first folder it chose, else none.
     *
     * A layout whose changes went through every folder (it chose none) keeps that list ("All linked folders").
     */
    fun migrate(collection: String?, chosen: List<String>?, pool: String, collections: Set<String>, folders: List<String>): Migrated {
        val ownCollection = collection?.takeIf { it in collections }
        val chosenLinked = chosen?.let { c -> folders.filter { it in c } }.orEmpty()
        if (pool == POOL_FOLDERS && chosenLinked.isNotEmpty()) {
            val first = chosenLinked.first()
            val rest = chosenLinked.size - 1
            return Migrated(
                ofFolder(first), POOL,
                "its automatic changes went through ${chosenLinked.size} folder(s) it chose: now through the first" +
                    if (rest > 0) " ($rest other(s) left out, still linked)" else "",
            )
        }
        if (ownCollection != null) return Migrated(ofCollection(ownCollection), null, "its collection")
        if (chosenLinked.isNotEmpty()) return Migrated(ofFolder(chosenLinked.first()), null, "the first folder it chose")
        return Migrated(null, null, "nothing of its own (its automatic changes: as they were)")
    }
}
