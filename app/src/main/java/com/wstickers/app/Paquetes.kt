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

/** Un lugar vacío, para el WhatsApp que no acepta paquetes de menos de 3. */
class Vacio(private val numero: Int, private val animado: Boolean) :
    Sticker("vacio-$numero-${if (animado) "a" else "f"}.webp", "Vacío", listOf("⬜"), null, "") {
    override fun abrir(context: Context): AssetFileDescriptor {
        val f = File(File(context.filesDir, "vacios").apply { mkdirs() }, archivo)
        synchronized(Vacio) {
            if (!f.exists()) {
                // Se escribe aparte y se renombra: WhatsApp nunca encuentra un archivo a medias.
                val aparte = File(f.path + ".tmp").apply { writeBytes(Webp.vacio(numero, animado)) }
                check(aparte.renameTo(f)) { "No se pudo escribir $archivo" }
            }
        }
        return abrirRuta(context, f.path)
    }

    private companion object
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

    val corto get() = stickers.size in 1 until MisStickers.MINIMO

    /**
     * Como lo recibe WhatsApp. Su guía pide 3 o más, pero el mínimo lo decide su servidor: uno de menos va tal cual y,
     * solo si lo rechaza, se completa con vacíos ([rellenar]). La versión cambia para que WhatsApp vuelva a leerlo.
     */
    fun paraWhatsApp(rellenar: Boolean) = if (!corto) this else Paquete(
        id, nombre, rutaIcono, animado, version + if (rellenar) "-vacios" else "-solo",
        if (rellenar) stickers + List(MisStickers.MINIMO - stickers.size) { Vacio(it + 1, animado) } else stickers, autor, propio,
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
    private val INCLUIDOS = listOf("el-pato" to "2", "el-pato-y-sus-amigos" to "2", "prueba-con-sonido" to "2")

    @Volatile private var leidos: List<Paquete>? = null

    fun incluidos(context: Context): List<Paquete> = leidos ?: INCLUIDOS.map { (id, version) -> leer(context, id, version) }.also { leidos = it }

    /** Todo lo que puede pedir el WhatsApp [quien]. */
    fun ofrecidos(context: Context, quien: String? = null): List<Paquete> {
        val mis = MisStickers(context)
        val rellenar = quien != null && mis.rellena(quien)
        return (listOfNotNull(mis.paquete()) + MisPaquetes(context).todos().filter { it.stickers.isNotEmpty() }).map { it.paraWhatsApp(rellenar) } + incluidos(context)
    }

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
