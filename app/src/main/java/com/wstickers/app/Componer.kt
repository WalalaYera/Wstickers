package com.wstickers.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import java.io.IOException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class Forma512(val nombre: String) { RECTO("Recto"), REDONDO("Redondo"), CIRCULO("Círculo") }

/** Qué parte de la imagen queda en el cuadrado. [dx] y [dy] corren el centro, en lados del cuadrado. */
data class Encuadre(val llenar: Boolean = true, val zoom: Float = 1f, val dx: Float = 0f, val dy: Float = 0f, val forma: Forma512 = Forma512.REDONDO) {
    fun escala(w: Int, h: Int) = LADO / (if (llenar) minOf(w, h) else maxOf(w, h)).toFloat() * zoom

    fun donde(w: Int, h: Int): RectF {
        val e = escala(w, h)
        val x = LADO / 2f + dx * LADO - w * e / 2
        val y = LADO / 2f + dy * LADO - h * e / 2
        return RectF(x, y, x + w * e, y + h * e)
    }

    /** Con [suelto] (una silueta) se puede correr casi hasta la orilla; si no, no se dejan huecos que se puedan tapar. */
    fun dentro(w: Int, h: Int, suelto: Boolean): Encuadre {
        val z = zoom.coerceIn(if (suelto) .3f else 1f, 8f)
        val e = copy(zoom = z).escala(w, h) / LADO
        fun tope(largo: Float) = if (suelto) .5f + largo / 2 - .1f else ((largo - 1) / 2).coerceAtLeast(0f)
        return copy(zoom = z, dx = dx.coerceIn(-tope(w * e), tope(w * e)), dy = dy.coerceIn(-tope(h * e), tope(h * e)))
    }
}

enum class Letra(val nombre: String, val fuente: Int) { GORDA("Gorda", R.font.lilita_one), ANCHA("Ancha", R.font.archivo_expanded), PIXEL("Píxel", R.font.handjet), FINA("Simple", R.font.barlow_700) }

data class Frase(val texto: String = "", val arriba: Boolean = false, val letra: Letra = Letra.GORDA, val color: Int = COLORES_DE_FRASE[0])

val COLORES_DE_FRASE = listOf(0xFFFFFFFF, 0xFFFFD02E, 0xFFFF7A5C, 0xFF58B947, 0xFF6FC3FF, 0xFF26124A).map { it.toInt() }

/** Lo que se hace con cada cuadro, igual en la vista previa y en el sticker terminado. */
class Compositor(private val context: Context, private val encuadre: Encuadre, private val frase: Frase, private val silueta: Boolean) {
    private val suave = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val blanco = Paint(suave).apply { colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN) }
    private val encima by lazy(::dibujarFrase)

    /** [ancho] y [alto] son los de la fuente: [b] puede venir más chico, pero con la misma forma. */
    fun componer(b: Bitmap, ancho: Int, alto: Int): Bitmap {
        val salida = Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888)
        val donde = encuadre.donde(ancho, alto)
        val lienzo = Canvas(salida)
        if (silueta) {
            // La silueta en blanco, corrida en todas las direcciones, hace el borde.
            val sola = Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888)
            Canvas(sola).drawBitmap(b, null, donde, suave)
            for (i in 0 until 24) lienzo.drawBitmap(sola, (cos(2 * PI * i / 24) * BORDE).toFloat(), (sin(2 * PI * i / 24) * BORDE).toFloat(), blanco)
            lienzo.drawBitmap(sola, 0f, 0f, null)
            sola.recycle()
        } else {
            val visto = RectF(donde).apply { if (!intersect(0f, 0f, LADO.toFloat(), LADO.toFloat())) return salida }
            val p = Paint(suave).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setRectToRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()), donde, Matrix.ScaleToFit.FILL) }) } }
            when (encuadre.forma) {
                Forma512.RECTO -> lienzo.drawRect(visto, p)
                Forma512.REDONDO -> lienzo.drawRoundRect(visto, 80f, 80f, p)
                Forma512.CIRCULO -> lienzo.drawOval(visto, p)
            }
        }
        encima?.let { lienzo.drawBitmap(it, 0f, 0f, null) }
        return salida
    }

    private fun dibujarFrase(): Bitmap? {
        val texto = frase.texto.trim()
        if (texto.isEmpty()) return null
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = fuente(context, frase.letra)
            textAlign = Paint.Align.CENTER
            strokeJoin = Paint.Join.ROUND
        }
        // En una línea o en dos, según con cuál se lea más grande.
        fun tamano(lineas: List<String>, tope: Float): Float { p.textSize = 100f; return minOf(tope, 100f * (LADO - 44) / lineas.maxOf { p.measureText(it) }.coerceAtLeast(1f)) }
        var lineas = listOf(texto)
        var talla = tamano(lineas, 96f)
        val palabras = texto.split(Regex("\\s+"))
        for (corte in 1 until palabras.size) {
            val dos = listOf(palabras.take(corte).joinToString(" "), palabras.drop(corte).joinToString(" "))
            val t = tamano(dos, 74f)
            if (t > talla * 1.25f) { lineas = dos; talla = t }
        }
        p.textSize = talla
        val alto = talla * 1.02f
        val b = Bitmap.createBitmap(LADO, LADO, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val grosor = maxOf(6f, talla * .2f)
        val primera = if (frase.arriba) 12 + grosor / 2 - p.fontMetrics.ascent * .86f else LADO - 14 - grosor / 2 - p.fontMetrics.descent * .5f - alto * (lineas.size - 1)
        for (pasada in 0..1) for ((i, l) in lineas.withIndex()) {
            p.style = if (pasada == 0) Paint.Style.STROKE else Paint.Style.FILL
            p.strokeWidth = grosor
            p.color = if (pasada == 1) frase.color else if (claro(frase.color)) 0xFF1B1626.toInt() else Color.WHITE
            c.drawText(l, LADO / 2f, primera + i * alto, p)
        }
        return b
    }

    private fun claro(c: Int) = Color.red(c) * .3 + Color.green(c) * .59 + Color.blue(c) * .11 > 110

    companion object {
        const val BORDE = 8f
        fun fuente(context: Context, l: Letra): Typeface = context.resources.getFont(l.fuente)
    }
}

/* ---------- fotos ---------- */

private const val LADO_FOTO = 1024

/** Abre una foto derecha y de un tamaño manejable. */
fun abrirFoto(context: Context, uri: Uri): Bitmap {
    fun abrir() = try { context.contentResolver.openInputStream(uri) } catch (e: SecurityException) { throw IOException("Android ya no deja leer esa foto. Elígela de nuevo", e) } ?: throw IOException("No se pudo abrir la foto")
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    abrir().use { BitmapFactory.decodeStream(it, null, medidas) }
    val mayor = maxOf(medidas.outWidth, medidas.outHeight)
    if (mayor <= 0) throw IOException("No se pudo leer la foto")
    val opciones = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(maxOf(1, mayor / LADO_FOTO)) }
    val cruda = abrir().use { BitmapFactory.decodeStream(it, null, opciones) } ?: throw IOException("No se pudo leer la foto")
    val giro = try {
        abrir().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
    } catch (_: IOException) { ExifInterface.ORIENTATION_NORMAL }
    val m = Matrix()
    when (giro) {
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
    }
    val e = LADO_FOTO / maxOf(cruda.width, cruda.height).toFloat()
    if (e < 1) m.postScale(e, e)
    val derecha = Bitmap.createBitmap(cruda, 0, 0, cruda.width, cruda.height, m, true)
    return if (derecha.config == Bitmap.Config.ARGB_8888) derecha else derecha.copy(Bitmap.Config.ARGB_8888, false)
}

enum class Dedo(val nombre: String) { BORRAR("Borrar"), RECUPERAR("Recuperar"), RODEAR("Rodear") }

/** Un gesto sobre la foto. Los puntos y el grosor van en píxeles de la foto. */
class Trazo(val que: Dedo, val grosor: Float, val puntos: List<Float>)

/** La silueta con las correcciones hechas con el dedo, en orden. */
fun corregir(foto: Bitmap, recorte: Bitmap, trazos: List<Trazo>): Bitmap {
    if (trazos.isEmpty()) return recorte
    // Una foto JPG llega marcada como opaca: sin esto, lo borrado se vería negro.
    val salida = recorte.copy(Bitmap.Config.ARGB_8888, true).apply { setHasAlpha(true) }
    val c = Canvas(salida)
    for (t in trazos) {
        val camino = Path().apply {
            moveTo(t.puntos[0], t.puntos[1])
            for (i in 2 until t.puntos.size - 1 step 2) lineTo(t.puntos[i], t.puntos[i + 1])
            if (t.puntos.size == 2) lineTo(t.puntos[0] + .1f, t.puntos[1])
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = t.grosor; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        when (t.que) {
            Dedo.BORRAR -> { p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); c.drawPath(camino, p) }
            Dedo.RECUPERAR -> { p.shader = BitmapShader(foto, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); c.drawPath(camino, p) }
            // Rodear parte de cero: queda solo lo de adentro.
            Dedo.RODEAR -> {
                camino.close()
                p.style = Paint.Style.FILL
                p.shader = BitmapShader(foto, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                c.drawPath(camino, p)
            }
        }
    }
    return salida
}

/** El encuadre que deja la silueta completa y centrada, con lugar para el borde. Null si no quedó nada. */
fun centrar(recorte: Bitmap, e: Encuadre): Encuadre? {
    val w = recorte.width; val h = recorte.height
    val fila = IntArray(w)
    var izq = w; var der = -1; var arr = h; var aba = -1
    for (y in 0 until h) {
        recorte.getPixels(fila, 0, w, 0, y, w, 1)
        for (x in 0 until w) if (fila[x] ushr 24 > 60) { if (x < izq) izq = x; if (x > der) der = x; if (y < arr) arr = y; aba = y }
    }
    if (der - izq < 8 || aba - arr < 8) return null
    val base = e.copy(zoom = 1f)
    val z = (LADO - 2 * Compositor.BORDE - 6) / (maxOf(der - izq, aba - arr) + 1) / base.escala(w, h)
    val s = base.copy(zoom = z).escala(w, h) / LADO
    return base.copy(zoom = z, dx = (w / 2f - (izq + der + 1) / 2f) * s, dy = (h / 2f - (arr + aba + 1) / 2f) * s).dentro(w, h, true)
}
