package com.proappli.browser.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.LruCache
import androidx.core.graphics.PathParser
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Avatars « Office Portraits » (David J. Chemla, CC0), déduits du npub, sans réseau.
 * Le même npub donne le même visage que sur ordinateur (core/avatars.py) et que dans les jeux (pbgames.js).
 * Calcul de DiceBear 11 (MIT, © Florian Körner), réduit à ce que ce style emploie ;
 * AvatarsTest le compare aux dessins de DiceBear.
 */
object Avatars {
    private const val SIDE = 192
    private val cache = LruCache<String, Bitmap>(60)

    @Volatile private var style: AvatarStyle? = null

    fun cached(seed: String): Bitmap? = cache.get(seed)

    /** À appeler hors du fil d'affichage. */
    fun bitmap(context: Context, seed: String): Bitmap {
        cache.get(seed)?.let { return it }
        val s = style ?: synchronized(this) {
            style ?: AvatarStyle(
                JSONObject(context.assets.open("avatars/office-portraits.json").bufferedReader().use { it.readText() }),
            ).also { style = it }
        }
        return draw(Portrait(s, seed)).also { cache.put(seed, it) }
    }

    private fun draw(p: Portrait): Bitmap {
        val bmp = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.parseColor(p.color("background")))
        canvas.scale(SIDE / 200f, SIDE / 200f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (a in p.shapes()) {
            val path = PathParser.createPathFromPathData(a["d"] ?: continue) ?: continue
            val opacity = a["opacity"]?.toFloatOrNull() ?: 1f
            val fill = a["fill"]?.takeIf { it != "none" }
            val stroke = a["stroke"]?.takeIf { it != "none" }
            // L'opacité vaut pour le tracé entier : un calque évite de voir le fond à travers le contour.
            val layer = opacity < 1f && fill != null && stroke != null
            if (layer) canvas.saveLayerAlpha(0f, 0f, 200f, 200f, (opacity * 255).roundToInt())
            val own = if (layer) 1f else opacity
            if (fill != null) {
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor(fill)
                paint.alpha = (own * 255).roundToInt()
                canvas.drawPath(path, paint)
            }
            if (stroke != null) {
                paint.style = Paint.Style.STROKE
                paint.color = Color.parseColor(stroke)
                paint.alpha = (own * (a["stroke-opacity"]?.toFloatOrNull() ?: 1f) * 255).roundToInt()
                paint.strokeWidth = a["stroke-width"]?.toFloatOrNull() ?: 1f
                paint.strokeCap = if (a["stroke-linecap"] == "round") Paint.Cap.ROUND else Paint.Cap.BUTT
                paint.strokeJoin = if (a["stroke-linejoin"] == "round") Paint.Join.ROUND else Paint.Join.MITER
                canvas.drawPath(path, paint)
            }
            if (layer) canvas.restore()
        }
        return bmp
    }
}

class AvatarStyle(json: JSONObject) {
    val canvas: JSONArray = json.getJSONObject("canvas").getJSONArray("elements")
    val components: JSONObject = json.getJSONObject("components")
    val colors: JSONObject = json.getJSONObject("colors")

    /** Composant masqué -> composants qui le masquent, avec les variantes concernées. */
    val hiders: Map<String, Map<String, Set<String>>> = buildMap<String, MutableMap<String, MutableSet<String>>> {
        for (name in components.keys()) {
            val variants = components.getJSONObject(name).getJSONObject("variants")
            for (v in variants.keys()) {
                val hides = variants.getJSONObject(v).optJSONArray("hides") ?: continue
                for (i in 0 until hides.length()) {
                    getOrPut(hides.getString(i)) { mutableMapOf() }.getOrPut(name) { mutableSetOf() }.add(v)
                }
            }
        }
    }
}

/** Choix des éléments et des couleurs pour une graine. */
class Portrait(private val style: AvatarStyle, private val seed: String) {
    private val variants = HashMap<String, String?>()
    private val colors = HashMap<String, String>()
    private val hiding = ArrayList<String>()

    /** Suite Mulberry32, amorcée par le FNV-1a de « graine:clé ». */
    private inner class Rand(key: String) {
        private var state = "$seed:$key".fold(0x811c9dc5.toInt()) { h, c -> (h xor c.code) * 0x01000193 }

        fun next(): Double {
            state += 0x6d2b79f5
            val z = state
            var t = (z xor (z ushr 15)) * (z or 1)
            t = t xor (t + (t xor (t ushr 7)) * (t or 61))
            return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
        }
    }

    private fun hidden(name: String): Boolean {
        if (name in hiding) return false
        hiding.add(name)
        try {
            return style.hiders[name].orEmpty().any { (component, names) -> variant(component) in names }
        } finally {
            hiding.removeAt(hiding.lastIndex)
        }
    }

    private fun variant(name: String): String? {
        if (name !in variants) variants[name] = pickVariant(name)
        return variants[name]
    }

    private fun pickVariant(name: String): String? {
        val component = style.components.getJSONObject(name)
        if (hidden(name) || Rand("${name}Probability").next() * 100 >= component.optDouble("probability", 100.0)) return null
        val all = component.getJSONObject("variants")
        val names = all.keys().asSequence().toList().sorted()
        if (names.size == 1) return names[0]
        val weights = names.map { all.getJSONObject(it).optDouble("weight", 1.0) }
        val limit = Rand("${name}Variant").next() * weights.sum()
        var sum = 0.0
        names.forEachIndexed { i, n ->
            sum += weights[i]
            if (limit < sum) return n
        }
        return names.last()
    }

    fun color(name: String): String = colors[name] ?: pickColor(name).also { colors[name] = it }

    private fun pickColor(name: String): String {
        val spec = style.colors.getJSONObject(name)
        var list = spec.getJSONArray("values").strings().map { it.lowercase() }
        val ref = spec.optString("contrastTo").ifEmpty { null }
        if (ref != null) list = list.sortedByDescending { contrast(it, color(ref)) }
        val excluded = spec.optJSONArray("notEqualTo")?.strings().orEmpty().map { color(it) }
        list = list.filter { it !in excluded }.ifEmpty { list }
        if (ref == null && list.size > 1) {
            val mixed = list.distinct().sorted().toMutableList()
            val rand = Rand("${name}Color")
            for (i in mixed.lastIndex downTo 1) {
                val j = (rand.next() * (i + 1)).toInt()
                mixed[i] = mixed[j].also { mixed[j] = mixed[i] }
            }
            list = mixed
        }
        val min = spec.optJSONObject("minContrast") ?: return list[0]
        val rules = min.keys().asSequence().map { color(it) to min.getDouble(it) }.toList()
        return list.firstOrNull { c -> rules.all { (r, ratio) -> contrast(c, r) >= ratio } }
            ?: list.maxByOrNull { c -> rules.minOf { (r, ratio) -> contrast(c, r) / ratio } }!!
    }

    /** Attributs de chaque tracé, dans l'ordre du dessin, couleurs résolues. */
    fun shapes(): List<Map<String, String>> = ArrayList<Map<String, String>>().also { add(style.canvas, it) }

    private fun add(elements: JSONArray, out: MutableList<Map<String, String>>) {
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            if (e.getString("type") == "component") {
                val name = e.getString("name")
                val chosen = variant(name) ?: continue
                add(style.components.getJSONObject(name).getJSONObject("variants").getJSONObject(chosen).getJSONArray("elements"), out)
            } else {
                val a = e.getJSONObject("attributes")
                out.add(a.keys().asSequence().associateWith { k ->
                    when (val v = a.get(k)) {
                        is JSONObject -> color(v.getString("name"))
                        else -> v.toString()
                    }
                })
            }
        }
    }

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun contrast(a: String, b: String): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    private fun luminance(c: String): Double {
        fun lin(i: Int): Double {
            val v = c.substring(i, i + 2).toInt(16) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(1) + 0.7152 * lin(3) + 0.0722 * lin(5)
    }
}
