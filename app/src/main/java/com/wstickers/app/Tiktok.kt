package com.wstickers.app

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import org.json.JSONObject

/** El enlace de TikTok que venga dentro de un texto compartido, o null. */
fun enlaceTiktok(texto: String): String? = Regex(
    """(?:https?://)?((?:(?:vm|vt)\.tiktok\.com/|(?:www\.)?tiktok\.com/t/)\w+|(?:www\.|m\.)?tiktok\.com/(?:@[\w.-]*/(?:video|photo)/|v/|embed/(?:v2/)?)\d+)""",
).find(texto)?.let { "https://${it.groupValues[1]}" }

/**
 * Trae un video de TikTok (MP4). TikTok no ofrece esto a otras apps:
 * los datos salen de la página del video, igual que en yt-dlp, y puede dejar de funcionar si la cambian.
 */
class Tiktok(abrir: (String) -> HttpURLConnection = ::conexion) : SitioDeVideos("TikTok", "tiktok.com", "/login", abrir) {
    fun buscar(enlace: String): VideoHallado = conMensajes {
        val pagina = "https://www.tiktok.com/@_/video/${numero(enlace)}"
        val html = leer(pagina)
        // A veces TikTok manda antes una prueba que el navegador resuelve solo.
        val datos = datosDe(html) ?: run { resolverPrueba(html); datosDe(leer(pagina)) }
            ?: throw IOException("TikTok no dejó ver el video. Prueba de nuevo más tarde")
        val detalle = datos.optJSONObject("webapp.video-detail")
        val video = detalle?.optJSONObject("itemInfo")?.optJSONObject("itemStruct")
        when (val estado = detalle?.optInt("statusCode") ?: 0) {
            0 -> if (video == null) throw IOException("TikTok cambió algo y la app necesita actualizarse")
            10216, 10222 -> throw IOException("Ese TikTok es privado")
            10204 -> throw IOException("Ese TikTok no está disponible")
            else -> throw IOException("Ese TikTok no está disponible ($estado)")
        }
        val direcciones = direccionesDe(video!!)
        if (direcciones.isEmpty()) {
            throw IOException(if (video.has("imagePost")) "Ese TikTok es de fotos, no de video" else if (video.optBoolean("isContentClassified")) "TikTok pide iniciar sesión para ver ese video" else "Ese TikTok no tiene un video que se pueda bajar")
        }
        VideoHallado(tituloDe(video), direcciones)
    }

    /** El número del video. Los enlaces cortos lo dicen al redirigir. */
    private fun numero(enlace: String): String {
        var actual = enlace
        repeat(6) {
            NUMERO.find(actual)?.let { return it.groupValues[1] }
            val c = pedir(actual, "facebookexternalhit/1.1")
            try {
                c.responseCode
                actual = c.getHeaderField("Location")?.let { URL(URL(actual), it).toString() }
                    ?: throw IOException("Ese enlace de TikTok no lleva a un video")
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Ese enlace de TikTok no lleva a un video")
    }

    /** La prueba consiste en encontrar el número que, unido a un texto, da cierta huella SHA-256. */
    private fun resolverPrueba(html: String) {
        fun clase(id: String): String? = Regex("""<[^>]*\bid="$id"[^>]*>""").find(html)?.value
            ?.let { Regex("""\bclass="([^"]*)"""").find(it) }?.groupValues?.get(1)
        val sinPrueba = "TikTok no dejó ver el video. Prueba de nuevo más tarde"
        val prueba = clase("cs") ?: throw IOException(sinPrueba)
        val nombre = clase("wci") ?: throw IOException(sinPrueba)
        try {
            val datos = JSONObject(decodificar(prueba).decodeToString())
            val v = datos.getJSONObject("v")
            val buscada = decodificar(v.getString("c"))
            val base = MessageDigest.getInstance("SHA-256").apply { update(decodificar(v.getString("a"))) }
            val n = (0..1_000_000).firstOrNull { i ->
                (base.clone() as MessageDigest).digest(i.toString().toByteArray()).contentEquals(buscada)
            } ?: throw IOException(sinPrueba)
            datos.put("d", codificar(n.toString()))
            galletas[nombre] = codificar(datos.toString().replace("\\/", "/"))
            val otro = clase("rci")
            val valor = clase("rs")
            if (!otro.isNullOrEmpty() && !valor.isNullOrEmpty()) galletas[otro] = valor
        } catch (e: IllegalArgumentException) {
            throw IOException(sinPrueba, e)
        }
    }

    private fun decodificar(s: String) = Base64.getDecoder().decode(s.trimEnd('=').let { it + "=".repeat((4 - it.length % 4) % 4) })
    private fun codificar(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

    private fun datosDe(html: String): JSONObject? =
        Regex("""<script[^>]+\bid="__UNIVERSAL_DATA_FOR_REHYDRATION__"[^>]*>""").find(html)
            ?.let { html.substring(it.range.last + 1).substringBefore("</script>") }
            ?.let { JSONObject(it).optJSONObject("__DEFAULT_SCOPE__") }

    private fun direccionesDe(item: JSONObject): List<String> {
        val todas = mutableListOf<String>()
        item.optJSONObject("video")?.let { v ->
            todas += v.optString("playAddr")
            val calidades = v.optJSONArray("bitrateInfo")
            for (i in 0 until (calidades?.length() ?: 0)) {
                val urls = calidades!!.optJSONObject(i)?.optJSONObject("PlayAddr")?.optJSONArray("UrlList")
                for (j in 0 until (urls?.length() ?: 0)) todas += urls!!.optString(j)
            }
            todas += v.optString("downloadAddr")
        }
        return todas.filter(::sirve).distinct()
    }

    // Las de www.tiktok.com llegan rotas y las hvc1 a veces vienen sin audio.
    private fun sirve(d: String) = d.startsWith("https://") && URL(d).host != "www.tiktok.com" && "/media-video-hvc1/" !in d

    private fun tituloDe(item: JSONObject): String {
        return sinEtiquetas(item.optString("desc")).ifEmpty { "TikTok de " + item.optJSONObject("author")?.optString("nickname").orEmpty().ifEmpty { "alguien" } }
    }

    private companion object {
        val NUMERO = Regex("""/(?:video|photo|v|embed|embed/v2)/(\d+)""")
    }
}
