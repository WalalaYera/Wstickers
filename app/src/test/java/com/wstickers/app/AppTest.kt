package com.wstickers.app

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowMediaPlayer

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class AppTest {
    @get:Rule val regla = createAndroidComposeRule<MainActivity>()
    private val a get() = regla.activity
    private val raiz = "content://com.wstickers.app.stickers"

    private fun foto(n: String) {
        repeat(20) { Thread.sleep(40); regla.waitForIdle() } // los dibujos se leen en otro hilo
        regla.onAllNodes(isRoot()).onLast().captureRoboImage("build/fotos/$n.png")
    }

    private fun sticker(archivo: String) = Paquetes.incluidos(a).flatMap { it.stickers }.single { it.archivo == archivo }

    private fun conWhatsApp(version: String) {
        shadowOf(a.packageManager).installPackage(PackageInfo().apply {
            packageName = WhatsApp.NORMAL; versionName = version
            applicationInfo = ApplicationInfo().apply { packageName = WhatsApp.NORMAL; enabled = true }
        })
        regla.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        regla.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
    }

    /** Recorre los paquetes como lo hace WhatsApp y aplica las reglas de StickerPackValidator, su ejemplo oficial. */
    @Test fun `whatsapp puede leer todo lo que se le ofrece`() {
        MisStickers(a).agregar(listOf(sticker("gong.webp"))) // uno solo: va tal cual
        val r = a.contentResolver
        fun bytes(p: String, f: String) = r.openAssetFileDescriptor(Uri.parse("$raiz/stickers_asset/$p/$f"), "r")!!.use { it.createInputStream().readBytes() }
        val vistos = mutableMapOf<String, Pair<Int, Int>>()
        r.query(Uri.parse("$raiz/metadata"), null, null, null, null)!!.use { m ->
            while (m.moveToNext()) {
                fun dato(c: String) = m.getString(m.getColumnIndexOrThrow(c))
                val id = dato("sticker_pack_identifier")
                assertTrue(id.matches(Regex("[\\w-. ]{1,128}")))
                assertTrue(dato("sticker_pack_name").length in 1..128 && dato("sticker_pack_publisher").isNotEmpty() && dato("image_data_version").isNotEmpty())
                assertEquals("1", dato("animated_sticker_pack"))
                r.query(Uri.parse("$raiz/metadata/$id"), null, null, null, null)!!.use { assertEquals(1, it.count) }
                val icono = bytes(id, dato("sticker_pack_icon"))
                val dibujo = BitmapFactory.decodeByteArray(icono, 0, icono.size)
                assertTrue(icono.size <= 50 * 1024 && dibujo.width == 96 && dibujo.height == 96)
                r.query(Uri.parse("$raiz/stickers/$id"), null, null, null, null)!!.use { s ->
                    var sonidos = 0
                    assertTrue(s.count in (if (id == MisStickers.ID) 1 else 3)..30)
                    while (s.moveToNext()) {
                        fun de(c: String) = s.getString(s.getColumnIndexOrThrow(c))
                        val f = de("sticker_file_name")
                        assertTrue(de("sticker_emoji").split(",").size in 1..3)
                        webpAnimado(f, bytes(id, f))
                        assertEquals("image/webp", r.getType(Uri.parse("$raiz/stickers_asset/$id/$f")))
                        de("sticker_sound_file_name")?.let { sonidos++; opus(it, bytes(id, it)) }
                    }
                    vistos[id] = s.count to sonidos
                }
            }
        }
        assertEquals(mapOf("mis-stickers" to (1 to 1), "el-pato" to (12 to 0), "el-pato-y-sus-amigos" to (21 to 0), "prueba-con-sonido" to (4 to 4)), vistos)
    }

    private fun ByteArray.n(i: Int, cuantos: Int) = (0 until cuantos).fold(0) { t, k -> t or ((this[i + k].toInt() and 0xFF) shl (8 * k)) }

    private fun webpAnimado(f: String, b: ByteArray) {
        assertTrue("$f pesa ${b.size}", b.size <= 500 * 1024)
        assertEquals(f, "RIFF", String(b, 0, 4)); assertEquals(f, "VP8X", String(b, 12, 4))
        assertEquals(f, 512, b.n(24, 3) + 1); assertEquals(f, 512, b.n(27, 3) + 1)
        var i = 12; var cuadros = 0; var ms = 0
        while (i + 8 <= b.size) {
            // Con un bloque ajeno a la imagen (la etiqueta C2PA) los del pato quedaban vacíos en WhatsApp 2.27.2.2.
            assertTrue("$f trae ${String(b, i, 4)}", String(b, i, 4) in setOf("VP8X", "ANIM", "ANMF"))
            if (String(b, i, 4) == "ANMF") { val d = b.n(i + 20, 3); assertTrue("$f: cuadro de $d ms", d >= 8); cuadros++; ms += d }
            i += 8 + b.n(i + 4, 4).let { it + it % 2 }
        }
        assertTrue("$f: $cuadros cuadros, $ms ms", cuadros > 1 && ms <= 10_000)
    }

    /** Ogg Opus mono, y sus páginas sin huecos: la última marca de tiempo da la duración. */
    private fun opus(f: String, b: ByteArray) {
        assertTrue(f, f.endsWith(".opus") && b.size <= 256 * 1024)
        assertEquals("OggS", String(b, 0, 4)); assertEquals("OpusHead", String(b, 28, 8)); assertEquals(1, b[37].toInt())
        var i = 0; var fin = 0
        while (i < b.size) {
            assertEquals("OggS", String(b, i, 4)); val marca = b.n(i + 6, 4)
            assertTrue("$f retrocede", marca >= fin); fin = marca // WhatsApp rechaza el sonido si la última marca retrocede
            val tramos = b[i + 26].toInt() and 0xFF
            i += 27 + tramos + (0 until tramos).sumOf { b[i + 27 + it].toInt() and 0xFF }
        }
        assertTrue("$f dura ${fin / 48} ms", fin / 48 in 1..10_000)
    }

    @Test fun `no entrega archivos que no son del paquete`() {
        val p = ProveedorStickers().apply { attachInfo(a, android.content.pm.ProviderInfo().apply { authority = "x" }) }
        assertNotNull(p.openAssetFile(Uri.parse("$raiz/stickers_asset/el-pato/mq-hola.webp"), "r"))
        assertNull(p.openAssetFile(Uri.parse("$raiz/stickers_asset/el-pato/paquete.json"), "r"))
        assertNull(p.openAssetFile(Uri.parse("$raiz/stickers_asset/el-pato/..%2Fprueba-con-sonido%2Fgong.opus"), "r"))
        assertNull(p.openAssetFile(Uri.parse("$raiz/stickers_asset/otro/mq-hola.webp"), "r"))
    }

    @Test fun `ofrece el paquete a WhatsApp`() {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(2900, 0) }
        conWhatsApp("2.26.49.3")
        foto("inicio")
        regla.onNodeWithText("Con sonido").performScrollTo().performClick()
        regla.onNodeWithText("Actualizar").assertDoesNotExist()
        foto("paquete-sonido")
        regla.onNodeWithText("Agregar los 4 a WhatsApp").performClick()
        assertEquals("prueba-con-sonido", pedido().getStringExtra("sticker_pack_id"))
    }

    private fun pedido() = shadowOf(a).nextStartedActivityForResult.intent.also {
        assertEquals("com.whatsapp.intent.action.ENABLE_STICKER_PACK", it.action)
        assertEquals(WhatsApp.NORMAL, it.`package`)
        assertEquals("com.wstickers.app.stickers", it.getStringExtra("sticker_pack_authority"))
        assertTrue(!it.getStringExtra("sticker_pack_name").isNullOrEmpty())
    }

    private fun enWhatsApp() = Paquetes.ofrecidos(a).find { it.id == MisStickers.ID }?.stickers.orEmpty().map { it.archivo }

    @Test fun `pone uno solo, despues varios, y los quita`() {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(2900, 0) }
        conWhatsApp("2.26.49.3")
        regla.onNodeWithText("Con sonido").performScrollTo().performClick()
        regla.onNodeWithContentDescription("Gong").performClick(); foto("sticker")
        regla.onNodeWithText("Agregar a WhatsApp").performClick()
        assertEquals(MisStickers.ID, pedido().getStringExtra("sticker_pack_id"))
        assertEquals(listOf("gong.webp"), enWhatsApp())
        val v1 = a.mios!!.version
        regla.onNodeWithContentDescription("Volver").performClick()
        regla.onNodeWithText("El pato").performScrollTo().performClick()
        regla.onNodeWithText("Elegir stickers").performClick()
        regla.onNodeWithContentDescription("Saluda").performClick()
        regla.onNodeWithContentDescription("Cuac").performClick(); foto("elegir")
        regla.onNodeWithText("Agregar 2 a WhatsApp").performClick()
        assertEquals(MisStickers.ID, pedido().getStringExtra("sticker_pack_id"))
        assertEquals(listOf("mq-hola.webp", "mq-cuac.webp", "gong.webp"), enWhatsApp())
        assertTrue(v1 != a.mios!!.version)
        regla.onNodeWithContentDescription("Volver").performClick(); foto("inicio-mios")
        regla.onNodeWithText("Mis stickers").performClick()
        regla.onNodeWithText("Quitar stickers").performClick()
        regla.onNodeWithContentDescription("Cuac").performClick()
        regla.onNodeWithText("Quitar 1").performClick()
        assertEquals(listOf("mq-hola.webp", "gong.webp"), enWhatsApp())
        foto("mios")
    }

    @Test fun `a WhatsApp Business le entrega los stickers mudos`() {
        val p = ProveedorStickers().apply { attachInfo(a, android.content.pm.ProviderInfo().apply { authority = "x" }) }
        fun sonidos(quien: String): Int {
            shadowOf(p).setCallingPackage(quien)
            return p.query(Uri.parse("$raiz/stickers/prueba-con-sonido"), null, null, null, null).use { c ->
                assertEquals(4, c.count)
                generateSequence { if (c.moveToNext()) c.getString(3).orEmpty() else null }.count { it.isNotEmpty() }
            }
        }
        assertEquals(4, sonidos(WhatsApp.NORMAL))
        assertEquals(0, sonidos(WhatsApp.BUSINESS))
    }

    private fun bytesDe(p: Paquete) = p.stickers.map { s -> p.abrir(a, s.archivo)!!.use { it.createInputStream().readBytes() } }

    @Test fun `si WhatsApp rechaza uno solo, lo completa con vacios sin preguntar`() {
        conWhatsApp("2.26.49.3")
        regla.runOnUiThread { a.ponerSueltos(listOf(sticker("mq-hola.webp"))) }
        val solo = Paquetes.ofrecidos(a, WhatsApp.NORMAL).first()
        assertEquals(1, solo.stickers.size)
        responder(android.app.Activity.RESULT_CANCELED, android.content.Intent().putExtra("validation_error", "pocos stickers"))
        assertEquals(MisStickers.ID, pedido().getStringExtra("sticker_pack_id"))
        assertNull(a.aviso)
        val p = Paquetes.ofrecidos(a, WhatsApp.NORMAL).first()
        assertEquals(listOf("mq-hola.webp", "vacio-1-a.webp", "vacio-2-a.webp"), p.stickers.map { it.archivo })
        assertTrue(solo.version != p.version)
        val b = bytesDe(p)
        b.forEachIndexed { i, x -> webpAnimado("$i", x) }
        assertTrue(!b[1].contentEquals(b[2]))
        // Otro WhatsApp no se ve afectado, y el mismo vuelve a probar con uno cuando se actualiza.
        assertEquals(1, Paquetes.ofrecidos(a, WhatsApp.BUSINESS).first().stickers.size)
        conWhatsApp("2.26.50.1")
        assertEquals(1, Paquetes.ofrecidos(a, WhatsApp.NORMAL).first().stickers.size)
    }

    @Test fun `los vacios fijos cumplen y no se ven`() {
        val b = (1..2).map { Webp.vacio(it, false) }
        assertTrue(!b[0].contentEquals(b[1]))
        for (x in b) {
            val d = Webp.datos(x)!!
            assertTrue(d.ancho == LADO && d.alto == LADO && d.ms == 0 && x.size <= MAXIMO_FIJO)
            val m = BitmapFactory.decodeByteArray(x, 0, x.size)
            assertEquals(0, android.graphics.Color.alpha(m.getPixel(256, 256)))
        }
    }

    @Test fun `si cancela uno solo, no insiste`() {
        conWhatsApp("2.26.49.3")
        regla.runOnUiThread { a.ponerSueltos(listOf(sticker("mq-hola.webp"))) }
        responder(android.app.Activity.RESULT_CANCELED, android.content.Intent().putExtra("user_cancelled", true))
        regla.onNodeWithText("Completar con espacios vacíos").assertExists()
        assertEquals(1, Paquetes.ofrecidos(a, WhatsApp.NORMAL).first().stickers.size)
    }

    private fun responder(codigo: Int, datos: android.content.Intent?) {
        val i = shadowOf(a).nextStartedActivityForResult
        // Lo que hace WhatsApp entre medio: preguntar por el paquete.
        a.contentResolver.query(Uri.parse("$raiz/stickers/" + i.intent.getStringExtra("sticker_pack_id")), null, null, null, null)!!.close()
        regla.runOnUiThread { shadowOf(a).receiveResult(i.intent, codigo, datos) }
        regla.waitForIdle()
    }

    @Test fun `si WhatsApp no lo pone, lo dice y el informe trae el error`() {
        conWhatsApp("2.26.49.3")
        regla.runOnUiThread { a.ponerSueltos(listOf("mq-hola.webp", "mq-cuac.webp", "gong.webp").map(::sticker)) }
        responder(android.app.Activity.RESULT_CANCELED, android.content.Intent().putExtra("validation_error", "falla-de-prueba"))
        regla.onNodeWithText("No se agregó a WhatsApp").assertExists(); foto("fallo")
        regla.onNodeWithText("Copiar informe").performClick()
        val texto = a.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        for (x in listOf("Wstickers ${BuildConfig.VERSION_NAME}", "WhatsApp 2.26.49.3", "validation_error=falla-de-prueba", "/stickers/mis-stickers: 3 filas", "Mis stickers: mq-hola.webp, mq-cuac.webp, gong.webp")) assertTrue("falta $x en $texto", x in texto)
        regla.onNodeWithText("Informe copiado").assertExists()
        regla.onNodeWithText("Cerrar").performClick()
        regla.onNodeWithContentDescription("Ajustes").performClick()
        regla.onNodeWithText("Informe de WhatsApp").performScrollTo().performClick(); foto("informe")
    }

    /** Hace de WhatsApp cuando se le pregunta qué paquetes tiene. */
    class SiLoTiene : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) =
            android.database.MatrixCursor(arrayOf("result")).apply { addRow(arrayOf(if (uri.getQueryParameter("identifier") == MisStickers.ID) 1 else 0)) }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, v: android.content.ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    @Test fun `si WhatsApp lo pone, dice donde queda`() {
        conWhatsApp("2.26.49.3")
        regla.runOnUiThread { a.ponerSueltos(listOf(sticker("mq-hola.webp"))) }
        org.robolectric.Robolectric.setupContentProvider(SiLoTiene::class.java, "com.whatsapp.provider.sticker_whitelist_check")
        responder(android.app.Activity.RESULT_OK, null)
        regla.onNodeWithText("Listo, ya está en WhatsApp").assertExists(); foto("listo")
        assertTrue("mis-stickers lo tiene = 1" in Registro.leer(a))
    }

    @Test fun `probar como paquete nuevo cambia el identificador`() {
        conWhatsApp("2.26.49.3")
        regla.runOnUiThread { a.ponerSueltos(listOf("mq-hola.webp", "mq-cuac.webp", "gong.webp").map(::sticker)) }
        responder(android.app.Activity.RESULT_CANCELED, null)
        regla.onNodeWithText("Probar como colección nueva").performClick()
        assertEquals("mis-stickers-2", pedido().getStringExtra("sticker_pack_id"))
        assertEquals("mis-stickers-2", Paquetes.ofrecidos(a).first().id)
    }

    @Test fun `no pasa de 30`() {
        val todos = Paquetes.incluidos(a).flatMap { it.stickers }
        assertTrue(MisStickers(a).agregar(todos.take(30)))
        assertTrue(!MisStickers(a).agregar(todos.takeLast(1)))
        assertEquals(30, MisStickers(a).elegidos().size)
        assertEquals("los nombres no se repiten entre paquetes", todos.size, todos.distinctBy { it.archivo }.size)
    }

    @Test fun `avisa si WhatsApp es muy antiguo para el sonido`() {
        conWhatsApp("2.26.40.7")
        regla.onNodeWithText("Con sonido").performScrollTo().performClick()
        regla.onNodeWithText("Actualizar").assertExists()
        foto("antiguo")
    }

    @Test fun `todo se lee en los dos temas y con los ocho colores`() {
        for (o in listOf(false, true)) for (p in Paleta.entries) coloresDe(p, o).run {
            for ((que, x) in mapOf("tinta" to contraste(tinta, fondo), "tinta en suave" to contraste(tinta, suave), "gris" to contraste(gris, fondo), "gris en suave" to contraste(gris, suave), "sobre el color" to contraste(sobreAcento, acento)))
                assertTrue("$p oscuro=$o $que $x", x >= 4.5)
        }
    }

    /** Fotos a medio camino: la vuelta tiene que deshacer la ida. */
    @Test fun `las pantallas se mueven al entrar y al salir`() {
        foto("mov-antes")
        val r = regla.mainClock
        r.autoAdvance = false
        fun cuadro(n: String, ms: Long) { r.advanceTimeBy(ms); org.robolectric.shadows.ShadowLooper.idleMainLooper(); regla.onAllNodes(isRoot()).onLast().captureRoboImage("build/fotos/$n.png") }
        regla.onNodeWithText("El pato y sus amigos").performClick(); cuadro("mov-1", 80); cuadro("mov-2", 60)
        r.autoAdvance = true; regla.waitForIdle()
        regla.onNodeWithText("¿Qué quieres convertir en sticker?").assertDoesNotExist()
        r.autoAdvance = false
        regla.onNodeWithContentDescription("Volver").performClick(); cuadro("mov-3", 100)
        // Un segundo toque mientras se va no hace nada.
        r.autoAdvance = true; regla.waitForIdle(); foto("mov-4")
        regla.onNodeWithText("¿Qué quieres convertir en sticker?").assertIsDisplayed()
        r.autoAdvance = false
        regla.onNodeWithContentDescription("Ajustes").performClick(); cuadro("mov-5", 110)
        r.autoAdvance = true; regla.waitForIdle()
        regla.onNodeWithContentDescription("Volver").performClick(); regla.waitForIdle()
        r.autoAdvance = false
        regla.onNodeWithText("Nueva colección").performClick(); cuadro("mov-6", 90)
        r.autoAdvance = true; regla.waitForIdle()
        regla.onNodeWithText("Cancelar").performClick(); regla.waitForIdle()
        regla.onNodeWithText("Cancelar").assertDoesNotExist()
    }

    @Test fun `ajustes y tema oscuro`() {
        regla.runOnUiThread { a.cambiar(a.ajustes.copy(tema = Tema.OSCURO)) }; foto("inicio-oscuro")
        regla.onNodeWithText("Nueva colección").assertIsDisplayed()
        regla.runOnUiThread { a.cambiar(Ajustes(Tema.OSCURO, Paleta.CELESTE)) }
        regla.onNodeWithContentDescription("Ajustes").performClick(); foto("ajustes")
        regla.onNodeWithContentDescription("Volver").performClick()
        regla.onNodeWithText("El pato y sus amigos").performScrollTo().performClick(); foto("amigos-oscuro")
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 1.3f)
    fun pantallaChica() { conWhatsApp("2.26.40.7"); foto("chica"); regla.onNodeWithText("Con sonido").performScrollTo().performClick(); foto("chica-paquete") }

    @Test fun versiones() {
        assertTrue(compararVersiones("2.26.48.10", VERSION_CON_SONIDO) == 0)
        assertTrue(compararVersiones("2.26.5.99", VERSION_CON_SONIDO) < 0)
        assertTrue(compararVersiones("2.27.1.2", VERSION_CON_SONIDO) > 0)
    }
}
