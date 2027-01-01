package com.wstickers.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

enum class Letra(val nombre: String, val fuente: Int) {
    GORDA("Gorda", R.font.lilita_one), COMIC("Cómic", R.font.bangers), MEME("Meme", R.font.anton),
    PLUMON("Plumón", R.font.permanent_marker), CHICLE("Chicle", R.font.chewy), PINCEL("Pincel", R.font.caveat_brush),
    CURSIVA("Cursiva", R.font.pacifico), RETRO("Retro", R.font.shrikhand), ELEGANTE("Elegante", R.font.abril_fatface),
    ANCHA("Ancha", R.font.archivo_expanded), LETRERO("Letrero", R.font.bungee), SIMPLE("Simple", R.font.barlow_700),
    AMABLE("Amable", R.font.comic_neue), MAQUINA("Máquina", R.font.special_elite), PIXEL("Píxel", R.font.handjet),
    TERROR("Terror", R.font.creepster), GOTICA("Gótica", R.font.unifraktur), PINTURA("Pintura", R.font.wet_paint),
}

enum class Borde(val nombre: String) { GRUESO("Simple"), DOBLE("Doble"), SOMBRA("Sombra"), RELIEVE("Relieve"), NEON("Neón"), CARTEL("Cartel"), SIN("Ninguno") }

/** Dónde se apoya el texto. Al moverlo con el dedo pasa a LIBRE. */
enum class Lugar(val nombre: String) { ARRIBA("Arriba"), CENTRO("Centro"), ABAJO("Abajo"), LIBRE("Libre") }

/** Un color, o una mezcla que va de [a], arriba, hasta [b], abajo. */
data class Tinta(val a: Int, val b: Int = a) { val mezcla get() = a != b }

class ColorConNombre(val nombre: String, val tinta: Tinta)

private fun color(nombre: String, a: Long, b: Long = a) = ColorConNombre(nombre, Tinta((0xFF000000 or a).toInt(), (0xFF000000 or b).toInt()))

val COLORES_DE_TEXTO = listOf(
    color("Blanco", 0xFFFFFF), color("Gris claro", 0xC9CDD3), color("Gris", 0x7D838C), color("Negro", 0x141218), color("Café", 0x7A4526), color("Crema", 0xFFE9C4),
    color("Amarillo", 0xFFD02E), color("Dorado", 0xE2A11B), color("Naranjo", 0xFF8A1F), color("Coral", 0xFF7A5C), color("Rojo", 0xE5262B), color("Burdeo", 0x8C1430),
    color("Rosado", 0xFFA8CF), color("Fucsia", 0xFF2E9A), color("Lila", 0xC9A2FF), color("Violeta", 0x8B3FF0), color("Morado", 0x26124A), color("Azul marino", 0x123A7A),
    color("Azul", 0x1F6BFF), color("Celeste", 0x6FC3FF), color("Turquesa", 0x19C9C2), color("Menta", 0xA6F2CC), color("Verde", 0x58B947), color("Lima", 0xC6F031),
)

val MEZCLAS = listOf(
    color("Fuego", 0xFFE14A, 0xF0322B), color("Atardecer", 0xFFB347, 0xE0358C), color("Chicle", 0xFF8AD0, 0x8B5CFF), color("Mar", 0x7DF0E1, 0x1B62E8),
    color("Oro", 0xFFF3B0, 0xC98410), color("Plata", 0xFFFFFF, 0x8D95A3), color("Selva", 0xD9F25A, 0x1F8F4E), color("Galaxia", 0x58C7FF, 0x6A1FD0),
)

/**
 * Un texto del sticker. [x] e [y] son el centro, en lados del cuadrado, y valen solo si está LIBRE.
 * [talla] y [grosor] multiplican lo que la app elegiría sola. Sin [colorBorde] se usa uno que contraste.
 */
data class Frase(
    val texto: String = "", val letra: Letra = Letra.GORDA, val tinta: Tinta = COLORES_DE_TEXTO[0].tinta,
    val borde: Borde = Borde.GRUESO, val colorBorde: Int? = null, val grosor: Float = 1f,
    val lugar: Lugar = Lugar.ABAJO, val x: Float = .5f, val y: Float = .5f, val talla: Float = 1f, val giro: Float = 0f,
) {
    /** La misma frase dentro de lo que la app permite: el centro nunca sale del sticker, para no perderla. */
    fun dentro() = copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f), talla = talla.coerceIn(TALLA_MINIMA, TALLA_MAXIMA))

    companion object { const val TALLA_MINIMA = .3f; const val TALLA_MAXIMA = 3f; const val MAXIMO = 80 }
}

/** Una [Frase] ya medida. La vista previa y el sticker terminado la pintan con esto mismo. */
class Letrero(context: Context, private val f: Frase) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = context.resources.getFont(f.letra.fuente)
        textAlign = Paint.Align.CENTER
        strokeJoin = Paint.Join.ROUND
    }
    private val lineas: List<String>
    private val salto: Float
    private val primera: Float
    private val g: Float

    /** Lo que ocupa el texto sin girar, y cuánto sale su borde hacia cada lado. En píxeles del sticker. */
    val ancho: Float
    val alto: Float
    val margen: Float
    val cx: Float
    val cy: Float

    init {
        val (l, normal) = repartir(f.texto.trim())
        lineas = l
        val talla = normal * f.talla
        p.textSize = talla
        g = talla * .2f * f.grosor
        val m = p.fontMetrics
        salto = maxOf(talla * 1.02f, (m.descent - m.ascent) * .84f)
        val tapa = Rect().also { p.getTextBounds(l.first(), 0, l.first().length, it) }.top
        val fondo = Rect().also { p.getTextBounds(l.last(), 0, l.last().length, it) }.bottom + salto * (l.size - 1)
        ancho = l.maxOf { p.measureText(it) }
        alto = fondo - tapa
        primera = -(tapa + fondo) / 2
        margen = when (f.borde) {
            Borde.SIN -> 0f
            Borde.GRUESO -> g / 2
            Borde.DOBLE, Borde.SOMBRA -> g
            Borde.RELIEVE, Borde.NEON -> g * 1.3f
            Borde.CARTEL -> g * .8f + 8
        }
        val orilla = minOf(LADO / 2f, 12 + margen + alto / 2)
        cx = if (f.lugar == Lugar.LIBRE) f.x * LADO else LADO / 2f
        cy = when (f.lugar) { Lugar.ARRIBA -> orilla; Lugar.ABAJO -> LADO - orilla; Lugar.CENTRO -> LADO / 2f; Lugar.LIBRE -> f.y * LADO }
    }

    /** En una, dos o tres líneas, según con cuál se lea más grande. Los saltos escritos a mano se respetan. */
    private fun repartir(texto: String): Pair<List<String>, Float> {
        fun tamano(l: List<String>): Float {
            p.textSize = 100f
            return minOf(when (l.size) { 1 -> 96f; 2 -> 74f; 3 -> 60f; else -> 180f / l.size }, 100f * (LADO - 44) / l.maxOf { p.measureText(it) }.coerceAtLeast(1f))
        }
        if ('\n' in texto) return texto.lines().map { it.trim() }.filter { it.isNotEmpty() }.let { it to tamano(it) }
        val palabras = texto.split(Regex("\\s+"))
        fun une(a: Int, b: Int) = palabras.subList(a, b).joinToString(" ")
        val n = palabras.size
        var mejor = listOf(une(0, n))
        var talla = tamano(mejor)
        fun largo(l: List<String>) = l.maxOf { p.measureText(it) }
        fun probar(l: List<String>) {
            val t = tamano(l)
            // Con el mismo tamaño gana el reparto más parejo.
            if (t > talla * (if (l.size > mejor.size) 1.25f else 1f) || (l.size == mejor.size && t == talla && largo(l) < largo(mejor))) { mejor = l; talla = t }
        }
        for (i in 1 until n) probar(listOf(une(0, i), une(i, n)))
        for (i in 1 until n - 1) for (j in i + 1 until n) probar(listOf(une(0, i), une(i, j), une(j, n)))
        return mejor to talla
    }

    /** Si el punto, en píxeles del sticker, cae sobre el texto o muy cerca. */
    fun toca(x: Float, y: Float): Boolean {
        val a = -f.giro * PI / 180
        val dx = x - cx; val dy = y - cy
        return abs(dx * cos(a) - dy * sin(a)) <= ancho / 2 + margen + 20 && abs(dx * sin(a) + dy * cos(a)) <= alto / 2 + margen + 20
    }

    fun pintar(c: Canvas) {
        c.save()
        c.translate(cx, cy)
        c.rotate(f.giro)
        val tinta = f.tinta
        val borde = f.colorBorde ?: when {
            f.borde == Borde.NEON -> if (saturado(tinta.a) && claro(tinta.a)) tinta.a else NEON
            claro(tinta) -> OSCURO
            else -> Color.WHITE
        }
        when (f.borde) {
            Borde.SIN -> {}
            Borde.GRUESO -> trazar(c, borde, g)
            Borde.DOBLE -> { trazar(c, if (claro(borde)) OSCURO else Color.WHITE, g * 2); trazar(c, borde, g) }
            Borde.SOMBRA -> {
                p.setShadowLayer(g * .5f, g * .4f, g * .45f, borde)
                repeat(2) { rellenar(c, Tinta(tinta.a)) } // dos veces, para que se note también sobre fondos parecidos
                p.clearShadowLayer()
            }
            Borde.RELIEVE -> {
                val pasos = ceil(g).toInt().coerceIn(2, 60)
                for (i in pasos downTo 1) trazar(c, borde, g * .5f, g * i / pasos, g * i / pasos)
                trazar(c, borde, g * .5f)
            }
            Borde.NEON -> {
                for (r in listOf(1.4f, .8f, .4f)) { p.setShadowLayer(g * r, 0f, 0f, borde); rellenar(c, Tinta(borde)) }
                p.clearShadowLayer()
            }
            Borde.CARTEL -> {
                p.style = Paint.Style.FILL; p.color = borde
                val w = ancho / 2 + margen * 1.3f; val h = alto / 2 + margen
                c.drawRoundRect(RectF(-w, -h, w, h), minOf(h * .5f, 26f), minOf(h * .5f, 26f), p)
            }
        }
        rellenar(c, tinta)
        c.restore()
    }

    private fun trazar(c: Canvas, color: Int, grosor: Float, dx: Float = 0f, dy: Float = 0f) {
        p.style = Paint.Style.STROKE; p.strokeWidth = grosor; p.color = color
        lineas.forEachIndexed { i, l -> c.drawText(l, dx, primera + i * salto + dy, p) }
    }

    private fun rellenar(c: Canvas, t: Tinta) {
        p.style = Paint.Style.FILL; p.color = t.a
        if (t.mezcla) p.shader = LinearGradient(0f, -alto / 2, 0f, alto / 2, t.a, t.b, Shader.TileMode.CLAMP)
        lineas.forEachIndexed { i, l -> c.drawText(l, 0f, primera + i * salto, p) }
        p.shader = null
    }

    private companion object {
        const val OSCURO = 0xFF1B1626.toInt()
        const val NEON = 0xFFFF2E9A.toInt()
        fun luz(c: Int) = Color.red(c) * .3 + Color.green(c) * .59 + Color.blue(c) * .11
        fun claro(c: Int) = luz(c) > 110
        fun claro(t: Tinta) = (luz(t.a) + luz(t.b)) / 2 > 110
        fun saturado(c: Int) = FloatArray(3).also { Color.colorToHSV(c, it) }[1] > .35f
    }
}
