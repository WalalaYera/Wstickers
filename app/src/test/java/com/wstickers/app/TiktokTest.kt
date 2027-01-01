package com.wstickers.app

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Contra un TikTok inventado en este computador, con la forma de las respuestas que describe yt-dlp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TiktokTest {
    private var pagina: (ServidorFalso.Pedido) -> String = { "" }
    private val destino = File.createTempFile("tiktok", ".mp4")

    private val servidor = ServidorFalso(::atender)
    private val tiktok = Tiktok(servidor::abrir)

    private fun atender(p: ServidorFalso.Pedido) = when {
        p.ruta.startsWith("/vm.tiktok.com/ZMabc") -> ServidorFalso.Respuesta(301, cabecera = "Location: https://www.tiktok.com/@gato/video/7123?_r=1")
        p.ruta == "/www.tiktok.com/@_/video/7123" -> ServidorFalso.Respuesta(200, pagina(p), "Set-Cookie: tt_chain_token=abc==; Path=/; Secure")
        p.ruta.startsWith("/v16.tiktok.com/bueno") && "tt_chain_token=abc==" in p.galletas && p.cabeceras["referer"] == "https://www.tiktok.com/" -> ServidorFalso.Respuesta(200, "video")
        else -> ServidorFalso.Respuesta(403)
    }

    @After fun cerrar() { servidor.cerrar(); destino.delete() }

    private fun con(detalle: String) =
        """<html><script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">{"__DEFAULT_SCOPE__":{"webapp.video-detail":$detalle}}</script></html>"""

    private val bueno = con(
        """{"statusCode":0,"itemInfo":{"itemStruct":{"desc":"Mi gato  canta #gato #fyp","author":{"nickname":"Gato"},
        "music":{"playUrl":"https://v16.tiktok.com/cancion"},"video":{"playAddr":"https:\/\/v16.tiktok.com\/malo",
        "bitrateInfo":[{"PlayAddr":{"UrlList":["https://www.tiktok.com/aweme/v1/play/","https://v16.tiktok.com/bueno?a=1&b=2"]}}]}}}}""",
    )

    @Test fun `sigue el enlace corto y baja con otra direccion si la primera falla`() {
        pagina = { bueno }
        val a = tiktok.buscar("https://vm.tiktok.com/ZMabc")
        assertEquals("Mi gato canta", a.titulo)
        assertEquals(listOf("https://v16.tiktok.com/malo", "https://v16.tiktok.com/bueno?a=1&b=2"), a.direcciones)
        tiktok.bajar(a, destino) { true }
        assertEquals("video", destino.readText())
    }

    @Test fun `resuelve la prueba de TikTok`() {
        fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
        val huella = MessageDigest.getInstance("SHA-256").digest("sal/4321".toByteArray())
        val prueba = b64("""{"v":{"a":"${b64("sal/".toByteArray())}","b":"x/y","c":"${b64(huella)}"},"s":"1"}""".toByteArray()).trimEnd('=')
        pagina = {
            val galleta = it.galletas.split("; ").find { g -> g.startsWith("_wafchallengeid=") }
            val respuesta = galleta?.let { g -> String(Base64.getDecoder().decode(g.substringAfter('='))) }.orEmpty()
            if ("\"d\":\"${b64("4321".toByteArray())}\"" in respuesta && "x/y" in respuesta) bueno
            else """<p>Please wait...</p><p id="wci" class="_wafchallengeid"></p><p id="cs" class="$prueba"></p>"""
        }
        assertEquals("Mi gato canta", tiktok.buscar("https://www.tiktok.com/@gato/video/7123").titulo)
    }

    @Test fun `las publicaciones de fotos no sirven`() {
        pagina = { con("""{"itemInfo":{"itemStruct":{"desc":"#fotos","imagePost":{},"music":{"playUrl":"https://v16.tiktok.com/bueno"},"video":{"playAddr":""}}}}""") }
        assertEquals("Ese TikTok es de fotos, no de video", assertThrows(IOException::class.java) { tiktok.buscar("https://www.tiktok.com/@ana/photo/7123") }.message)
    }

    @Test fun `explica por que no se puede`() {
        fun mensaje(html: String): String {
            pagina = { html }
            return assertThrows(IOException::class.java) { tiktok.buscar("https://www.tiktok.com/@a/video/7123") }.message!!
        }
        assertEquals("Ese TikTok es privado", mensaje(con("""{"statusCode":10216}""")))
        assertEquals("TikTok no dejó ver el video. Prueba de nuevo más tarde", mensaje("<html></html>"))
        assertEquals("TikTok cambió algo y la app necesita actualizarse", mensaje(con("""{"statusCode":0}""")))
        assertEquals("TikTok cambió algo y la app necesita actualizarse", mensaje(con("{")))
    }

    @Test fun `reconoce enlaces de TikTok dentro de un texto`() {
        for (t in listOf(
            "https://vm.tiktok.com/ZMabc12/", "Mira el video de Gato https://vt.tiktok.com/ZSe4FqkKd/ #gato", "https://www.tiktok.com/t/ZTRC5xgJp/",
            "https://www.tiktok.com/@gato.uno/video/7170520270497680683?is_from_webapp=1", "https://www.tiktok.com/@a/photo/7170520270497680683", "https://m.tiktok.com/v/7170520270497680683.html",
        )) assertTrue(t, enlaceTiktok(t) != null && enlaceDeVideo(t) != null)
        for (t in listOf("tiktok gracioso", "https://www.tiktok.com/@gato", "https://example.com/video/123", "")) assertEquals(t, null, enlaceTiktok(t))
    }
}
