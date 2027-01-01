package com.proappli.browser.data

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

class SavedFile(val name: String, val uri: String, val mime: String, val time: Long)

/** Dossier Téléchargements du téléphone, et liste des fichiers récents. */
class Downloads(private val context: Context, private val log: File) {
    /** Copie f dans Téléchargements sans remplacer un fichier. record : false en navigation privée. */
    fun add(f: File, name: String, record: Boolean): SavedFile {
        val mime = mime(name)
        val uri = if (Build.VERSION.SDK_INT >= 29) {
            val cr = context.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw IOException(t("Le dossier Téléchargements est inaccessible."))
            try {
                cr.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
                cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                cr.delete(u, null, null)
                throw IOException(t("Écriture impossible : la mémoire du téléphone est peut-être pleine."))
            }
            u
        } else {
            // Android 8 et 9 : dossier de l'application, comme les autres téléchargements.
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: throw IOException(t("Mémoire du téléphone inaccessible."))
            var to = File(dir, name)
            var n = 2
            while (to.exists()) to = File(dir, name.substringBeforeLast('.') + " (${n++})." + name.substringAfterLast('.'))
            f.copyTo(to)
            FileProvider.getUriForFile(context, context.packageName + ".updates", to)
        }
        val s = SavedFile(name, uri.toString(), mime, System.currentTimeMillis())
        if (record) record(s)
        return s
    }

    @Synchronized
    fun record(s: SavedFile) = write((listOf(s) + read()).take(50))

    private fun read(): List<SavedFile> = try {
        val a = JSONArray(log.readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { SavedFile(it.getString("name"), it.getString("uri"), it.optString("mime"), it.optLong("time")) }
    } catch (_: Exception) { emptyList() }

    private fun write(l: List<SavedFile>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("name", it.name).put("uri", it.uri).put("mime", it.mime).put("time", it.time)) }
        try {
            val tmp = File(log.parentFile, log.name + ".tmp")
            tmp.writeText(a.toString())
            tmp.renameTo(log)
        } catch (_: IOException) {
        }
    }

    /** Fichiers enregistrés ici et téléchargés sur les sites, encore présents, du plus récent au plus ancien. */
    fun recent(max: Int): List<SavedFile> {
        val out = ArrayList(read())
        try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.query(DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_SUCCESSFUL))?.use { c ->
                while (c.moveToNext()) {
                    val uri = dm.getUriForDownloadedFile(c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))) ?: continue
                    out += SavedFile(
                        c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "Fichier", uri.toString(),
                        c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)) ?: "*/*", c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)),
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out.sortedByDescending { it.time }.asSequence().filter { present(it) }.take(max).toList()
    }

    private fun present(s: SavedFile) = try { context.contentResolver.openFileDescriptor(Uri.parse(s.uri), "r")?.use { true } ?: false } catch (_: Exception) { false }

    companion object {
        fun mime(name: String): String = when (val e = name.substringAfterLast('.', "").lowercase()) {
            "mp4" -> "video/mp4"
            "m4a" -> "audio/mp4"
            "mhtml" -> "multipart/related"
            "txt" -> "text/plain"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(e) ?: "application/octet-stream"
        }
    }
}
