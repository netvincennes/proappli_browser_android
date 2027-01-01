package com.proappli.browser.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/**
 * Langues de l'application. Le texte français, dans le code, sert de clé ; chaque autre langue est un fichier assets/lang/<code>.json.
 * Ajouter une langue : ajouter son fichier, rien d'autre. Phrase absente : anglais, puis français.
 */
object I18n {
    const val AUTO = "auto"
    private const val SOURCE = "fr"

    /** code -> phrases. « _name » : nom de la langue, écrit dans cette langue. */
    private var catalogs by mutableStateOf<Map<String, Map<String, String>>>(emptyMap())
    /** « auto » suit la langue du téléphone. */
    var choice by mutableStateOf(AUTO)

    fun load(context: Context) {
        val a = context.assets
        catalogs = (a.list("lang") ?: emptyArray()).filter { it.endsWith(".json") }.associate { f ->
            f.removeSuffix(".json") to parse(a.open("lang/$f").use { it.readBytes().toString(Charsets.UTF_8) })
        }
    }

    fun parse(json: String): Map<String, String> = JSONObject(json).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }

    /** Pour les tests. */
    fun use(all: Map<String, Map<String, String>>) { catalogs = all }

    /** (code, nom) des langues disponibles. */
    fun languages(): List<Pair<String, String>> = listOf(SOURCE to "Français") + catalogs.map { (c, m) -> c to (m["_name"] ?: c) }.sortedBy { it.second }

    /** Langue affichée : le choix, sinon celle du téléphone si elle existe, sinon l'anglais. */
    val current: String
        get() {
            val want = if (choice == AUTO) Locale.getDefault().language else choice
            return if (want == SOURCE || want in catalogs) want else if ("en" in catalogs) "en" else SOURCE
        }

    val locale: Locale get() = Locale.forLanguageTag(current)

    fun text(fr: String): String {
        val c = current
        if (c == SOURCE) return fr
        return catalogs[c]?.get(fr)?.ifEmpty { null } ?: catalogs["en"]?.get(fr) ?: fr
    }
}

private val HOLE = Regex("\\{(\\d)\\}")

/**
 * Phrase dans la langue choisie ; {0}, {1}… sont remplacés par args. Toujours une phrase écrite en toutes lettres, sans « $ » :
 * I18nTest vérifie qu'elle est dans chaque fichier de langue. À appeler au moment d'afficher, jamais dans une constante.
 */
fun t(fr: String, vararg args: Any?): String {
    val s = I18n.text(fr)
    return if (args.isEmpty()) s else HOLE.replace(s) { m -> args.getOrNull(m.groupValues[1].toInt())?.toString() ?: m.value }
}
