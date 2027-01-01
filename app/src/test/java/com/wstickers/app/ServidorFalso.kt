package com.wstickers.app

import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread

/** Responde en este computador en lugar de un sitio de verdad. La ruta parte con el nombre del sitio original. */
class ServidorFalso(private val atender: (Pedido) -> Respuesta) {
    class Pedido(val ruta: String, val cabeceras: Map<String, String>, val formulario: String = "") { val galletas get() = cabeceras["cookie"].orEmpty() }
    class Respuesta(val codigo: Int, val cuerpo: String = "", val cabecera: String = "")

    private val puerto = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    fun abrir(direccion: String): HttpURLConnection {
        val u = URL(direccion)
        return URL("http://127.0.0.1:${puerto.localPort}/${u.host}${u.file}").openConnection(Proxy.NO_PROXY) as HttpURLConnection
    }

    init {
        thread(isDaemon = true) {
            while (!puerto.isClosed) try {
                puerto.accept().use { s ->
                    val lector = s.getInputStream().bufferedReader()
                    val lineas = generateSequence { lector.readLine()?.ifEmpty { null } }.toList()
                    val cabeceras = lineas.drop(1).associate { it.substringBefore(": ").lowercase() to it.substringAfter(": ") }
                    val formulario = String(CharArray(cabeceras["content-length"]?.toInt() ?: 0) { lector.read().toChar() })
                    val r = atender(Pedido(lineas[0].split(' ')[1], cabeceras, formulario))
                    val cuerpo = r.cuerpo.toByteArray()
                    val extra = if (r.cabecera.isEmpty()) "" else r.cabecera + "\r\n"
                    s.getOutputStream().write("HTTP/1.1 ${r.codigo} X\r\n${extra}Content-Length: ${cuerpo.size}\r\nConnection: close\r\n\r\n".toByteArray() + cuerpo)
                }
            } catch (_: IOException) {
            }
        }
    }

    fun cerrar() = puerto.close()
}
