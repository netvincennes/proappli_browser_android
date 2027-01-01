package com.proappli.browser.data

import android.webkit.MimeTypeMap

/** Son ou vidéo du dossier de l'utilisateur. folder : sous-dossier, vide à la racine. */
class MediaFile(val path: String, val title: String, val folder: String, val size: Long)

/** Mêmes types et même ordre que core/media_server.py (bureau). */
object MediaLibrary {
    val AUDIO = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac")
    val VIDEO = setOf("mp4", "m4v", "webm", "ogv", "mkv", "mov", "avi")
    val IMAGE = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "avif", "heic", "svg", "tif", "tiff")
    private val DOCUMENTS = setOf("pdf", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "md", "txt")
    const val MAX = 1000

    fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

    /** Dossier où ranger ce fichier ; vide : aucun ne convient. */
    fun folderFor(name: String): String = when (ext(name)) {
        in AUDIO -> "music"
        in VIDEO -> "videos"
        in IMAGE -> "images"
        "epub" -> "books"
        "mhtml" -> "webpages"
        in DOCUMENTS -> "documents"
        else -> ""
    }

    fun mime(name: String): String = when (val e = ext(name)) {
        "mhtml" -> "multipart/related"
        "md" -> "text/plain"
        "m4a" -> "audio/mp4"
        "mkv" -> "video/x-matroska"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(e) ?: "application/octet-stream"
    }

    /** kind : « music » ou « videos ». null : dossier injoignable. */
    fun list(folder: UserFolder, kind: String): List<MediaFile>? {
        val types = if (kind == "music") AUDIO else VIDEO
        return folder.walk(kind)?.filter { ext(it.name) in types }
            ?.map { MediaFile(it.path, it.name.substringBeforeLast('.'), it.path.removePrefix("$kind/").substringBeforeLast('/', ""), it.size) }
            ?.sortedWith { a, b -> natural(a.folder, b.folder).takeIf { it != 0 } ?: natural(a.title, b.title) }?.take(MAX)
    }

    /** « 2 » avant « 10 ». */
    fun natural(a: String, b: String): Int {
        val x = PARTS.findAll(Iptv.plain(a)).map { it.value }.toList()
        val y = PARTS.findAll(Iptv.plain(b)).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val m = x[i].toBigIntegerOrNull()
            val n = y[i].toBigIntegerOrNull()
            val c = if (m != null && n != null) m.compareTo(n) else x[i].compareTo(y[i])
            if (c != 0) return c
        }
        return x.size - y.size
    }

    private val PARTS = Regex("\\d+|\\D+")

    /** Élément à lire ensuite ; -1 : fin de la liste. */
    fun next(size: Int, now: Int, step: Int, shuffle: Boolean, loop: Boolean, random: (Int) -> Int): Int {
        if (size == 0) return -1
        if (shuffle && step > 0 && size > 1) return random(size - 1).let { if (it >= now && now >= 0) it + 1 else it }
        val n = now + step
        return if (n in 0 until size) n else if (loop) (n + size) % size else -1
    }
}
