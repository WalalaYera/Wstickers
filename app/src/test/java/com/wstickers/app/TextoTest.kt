package com.wstickers.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class TextoTest {
    @get:Rule val regla = createAndroidComposeRule<MainActivity>()
    private val a get() = regla.activity
    private val c get() = a.creando!!

    private fun foto(n: String) { repeat(8) { Thread.sleep(30); regla.waitForIdle() }; regla.onAllNodes(isRoot()).onLast().captureRoboImage("build/fotos/$n.png") }

    private fun enTexto() {
        val b = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF6FA8B8.toInt()) }
        val u = Uri.fromFile(File(a.cacheDir, "foto.png").apply { outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } })
        regla.runOnUiThread { ReflectionHelpers.callInstanceMethod<Unit>(a, "onNewIntent", ReflectionHelpers.ClassParameter.from(Intent::class.java, Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u))) }
        for (i in 0..200) { regla.waitForIdle(); if (a.creando?.muestra != null) break; Thread.sleep(40) }
        regla.runOnUiThread { c.irA(Paso.TEXTO) }; regla.waitForIdle()
    }

    private fun lamina(n: String, frases: List<Frase>, porFila: Int = 6) {
        val lado = 300; val filas = (frases.size + porFila - 1) / porFila
        val b = Bitmap.createBitmap(lado * porFila, lado * filas, Bitmap.Config.ARGB_8888); val k = Canvas(b).apply { drawColor(0xFF6FA8B8.toInt()) }
        for ((i, f) in frases.withIndex()) { k.save(); k.translate((i % porFila * lado).toFloat(), (i / porFila * lado).toFloat()); k.scale(lado / 512f, lado / 512f); k.clipRect(0, 0, 512, 512); Letrero(a, f).pintar(k); k.restore() }
        File("build/fotos/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun laminas() {
        val colores = COLORES_DE_TEXTO + MEZCLAS
        lamina("letras", Letra.entries.mapIndexed { i, l -> Frase("¡Qué año, compadre!", l, colores[(i * 7) % colores.size].tinta, lugar = Lugar.CENTRO) })
        lamina("bordes", Borde.entries.flatMap { b -> listOf(Frase("Hola", borde = b, lugar = Lugar.CENTRO), Frase("Chao", Letra.COMIC, MEZCLAS[0].tinta, b, 0xFF123A7A.toInt(), 1.6f, Lugar.CENTRO), Frase("Negro", Letra.CURSIVA, COLORES_DE_TEXTO[3].tinta, b, lugar = Lugar.CENTRO)) })
    }

    @Test fun `se mueve, se agranda y se gira con los dedos`() {
        enTexto()
        val campo = regla.onNodeWithContentDescription("Texto del sticker")
        foto("texto-vacio")
        campo.performTextInput("Hola")
        val lienzo = regla.onNodeWithContentDescription("Mover el texto")
        // Un toque no lo mueve.
        lienzo.performTouchInput { click(Offset(width * .5f, height * .85f)) }
        assertEquals(Lugar.ABAJO, c.frase.lugar)
        lienzo.performTouchInput { swipe(Offset(width * .5f, height * .85f), Offset(width * .25f, height * .2f), 300) }
        assertEquals(Lugar.LIBRE, c.frase.lugar)
        assertEquals(.23f, c.frase.x, .06f); assertEquals(.2f, c.frase.y, .07f); assertEquals(1f, c.frase.talla, .001f)
        lienzo.performTouchInput { pinch(Offset(width * .4f, height * .5f), Offset(width * .2f, height * .5f), Offset(width * .6f, height * .5f), Offset(width * .8f, height * .5f), 300) }
        assertTrue("${c.frase.talla}", c.frase.talla in 2.2f..3f); assertEquals(0f, c.frase.giro, .01f)
        // De lado a parado: un cuarto de vuelta.
        lienzo.performTouchInput { down(0, Offset(width * .3f, height * .5f)); down(1, Offset(width * .7f, height * .5f)); for (i in 1..9) { val g = Math.toRadians(i * 10.0); updatePointerTo(0, Offset((width * (.5 - .2 * Math.cos(g))).toFloat(), (height * (.5 - .2 * Math.sin(g))).toFloat())); updatePointerTo(1, Offset((width * (.5 + .2 * Math.cos(g))).toFloat(), (height * (.5 + .2 * Math.sin(g))).toFloat())); move() }; up(0); up(1) }
        assertEquals(90f, c.frase.giro, .01f)
        // Nunca se pierde de vista.
        lienzo.performTouchInput { swipe(Offset(width * .5f, height * .5f), Offset(width * 3f, height * 3f), 200) }
        assertTrue(c.frase.x <= 1f && c.frase.y <= 1f)
        regla.onNodeWithText("Tamaño").performClick()
        regla.onNodeWithText("Centro").performScrollTo().performClick()
        assertEquals("Centro 0", "${c.frase.lugar.nombre} ${c.frase.giro.toInt()}"); foto("texto-tamano")
    }

    @Test fun `varios textos, letras, colores y bordes`() {
        enTexto()
        val campo = regla.onNodeWithContentDescription("Texto del sticker")
        campo.performTextInput("Cuando llega")
        foto("texto-letra")
        regla.onNodeWithText("Cómic").performClick(); assertEquals(Letra.COMIC, c.frase.letra)
        regla.onNodeWithText("Color").performClick(); foto("texto-color")
        regla.onNodeWithContentDescription("Fuego").performScrollTo().performClick(); assertTrue(c.frase.tinta.mezcla)
        regla.onNodeWithContentDescription("Agregar otro texto").performClick()
        campo.performTextInput("el viernes")
        assertEquals(listOf(Lugar.ABAJO, Lugar.ARRIBA), c.frases.map { it.lugar })
        regla.onNodeWithContentDescription("Tono").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }
        assertTrue(Color.green(c.frase.tinta.a) > 200 && !c.frase.tinta.mezcla)
        regla.onNodeWithText("Borde").performClick(); regla.onNodeWithText("Cartel").performClick()
        regla.onNodeWithContentDescription("Borde Azul marino").performScrollTo().performClick()
        assertEquals("CARTEL", c.frase.borde.name); foto("texto-borde")
        // Tocar el otro lo elige.
        regla.onNodeWithContentDescription("Mover el texto").performTouchInput { click(Offset(width * .5f, height * .86f)) }
        assertEquals("Cuando llega", c.frase.texto)
        val s = Compositor(a, Encuadre(), c.frases, false).componer(c.muestra!!, 900, 900)
        File("build/fotos/final.png").outputStream().use { s.compress(Bitmap.CompressFormat.PNG, 100, it) }
        regla.onNodeWithContentDescription("Quitar este texto").performClick()
        assertEquals(listOf("el viernes"), c.frases.map { it.texto })
        regla.onNodeWithContentDescription("Quitar este texto").performClick()
        assertEquals(listOf(""), c.frases.map { it.texto })
    }

    @Test fun `las lineas escritas a mano se respetan y nada se cae con textos raros`() {
        assertTrue(Letrero(a, Frase("a\nb\nc")).alto > Letrero(a, Frase("a\nb")).alto)
        for (t in listOf("x", "ñ", "🎉", "palabralarguisimasinespaciosquenocabe", "a b c d e f g h i j k l m n o p q r s t u v w x y z", "\n\nhola\n", " . ")) for (b in Borde.entries) {
            val l = Letrero(a, Frase(t, borde = b)); l.pintar(Canvas(Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)))
            assertTrue("$t ${l.ancho} ${l.alto}", l.ancho in 1f..470f && l.alto in 1f..512f)
        }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi", fontScale = 1.3f)
    fun `en un telefono chico`() { enTexto(); regla.onNodeWithContentDescription("Texto del sticker").performTextInput("Hola a todos"); foto("texto-chico") }
}
