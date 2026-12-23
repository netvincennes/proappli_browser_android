package com.proappli.browser

import android.content.Context
import java.io.File

/**
 * Chemins du profil, calqués sur la version Linux/Windows :
 *   <base>/profiles/default/settings.json
 *   <base>/profiles/default/bookmarks.json
 *   <base>/profiles/default/identities.json
 *   <base>/profiles/default/nip07_sites.json
 *   <base>/profiles/default/browser.db
 * Sur Android, <base> = filesDir (dossier privé de l'application, sauvegarde cloud désactivée).
 */
class AppPaths(context: Context) {
    val baseDir: File = context.filesDir
    val profileDir: File = File(baseDir, "profiles/default").apply { mkdirs() }
    val dataDir: File = File(baseDir, "data").apply { mkdirs() }
    val listsDir: File = File(dataDir, "lists").apply { mkdirs() }
    val settingsFile: File get() = File(profileDir, "settings.json")
    val bookmarksFile: File get() = File(profileDir, "bookmarks.json")
    val identitiesFile: File get() = File(profileDir, "identities.json")
    val nip07SitesFile: File get() = File(profileDir, "nip07_sites.json")
    val dbFile: File get() = File(profileDir, "browser.db")
    val nostrDbFile: File get() = File(profileDir, "nostr.db")
}
