package com.wstickers.app

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.os.ParcelFileDescriptor
import java.io.File
import org.json.JSONObject

open class Sticker(val archivo: String, val nombre: String, val emojis: List<String>, val sonido: String?, private val carpeta: String) {
    open val ruta get() = "paquetes/$carpeta/$archivo"
    open val rutaSonido get() = sonido?.let { "paquetes/$carpeta/$it" }

    open fun abrir(context: Context): AssetFileDescriptor = abrirRuta(context, ruta)
}

/** Las rutas que parten con «/» son archivos del teléfono; las demás están dentro del APK. */
fun abrirRuta(context: Context, ruta: String): AssetFileDescriptor {
    if (!ruta.startsWith("/")) return context.assets.openFd(ruta)
    val f = File(ruta)
    return AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, f.length())
}

fun leerRuta(context: Context, ruta: String): ByteArray = abrirRuta(context, ruta).use { a -> a.createInputStream().use { it.readBytes() } }

/** El mismo sticker otra vez, con otro nombre y otros bytes, para que WhatsApp no lo tome por repetido. */
class Copia(private val de: Sticker, private val numero: Int) :
    Sticker("copia-$numero-${de.archivo}", de.nombre, de.emojis, de.sonido?.let { "copia-$numero-$it" }, "") {
    override val ruta get() = de.ruta
    override val rutaSonido get() = de.rutaSonido

    override fun abrir(context: Context): AssetFileDescriptor {
        val f = File(File(context.filesDir, "copias").apply { mkdirs() }, archivo)
        synchronized(Copia) {
            // El original no cambia nunca bajo el mismo nombre; los del APK sí pueden, al actualizar la app.
            val bytes = leerRuta(context, ruta)
            if (!f.exists() || (!ruta.startsWith("/") && f.length() != bytes.size.toLong())) {
                // Se escribe aparte y se renombra: WhatsApp nunca encuentra un archivo a medias.
                val aparte = File(f.path + ".tmp").apply { writeBytes(Webp.variar(bytes, numero)) }
                check(aparte.renameTo(f)) { "No se pudo escribir $archivo" }
            }
        }
        return AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, f.length())
    }

    companion object {
        /** El último cuadro dura [ms] milisegundos más. La imagen no se toca. */
        fun alargar(webp: ByteArray, ms: Int): ByteArray {
            fun n(i: Int, k: Int) = (0 until k).fold(0) { t, j -> t or ((webp[i + j].toInt() and 0xFF) shl (8 * j)) }
            var i = 12
            var ultimo = -1
            while (i + 8 <= webp.size) {
                if (String(webp, i, 4, Charsets.US_ASCII) == "ANMF") ultimo = i + 20
                val largo = n(i + 4, 4)
                i += 8 + largo + largo % 2
            }
            require(ultimo > 0) { "No es un WebP animado" }
            val dura = n(ultimo, 3) + ms
            return webp.copyOf().also { for (k in 0..2) it[ultimo + k] = (dura shr (8 * k)).toByte() }
        }
    }
}

class Paquete(
    val id: String, val nombre: String, val rutaIcono: String, val animado: Boolean, val version: String, val stickers: List<Sticker>,
    val autor: String = "Wstickers",
    /** Hecho en la app por la persona: se puede cambiar. */
    val propio: Boolean = false,
) {
    val icono get() = "icono.png"
    val conSonido get() = stickers.any { it.sonido != null }
    val vuelta get() = version.toIntOrNull() ?: 1

    /** Como lo recibe WhatsApp, que pide 3 o más: mientras haya menos, se repite el primero. */
    fun completo() = Paquete(
        id, nombre, rutaIcono, animado, version,
        stickers + List((MisStickers.MINIMO - stickers.size).coerceAtLeast(0)) { Copia(stickers[0], it + 1) }, autor, propio,
    )

    /** Abre [archivo], o null si no es del paquete: lo que no está en la lista no se entrega a nadie. */
    fun abrir(context: Context, archivo: String): AssetFileDescriptor? {
        if (archivo == icono) return abrirRuta(context, rutaIcono)
        stickers.find { it.archivo == archivo }?.let { return it.abrir(context) }
        return stickers.find { it.sonido == archivo }?.rutaSonido?.let { abrirRuta(context, it) }
    }
}

/** Los paquetes que vienen con la app. Al cambiar el contenido de uno hay que subir su versión, o WhatsApp no lo actualiza. */
object Paquetes {
    private val INCLUIDOS = listOf("el-pato" to "2", "el-pato-y-sus-amigos" to "2", "prueba-con-sonido" to "1")

    @Volatile private var leidos: List<Paquete>? = null

    fun incluidos(context: Context): List<Paquete> = leidos ?: INCLUIDOS.map { (id, version) -> leer(context, id, version) }.also { leidos = it }

    /** Todo lo que WhatsApp puede pedir. */
    fun ofrecidos(context: Context) = listOfNotNull(MisStickers(context).paraWhatsApp()) + MisPaquetes(context).paraWhatsApp() + incluidos(context)

    private fun leer(context: Context, id: String, version: String): Paquete {
        val o = JSONObject(context.assets.open("paquetes/$id/paquete.json").use { it.readBytes().decodeToString() })
        val lista = o.getJSONArray("stickers")
        return Paquete(
            id, o.getString("nombre"), "paquetes/$id/icono.png", o.getBoolean("animado"), version,
            List(lista.length()) { i ->
                val s = lista.getJSONObject(i)
                val e = s.getJSONArray("emojis")
                Sticker(s.getString("archivo"), s.getString("nombre"), List(e.length(), e::getString), s.optString("sonido").ifEmpty { null }, id)
            },
        )
    }
}
