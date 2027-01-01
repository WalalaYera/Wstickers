package com.wstickers.app

import java.io.File
import java.io.IOException
import java.net.URLDecoder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Contra un Instagram inventado en este computador, con la forma de las respuestas que describe yt-dlp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstagramTest {
    private val pedidos = ArrayList<String>()
    private var consulta = ServidorFalso.Respuesta(200, "{}")
    private var pagina = ServidorFalso.Respuesta(302, cabecera = "Location: https://www.instagram.com/accounts/login/?next=x")
    private var navegador: String? = null
    private val destino = File.createTempFile("instagram", ".mp4")
    private val servidor = ServidorFalso(::atender)
    private val instagram = Instagram(servidor::abrir) { p, v -> pedidos += "navegador $p $v"; navegador }

    private fun atender(p: ServidorFalso.Pedido): ServidorFalso.Respuesta {
        pedidos += p.ruta
        return when {
            p.ruta == "/www.instagram.com/" -> ServidorFalso.Respuesta(200, """<script>x(["LSD",[],{"token":"llave1"},5])</script>""")
            p.ruta.startsWith("/www.instagram.com/api/v1/web/get_ruling_for_content/") -> ServidorFalso.Respuesta(200, """{"status":"ok"}""", "Set-Cookie: csrftoken=cs1; Path=/; Secure")
            p.ruta == "/www.instagram.com/api/graphql" -> {
                val f = URLDecoder.decode(p.formulario, "UTF-8")
                if ("lsd=llave1" in f && """variables={"media_id":"2913440072144448240"}""" in f && p.cabeceras["x-csrftoken"] == "cs1" && "csrftoken=cs1" in p.galletas) consulta
                else ServidorFalso.Respuesta(400)
            }
            p.ruta == "/www.instagram.com/p/$CODIGO/" -> pagina
            p.ruta == "/www.instagram.com/share/reel/BAabc/" -> ServidorFalso.Respuesta(302, cabecera = "Location: https://www.instagram.com/reel/$CODIGO/?igsh=1")
            // Las galletas de Instagram no van al servidor de los videos.
            p.ruta == "/scontent.cdninstagram.com/chico.mp4?a=1" && p.galletas.isEmpty() -> ServidorFalso.Respuesta(200, "video")
            else -> ServidorFalso.Respuesta(403)
        }
    }

    @After fun cerrar() { servidor.cerrar(); destino.delete() }

    private fun medio(producto: String) = """{"data":{"xig_polaris_media":{"if_not_gated_logged_out":$producto}}}"""
    private val videos = """"has_audio":true,"video_versions":[{"width":360,"url":"https://scontent.cdninstagram.com/bajo.mp4"},{"width":1080,"url":"https://scontent.cdninstagram.com/grande.mp4"},{"width":720,"url":"https://scontent.cdninstagram.com/chico.mp4?a=1"}]"""
    private val bueno = """{"caption":{"text":"#reel\nMi gato canta #gato\nmás texto"},"user":{"username":"gato"},$videos}"""

    @Test fun `trae un reel desde un enlace de compartir`() {
        consulta = ServidorFalso.Respuesta(200, medio(bueno))
        val a = instagram.buscar(enlaceInstagram("https://www.instagram.com/share/reel/BAabc/")!!)
        assertEquals("Mi gato canta", a.titulo)
        assertEquals("primero el de 720", listOf("https://scontent.cdninstagram.com/chico.mp4?a=1", "https://scontent.cdninstagram.com/bajo.mp4", "https://scontent.cdninstagram.com/grande.mp4"), a.direcciones)
        instagram.bajar(a, destino) { true }
        assertEquals("video", destino.readText())
        assertTrue("no hizo falta el navegador", pedidos.none { it.startsWith("navegador") })
    }

    @Test fun `si no responde la consulta, lee la pagina`() {
        consulta = ServidorFalso.Respuesta(401, "{}")
        pagina = ServidorFalso.Respuesta(200, """<script type="application/json" data-sjs>{"a":1}</script><script type="application/json" data-content-len="9" data-sjs>{"require":[["x",[{"__bbox":{"result":${medio(bueno)}}}]]]}</script>""")
        assertEquals("Mi gato canta", instagram.buscar("https://www.instagram.com/reel/$CODIGO/").titulo)
    }

    @Test fun `si la app no puede, prueba con el navegador`() {
        consulta = ServidorFalso.Respuesta(302, cabecera = "Location: https://www.instagram.com/accounts/login/")
        navegador = "[${medio(bueno)}]"
        assertEquals(3, instagram.buscar("https://www.instagram.com/reel/$CODIGO/").direcciones.size)
        assertEquals("navegador https://www.instagram.com/p/$CODIGO/ 2913440072144448240", pedidos.last())
    }

    @Test fun `en una publicacion con varias fotos usa el primer video con sonido`() {
        consulta = ServidorFalso.Respuesta(200, medio("""{"user":{"username":"ana"},"carousel_media":[{"image_versions2":{}},{"has_audio":false,"video_versions":[{"url":"https://a.b/mudo"}]},{$videos}]}"""))
        val a = instagram.buscar("https://www.instagram.com/p/$CODIGO/")
        assertEquals("Instagram de ana", a.titulo)
        assertEquals("https://scontent.cdninstagram.com/chico.mp4?a=1", a.direcciones[0])
    }

    @Test fun `explica por que no se puede`() {
        fun mensaje() = assertThrows(IOException::class.java) { instagram.buscar("https://www.instagram.com/p/$CODIGO/") }.message
        assertEquals("Instagram pide iniciar sesión para ver ese video. Prueba más tarde o con otro", mensaje())
        pagina = ServidorFalso.Respuesta(200, "<html></html>")
        assertEquals("Instagram no dejó ver ese video. Puede ser privado o ya no existir", mensaje())
        navegador = Instagram.PIDE_INGRESAR
        assertEquals("Instagram pide iniciar sesión para ver ese video. Prueba más tarde o con otro", mensaje())
        consulta = ServidorFalso.Respuesta(200, medio("""{"image_versions2":{}}"""))
        assertEquals("Esa publicación de Instagram no tiene video", mensaje())
        consulta = ServidorFalso.Respuesta(200, medio("""{"has_audio":false,"video_versions":[{"url":"https://a.b/mudo"}]}"""))
        assertEquals("sin sonido también sirve", listOf("https://a.b/mudo"), instagram.buscar("https://www.instagram.com/p/$CODIGO/").direcciones)
    }

    @Test fun `reconoce enlaces de Instagram y su numero`() {
        for (t in listOf(
            "https://www.instagram.com/reel/$CODIGO/?igsh=MWx4", "Mira https://instagram.com/p/$CODIGO", "https://www.instagram.com/reels/$CODIGO/",
            "https://www.instagram.com/gato.uno/reel/$CODIGO/", "https://www.instagram.com/tv/$CODIGO/",
        )) { assertTrue(t, enlaceInstagram(t)!!.endsWith("/$CODIGO/")); assertTrue(enlaceDeVideo(t) != null) }
        for (t in listOf("instagram gracioso", "https://www.instagram.com/gato/", "https://www.instagram.com/reels/audio/123/", "https://www.instagram.com/stories/gato/123/", "")) assertEquals(t, null, enlaceInstagram(t))
        // Pareja publicada en las pruebas de yt-dlp.
        assertEquals("482584233761418119", Instagram.numeroDe("aye83DjauH"))
    }

    private companion object { const val CODIGO = "Chunk8-jurw" }
}
