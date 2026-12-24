package dev.liquid.launcher.core.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * 0.17.0 (D219): Liquid Vault as the launcher reaches it, in one place, so Vault Phase 5 has one seam to fill.
 *
 * Today, without any API: Liquid Vault's personal copy shows a "Liquid Vault" place in Android's file picker (its
 * personal bridge, a documents provider of authority [AUTHORITY], document "root" at its top). "+ Vault folder" opens
 * the folder picker there ([pickerStart]) and the folder is linked like a phone folder, marked [LinkedFolder.vault]; the
 * launcher reads it through the access Android granted, kept across restarts.
 *
 * Liquid Vault checks every read by the app that makes it: the launcher needs an access rule there ([RULE]), else
 * every read is refused ([refused]). While the Vault is paused (its work profile is off, [WorkProfile.paused]) or
 * locked, the bridge has no answer: the launcher shows the copies it saved of the pictures used (D206).
 *
 * Phase 5 (not built): a signature-permission API in Liquid Vault to list its folders and read them without the picker
 * (what the launcher needs from it is in docs/archive/OPUS_LOG.md, 0.17.0). It plugs in here: a `folders(context)` listing the
 * folders the launcher may show, and reads by path instead of through a picker's URI; [LinkedFolder.vault] stays the
 * mark, so linked folders and layouts using them carry over.
 */
object VaultLink {
    const val PACKAGE = "dev.liquid.vault"

    /** Liquid Vault's personal bridge: the "Liquid Vault" place of Android's file picker on the personal side. */
    const val AUTHORITY = "$PACKAGE.bridge.personal"
    private const val ROOT_DOC = "root"

    /** The rule Liquid Vault needs before the launcher may read its folders, in Liquid Vault's own words. */
    const val RULE = "In Liquid Vault › Access rules › Liquid Launcher, set \"Vault files\" to Folders (with your wallpaper folders) or All; " +
        "\"Can change files\" can stay off"

    /**
     * A folder of Liquid Vault: one of its bridge, or a folder of the work profile from the picker's Work tab (how Island's
     * and Insular's folders came before 0.17.0: they are the Vault's profile now).
     */
    fun isVault(authority: String?): Boolean = authority == AUTHORITY || ProfileUris.isOtherProfile(authority)

    /** Liquid Vault refused the launcher (it has no access rule there): [reason] is what reading the folder gave. */
    fun refused(reason: String?): Boolean = reason?.contains("Liquid Vault refused") == true

    /** Where "+ Vault folder" opens the folder picker: the top of the "Liquid Vault" place. */
    fun pickerStart(): Uri = DocumentsContract.buildDocumentUri(AUTHORITY, ROOT_DOC)

    /** Liquid Vault is installed on the personal side (its bridge lives there). */
    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: Exception) {
        false
    }

    /** The Vault is paused: its work profile is off, so its folders cannot be read. */
    fun paused(context: Context): Boolean = WorkProfile.paused(context)
}
