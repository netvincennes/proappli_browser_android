package com.proappli.browser.data

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Ramène un son mono à 16 000 mesures par seconde, au fur et à mesure (filtre passe-bas, pour ne pas ajouter de parasites). */
class Resampler(from: Int, to: Int = 16000) {
    private val same = from == to
    private val g = gcd(from, to)
    private val up = to / g
    private val down = from / g
    private val half: Int
    private val table: Array<FloatArray>
    private var buf = FloatArray(0)
    private var phase = 0L          // position de la prochaine sortie, en 1/up d'entrée, depuis buf[half]

    init {
        require(from in 4000..384000)
        val cut = min(1.0, to.toDouble() / from) * .94
        half = ceil(10 / cut).toInt()
        table = if (same) emptyArray() else Array(up) { p ->
            val f = p.toDouble() / up
            val row = DoubleArray(2 * half) { i ->
                val x = i - half + 1 - f
                val s = if (x == 0.0) cut else sin(PI * x * cut) / (PI * x)
                s * (.5 + .5 * cos(PI * (x / (half + 1))))
            }
            val sum = row.sum()
            FloatArray(row.size) { (row[it] / sum).toFloat() }
        }
        buf = FloatArray(half)      // silence avant le début : le premier son n'est pas décalé
    }

    fun push(x: FloatArray): FloatArray {
        if (same) return x
        buf += x
        val last = buf.size - half - 1          // dernière entrée qui a toutes ses voisines
        val n = ((last - half + 1).toLong() * up - phase).let { if (it <= 0) 0 else ((it + down - 1) / down).toInt() }
        val out = FloatArray(n)
        for (k in 0 until n) {
            val i = (phase / up).toInt() + 1
            val row = table[(phase % up).toInt()]
            var s = 0f
            for (j in row.indices) s += row[j] * buf[i + j]
            out[k] = s
            phase += down
        }
        val used = min((phase / up).toInt(), buf.size - 2 * half).coerceAtLeast(0)
        buf = buf.copyOfRange(used, buf.size)
        phase -= used.toLong() * up
        return out
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
