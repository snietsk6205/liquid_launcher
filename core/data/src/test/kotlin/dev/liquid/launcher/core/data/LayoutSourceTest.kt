package dev.liquid.launcher.core.data

import dev.liquid.launcher.core.settings.LauncherSettings
import dev.liquid.launcher.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 0.17.0 (D219): one picture source per layout, the migration from 0.16's collection and folders, and Vault folders. */
class LayoutSourceTest {
    private val collections = setOf("c1", "c2")
    private val folders = listOf("uriA", "uriB", "uriC")

    @Test
    fun aSourceNamesACollectionOrAFolder() {
        assertEquals("c1", LayoutSource.collection(LayoutSource.ofCollection("c1")))
        assertNull(LayoutSource.folder(LayoutSource.ofCollection("c1")))
        assertEquals("content://x/tree/a", LayoutSource.folder(LayoutSource.ofFolder("content://x/tree/a")))
        assertNull(LayoutSource.collection(null))
    }

    @Test
    fun aSourceThatIsGoneResolvesToNothing() {
        val state = WallpaperLibraryState(
            collections = listOf(WallpaperCollection("c1", "test")),
            folders = listOf(LinkedFolder("uriA", "Walls"), LinkedFolder("uriV", "Blue", vault = true)),
        )
        assertEquals("test", LayoutSource.resolve(LayoutSource.ofCollection("c1"), state)?.name)
        assertEquals("phone folder", LayoutSource.resolve(LayoutSource.ofFolder("uriA"), state)?.kind)
        assertEquals("Vault folder", LayoutSource.resolve(LayoutSource.ofFolder("uriV"), state)?.kind)
        assertNull(LayoutSource.resolve(LayoutSource.ofCollection("gone"), state))
        assertNull(LayoutSource.resolve(LayoutSource.ofFolder("unlinked"), state))
        assertNull(LayoutSource.resolve(null, state))
    }

    @Test
    fun aLayoutKeepsItsCollection() {
        val m = LayoutSource.migrate("c1", null, "favourites", collections, folders)
        assertEquals(LayoutSource.ofCollection("c1"), m.source)
        assertNull(m.pool)
    }

    @Test
    fun aLayoutWhoseChangesWentThroughItsFoldersTakesTheFirst() {
        // Chosen in another order than the library's: the library's order decides, as the strip and the pool did.
        val m = LayoutSource.migrate("c1", listOf("uriC", "uriB"), "folders", collections, folders)
        assertEquals(LayoutSource.ofFolder("uriB"), m.source)
        assertEquals(LayoutSource.POOL, m.pool)
        assertTrue(m.note.contains("1 other"))
    }

    @Test
    fun aLayoutWhoseChangesWentThroughEveryFolderKeepsThat() {
        val m = LayoutSource.migrate("c1", null, "folders", collections, folders)
        assertEquals(LayoutSource.ofCollection("c1"), m.source)
        assertNull(m.pool)
    }

    @Test
    fun aLayoutWithoutACollectionTakesTheFolderItChose() {
        val m = LayoutSource.migrate(null, listOf("uriB"), "favourites", collections, folders)
        assertEquals(LayoutSource.ofFolder("uriB"), m.source)
        assertNull(m.pool)
    }

    @Test
    fun whatIsGoneIsNotASource() {
        val m = LayoutSource.migrate("removed", listOf("unlinked"), "folders", collections, folders)
        assertNull(m.source)
        assertNull(m.pool)
    }

    @Test
    fun foldersOfTheVaultAndOfTheWorkProfileAreVaultFolders() {
        ProfileUris.myUser = { 0 }
        assertTrue(VaultLink.isVault("dev.liquid.vault.bridge.personal"))
        assertTrue(VaultLink.isVault("10@com.android.externalstorage.documents"))
        assertFalse(VaultLink.isVault("com.android.externalstorage.documents"))
        assertFalse(VaultLink.isVault("dev.liquid.vault.bridge.vault"))
        assertTrue(VaultLink.refused("SecurityException: Liquid Vault refused: no rule for dev.liquid.launcher"))
        assertFalse(VaultLink.refused("no answer from the folder's storage"))
        assertFalse(VaultLink.refused(null))
    }

    @Test
    fun aFolderIsNamedAfterItsLastPart() {
        assertEquals("Walls", WallpaperLibraryOps.folderName("primary:Pictures/Walls", vault = false))
        assertEquals("Blue", WallpaperLibraryOps.folderName("p:Wallpapers/Blue", vault = true))
        assertEquals("Liquid Vault", WallpaperLibraryOps.folderName("root", vault = true))
        assertEquals("Folder", WallpaperLibraryOps.folderName("primary:", vault = false))
    }

    @Test
    fun anIslandFolderOfBeforeIsReadAsAVaultFolder() {
        val old = """{"folders":[{"uri":"content://10@x/tree/a","name":"Walls","island":true},{"uri":"content://y/tree/b","name":"Mine"}]}"""
        val state = LauncherJson.decodeFromString(WallpaperLibraryState.serializer(), old)
        assertTrue(state.folders[0].vault)
        assertFalse(state.folders[1].vault)
        // Written back under its new name.
        val written = LauncherJson.encodeToString(WallpaperLibraryState.serializer(), state)
        assertTrue(written.contains("\"vault\": true"))
        assertFalse(written.contains("island"))
    }

    @Test
    fun usingASourceForALayoutMakesItsChangesGoThroughIt() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val settings = SettingsStore.inMemory()
        val home = LayoutRepository(JsonStore(null, HomeLayout.serializer(), HomeLayout(), scope)).apply { ensureDefault(5, 9) }
        val layouts = LayoutsRepository(JsonStore(null, LayoutsState.serializer(), LayoutsState(), scope), home, settings, Files.createTempDirectory("layouts").toFile())
        val work = layouts.saveCurrentAs("Work", null)
        val play = layouts.saveCurrentAs("Play", null)
        val library = WallpaperLibraryState(folders = listOf(LinkedFolder("uriV", "Blue", vault = true)))
        val pool = LauncherSettings.WallpaperRotationPool

        // Not the current layout: written into its saved settings only.
        val said = LayoutPictures.use(layouts, library, settings, work.id, LayoutSource.ofFolder("uriV"))
        assertEquals(LayoutSource.ofFolder("uriV"), layouts.find(work.id)?.source)
        assertEquals("s:" + LayoutSource.POOL, layouts.find(work.id)?.settings?.get(pool.key))
        assertEquals(pool.default, settings.get(pool))
        assertTrue(said.contains("\"Blue\""))

        // The current layout: live too.
        LayoutPictures.use(layouts, library, settings, play.id, LayoutSource.ofFolder("uriV"))
        assertEquals(LayoutSource.POOL, settings.get(pool))

        // Stopping leaves the changes as they are.
        LayoutPictures.use(layouts, library, settings, play.id, null)
        assertNull(layouts.find(play.id)?.source)
        assertEquals(LayoutSource.POOL, settings.get(pool))

        // Switching to the layout brings its saved list with it.
        layouts.switchTo(work.id, keepChanges = true)
        assertEquals(LayoutSource.POOL, settings.get(pool))
    }
}
