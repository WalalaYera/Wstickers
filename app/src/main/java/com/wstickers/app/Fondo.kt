package com.wstickers.app

import android.graphics.Bitmap
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Encuentra lo principal de una imagen y borra el resto. Lo hace Google Play en el teléfono, sin subir nada;
 * la primera vez tiene que bajar el modelo y hay que esperarlo.
 */
class Recortador(private val alEsperar: () -> Unit) : AutoCloseable {
    private val cliente: SubjectSegmenter = try {
        SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build())
    } catch (e: RuntimeException) {
        throw IOException(SIN_RECORTE, e)
    }
    private var antes: FloatArray? = null

    /** En un video, [seguido] mezcla la silueta con la del cuadro anterior: así el borde tiembla menos. */
    suspend fun recortar(b: Bitmap, seguido: Boolean = false): Bitmap {
        val n = b.width * b.height
        val nueva = mascara(b)?.let { m -> FloatArray(n).also { m.rewind(); m.get(it) } }
        val vieja = antes.takeIf { seguido && it?.size == n }
        val m = when {
            // Si en un cuadro no la encuentra, vale la anterior; en el primero no hay de dónde sacarla.
            nueva == null || nueva.none { it > .5f } -> vieja ?: throw IOException(SIN_SILUETA)
            vieja != null -> FloatArray(n) { nueva[it] * .65f + vieja[it] * .35f }
            else -> nueva
        }
        antes = m
        return aplicarMascara(b, m)
    }

    private suspend fun mascara(b: Bitmap): java.nio.FloatBuffer? {
        try {
            for (intento in 1..20) {
                try {
                    return suspendCancellableCoroutine { sigue ->
                        cliente.process(InputImage.fromBitmap(b, 0))
                            .addOnSuccessListener { sigue.resume(it.foregroundConfidenceMask) }
                            .addOnFailureListener { sigue.resumeWithException(it) }
                    }
                } catch (e: MlKitException) {
                    if (e.errorCode != MlKitException.UNAVAILABLE) throw IOException(SIN_RECORTE, e)
                    alEsperar()
                    delay(3000)
                }
            }
            throw IOException("El recorte automático todavía se está descargando. Prueba en un rato")
        } catch (e: RuntimeException) {
            if (e is CancellationException) throw e
            throw IOException(SIN_RECORTE, e)
        }
    }

    override fun close() = cliente.close()

    companion object {
        const val SIN_RECORTE = "En este teléfono no funciona el recorte automático"
        const val SIN_SILUETA = "No encontré una silueta clara"
    }
}

/** Deja transparente lo que la máscara dice que es fondo, con un borde suave. */
internal fun aplicarMascara(b: Bitmap, m: FloatArray): Bitmap {
    val p = IntArray(m.size)
    b.getPixels(p, 0, b.width, 0, 0, b.width, b.height)
    for (i in p.indices) {
        val t = ((m[i] - .35f) / .3f).coerceIn(0f, 1f)
        p[i] = (p[i] and 0xFFFFFF) or (((p[i] ushr 24) * (t * t * (3 - 2 * t))).toInt() shl 24)
    }
    return Bitmap.createBitmap(p, b.width, b.height, Bitmap.Config.ARGB_8888)
}
