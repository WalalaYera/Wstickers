package com.wstickers.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.zip.CRC32

/** El lado de un sticker, fijado por WhatsApp. */
const val LADO = 512
const val MAXIMO_ANIMADO = 500 * 1024
const val MAXIMO_FIJO = 100 * 1024

/** WhatsApp agrega sus propios datos al archivo: se deja un poco de lugar. */
private const val RESERVA = 6 * 1024

/** Cómo repartir el peso de un sticker con movimiento: entre más cuadros o mejor imagen. */
enum class Reparto(val nombre: String, internal val minima: Int) { FLUIDO("Más fluido", 18), PAREJO("Parejo", 42), NITIDO("Más nítido", 68) }

/** Los cuadros de un sticker, ya compuestos, sin comprimir y en disco: en memoria no caben. */
class Rollo(private val carpeta: File, val msPorCuadro: Int) {
    private val huellas = ArrayList<Long>()
    val cuantos get() = huellas.size

    init { carpeta.deleteRecursively(); carpeta.mkdirs() }

    fun agregar(b: Bitmap) {
        val bytes = ByteArray(LADO * LADO * 4)
        b.copyPixelsToBuffer(ByteBuffer.wrap(bytes))
        File(carpeta, "${huellas.size}").writeBytes(bytes)
        huellas += CRC32().apply { update(bytes) }.value
    }

    fun leer(i: Int, en: Bitmap): Bitmap { en.copyPixelsFromBuffer(ByteBuffer.wrap(File(carpeta, "$i").readBytes())); return en }
    fun iguales(a: Int, b: Int) = huellas[a] == huellas[b]
    fun borrar() { carpeta.deleteRecursively() }
}

/** Escribe y revisa los WebP que recibe WhatsApp. */
object Webp {
    private class Cuadro(val x: Int, val y: Int, val ancho: Int, val alto: Int, val datos: ByteArray, var ms: Int)

    /** Lo que dice un WebP de sí mismo. [ms] es 0 si es fijo. */
    class Datos(val ancho: Int, val alto: Int, val cuadros: Int, val ms: Int)

    /** Comprime el rollo al mejor aspecto que quepa en lo que acepta WhatsApp. */
    fun animar(r: Rollo, reparto: Reparto, avance: (Float) -> Unit = {}): ByteArray {
        val limite = MAXIMO_ANIMADO - RESERVA
        val hilos = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val equipo = Executors.newFixedThreadPool(hilos)
        val telas = ThreadLocal.withInitial { Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888) }
        fun <T> todos(que: List<() -> T>): List<T> = try {
            que.map { equipo.submit(Callable { it() }) }.map { it.get() }
        } catch (e: ExecutionException) {
            throw IOException("No se pudo comprimir el sticker", e.cause)
        }
        // Buscar la calidad también tarda: la barra avanza mientras tanto, y nunca vuelve atrás.
        var va = 0f
        fun sube(a: Float) { if (a > va) { va = a; avance(a) } }
        try {
            var salto = 1
            while (true) {
                val cuales = (0 until r.cuantos step salto).toList()
                // No bajar de unos 5 cuadros por segundo ni quedar con menos de 2: ahí ya no parece movimiento.
                val ultimo = r.msPorCuadro * (salto + 1) > 200 || r.cuantos <= (salto + 1) * 2
                val muestra = cuales.filterIndexed { i, _ -> i % maxOf(1, cuales.size / 6) == 0 }
                fun estimado(q: Int): Double { sube(va + maxOf(0f, .5f - va) * .15f); return todos(muestra.map { i -> { comprimir(r.leer(i, telas.get()!!), q).datos.size } }).average() * cuales.size * 1.02 }
                var calidad = 88
                if (estimado(calidad) > limite) {
                    var a = 4; var b = calidad
                    while (b - a > 3) { val m = (a + b) / 2; if (estimado(m) > limite) b = m else a = m }
                    calidad = a
                }
                while (calidad >= reparto.minima || (ultimo && calidad >= 1)) {
                    var listos = 0
                    val cuadros = todos(cuales.map { i -> {
                        comprimir(r.leer(i, telas.get()!!), calidad).also { synchronized(r) { sube(.5f + .5f * ++listos / cuales.size) } }
                    } })
                    // Cada cuadro dura hasta el que sigue; los repetidos se juntan en uno.
                    val salen = ArrayList<Cuadro>()
                    for ((k, c) in cuadros.withIndex()) {
                        c.ms = ((cuales.getOrNull(k + 1) ?: r.cuantos) - cuales[k]) * r.msPorCuadro
                        if (k > 0 && r.iguales(cuales[k], cuales[k - 1])) salen.last().ms += c.ms else salen += c
                    }
                    // Con un solo cuadro dejaría de ser animado, y WhatsApp no lo acepta entre los que se mueven.
                    if (salen.size == 1) { val s = salen[0]; val m = s.ms / 2; s.ms -= m; salen += Cuadro(s.x, s.y, s.ancho, s.alto, s.datos, m) }
                    val listo = armar(salen)
                    if (listo.size <= limite) return listo
                    calidad = minOf(calidad - 1, (calidad * .9f).toInt())
                }
                if (ultimo) throw IOException("Este trozo pesa demasiado para WhatsApp. Prueba con uno más corto")
                salto++
            }
        } finally {
            equipo.shutdownNow()
        }
    }

    /** Una foto, como sticker fijo. */
    fun fija(b: Bitmap, desde: Int = 95): ByteArray {
        var q = desde
        while (true) {
            val x = envolver(soloImagen(aWebp(b, q)), b.width, b.height)
            if (x.size <= MAXIMO_FIJO - RESERVA / 2) return x
            if (q <= 5) throw IOException("La foto pesa demasiado para WhatsApp")
            q = maxOf(5, q - 6)
        }
    }

    /** La misma foto como animación de dos cuadros iguales, para que quepa en un paquete con movimiento. */
    fun quietaPeroAnimada(foto: ByteArray): ByteArray {
        val d = datos(foto) ?: throw IOException("La foto no se pudo leer")
        val dibujo = soloImagen(foto)
        return armar(listOf(Cuadro(0, 0, d.ancho, d.alto, dibujo, 500), Cuadro(0, 0, d.ancho, d.alto, dibujo, 500)))
    }

    /** Un sticker que no se ve. El [n] lo hace distinto de otro: WhatsApp podría juntar dos iguales. */
    fun vacio(n: Int, animado: Boolean): ByteArray {
        if (!animado) return fija(Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888).apply { setPixel(n * 8, 0, 0x01FFFFFF) })
        val nada = soloImagen(aWebp(Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888), 90))
        return armar(List(2) { Cuadro(n * 16, 0, 16, 16, nada, 500) })
    }

    /** Un WebP fijo solo con su dibujo: Android le agrega un perfil de color, y WhatsApp es delicado con lo que no espera. */
    private fun envolver(dibujo: ByteArray, ancho: Int, alto: Int): ByteArray {
        val s = ByteArrayOutputStream()
        fun n(v: Int, k: Int) { for (i in 0 until k) s.write(v shr (8 * i)) }
        val simple = String(dibujo, 0, 4, Charsets.US_ASCII) != "ALPH"
        s.write("RIFF".toByteArray()); n(4 + (if (simple) 0 else 18) + dibujo.size, 4); s.write("WEBP".toByteArray())
        if (!simple) { s.write("VP8X".toByteArray()); n(10, 4); n(0x10, 4); n(ancho - 1, 3); n(alto - 1, 3) }
        s.write(dibujo)
        return s.toByteArray()
    }

    private fun aWebp(b: Bitmap, calidad: Int): ByteArray {
        val s = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        val como = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        if (!b.compress(como, calidad, s)) throw IOException("El teléfono no pudo comprimir la imagen")
        return s.toByteArray()
    }

    /** Solo se guarda la parte del cuadro que tiene algo dibujado. */
    private fun comprimir(b: Bitmap, calidad: Int): Cuadro {
        val p = IntArray(LADO * LADO)
        b.getPixels(p, 0, LADO, 0, 0, LADO, LADO)
        var izq = LADO; var der = -1; var arr = LADO; var aba = -1
        for (y in 0 until LADO) for (x in 0 until LADO) if (p[y * LADO + x] ushr 24 != 0) {
            if (x < izq) izq = x
            if (x > der) der = x
            if (y < arr) arr = y
            aba = y
        }
        if (der < 0) { izq = 0; der = 1; arr = 0; aba = 1 }
        izq = izq and 1.inv(); arr = arr and 1.inv() // la posición se guarda a la mitad: tiene que ser par
        val ancho = der - izq + 1
        val alto = aba - arr + 1
        return Cuadro(izq, arr, ancho, alto, soloImagen(aWebp(Bitmap.createBitmap(b, izq, arr, ancho, alto), calidad)), 0)
    }

    private inline fun bloques(b: ByteArray, desde: Int = 12, hasta: Int = b.size, que: (String, Int, Int) -> Unit) {
        var i = desde
        while (i + 8 <= hasta) {
            val largo = b.n(i + 4, 4)
            if (largo < 0 || largo > hasta - i - 8) throw IOException("El sticker está dañado")
            que(String(b, i, 4, Charsets.US_ASCII), i + 8, largo)
            i += 8 + largo + (largo and 1)
        }
    }

    /** Los bloques con el dibujo, que son los que van dentro de cada cuadro. */
    private fun soloImagen(webp: ByteArray): ByteArray {
        val s = ByteArrayOutputStream(webp.size)
        bloques(webp) { nombre, i, largo ->
            if (nombre == "ALPH" || nombre == "VP8 " || nombre == "VP8L") { s.write(webp, i - 8, 8 + largo); if (largo and 1 == 1) s.write(0) }
        }
        return s.toByteArray()
    }

    private fun armar(cuadros: List<Cuadro>): ByteArray {
        val s = ByteArrayOutputStream()
        fun n(v: Int, k: Int) { for (i in 0 until k) s.write(v shr (8 * i)) }
        fun t(x: String) = s.write(x.toByteArray(Charsets.US_ASCII))
        t("RIFF"); n(4 + 18 + 14 + cuadros.sumOf { 24 + it.datos.size }, 4); t("WEBP")
        t("VP8X"); n(10, 4); n(0x12, 4); n(LADO - 1, 3); n(LADO - 1, 3) // con transparencia y movimiento
        t("ANIM"); n(6, 4); n(0, 4); n(0, 2) // fondo transparente, sin fin
        for (c in cuadros) {
            t("ANMF"); n(16 + c.datos.size, 4)
            n(c.x / 2, 3); n(c.y / 2, 3); n(c.ancho - 1, 3); n(c.alto - 1, 3); n(c.ms, 3)
            s.write(3) // reemplaza al anterior, y se borra antes del que sigue
            s.write(c.datos)
        }
        return s.toByteArray()
    }

    /** Null si no es un WebP, está dañado o trae bloques que no son de imagen: con uno ajeno, WhatsApp lo agrega pero no lo dibuja. */
    fun datos(b: ByteArray): Datos? = try {
        if (b.size < 30 || String(b, 0, 4) != "RIFF" || String(b, 8, 4) != "WEBP" || b.n(4, 4) != b.size - 8) null
        else {
            var ancho = 0; var alto = 0; var cuadros = 0; var ms = 0; var ajeno = false
            bloques(b) { nombre, i, largo ->
                when (nombre) {
                    "VP8X" -> { ancho = b.n(i + 4, 3) + 1; alto = b.n(i + 7, 3) + 1 }
                    "VP8 " -> if (ancho == 0) { ancho = b.n(i + 6, 2) and 0x3FFF; alto = b.n(i + 8, 2) and 0x3FFF }
                    "VP8L" -> if (ancho == 0) { val v = b.n(i + 1, 4); ancho = (v and 0x3FFF) + 1; alto = ((v shr 14) and 0x3FFF) + 1 }
                    "ANMF" -> { cuadros++; if (largo < 16) ajeno = true else ms += b.n(i + 12, 3) }
                    "ANIM", "ALPH" -> {}
                    else -> ajeno = true
                }
            }
            if (ajeno) null else Datos(ancho, alto, maxOf(1, cuadros), if (cuadros > 0) ms else 0)
        }
    } catch (_: IOException) { null } catch (_: IndexOutOfBoundsException) { null }

    private fun ByteArray.n(i: Int, k: Int) = (0 until k).fold(0) { t, j -> t or ((this[i + j].toInt() and 0xFF) shl (8 * j)) }
}
