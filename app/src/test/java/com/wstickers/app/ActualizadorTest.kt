package com.wstickers.app

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActualizadorTest {
    private val raiz = DIRECCION_DE_VERSIONES.removePrefix("https:/").trimEnd('/')
    private var respuesta = ServidorFalso.Respuesta(404)
    private val servidor = ServidorFalso {
        when (it.ruta) {
            "$raiz/version.json" -> respuesta
            "$raiz/Wstickers-0.6.apk" -> ServidorFalso.Respuesta(200, "apk nuevo")
            else -> ServidorFalso.Respuesta(500)
        }
    }
    private val red = Actualizador(servidor::abrir)
    private val destino = File.createTempFile("nueva", ".apk")
    private fun con(contenido: String): ServidorFalso.Respuesta {
        val huella = MessageDigest.getInstance("SHA-256").digest(contenido.toByteArray()).joinToString("") { "%02x".format(it) }
        return ServidorFalso.Respuesta(200, """{"numero":"0.6","archivo":"Wstickers-0.6.apk","bytes":${contenido.length},"sha256":"$huella"}""")
    }

    @After fun cerrar() { servidor.cerrar(); destino.delete() }

    @Test fun `encuentra y baja la ultima version`() {
        respuesta = con("apk nuevo")
        val v = red.ultima()!!
        assertEquals("0.6", v.numero)
        red.bajar(v, destino) { true }
        assertEquals("apk nuevo", destino.readText())
    }

    @Test fun `no acepta una descarga incompleta`() {
        respuesta = con("otro apk más largo")
        assertThrows(IOException::class.java) { red.bajar(red.ultima()!!, destino) { true } }
    }

    @Test fun `sin versiones publicadas no falla`() = assertEquals(null, red.ultima())

    @Test fun `compara versiones por numero`() {
        for ((a, b) in listOf("0.6" to "0.5", "0.10" to "0.9", "0.5.1" to "0.5", "1.0" to "0.99")) { assertTrue(esPosterior(a, b)); assertFalse(esPosterior(b, a)) }
        assertFalse(esPosterior("0.5", "0.5"))
        assertFalse(esPosterior("0.5.0", "0.5"))
    }
}
