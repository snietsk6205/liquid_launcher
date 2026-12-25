package dev.liquid.launcher.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Vault's actions (0.21.0, D240) and what the launcher says when Liquid Vault's door stays shut. */
class VaultDoorTest {
    @Test
    fun `the vault's actions are kept by name and offered in every picker`() {
        assertEquals("vault_power", LauncherAction.VaultPower.encode())
        assertEquals("vault_lock", LauncherAction.VaultLock.encode())
        for (action in listOf(LauncherAction.VaultPower, LauncherAction.VaultLock)) {
            assertEquals(action, LauncherAction.decode(action.encode()))
            assertTrue(LauncherAction.builtIns.any { it.first == action })
        }
        assertEquals("Pause or resume the Vault", LauncherAction.label(LauncherAction.VaultPower) { null })
    }

    @Test
    fun `no permission says to install again, no door says which version`() {
        val refused = VaultDoor.problem(SecurityException("Permission Denial: requires dev.liquid.vault.permission.CONTROL"))
        assertTrue(refused, refused.contains("install this launcher version again"))
        val missing = VaultDoor.problem(IllegalArgumentException("Unknown authority dev.liquid.vault.launcher"))
        assertTrue(missing, missing.contains("0.7.0 or newer"))
        assertFalse("not raw Android words", (refused + missing).contains("authority"))
    }
}
