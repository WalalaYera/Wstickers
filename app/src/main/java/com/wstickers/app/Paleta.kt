package com.wstickers.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Tono (0 a 360) y viveza (0 a 1) de un color; la claridad la fija cada rol para que siempre se lea. */
class Tono(val h: Double, val v: Double)

enum class Paleta(
    val nombre: String,
    val cuerpo: Tono,
    val uno: Tono,
    val dos: Tono,
    val tres: Tono = cuerpo,
    val pantalla: Double = cuerpo.h,
) {
    ORIGINAL("Original", Tono(90.0, .35), Tono(33.0, 1.0), Tono(80.0, 1.0), Tono(188.0, 1.0), 118.0),
    BOSQUE("Bosque y naranjo", Tono(155.0, .75), Tono(155.0, .75), Tono(55.0, 1.0)),
    OCEANO("Océano y coral", Tono(232.0, .9), Tono(232.0, .9), Tono(30.0, 1.0)),
    INDIGO("Índigo y ámbar", Tono(274.0, 1.0), Tono(274.0, 1.0), Tono(80.0, 1.0)),
    CIRUELA("Ciruela y menta", Tono(338.0, .95), Tono(338.0, .95), Tono(170.0, .8)),
    VINO("Vino y dorado", Tono(12.0, .9), Tono(12.0, .9), Tono(88.0, .9)),
    GRAFITO("Grafito y turquesa", Tono(260.0, .15), Tono(260.0, .15), Tono(195.0, .9)),
    CORAL("Coral", Tono(36.0, 1.0), Tono(36.0, 1.0), Tono(36.0, 1.0)),
}

/** Una tecla: cara, costado y letra. Colores ARGB. */
data class ColorTecla(val cara: Int, val costado: Int, val letra: Int)

data class Colores(
    val oscuro: Boolean,
    val cuerpo: Int, val pozo: Int, val tecla: Int, val teclaCostado: Int, val tinta: Int,
    val brillo: Int, val borde: Int, val rejilla: Int, val tarjeta: Int, val surco: Int,
    val lcd: Int, val lcdTinta: Int, val lcdApagado: Int,
    val uno: ColorTecla, val dos: ColorTecla, val tres: ColorTecla,
) {
    fun familia(n: Int) = when (n) { 1 -> uno; 2 -> dos; else -> tres }
}

private const val BLANCO = -1

/** OKLCH a sRGB. Si el color no existe en pantalla, baja la viveza hasta que exista. */
fun oklch(l: Double, c0: Double, grados: Double): Int {
    val h = grados * PI / 180
    var c = c0
    while (true) {
        val a = c * cos(h)
        val b = c * sin(h)
        val x = (l + .3963377774 * a + .2158037573 * b).pow(3)
        val y = (l - .1055613458 * a - .0638541728 * b).pow(3)
        val z = (l - .0894841775 * a - 1.291485548 * b).pow(3)
        val rgb = doubleArrayOf(
            4.0767416621 * x - 3.3077115913 * y + .2309699292 * z,
            -1.2684380046 * x + 2.6097574011 * y - .3413193965 * z,
            -.0041960863 * x - .7034186147 * y + 1.707614701 * z,
        )
        if (c <= 0 || rgb.all { it > -.0005 && it < 1.0005 }) {
            return rgb.fold(0xFF) { acc, v ->
                val k = v.coerceIn(0.0, 1.0)
                val s = if (k <= .0031308) 12.92 * k else 1.055 * k.pow(1 / 2.4) - .055
                (acc shl 8) or (s * 255).roundToInt()
            }
        }
        c -= .002
    }
}

fun coloresDe(p: Paleta, oscuro: Boolean, negro: Boolean): Colores {
    fun cu(l: Double, c: Double) = oklch(l, c * p.cuerpo.v, p.cuerpo.h)
    fun u(l: Double, c: Double) = oklch(l, c * p.uno.v, p.uno.h)
    fun d(l: Double, c: Double) = oklch(l, c * p.dos.v, p.dos.h)
    fun t(l: Double, c: Double) = oklch(l, c * p.tres.v, p.tres.h)
    val propio = p.tres.h != p.cuerpo.h
    val k = if (propio) .085 else .06
    val claro3 = oscuro || propio
    val uno = ColorTecla(u(.5, .165), u(.33, .11), BLANCO)
    val dos = ColorTecla(d(.78, .145), d(.55, .115), d(.24, .05))
    val tres = ColorTecla(t(if (claro3) .44 else .36, k), t(if (claro3) .29 else .22, k * .7), BLANCO)
    fun n(siNegro: Double, siNo: Double) = if (negro) siNegro else siNo
    return if (!oscuro) Colores(
        oscuro = false,
        cuerpo = cu(.84, .045), pozo = cu(.73, .05), tecla = cu(.955, .015), teclaCostado = cu(.63, .045),
        tinta = cu(.25, .04), brillo = BLANCO, borde = cu(.93, .03), rejilla = cu(.5, .04),
        tarjeta = cu(.9, .035), surco = cu(.33, .03),
        lcd = oklch(.755, .06, p.pantalla), lcdTinta = oklch(.24, .04, p.pantalla), lcdApagado = oklch(.63, .055, p.pantalla),
        uno = uno, dos = dos, tres = tres,
    ) else Colores(
        oscuro = true,
        cuerpo = if (negro) 0xFF shl 24 else cu(.27, .035),
        pozo = cu(n(.16, .2), n(.025, .03)), tecla = cu(n(.3, .4), .04), teclaCostado = cu(n(.18, .16), .03),
        tinta = cu(.95, .012), brillo = cu(n(.42, .53), .045), borde = cu(n(.22, .37), .035),
        rejilla = cu(n(.42, .58), .04), tarjeta = cu(n(.2, .33), .035), surco = cu(.12, .02),
        lcd = d(.8, .125), lcdTinta = d(.22, .05), lcdApagado = d(.67, .1),
        uno = uno, dos = dos, tres = tres,
    )
}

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
