package com.wstickers.app

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Una altura (0 a 255) cada 10 ms: alcanza para dibujar la onda sin volver a leer el audio. */
const val MS_POR_PICO = 10

/** Abre un archivo del teléfono, uno propio, o un sonido del APK (file:///android_asset/...). */
fun MediaExtractor.abrir(context: Context, uri: Uri) {
    val dentro = uri.path.orEmpty().substringAfter("/android_asset/", "")
    try {
        if (uri.scheme == "file" && dentro.isNotEmpty()) context.assets.openFd(dentro).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        else setDataSource(context, uri, null)
    } catch (e: SecurityException) {
        throw IOException("Android ya no deja leer ese archivo. Elígelo de nuevo", e)
    } catch (e: IOException) {
        throw IOException("No se pudo leer ese archivo. Si está en la nube, bájalo primero", e)
    }
}

class FormatoPcm(val frecuencia: Int, val canales: Int)

/**
 * Lee el audio de cualquier archivo que Android sepa abrir, incluidos los videos, y entrega
 * muestras de 16 bits en mono o estéreo, recortadas con exactitud entre [inicioMs] y [finMs].
 * [salida] recibe el arreglo, cuántas muestras valen y el formato; si devuelve false, se detiene.
 */
fun decodificar(context: Context, archivo: Uri, inicioMs: Long, finMs: Long, salida: (ShortArray, Int, FormatoPcm) -> Boolean) {
    val lector = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        lector.abrir(context, archivo)
        val pista = (0 until lector.trackCount).firstOrNull {
            lector.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IOException("El archivo no tiene audio")
        lector.selectTrack(pista)
        val entrada = lector.getTrackFormat(pista)
        // Parte un poco antes: al saltar, MP3, AAC y Opus pierden las primeras muestras mientras se acomodan.
        if (inicioMs > 0) lector.seekTo(maxOf(0, inicioMs - 200) * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        codec = MediaCodec.createDecoderByType(entrada.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(entrada, null, null, 0)
        codec.start()

        var formato = entrada
        val info = MediaCodec.BufferInfo()
        var sinEntrada = false
        var corto = ShortArray(0)
        while (true) {
            if (!sinEntrada) {
                val i = codec.dequeueInputBuffer(5_000)
                if (i >= 0) {
                    val n = lector.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0 || lector.sampleTime > finMs * 1000 + 200_000) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sinEntrada = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, lector.sampleTime, 0)
                        lector.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) formato = codec.outputFormat
            if (o < 0) continue
            val frecuencia = formato.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val canales = formato.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val tipo = if (formato.containsKey(MediaFormat.KEY_PCM_ENCODING)) formato.getInteger(MediaFormat.KEY_PCM_ENCODING)
            else AudioFormat.ENCODING_PCM_16BIT
            var seguir = true
            if (info.size > 0) {
                val datos = codec.getOutputBuffer(o)!!
                datos.position(info.offset).limit(info.offset + info.size)
                val cuadros = info.size / (bytesPorMuestra(tipo) * canales)
                val (desde, hasta) = tramo(info.presentationTimeUs, cuadros, frecuencia, inicioMs * 1000, finMs * 1000)
                if (hasta > desde) {
                    val sale = minOf(canales, 2)
                    if (corto.size < (hasta - desde) * sale) corto = ShortArray((hasta - desde) * sale)
                    aCorto(datos.order(ByteOrder.nativeOrder()), tipo, canales, desde, hasta, corto)
                    seguir = salida(corto, (hasta - desde) * sale, FormatoPcm(frecuencia, sale))
                }
            }
            codec.releaseOutputBuffer(o, false)
            if (!seguir || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            if (info.presentationTimeUs > finMs * 1000) return
        }
    } catch (e: IllegalStateException) {
        // MediaCodec avisa así de los archivos dañados o que no sabe leer.
        throw IOException("No se pudo leer el audio", e)
    } catch (e: IllegalArgumentException) {
        throw IOException("Formato no admitido", e)
    } finally {
        codec?.release()
        lector.release()
    }
}

/** Qué cuadros de un bloque que parte en [ptsUs] caen dentro del corte. */
fun tramo(ptsUs: Long, cuadros: Int, frecuencia: Int, inicioUs: Long, finUs: Long): Pair<Int, Int> {
    fun cuadro(us: Long) = Math.floorDiv((us - ptsUs) * frecuencia + 500_000, 1_000_000L).coerceIn(0L, cuadros.toLong()).toInt()
    return cuadro(inicioUs) to cuadro(finUs)
}

private const val PCM_24 = 21 // AudioFormat.ENCODING_PCM_24BIT_PACKED, con nombre desde Android 12
private const val PCM_32 = 22

private fun bytesPorMuestra(tipo: Int) = when (tipo) {
    AudioFormat.ENCODING_PCM_8BIT -> 1
    PCM_24 -> 3
    AudioFormat.ENCODING_PCM_FLOAT, PCM_32 -> 4
    else -> 2
}

/** Pasa a 16 bits y, si hay más de dos canales, los mezcla en estéreo. */
fun aCorto(b: ByteBuffer, tipo: Int, canales: Int, desde: Int, hasta: Int, salida: ShortArray) {
    val base = b.position()
    val ancho = bytesPorMuestra(tipo)
    fun muestra(i: Int): Float {
        val p = base + i * ancho
        return when (tipo) {
            AudioFormat.ENCODING_PCM_8BIT -> ((b.get(p).toInt() and 0xFF) - 128) * 256f
            PCM_24 -> ((b.get(p + 2).toInt() shl 8) or (b.get(p + 1).toInt() and 0xFF)).toFloat()
            PCM_32 -> (b.getInt(p) shr 16).toFloat()
            AudioFormat.ENCODING_PCM_FLOAT -> b.getFloat(p) * 32767f
            else -> b.getShort(p).toFloat()
        }
    }
    val sale = minOf(canales, 2)
    var k = 0
    for (c in desde until hasta) for (s in 0 until sale) {
        var suma = 0f
        var n = 0
        var j = s
        while (j < canales) { suma += muestra(c * canales + j); n++; j += sale }
        salida[k++] = (suma / n).toInt().coerceIn(-32768, 32767).toShort()
    }
}

/** Sube o baja el volumen en el mismo arreglo. Lo que se pasa del máximo queda en el máximo. */
fun subir(datos: ShortArray, n: Int, ganancia: Float) {
    if (ganancia == 1f) return
    for (i in 0 until n) datos[i] = (datos[i] * ganancia).toInt().coerceIn(-32768, 32767).toShort()
}

/** Junta muestras y deja la más fuerte de cada 10 ms. */
class MedidorDePicos {
    private var picos = ByteArray(1024)
    private var n = 0
    private var maximo = 0
    private var cuenta = 0
    private var cuadros = 0L
    private var frecuencia = 44100

    fun sumar(datos: ShortArray, cuantos: Int, f: FormatoPcm) {
        frecuencia = f.frecuencia
        val porPico = f.frecuencia * MS_POR_PICO / 1000
        var i = 0
        while (i < cuantos) {
            for (c in 0 until f.canales) maximo = maxOf(maximo, abs(datos[i + c].toInt()))
            i += f.canales
            cuadros++
            if (++cuenta >= porPico) cerrar()
        }
    }

    private fun cerrar() {
        if (n == picos.size) picos = picos.copyOf(n * 2)
        picos[n++] = (maximo * 255 / 32768).toByte()
        maximo = 0
        cuenta = 0
    }

    fun terminar(): ByteArray { if (cuenta > 0) cerrar(); return picos.copyOf(n) }
    val duracionMs get() = cuadros * 1000 / frecuencia
}

/** Reduce los picos entre dos momentos a [n] barras de 0 a 1 (1 es el máximo del formato). */
fun barras(picos: ByteArray, inicioMs: Long, finMs: Long, n: Int): List<Float> {
    val a = inicioMs.toDouble() / MS_POR_PICO
    val paso = (finMs - inicioMs).toDouble() / MS_POR_PICO / n
    return List(n) { i ->
        val x = (a + i * paso).toInt()
        val y = maxOf(x + 1, (a + (i + 1) * paso).toInt())
        var m = 0
        for (j in x until minOf(y, picos.size)) m = maxOf(m, picos[j].toInt() and 0xFF)
        m / 255f
    }
}
