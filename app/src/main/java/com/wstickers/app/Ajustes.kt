package com.wstickers.app

import android.content.Context

enum class Tema(val nombre: String) { CLARO("Claro"), OSCURO("Oscuro"), SISTEMA("Automático") }

data class Ajustes(
    val tema: Tema = Tema.SISTEMA, val paleta: Paleta = Paleta.ORIGINAL, val vibrar: Boolean = true,
    /** Lleva los sonidos nuevos a un volumen parecido. */
    val parejo: Boolean = true,
    /** Con qué nombre firma los paquetes nuevos. */
    val autor: String = "",
)

class AjustesGuardados(context: Context) {
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    fun leer() = Ajustes(opcion("tema", Tema.SISTEMA), opcion("paleta", Paleta.ORIGINAL), prefs.getBoolean("vibrar", true), prefs.getBoolean("parejo", true), prefs.getString("autor", null).orEmpty())

    fun guardar(a: Ajustes) =
        prefs.edit().putString("tema", a.tema.name).putString("paleta", a.paleta.name).putBoolean("vibrar", a.vibrar)
            .putBoolean("parejo", a.parejo).putString("autor", a.autor).apply()

    fun busquedas(): List<String> = prefs.getString("busquedas", null).orEmpty().split('\n').filter { it.isNotBlank() }
    fun guardarBusquedas(b: List<String>) = prefs.edit().putString("busquedas", b.joinToString("\n")).apply()

    private inline fun <reified T : Enum<T>> opcion(clave: String, porDefecto: T): T =
        enumValues<T>().find { it.name == prefs.getString(clave, null) } ?: porDefecto
}
