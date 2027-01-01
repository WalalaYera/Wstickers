package com.wstickers.app

import java.io.IOException
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** El enlace a un reel o publicación de Instagram que venga dentro de un texto compartido, o null. */
fun enlaceInstagram(texto: String): String? = Regex(
    """(?:https?://)?(?:www\.|m\.)?(instagram\.com/(?:share/(?:(?:p|reel|tv)/)?[\w-]+|(?:(?!share/)[\w.]+/)?(?:p|tv|reels?)/(?!audio/)[\w-]+))""",
).find(texto)?.let { "https://www.${it.groupValues[1]}/" }

/**
 * Trae un video público de Instagram (MP4). Instagram no ofrece esto a otras apps:
 * los datos se piden como lo hace su página, igual que en yt-dlp, y puede dejar de funcionar si la cambian.
 * Si no le responde a la app, [conNavegador] abre la página en el navegador del sistema y entrega lo que diga del video.
 */
class Instagram(
    abrir: (String) -> HttpURLConnection = ::conexion, private val conNavegador: (pagina: String, video: String) -> String? = { _, _ -> null },
) : SitioDeVideos("Instagram", "instagram.com", "/accounts/login", abrir) {

    fun buscar(enlace: String): VideoHallado = conMensajes {
        val codigo = codigoDe(enlace)
        val pagina = "https://www.instagram.com/p/$codigo/"
        val video = numeroDe(codigo)
        var pideIngresar = false
        fun intentar(que: () -> JSONObject?): JSONObject? = try {
            que()
        } catch (_: PideIngresar) { pideIngresar = true; null } catch (_: JSONException) { null }

        val medio = intentar { preguntar(pagina, video) }
            ?: intentar { enPagina(leer(pagina)) }
            ?: intentar { conNavegador(pagina, video)?.let { if (it == PIDE_INGRESAR) throw PideIngresar("") else buscarMedio(JSONArray(it)) } }
            // Instagram no distingue: puede ser privado, borrado, o que haya limitado las visitas sin cuenta.
            ?: throw IOException(
                if (pideIngresar) "Instagram pide iniciar sesión para ver ese video. Prueba más tarde o con otro"
                else "Instagram no dejó ver ese video. Puede ser privado o ya no existir",
            )
        val partes = medio.optJSONArray("carousel_media")?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) } ?: listOf(medio)
        val conVideo = partes.filter { direccionesDe(it).isNotEmpty() }
        if (conVideo.isEmpty()) throw IOException("Esa publicación de Instagram no tiene video")
        val elegido = conVideo.firstOrNull { it.optBoolean("has_audio", true) } ?: conVideo[0]
        VideoHallado(tituloDe(medio), direccionesDe(elegido))
    }

    /** El código de la publicación. Los enlaces de "share" lo dicen al redirigir. */
    private fun codigoDe(enlace: String): String {
        var actual = enlace
        repeat(6) {
            if ("/share/" !in actual) CODIGO.find(actual)?.let { return it.groupValues[1] }
            val c = pedir(actual)
            try {
                actual = c.getHeaderField("Location")?.let { URL(URL(actual), it).toString() }
                    ?: throw IOException("Ese enlace de Instagram no lleva a un video")
                if (URL(actual).path.startsWith("/accounts/login")) throw IOException("Instagram pide iniciar sesión para abrir ese enlace")
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Ese enlace de Instagram no lleva a un video")
    }

    /** Lo mismo que pregunta la página cuando la abre alguien sin cuenta. */
    private fun preguntar(pagina: String, video: String): JSONObject? {
        val inicio = leer("https://www.instagram.com/")
        val llave = LLAVES.firstNotNullOfOrNull { it.find(inicio) }?.groupValues?.get(1) ?: return null
        val propias = mapOf("X-IG-App-ID" to "936619743392459", "X-ASBD-ID" to "359341", "X-IG-WWW-Claim" to "0", "Origin" to "https://www.instagram.com")
        // Esta consulta deja la galleta que pide la siguiente.
        val permiso = pedir("https://www.instagram.com/api/v1/web/get_ruling_for_content/?content_type=MEDIA&target_id=$video", cabeceras = propias)
        try { texto(permiso) } finally { permiso.disconnect() }
        val c = pedir(
            "https://www.instagram.com/api/graphql",
            cabeceras = propias + mapOf("X-FB-Friendly-Name" to CONSULTA, "X-FB-LSD" to llave, "X-Requested-With" to "XMLHttpRequest", "Referer" to pagina) +
                (galletas["csrftoken"]?.let { mapOf("X-CSRFToken" to it) } ?: emptyMap()),
            formulario = formulario(llave, video),
        )
        try {
            if (c.responseCode in 300..399) throw PideIngresar("")
            return if (c.responseCode == 200) buscarMedio(JSONObject(texto(c))) else null
        } finally {
            c.disconnect()
        }
    }

    private fun enPagina(html: String): JSONObject? = DATOS.findAll(html).map { it.groupValues[1] }.filter { MEDIO in it }
        .firstNotNullOfOrNull { try { buscarMedio(JSONObject(it)) } catch (_: JSONException) { null } }

    /** La publicación, esté donde esté dentro de la respuesta. */
    private fun buscarMedio(x: Any?): JSONObject? = when (x) {
        is JSONObject -> x.optJSONObject(MEDIO)?.optJSONObject("if_not_gated_logged_out") ?: x.keys().asSequence().firstNotNullOfOrNull { buscarMedio(x.opt(it)) }
        is JSONArray -> (0 until x.length()).firstNotNullOfOrNull { buscarMedio(x.opt(it)) }
        else -> null
    }

    /** Primero el más grande que no pase de 720 de ancho: un sticker mide 512 y más no se notaría. */
    private fun direccionesDe(m: JSONObject): List<String> {
        val v = m.optJSONArray("video_versions") ?: return emptyList()
        return (0 until v.length()).mapNotNull(v::optJSONObject).sortedBy { val w = it.optInt("width", Int.MAX_VALUE); if (w <= 720) -w else w }
            .map { it.optString("url") }.filter { it.startsWith("https://") }.distinct()
    }

    private fun tituloDe(m: JSONObject): String =
        sinEtiquetas(m.optJSONObject("caption")?.optString("text").orEmpty().lineSequence().map(::sinEtiquetas).firstOrNull { it.isNotEmpty() }.orEmpty())
            .ifEmpty { "Instagram de " + m.optJSONObject("user")?.optString("username").orEmpty().ifEmpty { "alguien" } }

    companion object {
        private const val MEDIO = "xig_polaris_media"
        private const val CONSULTA = "PolarisLoggedOutDesktopWWWPostRootContentQuery"
        const val PIDE_INGRESAR = "INGRESAR"
        private val CODIGO = Regex("""/(?:p|tv|reels?)/([\w-]+)""")
        private val DATOS = Regex("""<script\b[^>]+\bdata-sjs[^>]*>(\{.+?\})</script>""", RegexOption.DOT_MATCHES_ALL)
        private val LLAVES = listOf(Regex("""\["LSD",\[\],\{"token":"([^"]+)""""), Regex("""<script\b[^>]*\bid="__eqmc"[^>]*>[^<]*?"l":"([^"]+)""""))
        private const val ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        /** El número de la publicación es su código leído en base 64. Los de cuentas privadas traen 28 letras de más. */
        fun numeroDe(codigo: String): String = (if (codigo.length > 28) codigo.dropLast(28) else codigo)
            .fold(BigInteger.ZERO) { n, c -> n * BigInteger.valueOf(64) + BigInteger.valueOf(ALFABETO.indexOf(c).toLong()) }.toString()

        private fun formulario(llave: String, video: String) = mapOf(
            "lsd" to llave, "fb_api_caller_class" to "RelayModern", "fb_api_req_friendly_name" to CONSULTA, "server_timestamps" to "true",
            "variables" to """{"media_id":"$video"}""", "doc_id" to "27130156389949648",
        ).entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }

        /**
         * Corre dentro de la página, en el navegador. Devuelve null mientras no haya nada; después, una lista con lo que la página
         * dice del video o, si no venía, con la respuesta a la misma pregunta que hace ella.
         */
        fun guion(video: String) = """(function(){
            if(location.pathname.indexOf('/accounts/login')===0)return '$PIDE_INGRESAR';
            var t=[].map.call(document.querySelectorAll('script[data-sjs]'),function(s){return s.textContent}).filter(function(s){return s.indexOf('$MEDIO')>=0&&s.indexOf('video_versions')>=0});
            if(t.length)return '['+t.join(',')+']';
            if(window.__wstickers)return window.__wstickers.r;
            var m=document.documentElement.innerHTML.match(/\["LSD",\[\],\{"token":"([^"]+)"/);
            if(!m)return null;
            window.__wstickers={r:null};
            var k=(document.cookie.match(/csrftoken=([^;]+)/)||[])[1],h={'Content-Type':'application/x-www-form-urlencoded','X-IG-App-ID':'936619743392459','X-ASBD-ID':'359341','X-FB-Friendly-Name':'$CONSULTA','X-FB-LSD':m[1]};
            if(k)h['X-CSRFToken']=k;
            var f=new URLSearchParams({lsd:m[1],fb_api_caller_class:'RelayModern',fb_api_req_friendly_name:'$CONSULTA',server_timestamps:'true',variables:JSON.stringify({media_id:'$video'}),doc_id:'27130156389949648'});
            fetch('/api/graphql',{method:'POST',headers:h,body:f}).then(function(r){return r.text()}).then(function(s){window.__wstickers.r='['+s+']'}).catch(function(){window.__wstickers.r='[]'});
            return null})()"""
    }
}
