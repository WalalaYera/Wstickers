package com.wstickers.app

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONException
import org.json.JSONObject

/** Dónde están los instalables: la rama «descargas» del repositorio público. La app no lleva ninguna credencial. */
const val DIRECCION_DE_VERSIONES = "https://raw.githubusercontent.com/WalalaYera/Wstickers/descargas/"

/** Lee en version.json cuál es la última versión publicada y baja su APK. */
class Actualizador(private val abrir: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection }) {
    class Version(val numero: String, val apk: String, val bytes: Long, val sha256: String)

    /** La última versión, o null si no hay ninguna publicada. */
    fun ultima(): Version? = conMensajes {
        val c = pedir(DIRECCION_DE_VERSIONES + "version.json")
        try {
            when (c.responseCode) {
                200 -> {}
                404 -> return@conMensajes null
                else -> throw IOException("GitHub no respondió bien (error ${c.responseCode})")
            }
            val v = JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
            Version(v.getString("numero"), DIRECCION_DE_VERSIONES + v.getString("archivo"), v.getLong("bytes"), v.getString("sha256"))
        } finally {
            c.disconnect()
        }
    }

    fun bajar(v: Version, destino: File, avance: (Float) -> Boolean) = conMensajes {
        val c = pedir(v.apk)
        try {
            if (c.responseCode != 200) throw IOException("No se pudo bajar la actualización (error ${c.responseCode})")
            var van = 0L
            val huella = MessageDigest.getInstance("SHA-256")
            val b = ByteArray(64 * 1024)
            c.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    while (true) {
                        val n = entrada.read(b)
                        if (n < 0) break
                        salida.write(b, 0, n)
                        huella.update(b, 0, n)
                        van += n
                        if (!avance((van.toFloat() / v.bytes).coerceAtMost(1f))) throw java.io.InterruptedIOException()
                    }
                }
            }
            if (huella.digest().joinToString("") { "%02x".format(it) } != v.sha256) throw IOException("La descarga llegó incompleta. Prueba de nuevo")
        } finally {
            c.disconnect()
        }
    }

    private fun pedir(direccion: String) = abrir(direccion).apply {
        connectTimeout = 15_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "Wstickers")
        useCaches = false
    }

    private fun <T> conMensajes(que: () -> T): T = try {
        que()
    } catch (e: JSONException) {
        throw IOException("GitHub respondió algo inesperado", e)
    } catch (e: java.net.UnknownHostException) {
        throw IOException("No hay conexión con GitHub", e)
    } catch (e: java.net.SocketException) {
        throw IOException("No hay conexión con GitHub", e)
    } catch (e: javax.net.ssl.SSLException) {
        throw IOException("No hay conexión con GitHub", e)
    } catch (e: java.net.SocketTimeoutException) {
        throw IOException("GitHub tardó demasiado en responder", e)
    }
}

/** Si [nueva] es posterior a [actual]: 0.10 va después de 0.9. */
fun esPosterior(nueva: String, actual: String): Boolean {
    fun partes(v: String) = v.split('.').map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val a = partes(nueva)
    val b = partes(actual)
    for (i in 0 until maxOf(a.size, b.size)) {
        val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (d != 0) return d > 0
    }
    return false
}
