package com.wstickers.app

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONException

/** Un video encontrado: su título y las direcciones desde donde se puede bajar, de la mejor a la peor. */
class VideoHallado(val titulo: String, val direcciones: List<String>)

fun conexion(direccion: String) = URL(direccion).openConnection() as HttpURLConnection

/** Lo que tienen en común los sitios cuyos datos salen de la página del video, como si se abriera en un navegador. */
abstract class SitioDeVideos(
    private val nombre: String, private val dominio: String, private val rutaDeIngreso: String, private val abrir: (String) -> HttpURLConnection,
) {
    protected val galletas = mutableMapOf<String, String>()

    /** Prueba las direcciones en orden hasta que una funcione. */
    fun bajar(a: VideoHallado, destino: File, avance: (Float) -> Boolean) = conMensajes {
        var codigo = 0
        for (d in a.direcciones) {
            val c = pedir(d)
            try {
                codigo = c.responseCode
                if (codigo != 200) continue
                val total = c.contentLengthLong
                if (total > MAXIMO_VIDEO) throw IOException("Ese video es demasiado largo para bajarlo. Prueba con uno más corto")
                var van = 0L
                val b = ByteArray(64 * 1024)
                c.inputStream.use { entrada ->
                    destino.outputStream().use { salida ->
                        while (true) {
                            val n = entrada.read(b)
                            if (n < 0) break
                            salida.write(b, 0, n)
                            van += n
                            if (!avance(if (total > 0) van.toFloat() / total else 0f)) throw java.io.InterruptedIOException()
                        }
                    }
                }
                if (van > 0 && (total <= 0 || van == total)) return@conMensajes
            } finally {
                c.disconnect()
            }
        }
        throw IOException("$nombre no dejó bajar el video (error $codigo)")
    }

    protected fun <T> conMensajes(que: () -> T): T = try {
        que()
    } catch (e: JSONException) {
        throw IOException("$nombre cambió algo y la app necesita actualizarse", e)
    } catch (e: java.net.UnknownHostException) {
        throw IOException("No hay conexión con $nombre", e)
    } catch (e: java.net.SocketException) {
        throw IOException("No hay conexión con $nombre", e)
    } catch (e: javax.net.ssl.SSLException) {
        throw IOException("No hay conexión con $nombre", e)
    } catch (e: java.net.SocketTimeoutException) {
        throw IOException("$nombre tardó demasiado en responder", e)
    }

    /** El texto de una página. Sigue las redirecciones, salvo la que pide iniciar sesión. */
    protected fun leer(direccion: String): String {
        var actual = direccion
        repeat(6) {
            val c = pedir(actual)
            try {
                val codigo = c.responseCode
                if (codigo in 300..399) {
                    actual = URL(URL(actual), c.getHeaderField("Location") ?: throw IOException("$nombre no respondió bien")).toString()
                    if (URL(actual).path.startsWith(rutaDeIngreso)) throw PideIngresar("$nombre pide iniciar sesión para ver ese video")
                } else return texto(c)
            } finally {
                c.disconnect()
            }
        }
        throw IOException("$nombre no respondió bien")
    }

    protected fun texto(c: HttpURLConnection): String =
        (if (c.responseCode >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()

    /** Con [formulario], lo envía; si no, solo pide la dirección. */
    protected fun pedir(
        direccion: String, navegador: String = NAVEGADOR, cabeceras: Map<String, String> = emptyMap(), formulario: String? = null,
    ): HttpURLConnection {
        val anfitrion = URL(direccion).host
        val c = abrir(direccion)
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.instanceFollowRedirects = false
        c.setRequestProperty("User-Agent", navegador)
        c.setRequestProperty("Accept", "*/*")
        c.setRequestProperty("Accept-Language", "es-CL,es;q=0.9,en;q=0.8")
        c.setRequestProperty("Referer", "https://www.$dominio/")
        // Las galletas que dejó la página se muestran solo a su propio sitio.
        if (galletas.isNotEmpty() && (anfitrion == dominio || anfitrion.endsWith(".$dominio"))) {
            c.setRequestProperty("Cookie", galletas.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        for ((k, v) in cabeceras) c.setRequestProperty(k, v)
        if (formulario != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(formulario.toByteArray()) }
        }
        c.responseCode
        for ((clave, valores) in c.headerFields) if (clave.equals("Set-Cookie", true)) for (v in valores) {
            val par = v.substringBefore(';')
            if ('=' in par) galletas[par.substringBefore('=').trim()] = par.substringAfter('=').trim()
        }
        return c
    }

    protected fun sinEtiquetas(t: String) = t.replace(Regex("""#\S+"""), " ").replace(Regex("""\s+"""), " ").trim()

    protected class PideIngresar(m: String) : IOException(m)
}

private const val MAXIMO_VIDEO = 200L * 1024 * 1024

const val NAVEGADOR = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36"
