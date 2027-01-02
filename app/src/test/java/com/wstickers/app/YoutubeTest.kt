package com.wstickers.app

import com.wstickers.youtube.YoutubeVideo
import com.wstickers.youtube.YoutubeVideo.Opcion
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.util.Collections
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response

/** Bajar de YouTube cuando niega direcciones, contra un servidor de mentira en este mismo computador. */
class YoutubeTest {
    private val datos = ByteArray(9 * 1024 * 1024) { (it * 31 + it / 977).toByte() }
    private val pedidos = Collections.synchronizedList(mutableListOf<String>())
    private val puerta = ServerSocket(0)
    private val raiz = "http://127.0.0.1:${puerta.localPort}"

    /** Entrega [datos] por partes. «tope=N» en la dirección: desde el byte N responde 403. */
    init {
        thread(isDaemon = true) {
            while (!puerta.isClosed) try {
                puerta.accept().use { s ->
                    val r = s.getInputStream().bufferedReader()
                    val ruta = r.readLine().split(' ')[1]
                    var desde = 0; var hasta = 0
                    while (true) {
                        val l = r.readLine(); if (l.isEmpty()) break
                        if (l.startsWith("Range:")) l.substringAfter("bytes=").split('-').let { (a, b) -> desde = a.trim().toInt(); hasta = minOf(b.trim().toInt(), datos.size - 1) }
                    }
                    pedidos += "${ruta.substringAfter("/").substringBefore("?")}@$desde"
                    val o = s.getOutputStream()
                    if (desde >= (Regex("tope=(\\d+)").find(ruta)?.groupValues?.get(1)?.toInt() ?: Int.MAX_VALUE)) o.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    else {
                        o.write("HTTP/1.1 206 Partial\r\nContent-Range: bytes $desde-$hasta/${datos.size}\r\nContent-Length: ${hasta - desde + 1}\r\nConnection: close\r\n\r\n".toByteArray())
                        o.write(datos, desde, hasta - desde + 1)
                    }
                    o.flush()
                }
            } catch (_: IOException) { }
        }
    }

    @After fun cerrar() = puerta.close()

    private fun opcion(nombre: String, resto: String) = listOf(Opcion("$raiz/$nombre?$resto", null))
    private val destino = File.createTempFile("video", ".mp4").apply { deleteOnExit() }
    private val sonido = File.createTempFile("sonido", ".m4a").apply { deleteOnExit() }
    private val cuatro = 4 * 1024 * 1024

    @Test fun `si YouTube corta a medias, sigue con otra direccion desde donde iba`() {
        val mismo = "itag=136&clen=9&lmt=7"
        val v = YoutubeVideo("x", opcion("a", "$mismo&tope=100")) { vez -> opcion("b$vez", mismo) }
        assertFalse(v.bajar(destino, sonido) { true })
        assertArrayEquals(datos, destino.readBytes())
        assertEquals(listOf("a@0", "a@$cuatro", "b1@$cuatro", "b1@${2 * cuatro}"), pedidos.toList())
    }

    @Test fun `si el archivo es otro, parte de cero y no los mezcla`() {
        YoutubeVideo("x", opcion("a", "itag=136&clen=9&lmt=7&tope=100")) { opcion("b", "itag=135&clen=9&lmt=7") }.bajar(destino, sonido) { true }
        assertArrayEquals(datos, destino.readBytes())
        assertEquals("b@0", pedidos[2])
    }

    @Test fun `si siempre lo niega, se rinde y dice por que`() {
        var veces = 0
        val w = YoutubeVideo("x", opcion("a", "tope=0")) { veces++; opcion("b", "tope=0") }
        assertEquals("YouTube no dejó bajar el video (error 403)", assertThrows(IOException::class.java) { w.bajar(destino, sonido) { true } }.message)
        assertEquals(4, veces)
    }

    @Test fun `lee las direcciones del otro cliente`() {
        val antes = NewPipe.getDownloader()
        val cuerpos = mutableListOf<String>()
        fun formato(itag: Int, tipo: String, mas: String) = """{"itag":$itag,"url":"https://r1.googlevideo.com/videoplayback?itag=$itag&c=IOS_PRODUCER","mimeType":"$tipo","bitrate":900000,"contentLength":"2000000"$mas}"""
        val respuesta = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"abcdefghijk","title":"Hola","lengthSeconds":"154"},"streamingData":{"formats":[],"adaptiveFormats":[
            ${formato(136, "video/mp4; codecs=\\\"avc1.4d401f\\\"", ""","width":1280,"height":720,"qualityLabel":"720p"""")},
            ${formato(135, "video/mp4; codecs=\\\"avc1.4d401e\\\"", ""","width":854,"height":480,"qualityLabel":"480p"""")},
            ${formato(99999, "video/mp4", "")},
            ${formato(140, "audio/mp4; codecs=\\\"mp4a.40.2\\\"", ""","averageBitrate":128000,"audioTrack":{"id":"es.4"}""")}]}}"""
        NewPipe.init(object : Downloader() {
            override fun execute(r: Request): Response {
                cuerpos += r.url() + " " + r.dataToSend()?.decodeToString()
                return Response(200, "OK", mapOf("Content-Type" to listOf("application/json")), if ("visitor_id" in r.url()) """{"responseContext":{"visitorData":"yo","relleno":"YouTube nunca responde tan corto"}}""" else respuesta, r.url())
            }
        })
        try {
            val v = YoutubeVideo.delProductor("https://www.youtube.com/watch?v=abcdefghijk")
            assertEquals("Hola", v.titulo)
            assertTrue(cuerpos.last(), "IOS_PRODUCER" in cuerpos.last() && "abcdefghijk" in cuerpos.last())
            val o = YoutubeVideo::class.java.getDeclaredField("opciones").apply { isAccessible = true }.get(v) as List<*>
            (o[0] as Opcion).let { assertTrue(it.video, "itag=135" in it.video && "&cpn=" in it.video); assertTrue("itag=140" in it.audio) }
        } finally { NewPipe.init(antes) }
    }
}
