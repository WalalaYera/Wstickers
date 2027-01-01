package com.wstickers.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Cambios al sonido que se aplican al sonar. Ninguno toca el archivo original. */
data class Efectos(
    /** Semitonos, de -12 (más grave) a 12 (más agudo). No cambia la duración. */
    val tono: Int = 0,
    /** Porcentaje, de 50 a 200. No cambia el tono. */
    val velocidad: Int = 100,
    val reves: Boolean = false,
    /** 0 sin eco, 1 poco, 2 mucho. */
    val eco: Int = 0,
) {
    val hay get() = this != Efectos()

    /** Lo que sigue sonando el eco después del final. */
    val colaMs get() = longArrayOf(0, 900, 1800)[eco]

    fun duracion(ms: Long) = ms * 100 / velocidad + colaMs

}

fun aplicar(datos: ShortArray, f: FormatoPcm, e: Efectos): ShortArray {
    val c = f.canales
    val cuadros = datos.size / c
    var x = datos
    if (e.reves) x = ShortArray(cuadros * c) { datos[(cuadros - 1 - it / c) * c + it % c] }
    val paso = 2.0.pow(e.tono / 12.0)
    val fin = (cuadros * 100.0 / e.velocidad).roundToInt().coerceAtLeast(1)
    // Primero se estira sin tocar el tono; al recorrerlo más rápido o más lento cambia el tono y queda del largo pedido.
    val estirado = (fin * paso).roundToInt().coerceAtLeast(1)
    if (abs(estirado - cuadros) > 1) x = estirar(x, c, f.frecuencia, estirado)
    if (e.tono != 0) x = recorrer(x, c, paso, fin)
    if (e.eco > 0) x = eco(x, f, e)
    return x
}

/**
 * Cambia el largo sin cambiar el tono (WSOLA): copia ventanas traslapadas, eligiendo cada una
 * donde la onda mejor calza con la anterior.
 */
private fun estirar(x: ShortArray, c: Int, frecuencia: Int, fin: Int): ShortArray {
    val n = x.size / c
    val mono = FloatArray(n) { i -> var s = 0f; for (k in 0 until c) s += x[i * c + k]; s / c }
    val salto = maxOf(64, minOf(frecuencia / 43, n / 4))
    val busca = salto / 2
    val ventana = FloatArray(salto * 2) { (.5 - .5 * cos(PI * it / salto)).toFloat() }
    val y = FloatArray(fin * c)
    var natural = 0
    var o = -salto
    while (o < fin) {
        val ideal = ((o + salto).toLong() * n / fin).toInt() - salto
        var mejor = ideal
        if (o >= 0) {
            var maximo = -Float.MAX_VALUE
            var d = -busca
            while (d <= busca) {
                val p = ideal + d
                var suma = 0f
                var energia = 1f
                var i = 0
                while (i < salto) {
                    val a = p + i
                    val b = natural + i
                    if (a in 0 until n && b in 0 until n) { suma += mono[a] * mono[b]; energia += mono[a] * mono[a] }
                    i += 4
                }
                val parecido = suma / kotlin.math.sqrt(energia)
                if (parecido > maximo) { maximo = parecido; mejor = p }
                d += 2
            }
        }
        for (i in ventana.indices) {
            val a = mejor + i
            val b = o + i
            if (a in 0 until n && b in 0 until fin) for (k in 0 until c) y[b * c + k] += x[a * c + k] * ventana[i]
        }
        natural = mejor + salto
        o += salto
    }
    return ShortArray(y.size) { corto(y[it]) }
}

/** Recorre [x] avanzando [paso] cuadros por cada uno que entrega, con filtro para no meter ruido al subir. */
internal fun recorrer(x: ShortArray, c: Int, paso: Double, fin: Int): ShortArray {
    val n = x.size / c
    val corte = minOf(1.0, 1 / paso)
    val medio = (8 / corte).roundToInt()
    // El filtro se calcula una vez, en 256 posiciones entre dos muestras.
    val tabla = Array(257) { t ->
        val h = FloatArray(medio * 2) { j ->
            val d = j - medio + 1 - t / 256.0
            val s = if (abs(d) < 1e-9) corte else sin(PI * d * corte) / (PI * d)
            (s * (.5 + .5 * cos(PI * (d / medio).coerceIn(-1.0, 1.0)))).toFloat()
        }
        val suma = h.sum()
        FloatArray(h.size) { h[it] / suma }
    }
    return ShortArray(fin * c).also { y ->
        for (i in 0 until fin) {
            val p = i * paso
            val base = floor(p).toInt()
            val h = tabla[((p - base) * 256).roundToInt()]
            for (k in 0 until c) {
                var s = 0f
                for (j in h.indices) {
                    val a = base + j - medio + 1
                    if (a in 0 until n) s += h[j] * x[a * c + k]
                }
                y[i * c + k] = corto(s)
            }
        }
    }
}

private fun eco(x: ShortArray, f: FormatoPcm, e: Efectos): ShortArray {
    val c = f.canales
    val espera = f.frecuencia * 22 / 100 * c
    val vuelve = if (e.eco == 1) .4f else .62f
    val cola = (f.frecuencia * e.colaMs / 1000).toInt() * c
    val y = ShortArray(x.size + cola)
    for (i in y.indices) {
        val seco = if (i < x.size) x[i].toFloat() else 0f
        val antes = if (i >= espera) y[i - espera] * vuelve else 0f
        // El último cuarto de la cola se apaga, para que no termine de golpe.
        val apaga = if (i < y.size - cola / 4) 1f else (y.size - i) / (cola / 4f)
        y[i] = corto(seco + antes * apaga)
    }
    return y
}

private fun corto(v: Float) = v.roundToInt().coerceIn(-32768, 32767).toShort()
