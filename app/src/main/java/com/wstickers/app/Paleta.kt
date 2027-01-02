package com.wstickers.app

import kotlin.math.pow

/** El color que destaca. Todos llevan letra oscura encima. */
enum class Paleta(val nombre: String, val color: Int) {
    AMARILLO("Amarillo", 0xFFFFD02E.toInt()), NARANJO("Naranjo", 0xFFFFAB5C.toInt()), CORAL("Coral", 0xFFFF9C8F.toInt()), ROSA("Rosa", 0xFFFFA8D0.toInt()),
    LILA("Lila", 0xFFCDB4FF.toInt()), CELESTE("Celeste", 0xFF8ED0FF.toInt()), TURQUESA("Turquesa", 0xFF6FE0D2.toInt()), VERDE("Verde", 0xFFA5E37C.toInt()),
}

const val TINTA = 0xFF111110.toInt()
const val BLANCO = -1

/** Diseño «Limpio»: fondo, tinta y un solo color que destaca. Colores ARGB. */
data class Colores(
    val oscuro: Boolean,
    val fondo: Int, val tinta: Int, val gris: Int, val linea: Int, val suave: Int, val acento: Int,
) {
    val sobreAcento get() = TINTA
}

fun coloresDe(p: Paleta, oscuro: Boolean) =
    if (oscuro) Colores(true, TINTA, BLANCO, 0xFFB3B0A8.toInt(), 0xFF33322F.toInt(), 0xFF1E1D1B.toInt(), p.color)
    else Colores(false, BLANCO, TINTA, 0xFF66645E.toInt(), 0xFFE7E5DF.toInt(), 0xFFF4F2EC.toInt(), p.color)

/** Contraste según WCAG: 4,5 o más para que un texto normal se lea bien. */
fun contraste(a: Int, b: Int): Double {
    fun luz(c: Int): Double {
        fun f(v: Int): Double { val s = (v and 0xFF) / 255.0; return if (s <= .03928) s / 12.92 else ((s + .055) / 1.055).pow(2.4) }
        return .2126 * f(c shr 16) + .7152 * f(c shr 8) + .0722 * f(c)
    }
    val x = luz(a)
    val y = luz(b)
    return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
}
