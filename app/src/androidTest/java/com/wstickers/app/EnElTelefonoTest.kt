package com.wstickers.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Lo que solo se puede probar con los códecs de un Android de verdad. */
@RunWith(AndroidJUnit4::class)
class EnElTelefonoTest {
    private val i = InstrumentationRegistry.getInstrumentation()
    private val c = i.targetContext
    private val salida = File(c.getExternalFilesDir(null), "prueba").apply { mkdirs() }

    private fun archivo(n: String) = Uri.fromFile(File(c.cacheDir, n).also { f -> i.context.assets.open(n).use { e -> f.outputStream().use { e.copyTo(it) } } })

    private fun Bitmap.cerca(x: Float, y: Float, color: Int, que: String) {
        val p = getPixel((x * width).toInt(), (y * height).toInt())
        val d = listOf(Color.red(p) - Color.red(color), Color.green(p) - Color.green(color), Color.blue(p) - Color.blue(color)).maxOf { kotlin.math.abs(it) }
        assertTrue("$que: ${Integer.toHexString(p)} en vez de ${Integer.toHexString(color)}", d < 70)
    }

    @Test fun cuadrosDerechos() {
        val u = archivo("esquinas.mp4")
        val d = datosDeVideo(c, u)
        assertEquals("640x360 true", "${d.ancho}x${d.alto} ${d.conSonido}")
        assertTrue("dura ${d.ms}", d.ms in 7900..8200)
        var n = 0
        val xs = ArrayList<Int>()
        leerCuadros(c, u, listOf(5000L, 5500, 6000, 7900, 9000), 320, 180) { k, b ->
            n++
            b.cerca(.1f, .1f, Color.RED, "arriba izquierda"); b.cerca(.9f, .1f, Color.GREEN, "arriba derecha")
            b.cerca(.1f, .9f, Color.BLUE, "abajo izquierda"); b.cerca(.9f, .9f, Color.WHITE, "abajo derecha")
            xs += (0 until 320).first { x -> b.getPixel(x, 90).let { Color.red(it) > 150 && Color.green(it) > 150 } }
            if (k == 0) b.compress(Bitmap.CompressFormat.PNG, 100, File(salida, "cuadro.png").outputStream())
            true
        }
        assertEquals(5, n)
        // El cuadrado parte en 200 y avanza 20 por segundo; aquí va a la mitad del tamaño.
        assertEquals(150f, xs[0].toFloat(), 3f); assertEquals(160f, xs[2].toFloat(), 3f)
    }

    /** Como los entrega YouTube: imagen y sonido en archivos aparte, los dos partidos en fragmentos (DASH). */
    @Test fun videoYSonidoSeparados() {
        val u = archivo("yt-video.mp4"); val s = archivo("yt-sonido.m4a")
        val d = datosDeVideo(c, u)
        assertEquals("640x360 false", "${d.ancho}x${d.alto} ${d.conSonido}")
        assertTrue("dura ${d.ms}", d.ms in 7900..8200)
        val xs = ArrayList<Int>()
        leerCuadros(c, u, listOf(5000L, 6000), 320, 180) { _, b -> xs += (0 until 320).first { x -> b.getPixel(x, 90).let { Color.red(it) > 150 && Color.green(it) > 150 } }; true }
        assertEquals(150f, xs[0].toFloat(), 3f); assertEquals(160f, xs[1].toFloat(), 3f)
        assertEquals(3000f, preparar(c, PlanDeSonido(s, 4000, 7000)).size / 48f, 40f)
        // El corte tiene que caer en el mismo lugar que con el archivo entero.
        val uno = preparar(c, PlanDeSonido(s, 4000, 7000)); val otro = preparar(c, PlanDeSonido(archivo("esquinas.mp4"), 4000, 7000))
        fun fuerza(x: ShortArray) = kotlin.math.sqrt(x.sumOf { it.toDouble() * it } / x.size)
        assertEquals(1.0, fuerza(uno) / fuerza(otro), .15)
    }

    @Test fun cuadrosGirados() {
        val u = archivo("girado.mp4")
        val d = datosDeVideo(c, u)
        assertEquals("360x640", "${d.ancho}x${d.alto}")
        leerCuadros(c, u, listOf(0L), 180, 320) { _, b ->
            b.compress(Bitmap.CompressFormat.PNG, 100, File(salida, "girado.png").outputStream())
            File(salida, "girado.txt").writeText(listOf(.1f to .1f, .9f to .1f, .1f to .9f, .9f to .9f).joinToString { (x, y) -> Integer.toHexString(b.getPixel((x * 180).toInt(), (y * 320).toInt())) })
            true
        }
    }

    @Test fun sonidoListoParaWhatsApp() {
        val u = archivo("esquinas.mp4")
        for ((nombre, plan) in mapOf(
            "normal" to PlanDeSonido(u, 1000, 4000), "largo" to PlanDeSonido(archivo("dificil.mp4"), 0, 10_000),
            "efectos" to PlanDeSonido(u, 0, 8000, 150, true, Efectos(5, 80, true, 2)),
            "app" to PlanDeSonido(Uri.parse("file:///android_asset/sonidos/gong.ogg"), 0, 5000),
        )) {
            val x = preparar(c, plan)
            val f = guardarSonido(x, salida, nombre)
            assertTrue("$nombre dura ${x.size / 48}", x.size / 48 in 100..10_000)
            if (f.extension == "opus") { val d = OggOpus.read(f.readBytes())!!; assertEquals(x.size / 48f, d.durationMs.toFloat(), 2f); assertTrue(d.durationMs <= 9_900); assertEquals(1, d.channels) }
            assertTrue(f.length() < 256 * 1024)
        }
        // El camino de los teléfonos sin Opus.
        assertTrue(preparar(c, PlanDeSonido(u, 1000, 4000)).maxOf { kotlin.math.abs(it.toInt()) } in 3000..32767)
    }

    private fun foto() = Webp.fija(Compositor(c, Encuadre(), listOf(Frase("FOTO")), false).componer(BitmapFactory.decodeFile(File(salida, "cuadro.png").path), 320, 180))

    /** Todo el camino de la app, como lo hace la pantalla: del video al paquete que lee WhatsApp. */
    @Test fun delVideoAlPaquete() {
        val fallos = ArrayList<String>()
        lateinit var x: Creacion
        fun enPrincipal(que: () -> Unit) = i.runOnMainSync(que)
        fun esperar(que: String, seg: Int = 400, si: () -> Boolean) {
            val t = System.currentTimeMillis()
            while (true) {
                var ya = false
                enPrincipal { ya = si() }
                if (ya) break
                assertTrue("$que: $fallos", fallos.isEmpty() && System.currentTimeMillis() - t < seg * 1000)
                Thread.sleep(100)
            }
            File(salida, "tiempos.txt").appendText("$que ${System.currentTimeMillis() - t} ms\n")
        }
        var abierto = false
        enPrincipal { x = Creacion(c, CoroutineScope(SupervisorJob() + Dispatchers.Main), { fallos += it }) { true }; x.abrirVideo(archivo("dificil.mp4")) { abierto = true } }
        esperar("abrir") { abierto && x.espera == null }
        enPrincipal { x.trozo.largo(3000); x.trozo.moverFin(800); x.seguir() }
        esperar("muestra") { x.muestra != null && x.espera == null }
        enPrincipal { x.frase = Frase("¡TEMAZO BUENO!"); x.irA(Paso.REVISAR) }
        esperar("armar") { x.listo != null && x.espera == null }
        val w = x.listo!!.readBytes()
        File(salida, "video.webp").writeBytes(w)
        val d = Webp.datos(w)!!
        assertEquals("512x512", "${d.ancho}x${d.alto}")
        assertTrue("${d.cuadros} cuadros, ${d.ms} ms, ${w.size}", d.cuadros >= 8 && d.ms in 700..800 && w.size in 50_000..MAXIMO_ANIMADO)
        assertTrue(ImageDecoder.decodeDrawable(ImageDecoder.createSource(x.listo!!)) is AnimatedImageDrawable)
        File(salida, "tiempos.txt").appendText("parejo ${d.cuadros} cuadros ${w.size} bytes\n")
        val m = MisPaquetes(c)
        for (b in listOf(foto(), Webp.variar(foto(), 1))) assertNotNull(BitmapFactory.decodeByteArray(b, 0, b.size))
        assertFalse(foto().contentEquals(Webp.variar(foto(), 1)))
        val id = m.crear("Prueba", "Yo", true)
        assertTrue(m.agregar(id, w, x.sonidoListo, "Uno", listOf("😂")))
        val foto = foto()
        File(salida, "foto.webp").writeBytes(foto)
        assertTrue("${foto.size}", foto.size <= MAXIMO_FIJO && Webp.datos(foto)!!.ms == 0)
        assertTrue(m.agregar(id, Webp.quietaPeroAnimada(foto), null, "Dos", listOf("🙂")))
        val p = m.buscar(id)!!.completo()
        assertEquals(3, p.stickers.size)
        val bytes = p.stickers.map { s -> p.abrir(c, s.archivo)!!.use { a -> a.createInputStream().use { it.readBytes() } } }
        assertEquals(3, bytes.map { it.contentHashCode() }.toSet().size)
        assertTrue(bytes.all { Webp.datos(it)!!.ms > 0 && it.size <= MAXIMO_ANIMADO })
        File(salida, "dos-cuadros.webp").writeBytes(bytes[1])
        // Ida y vuelta en un archivo.
        val f = File(salida, "p.wstickers")
        m.exportar(m.buscar(id)!!, f.outputStream())
        val otro = m.buscar(f.inputStream().use(m::importar))!!
        assertEquals(listOf("Uno", "Dos"), otro.stickers.map { it.nombre })
        assertNotNull(otro.stickers[0].sonido)
        val b = BitmapFactory.decodeFile(otro.rutaIcono)
        assertEquals(96, b.width)
        m.borrar(otro); m.borrar(m.buscar(id)!!)
        enPrincipal { x.cerrar() }
        assertTrue(fallos.toString(), fallos.isEmpty())
    }
}
