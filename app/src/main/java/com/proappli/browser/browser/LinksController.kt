package com.proappli.browser.browser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.proappli.browser.data.Blossom
import com.proappli.browser.data.BookReader
import com.proappli.browser.data.MediaLibrary
import com.proappli.browser.data.SharedLink
import com.proappli.browser.data.SharedLinks
import com.proappli.browser.data.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class ToShare(val uri: Uri, val name: String, val size: Long)

/** Envoyer un fichier (pb://links) : petit fichier par un lien public Blossom, gros fichier directement avec PairDrop. */
class LinksController(private val context: Context, private val scope: CoroutineScope, profile: File, private val access: NostrAccess, private val toast: (String) -> Unit) {
    private val store = SharedLinks(File(profile, "blossom.json"))
    var links by mutableStateOf<List<SharedLink>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    /** Fichier choisi, en attente de l'accord de l'utilisateur. */
    var pending by mutableStateOf<ToShare?>(null)
    /** Le serveur a refusé la suppression : (lien, raison). */
    var refused by mutableStateOf<Pair<SharedLink, String>?>(null)

    val server get() = access.server().ifBlank { Blossom.DEFAULT_SERVER }.trimEnd('/')
    val host get() = server.substringAfter("://").substringBefore('/')

    fun load() { scope.launch { links = withContext(Dispatchers.IO) { store.all() } } }

    fun choose(uri: Uri, known: String = "") {
        var name = known
        var size = -1L
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) { if (name.isEmpty()) name = c.getString(0) ?: ""; if (!c.isNull(1)) size = c.getLong(1) }
            }
        } catch (_: Exception) {
        }
        status = ""
        if (size > SharedLinks.MAX) status = t("Ce fichier dépasse 20 Mo : c’est trop pour un lien. Utilisez PairDrop, plus bas.")
        else pending = ToShare(uri, name.ifEmpty { "fichier" }, size)
    }

    fun send(x: ToShare) {
        val keys = access.keys() ?: return
        work(t("Envoi de « {0} »…", x.name)) {
            val data = try {
                context.contentResolver.openInputStream(x.uri)?.use { BookReader.readLimited(it, SharedLinks.MAX) }
            } catch (_: SecurityException) { null } ?: throw IOException(t("Fichier illisible."))
            val r = Blossom.upload(server, data, x.name, MediaLibrary.mime(x.name), keys.first, keys.second, 120_000)
            if (!r.ok) throw IOException(t("L’envoi a échoué : ") + r.message.take(200))
            store.add(listOf(SharedLink(r.url, x.name, data.size.toLong(), System.currentTimeMillis() / 1000, keys.second)))
            t("« {0} » est en ligne. Copiez ou partagez son lien ci-dessous.", x.name)
        }
    }

    fun find() {
        val keys = access.keys() ?: return
        work(t("Recherche sur le serveur…")) {
            val n = try { store.add(SharedLinks.fetch(server, keys.first, keys.second)) } catch (e: Exception) { throw IOException(t("Le serveur ne répond pas à cette demande : ") + (e.message ?: "")) }
            if (n > 0) t("{0} lien(s) retrouvé(s).", n) else t("Aucun autre lien sur ce serveur pour ce profil.")
        }
    }

    fun delete(l: SharedLink) {
        val keys = access.keys() ?: return
        work(t("Suppression…")) {
            val why = SharedLinks.delete(l.url, keys.first, keys.second)
            if (why.isNotEmpty()) { withContext(Dispatchers.Main) { refused = l to why }; "" } else { store.forget(l.url); t("Fichier supprimé du serveur.") }
        }
    }

    fun forget(l: SharedLink) = work("") { store.forget(l.url); t("Lien retiré de la liste ; le fichier est toujours en ligne.") }

    private fun work(start: String, job: suspend () -> String) {
        if (busy) return
        if (access.isPrivate()) { toast(t("En navigation privée, rien n’est enregistré.")); return }
        busy = true
        status = start
        scope.launch {
            status = withContext(Dispatchers.IO) { try { job() } catch (e: IOException) { e.message ?: t("Cela a échoué.") } }
            links = withContext(Dispatchers.IO) { store.all() }
            busy = false
        }
    }

    companion object { const val DIRECT = "https://pairdrop.net/" }
}
