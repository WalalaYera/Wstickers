package com.wstickers.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wstickers.youtube.YoutubeBusqueda
import com.wstickers.youtube.YoutubeBusqueda.Video
import com.wstickers.youtube.YoutubeVideo
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.VideoStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class EnlacesTest {
    @get:Rule val regla = createAndroidComposeRule<MainActivity>()
    private val a get() = regla.activity

    private fun v(itag: Int, solo: Boolean, mb: Int) = VideoStream.Builder().setId("$itag").setContent("v$itag", true).setIsVideoOnly(solo)
        .setMediaFormat(if (itag == 247) MediaFormat.WEBM else MediaFormat.MPEG_4).setResolution(ItagItem.getItag(itag).resolutionString!!)
        .setItagItem(ItagItem.getItag(itag).apply { contentLength = mb * 1024L * 1024; codec = if (itag == 247) "vp9" else "avc1.4d401f" }).build()
    private fun s(id: String, kbps: Int, formato: MediaFormat, tipo: AudioTrackType? = null) =
        AudioStream.Builder().setId(id).setContent(id, true).setMediaFormat(formato).setAverageBitrate(kbps).setAudioTrackType(tipo).build()
    private fun elegir(juntos: List<VideoStream>, solos: List<VideoStream>, audios: List<AudioStream>) = YoutubeVideo.elegir(juntos, solos, audios, 60).map { "${it.video}+${it.audio}" }

    @Test fun `de YouTube elige hasta 720, liviano y con el sonido original`() {
        val audios = listOf(s("doblado", 200, MediaFormat.M4A, AudioTrackType.DUBBED), s("webm", 160, MediaFormat.WEBMA, AudioTrackType.ORIGINAL), s("bueno", 128, MediaFormat.M4A, AudioTrackType.ORIGINAL))
        val solos = listOf(v(137, true, 30), v(247, true, 5), v(136, true, 20), v(135, true, 10))
        assertEquals(listOf("v136+bueno", "v18+null", "v135+bueno"), elegir(listOf(v(18, false, 8)), solos, audios))
        assertEquals("si 720 pesa mucho, baja", "v135+bueno", elegir(emptyList(), listOf(v(136, true, 100), v(135, true, 60)), audios)[0])
        assertEquals("en los largos basta con 480", "v135+bueno", YoutubeVideo.elegir(emptyList(), listOf(v(136, true, 20), v(135, true, 10)), audios, 300)[0].let { "${it.video}+${it.audio}" })
        assertEquals("sin sonido aparte, el que lo trae dentro", "v18+null", elegir(listOf(v(18, false, 8)), solos, emptyList())[0])
        assertTrue(assertThrows(IOException::class.java) { elegir(emptyList(), listOf(v(135, true, 900)), audios) }.message!!.startsWith("Ese video es demasiado largo"))
        assertEquals("Ese video no se puede bajar", assertThrows(IOException::class.java) { elegir(emptyList(), emptyList(), audios) }.message)
    }

    @Test fun `reconoce de donde es cada enlace`() {
        for ((t, sitio) in mapOf("mira https://youtu.be/dQw4w9WgXcQ?si=x" to "YouTube", "https://www.youtube.com/shorts/dQw4w9WgXcQ" to "YouTube", "https://m.youtube.com/watch?app=desktop&v=dQw4w9WgXcQ" to "YouTube",
            "https://vm.tiktok.com/ZMabc12/" to "TikTok", "https://www.instagram.com/reel/Chunk8-jurw/?igsh=1" to "Instagram")) assertEquals(sitio, sitioDe(enlaceDeVideo(t)!!))
        for (t in listOf("", "hola", "https://example.com/v.mp4", "https://www.youtube.com/@canal")) assertNull(enlaceDeVideo(t))
    }

    private fun foto(n: String) { regla.waitForIdle(); regla.onAllNodes(isRoot()).onLast().captureRoboImage("build/fotos/$n.png") }

    @Test fun `sin un enlace que sirva, lo explica`() {
        regla.onNodeWithText("Crear sticker").performClick(); foto("nuevo")
        regla.onNodeWithText("Pegar enlace copiado").performClick(); regla.waitForIdle()
        assertEquals("No hay un enlace copiado", a.aviso!!.titulo); foto("pegar")
        a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "https://example.com/x"))
        a.aviso = null; regla.runOnUiThread { a.pegarEnlace() }
        assertNotNull(a.aviso); assertNull(a.abriendo)
        a.aviso = null
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hola")
        regla.runOnUiThread { org.robolectric.util.ReflectionHelpers.callInstanceMethod<Unit>(a, "onNewIntent", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Intent::class.java, i)) }
        assertEquals("Ahí no hay un video", a.aviso!!.titulo)
    }

    private fun respuesta(n: String) = YoutubeBusqueda.leer(javaClass.getResource("/youtube/$n.json")!!.readText())

    /** Respuestas reales de YouTube (diciembre de 2026, de las pruebas de NewPipeExtractor), recortadas. */
    @Test fun `lee videos y Shorts de lo que responde YouTube`() {
        for (n in listOf("todo", "todo-2")) {
            val p = respuesta(n)
            val (cortos, largos) = p.videos.partition { it.esShort() }
            assertTrue("$n: ${cortos.size} Shorts y ${largos.size} videos", cortos.size >= 6 && largos.size >= 2)
            for (v in p.videos) { assertNotNull(v.enlace, enlaceYoutube(v.enlace)); assertTrue(v.titulo.isNotBlank() && v.titulo != "Short") }
            assertTrue(cortos.all { it.detalle.isNotBlank() } && largos.all { " · " in it.detalle })
            assertFalse(p.siguiente.isNullOrEmpty())
            assertNull(p.corregido)
        }
        assertEquals("pewdiepie", respuesta("corregida").corregido)
        assertThrows(Exception::class.java) { YoutubeBusqueda.leer("{}") }
    }

    @Test fun `el buscador muestra los videos y se cierra`() {
        regla.onNodeWithText("Crear sticker").performClick()
        regla.onNodeWithText("Buscar en YouTube").performClick(); foto("buscador-vacio")
        regla.runOnUiThread { a.buscador!!.videos = respuesta("todo").videos.take(5) + listOf(
            Video("https://www.youtube.com/watch?v=aaaaaaaaaaa", "Pato bailando cumbia con lentes de sol en la plaza", "Patos de Chile", 75), Video("https://www.youtube.com/watch?v=bbbbbbbbbbb", "Gato que canta", "Gatos", 3725)) }
        regla.waitForIdle(); assertTrue(regla.onAllNodesWithText("Short").fetchSemanticsNodes().isNotEmpty()); foto("buscador")
        regla.onNodeWithContentDescription("Volver").performClick(); regla.waitForIdle()
        assertNull(a.buscador); regla.onNodeWithText("El pato").assertExists()
    }
}
