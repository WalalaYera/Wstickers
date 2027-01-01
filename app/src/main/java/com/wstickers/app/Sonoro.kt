package com.wstickers.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** WhatsApp pide sonidos mono de hasta 10 s y 256 KB. Aquí todo se trabaja a 48 kHz, que es lo que usa Opus. */
const val MAXIMO_MS = 10_000L

/** El archivo dice que dura un poco más que el sonido (lo que Opus bota al partir): con 10 s justos, se pasaría. */
private const val SONIDO_MS = 9_900L
private const val HZ = 48_000
private const val MAXIMO_BYTES = 256 * 1024

/** De dónde sale el sonido y qué se le hace. El original no se toca. */
data class PlanDeSonido(
    val origen: Uri, val inicioMs: Long, val finMs: Long, val volumen: Int = 100, val parejo: Boolean = true, val efectos: Efectos = Efectos(),
)

/** El sonido tal como va a quedar en el sticker, listo para oírlo o guardarlo. Falla con un mensaje para mostrar. */
fun preparar(context: Context, p: PlanDeSonido): ShortArray {
    var datos = ShortArray(1 shl 16)
    var n = 0
    var formato: FormatoPcm? = null
    // Más lento dura más y el eco agrega una cola: nunca se lee más de lo que cabe.
    val lectura = minOf(p.finMs - p.inicioMs, SONIDO_MS * p.efectos.velocidad / 100)
    decodificar(context, p.origen, p.inicioMs, p.inicioMs + lectura) { d, cuantos, f ->
        formato = f
        if (n + cuantos > datos.size) datos = datos.copyOf(maxOf(datos.size * 2, n + cuantos))
        d.copyInto(datos, n, 0, cuantos)
        n += cuantos
        !Thread.currentThread().isInterrupted
    }
    val f = formato ?: throw IOException("Ese trozo no tiene sonido")
    val c = f.canales
    var x = ShortArray(n / c) { i -> var s = 0; for (k in 0 until c) s += datos[i * c + k]; (s / c).toShort() }
    if (x.size < f.frecuencia / 20) throw IOException("Ese trozo de sonido es demasiado corto")
    if (p.efectos.hay) x = aplicar(x, FormatoPcm(f.frecuencia, 1), p.efectos)
    if (f.frecuencia != HZ) x = recorrer(x, 1, f.frecuencia.toDouble() / HZ, (x.size.toLong() * HZ / f.frecuencia).toInt())
    if (x.size > SONIDO_MS * HZ / 1000) x = x.copyOf((SONIDO_MS * HZ / 1000).toInt())
    nivelar(x, p.parejo, p.volumen)
    return x
}

/** Con [parejo], lleva lo que suena a un nivel común. Después aplica el volumen elegido, sin que se sature. */
internal fun nivelar(x: ShortArray, parejo: Boolean, volumen: Int) {
    var ganancia = volumen / 100f
    if (parejo) {
        // Promedio de los tramos que suenan: los silencios no cuentan, o un golpe corto quedaría gritando.
        val tramo = HZ / 20
        val niveles = (x.indices step tramo).map { a ->
            var s = 0.0
            val b = minOf(a + tramo, x.size)
            for (i in a until b) s += x[i].toDouble() * x[i]
            sqrt(s / (b - a)) / 32768
        }
        val fuerte = niveles.maxOrNull() ?: 0.0
        val suenan = niveles.filter { it > fuerte * .1 && it > .0005 }
        if (suenan.isNotEmpty()) {
            val db = 20 * log10(sqrt(suenan.sumOf { it * it } / suenan.size))
            ganancia *= 10.0.pow((-17 - db).coerceIn(-20.0, 24.0) / 20).toFloat()
        }
    }
    // Entrada y salida de 12 ms, para que no haga clic. Los picos se redondean en vez de cortarse.
    val borde = minOf(HZ * 12 / 1000, x.size / 2)
    for (i in x.indices) {
        val orilla = minOf(1f, i / borde.toFloat(), (x.size - 1 - i) / borde.toFloat())
        val v = x[i] / 32768f * ganancia
        val a = abs(v)
        val suave = if (a <= .8f) a else .8f + .18f * (1 - 1 / (1 + (a - .8f) / .18f))
        x[i] = ((if (v < 0) -suave else suave) * orilla * 32767).toInt().toShort()
    }
}

/** Alturas de 0 a 1 para dibujar la onda. */
fun onda(x: ShortArray, n: Int): List<Float> = List(n) { i ->
    val a = (i.toLong() * x.size / n).toInt()
    val b = maxOf(a + 1, ((i + 1L) * x.size / n).toInt())
    var m = 0
    for (j in a until minOf(b, x.size)) m = maxOf(m, abs(x[j].toInt()))
    m / 32768f
}

/**
 * Escribe el sonido en [carpeta] con el nombre [base] y devuelve el archivo. Va en Opus, que es lo que recomienda WhatsApp;
 * los teléfonos de antes de Android 10 no saben crearlo y ahí va en M4A.
 */
fun guardarSonido(x: ShortArray, carpeta: File, base: String): File {
    val f = if (tieneOpus()) File(carpeta, "$base.opus") else File(carpeta, "$base.m4a")
    try {
        if (f.extension == "opus") {
            val paquetes = ArrayList<ByteArray>()
            var cabecera: ByteArray? = null
            codificar(MediaFormat.MIMETYPE_AUDIO_OPUS, x, 48_000, { cabecera = it.getByteBuffer("csd-0")?.let { b -> ByteArray(b.remaining()).also(b::get) } }) { b, info ->
                paquetes += ByteArray(info.size).also { b.position(info.offset); b.get(it) }
            }
            val listo = OggOpus.write(paquetes, OggOpus.preSkipOf(cabecera), x.size.toLong())
            if (OggOpus.read(listo) == null) throw IOException("El teléfono no pudo preparar el sonido")
            f.writeBytes(listo)
        } else {
            val muxer = MediaMuxer(f.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                var pista = -1
                codificar(MediaFormat.MIMETYPE_AUDIO_AAC, x, 64_000, { pista = muxer.addTrack(it); muxer.start() }) { b, info -> muxer.writeSampleData(pista, b, info) }
                muxer.stop()
            } finally {
                muxer.release()
            }
            f.writeBytes(sinListaDeEdicion(f.readBytes()))
        }
    } catch (e: IllegalArgumentException) {
        throw IOException("El teléfono no pudo preparar el sonido", e)
    } catch (e: IllegalStateException) {
        throw IOException("El teléfono no pudo preparar el sonido", e)
    }
    if (f.length() > MAXIMO_BYTES) throw IOException("El sonido pesa más de lo que acepta WhatsApp")
    return f
}

private fun tieneOpus() = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { c ->
    c.isEncoder && c.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, true) }
}

private fun codificar(mime: String, x: ShortArray, bits: Int, alSaberFormato: (MediaFormat) -> Unit, salida: (java.nio.ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
    val formato = MediaFormat.createAudioFormat(mime, HZ, 1).apply {
        setInteger(MediaFormat.KEY_BIT_RATE, bits)
        if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
    }
    val codec = MediaCodec.createEncoderByType(mime)
    try {
        codec.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val info = MediaCodec.BufferInfo()
        // El codificador se guarda las últimas muestras: el silencio del final las empuja afuera, y OggOpus bota lo que sobra.
        val total = x.size + HZ / 10
        var van = 0
        var entro = false
        val limite = System.nanoTime() + 60_000_000_000
        while (true) {
            if (System.nanoTime() > limite) throw IOException("El teléfono tardó demasiado en preparar el sonido")
            if (!entro) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val b = codec.getInputBuffer(i)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val m = minOf(b.remaining(), total - van)
                    for (k in 0 until m) b.put(if (van + k < x.size) x[van + k] else 0)
                    entro = van + m >= total
                    codec.queueInputBuffer(i, 0, m * 2, van * 1_000_000L / HZ, if (entro) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    van += m
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) alSaberFormato(codec.outputFormat)
            if (o < 0) continue
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) salida(codec.getOutputBuffer(o)!!, info)
            codec.releaseOutputBuffer(o, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    } finally {
        codec.release()
    }
}

/** WhatsApp rechaza los M4A con lista de edición, y Android la escribe sola: se cambia por un bloque que nadie lee. */
internal fun sinListaDeEdicion(b: ByteArray): ByteArray {
    fun recorrer(desde: Int, hasta: Int) {
        var i = desde
        while (i + 8 <= hasta) {
            val largo = ((b[i].toInt() and 0xFF) shl 24) or ((b[i + 1].toInt() and 0xFF) shl 16) or ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF)
            if (largo < 8 || largo > hasta - i) return
            when (String(b, i + 4, 4, Charsets.US_ASCII)) {
                "moov", "trak" -> recorrer(i + 8, i + largo)
                "edts" -> "free".toByteArray().copyInto(b, i + 4)
            }
            i += largo
        }
    }
    recorrer(0, b.size)
    return b
}
