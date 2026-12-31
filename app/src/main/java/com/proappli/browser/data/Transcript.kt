package com.proappli.browser.data

import java.time.LocalDate

/** Une phrase et son moment dans le fichier, en secondes. */
data class SpeechLine(val at: Double, val text: String)

/** Texte d'une transcription : même présentation que core/videotext.py (bureau). */
object Transcript {
    private val MEDIA = setOf("mp3", "ogg", "oga", "opus", "flac", "wav", "m4a", "aac", "mp4", "m4v", "mkv", "webm", "mov", "3gp")

    fun isMedia(name: String) = name.substringAfterLast('.', "").lowercase() in MEDIA

    fun isTranscript(name: String) = Regex(" - transcription( \\(\\d+\\))?\\.md$").containsMatchIn(name)

    fun clock(t: Double): String {
        val s = t.toInt().coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Paragraphes d'environ une minute, chacun précédé de son moment. */
    fun markdown(rows: List<SpeechLine>): String {
        val out = ArrayList<String>()
        val cur = ArrayList<String>()
        var start = 0.0
        for (r in rows) {
            if (cur.isNotEmpty() && (r.at - start > 75 || r.at - start > 40 && cur.last().last() in ".!?…")) {
                out.add("**${clock(start)}** " + cur.joinToString(" "))
                cur.clear()
            }
            if (cur.isEmpty()) start = r.at
            cur.add(r.text)
        }
        if (cur.isNotEmpty()) out.add("**${clock(start)}** " + cur.joinToString(" "))
        return out.joinToString("\n\n")
    }

    /** Pour lire à l'écran : sans l'en-tête ni les signes de mise en forme. */
    fun readable(text: String) = text.replace(Regex("^---\\n.*?\\n---\\n+", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("^# .*\\n+"), "").replace(Regex("(?m)^\\*\\*([\\d:]+)\\*\\* "), "$1\n")

    fun document(title: String, source: String, rows: List<SpeechLine>, day: LocalDate = LocalDate.now()): String {
        fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace(Regex("[\\r\\n]+"), " ") + "\""
        return "---\ntitle: ${q(title)}\nsource: ${q(source)}\ndate: $day\ntranscription: \"faite sur ce téléphone\"\n---\n\n# $title\n\n${markdown(rows)}\n"
    }
}
