package com.wstickers.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class CrearTest {
    @get:Rule val regla = createAndroidComposeRule<MainActivity>()
    private val a get() = regla.activity

    private fun esperar(que: () -> Boolean) { for (i in 0..200) { regla.waitForIdle(); if (que()) return; Thread.sleep(40) }; fail("no llegó: ${a.aviso?.texto} ${a.creando?.espera?.que}") }
    private fun foto(n: String) { repeat(15) { Thread.sleep(40); regla.waitForIdle() }; regla.onAllNodes(isRoot()).onLast().captureRoboImage("build/fotos/$n.png") }

    private fun imagen(ancho: Int = 900, alto: Int = 1200): Uri {
        val b = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val pato = a.assets.open("paquetes/el-pato/mq-hola.webp").use { BitmapFactory.decodeStream(it) }
        Canvas(b).apply { drawColor(0xFF6FA8B8.toInt()); drawRect(0f, alto * .8f, ancho.toFloat(), alto.toFloat(), android.graphics.Paint().apply { color = 0xFF7B4A33.toInt() }); drawBitmap(pato, null, android.graphics.RectF(100f, 300f, 800f, 1000f), null) }
        return Uri.fromFile(File(a.cacheDir, "foto.png").apply { outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } })
    }

    private fun llega(u: Uri, tipo: String) = regla.runOnUiThread { a.startActivity(Intent()); org.robolectric.util.ReflectionHelpers.callInstanceMethod<Unit>(a, "onNewIntent", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Intent::class.java, Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, u))) }

    /** Espera a que el editor anote el último cambio. */
    private fun recordado() { repeat(12) { Thread.sleep(40); regla.mainClock.advanceTimeBy(50); org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS); regla.waitForIdle() } }

    /** Un sticker que ya tiene un video abierto, para ver el editor: Robolectric no sabe leer videos. */
    @Test fun `el editor de un video`() {
        val c = Creacion(a, kotlinx.coroutines.MainScope(), {}) { true }
        fun poner(n: String, v: Any) = Creacion::class.java.getDeclaredField(n).apply { isAccessible = true }.set(c, v)
        poner("video", imagen()); poner("trozo", Trozo(24_000, 300)); poner("ancho", 1280); poner("alto", 720)
        regla.runOnUiThread { c.trozo.correr(12_000); org.robolectric.util.ReflectionHelpers.callInstanceMethod<Unit>(a, "setCreando", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Creacion::class.java, c)) }
        regla.onNodeWithText("3 s").performClick(); assertEquals(3_000, c.trozo.ms)
        regla.onNodeWithText("Emojis").performClick(); regla.waitForIdle(); regla.onNodeWithText("Cortar").performClick(); regla.waitForIdle()
        regla.onNodeWithContentDescription("Salir").performClick()
        regla.onNodeWithText("Descartar").performClick(); regla.waitForIdle(); assertNull(a.creando)
    }

    @Test fun `de una foto compartida a un paquete`() {
        regla.runOnUiThread { a.nuevoSticker = true }; foto("nuevo")
        regla.onNodeWithText("Cerrar").performClick()
        llega(imagen(), "image/png")
        esperar { a.creando?.muestra != null }
        val c = a.creando!!
        foto("encuadrar")
        // Sin Google Play no hay recorte automático: se ofrece hacerlo con el dedo.
        regla.onNodeWithText("Sin fondo").performClick()
        esperar { c.paso == Paso.CORREGIR }
        regla.onNodeWithText("Cerrar").performClick()
        regla.onNodeWithContentDescription("Foto para corregir").performTouchInput {
            down(Offset(width * .1f, height * .25f)); moveTo(Offset(width * .9f, height * .25f)); moveTo(Offset(width * .9f, height * .83f)); moveTo(Offset(width * .5f, height * .85f)); moveTo(Offset(width * .1f, height * .83f)); moveTo(Offset(width * .1f, height * .3f)); up()
        }
        esperar { c.hayTrazos && c.recorte!!.getPixel(5, 5) == 0 }
        foto("corregir")
        regla.onNodeWithText("Listo").performClick(); foto("sin-fondo")
        // Lo que se cambia se deshace de a uno, también al pasar de una herramienta a otra.
        recordado(); val e = c.encuadre
        regla.runOnUiThread { c.encuadrar(c.encuadre.copy(zoom = c.encuadre.zoom * 2)) }; recordado()
        regla.onNodeWithText("Sonido").performClick(); assertEquals(Paso.SONIDO, c.paso); foto("sonido-mudo")
        regla.onNodeWithText("Deshacer").performClick(); regla.waitForIdle(); assertEquals(e, c.encuadre); assertTrue(c.silueta)
        regla.onNodeWithText("Con sonido").performClick()
        assertEquals("va directo a elegir un audio", Intent.ACTION_OPEN_DOCUMENT, org.robolectric.Shadows.shadowOf(a).nextStartedActivity.action)
        regla.onNodeWithText("Texto").performClick()
        regla.onNodeWithContentDescription("Texto del sticker").performTextInput("¡BUENOS DÍAS GRUPO!"); foto("texto")
        regla.mainClock.autoAdvance = false
        regla.onNodeWithText("Emojis").performClick(); regla.mainClock.advanceTimeBy(90); org.robolectric.shadows.ShadowLooper.idleMainLooper()
        regla.onAllNodes(isRoot()).onLast().captureRoboImage("build/fotos/mov-7.png")
        regla.mainClock.autoAdvance = true; foto("emojis")
        regla.onNodeWithText("Guardar").performClick()
        esperar { c.listo != null && c.espera == null }
        foto("guardar")
        val d = Webp.datos(c.listo!!.readBytes())!!
        assertEquals("512 512 0", "${d.ancho} ${d.alto} ${d.ms}")
        regla.onNodeWithContentDescription("Volver").performClick(); assertEquals(Paso.EMOJIS, c.paso)
        regla.onNodeWithText("Guardar").performClick(); assertNull("no cambió nada: no se rehace", c.espera)
        regla.onNodeWithContentDescription("Nombre de la colección").performTextInput("Risas")
        regla.onNodeWithText("Crear colección y guardar").performScrollTo().performClick()
        esperar { a.creando == null && a.propios.size == 1 }
        foto("propio")
        val p = Paquetes.ofrecidos(a).first { it.propio }
        assertEquals("va solo, sin copias", 1, p.stickers.size)
        assertTrue(p.animado && p.stickers.all { s -> Webp.datos(s.abrir(a).use { it.createInputStream().readBytes() })!!.ms > 0 })
        // El diálogo con campos de texto nunca queda quieto en Robolectric: se mira en el emulador.
        regla.onNodeWithContentDescription("¡BUENOS DÍAS GRUPO!").performClick(); foto("sticker-propio")
        regla.onNodeWithText("Borrar sticker").performScrollTo().performClick()
        regla.onNodeWithText("Borrar").performScrollTo().performClick()
        esperar { a.propios.single().stickers.isEmpty() }
        assertTrue("vacío no se ofrece a WhatsApp", Paquetes.ofrecidos(a).none { it.propio })
        foto("propio-vacio")
    }

    @Test fun `crea una coleccion vacia desde el inicio`() {
        foto("inicio-pildora")
        regla.onNodeWithText("Nueva colección").performClick(); foto("nueva-coleccion")
        regla.onNodeWithContentDescription("Nombre de la colección").performTextInput("Memes de gatos")
        regla.onNodeWithText("Crear").performClick()
        esperar { a.propios.size == 1 && !a.nuevaColeccion }
        foto("coleccion-vacia")
        val p = a.propios.single()
        assertEquals("Memes de gatos 0", "${p.nombre} ${p.stickers.size}"); assertTrue("acepta fotos y videos", p.animado)
        regla.onNodeWithText("Crear sticker").assertExists()
        assertTrue("vacía no se ofrece a WhatsApp", Paquetes.ofrecidos(a).none { it.propio })
        regla.onNodeWithContentDescription("Volver").performClick(); foto("inicio-con-vacia")
    }

    @Test fun `lo que no se puede abrir se explica`() {
        llega(Uri.fromFile(File(a.cacheDir, "x.png").apply { writeText("nada") }), "image/png")
        esperar { a.aviso != null }
        assertNull(a.creando); assertNull(a.abriendo?.espera)
        assertEquals("No se pudo leer la foto.", a.aviso!!.texto)
    }

    private fun conUno(m: MisPaquetes, animado: Boolean = true): Paquete {
        val id = m.crear("Uno", "Yo", animado)
        val w = a.assets.open("paquetes/prueba-con-sonido/gong.webp").use { it.readBytes() }
        val s = File(a.cacheDir, "gong.opus").apply { writeBytes(a.assets.open("paquetes/prueba-con-sonido/gong.opus").use { it.readBytes() }) }
        assertTrue(m.agregar(id, w, s, "Gong", listOf("😵")))
        return m.buscar(id)!!
    }

    @Test fun `un paquete va y vuelve en un archivo, y los malos se rechazan`() {
        val m = MisPaquetes(a)
        val p = conUno(m)
        val f = java.io.ByteArrayOutputStream().also { m.exportar(p, it) }.toByteArray()
        val q = m.buscar(m.importar(f.inputStream()))!!
        assertTrue(q.id != p.id)
        assertEquals("Uno Yo Gong 😵", "${q.nombre} ${q.autor} ${q.stickers[0].nombre} ${q.stickers[0].emojis[0]}")
        assertArrayEquals(File(p.stickers[0].rutaSonido!!).readBytes(), File(q.stickers[0].rutaSonido!!).readBytes())
        fun zip(cambio: (String, ByteArray) -> Pair<String, ByteArray>) = java.io.ByteArrayOutputStream().also { s ->
            java.util.zip.ZipOutputStream(s).use { z -> java.util.zip.ZipInputStream(f.inputStream()).use { e -> while (true) { val x = e.nextEntry ?: break; val (n, b) = cambio(x.name, e.readBytes()); z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(b) } } }
        }.toByteArray()
        val antes = m.todos().size
        for ((que, malo) in mapOf(
            "texto" to "hola".toByteArray(), "vacío" to ByteArray(0),
            "sale de la carpeta" to zip { n, b -> (if (n.endsWith("webp")) "../$n" else n) to b },
            "sticker cortado" to zip { n, b -> n to if (n.endsWith("webp")) b.copyOf(b.size / 2) else b },
            "sonido cortado" to zip { n, b -> n to if (n.endsWith("opus")) b.copyOf(b.size / 2) else b },
            "bloque ajeno" to zip { n, b -> n to if (n.endsWith("webp")) (b + "C2PA".toByteArray() + byteArrayOf(2, 0, 0, 0, 1, 1)).also { x -> val t = x.size - 8; for (k in 0..3) x[4 + k] = (t shr (8 * k)).toByte() } else b },
            "sin lista" to zip { n, b -> (if (n == "paquete.json") "otro.json" else n) to b },
        )) try { m.importar(malo.inputStream()); fail("aceptó: $que") } catch (_: IOException) { }
        assertEquals(antes, m.todos().size)
        assertNotNull(m.importar(zip { n, b -> n to b }.inputStream()))
    }

    @Test fun `ordenar, renombrar y versiones`() {
        val m = MisPaquetes(a)
        var p = conUno(m)
        val w = File(p.stickers[0].ruta).readBytes()
        Thread.sleep(5); m.agregar(p.id, w, null, "Dos", listOf("🙂"))
        val v = m.buscar(p.id)!!.vuelta
        m.mover(m.buscar(p.id)!!, m.buscar(p.id)!!.stickers[1], -1)
        p = m.buscar(p.id)!!
        assertEquals(listOf("Dos", "Gong"), p.stickers.map { it.nombre }); assertTrue(p.vuelta > v)
        m.mover(p, p.stickers[0], -1); assertEquals(p.vuelta, m.buscar(p.id)!!.vuelta)
        m.renombrar(p, "Nuevo", ""); assertEquals("Nuevo Wstickers", m.buscar(p.id)!!.let { "${it.nombre} ${it.autor}" })
        repeat(28) { Thread.sleep(2); assertTrue(m.agregar(p.id, w, null, "x", listOf("🙂"))) }
        assertFalse(m.agregar(p.id, w, null, "x", listOf("🙂")))
        assertEquals(30, m.buscar(p.id)!!.stickers.distinctBy { it.archivo }.size)
    }

    @Test fun `el trozo respeta los topes`() {
        val t = Trozo(180_000, 300)
        assertTrue(t.cerca && t.ms == 6000L)
        t.largo(10_000); t.moverFin(50_000); assertEquals(10_000, t.ms)
        t.correr(500_000); assertEquals(180_000, t.fin); assertEquals(10_000, t.ms)
        t.moverInicio(179_990); assertEquals(300, t.ms)
        t.moverInicio(0); assertEquals(10_000, t.ms)
        t.correr(0); t.acercar(); t.pasear(-1); assertEquals(0, t.desde); t.pasear(1); assertTrue(t.inicio >= t.desde && t.fin <= t.hasta)
        val corto = Trozo(400, 300); assertEquals(400, corto.ms); corto.moverInicio(300); assertEquals(100, corto.inicio); corto.pasear(1)
        Trozo(200, 300).apply { moverInicio(50); moverFin(20); assertTrue(ms in 1..200) }
    }

    @Test fun `volumen parejo, sin saturar, y sin lista de edicion`() {
        fun tono(v: Int) = ShortArray(48_000) { (kotlin.math.sin(it * .05) * v).toInt().toShort() }
        fun fuerza(x: ShortArray) = kotlin.math.sqrt(x.sumOf { it.toDouble() * it } / x.size)
        val bajo = tono(1500).also { nivelar(it, true, 100) }; val fuerte = tono(30000).also { nivelar(it, true, 100) }
        assertEquals(1.0, fuerza(bajo) / fuerza(fuerte), .05)
        val alto = tono(30000).also { nivelar(it, false, 200) }
        assertTrue(alto.maxOf { it.toInt() } in 28_000..32_300); assertEquals(0, alto[0].toInt())
        fun caja(n: String, d: ByteArray) = java.nio.ByteBuffer.allocate(8 + d.size).putInt(8 + d.size).put(n.toByteArray()).put(d).array()
        val b = caja("ftyp", ByteArray(8)) + caja("moov", caja("trak", caja("edts", ByteArray(12)) + caja("mdia", ByteArray(4)))) + caja("mdat", "edts".toByteArray())
        val limpio = String(sinListaDeEdicion(b.copyOf()), Charsets.ISO_8859_1)
        assertEquals(1, Regex("edts").findAll(limpio).count()); assertEquals(b.size, limpio.length)
    }

    @Test fun `el encuadre no deja huecos y centra la silueta`() {
        val e = Encuadre(zoom = 1f, dx = 5f, dy = 5f).dentro(1000, 500, false)
        assertEquals(.5f, e.dx, .001f); assertEquals(0f, e.dy, .001f)
        val b = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888); Canvas(b).drawRect(50f, 600f, 150f, 700f, android.graphics.Paint().apply { color = Color.RED })
        val s = Compositor(a, centrar(b, Encuadre())!!, emptyList(), true).componer(b, 400, 800)
        assertEquals(Color.RED, s.getPixel(256, 256)); assertEquals(Color.RED, s.getPixel(20, 20)); assertEquals(Color.WHITE, s.getPixel(6, 256)); assertEquals(Color.WHITE, s.getPixel(505, 256))
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 1.3f)
    fun chica() {
        llega(imagen(), "image/png"); esperar { a.creando?.muestra != null }; foto("chica-encuadrar")
        regla.onNodeWithText("Texto").performClick(); foto("chica-texto")
    }
}
