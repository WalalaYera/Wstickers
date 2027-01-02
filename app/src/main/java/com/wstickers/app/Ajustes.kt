package com.wstickers.app

import android.content.Context

enum class Tema(val nombre: String) { CLARO("Claro"), OSCURO("Oscuro"), SISTEMA("Automático") }

data class Ajustes(
    val tema: Tema = Tema.CLARO, val paleta: Paleta = Paleta.AMARILLO, val vibrar: Boolean = true,
    /** Lleva los sonidos nuevos a un volumen parecido. */
    val parejo: Boolean = true,
    /** Con qué nombre firma los paquetes nuevos. */
    val autor: String = "",
)

class AjustesGuardados(context: Context) {
    private val prefs = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    // Las claves son otras desde el diseño «Limpio» (0.12): todos parten viéndolo claro y amarillo, como es.
    fun leer() = Ajustes(opcion("aspecto", Tema.CLARO), opcion("acento", Paleta.AMARILLO), prefs.getBoolean("vibrar", true), prefs.getBoolean("parejo", true), prefs.getString("autor", null).orEmpty())

    fun guardar(a: Ajustes) =
        prefs.edit().putString("aspecto", a.tema.name).putString("acento", a.paleta.name).putBoolean("vibrar", a.vibrar)
            .putBoolean("parejo", a.parejo).putString("autor", a.autor).apply()

    fun busquedas(): List<String> = prefs.getString("busquedas", null).orEmpty().split('\n').filter { it.isNotBlank() }
    fun guardarBusquedas(b: List<String>) = prefs.edit().putString("busquedas", b.joinToString("\n")).apply()

    private inline fun <reified T : Enum<T>> opcion(clave: String, porDefecto: T): T =
        enumValues<T>().find { it.name == prefs.getString(clave, null) } ?: porDefecto
}
