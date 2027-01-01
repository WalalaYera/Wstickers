package com.wstickers.app

import android.content.Context

/**
 * El paquete que se arma eligiendo stickers de a uno. WhatsApp solo recibe paquetes, no stickers sueltos.
 */
class MisStickers(private val context: Context) {
    private val prefs = context.getSharedPreferences("mis-stickers", Context.MODE_PRIVATE)

    /** Los elegidos, del más nuevo al más viejo. */
    fun elegidos(): List<Sticker> {
        val todos = Paquetes.incluidos(context).flatMap { it.stickers }.associateBy { it.archivo }
        return prefs.getString("elegidos", null).orEmpty().split('|').mapNotNull(todos::get)
    }

    /** Devuelve false, sin cambiar nada, si no caben. */
    fun agregar(nuevos: List<Sticker>): Boolean {
        val lista = (nuevos + elegidos()).distinctBy { it.archivo }
        if (lista.size > MAXIMO) return false
        guardar(lista)
        return true
    }

    fun quitar(fuera: List<Sticker>) = guardar(elegidos().filter { s -> fuera.none { it.archivo == s.archivo } })

    private fun guardar(lista: List<Sticker>) = prefs.edit().putString("elegidos", lista.joinToString("|") { it.archivo }).apply()

    /** Null si no hay ninguno. */
    fun paquete(): Paquete? = armar(elegidos())

    private fun armar(lista: List<Sticker>) = if (lista.isEmpty()) null else Paquete(
        id(), "Mis stickers", "paquetes/relleno/icono.png", true, version(), lista,
    )

    /** Cambia cuando cambian los elegidos o su orden. El 3 sube cuando cambian los archivos: desde la 0.5 van sin etiqueta C2PA. */
    private fun version() = "3-" + Integer.toHexString(prefs.getString("elegidos", null).orEmpty().hashCode())

    /** WhatsApp no dice qué versión tiene: se recuerda la última que aceptó cada uno. */
    fun anotarEnviado(whatsapp: String, p: Paquete) = prefs.edit().putString(clave(whatsapp, p), enviada(whatsapp, p)).apply()
    private fun clave(whatsapp: String, p: Paquete) = if (es(p.id)) "enviado-$whatsapp" else "enviado-$whatsapp-${p.id}"

    private fun enviada(whatsapp: String, p: Paquete) = p.paraWhatsApp(rellena(whatsapp)).version

    /** Si ese WhatsApp rechazó un paquete de menos de 3. Se olvida cuando cambia de versión, por si ya los acepta. */
    fun rellena(whatsapp: String) = prefs.contains("rellena-$whatsapp")
    fun rellenar(w: WhatsApp) = prefs.edit().putString("rellena-${w.paquete}", w.version).commit()
    fun revisarRelleno(w: WhatsApp) {
        if (rellena(w.paquete) && prefs.getString("rellena-${w.paquete}", null) != w.version) prefs.edit().remove("rellena-${w.paquete}").commit()
    }

    private fun id() = prefs.getInt("vuelta", 1).let { if (it == 1) ID else "$ID-$it" }

    /** Desde ahora es otro paquete para WhatsApp, por si quedó trabado con el anterior. */
    fun empezarDeNuevo() = prefs.edit().putInt("vuelta", prefs.getInt("vuelta", 1) + 1).commit()

    /** Lo que se le está pidiendo a WhatsApp. Se guarda porque Android puede cerrar la app mientras WhatsApp está delante. */
    var pedido: Pair<String, String>?
        get() = prefs.getString("pedido", null)?.split('|')?.let { it[0] to it[1] }
        set(v) = prefs.edit().putString("pedido", v?.let { "${it.first}|${it.second}" }).apply()

    fun alDia(whatsapp: String, p: Paquete) = prefs.getString(clave(whatsapp, p), null) == enviada(whatsapp, p)

    companion object {
        const val ID = "mis-stickers"
        fun es(id: String) = id == ID || id.startsWith("$ID-")
        const val MINIMO = 3
        const val MAXIMO = 30
    }
}
