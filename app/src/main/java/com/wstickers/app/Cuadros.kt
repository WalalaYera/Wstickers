package com.wstickers.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** Lo que hay que saber de un video antes de recortarlo. El ancho y el alto son como se ve, ya girado. */
class DatosDeVideo(val ancho: Int, val alto: Int, val ms: Long, val conSonido: Boolean)

fun datosDeVideo(context: Context, uri: Uri): DatosDeVideo {
    val lector = MediaExtractor()
    try {
        lector.abrir(context, uri)
        val pistas = (0 until lector.trackCount).map(lector::getTrackFormat)
        val v = pistas.find { it.tipo.startsWith("video/") } ?: throw IOException("Ese archivo no tiene video")
        val (w, h) = medidas(v)
        val giro = if (v.containsKey(MediaFormat.KEY_ROTATION)) v.getInteger(MediaFormat.KEY_ROTATION) else 0
        val ms = if (v.containsKey(MediaFormat.KEY_DURATION)) v.getLong(MediaFormat.KEY_DURATION) / 1000 else 0
        if (w <= 0 || h <= 0 || ms <= 0) throw IOException("No se pudo leer ese video")
        return DatosDeVideo(if (giro % 180 == 0) w else h, if (giro % 180 == 0) h else w, ms, pistas.any { it.tipo.startsWith("audio/") })
    } catch (e: IllegalArgumentException) {
        throw IOException("No se pudo leer ese video", e)
    } finally {
        lector.release()
    }
}

private val MediaFormat.tipo get() = getString(MediaFormat.KEY_MIME).orEmpty()

private fun medidas(f: MediaFormat): Pair<Int, Int> =
    if (f.containsKey("crop-right") && f.containsKey("crop-left")) f.getInteger("crop-right") - f.getInteger("crop-left") + 1 to f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1
    else f.getInteger(MediaFormat.KEY_WIDTH) to f.getInteger(MediaFormat.KEY_HEIGHT)

/**
 * Entrega un cuadro del video por cada momento de [tiempos] (en ms, en orden), dibujado en [ancho] x [alto].
 * El mapa se reutiliza: quien lo recibe lo copia si lo quiere guardar. Devolver false detiene la lectura.
 * El video se dibuja con la tarjeta gráfica porque buscar cada cuadro por separado tarda mucho más.
 */
fun leerCuadros(context: Context, uri: Uri, tiempos: List<Long>, ancho: Int, alto: Int, salida: (Int, Bitmap) -> Boolean) {
    if (tiempos.isEmpty()) return
    val lector = MediaExtractor()
    var codec: MediaCodec? = null
    var lienzo: Lienzo? = null
    try {
        lector.abrir(context, uri)
        val pista = (0 until lector.trackCount).firstOrNull { lector.getTrackFormat(it).tipo.startsWith("video/") } ?: throw IOException("Ese archivo no tiene video")
        lector.selectTrack(pista)
        val formato = lector.getTrackFormat(pista)
        lector.seekTo(tiempos[0] * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        lienzo = Lienzo(ancho, alto)
        codec = MediaCodec.createDecoderByType(formato.tipo)
        codec.configure(formato, lienzo.superficie, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var sinEntrada = false
        var i = 0
        var hay = false
        var ultimoAvance = System.nanoTime()
        while (i < tiempos.size) {
            if (Thread.currentThread().isInterrupted) return
            if (System.nanoTime() - ultimoAvance > 15_000_000_000) throw IOException("El teléfono no pudo leer ese video")
            if (!sinEntrada) {
                val b = codec.dequeueInputBuffer(2_000)
                if (b >= 0) {
                    val n = lector.readSampleData(codec.getInputBuffer(b)!!, 0)
                    if (n < 0) { codec.queueInputBuffer(b, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); sinEntrada = true }
                    else { codec.queueInputBuffer(b, 0, n, lector.sampleTime, 0); lector.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 2_000)
            if (o < 0) continue
            ultimoAvance = System.nanoTime()
            val fin = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val ms = info.presentationTimeUs / 1000
            // Un cuadro del video sirve para todos los momentos que ya pasaron cuando aparece.
            val toca = info.size > 0 && ms + 4 >= tiempos[i]
            codec.releaseOutputBuffer(o, toca)
            if (toca) {
                val mapa = lienzo.dibujar()
                hay = true
                while (i < tiempos.size && ms + 4 >= tiempos[i]) if (!salida(i++, mapa)) return
            }
            if (fin) {
                // El video terminó antes de lo que decía: el último cuadro completa lo que falta.
                if (!hay) throw IOException("No se pudo leer ese trozo del video")
                while (i < tiempos.size) if (!salida(i++, lienzo.mapa)) return
            }
        }
    } catch (e: IllegalStateException) {
        throw IOException("El teléfono no pudo leer ese video", e)
    } catch (e: IllegalArgumentException) {
        throw IOException("El teléfono no sabe leer ese tipo de video", e)
    } finally {
        codec?.release()
        lienzo?.cerrar()
        lector.release()
    }
}

/** Una superficie fuera de la pantalla: el decodificador escribe en ella y de ahí se leen los píxeles. */
private class Lienzo(private val ancho: Int, private val alto: Int) {
    val mapa: Bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
    private val pixeles = ByteBuffer.allocateDirect(ancho * alto * 4).order(ByteOrder.nativeOrder())
    private val pantalla = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val contexto: android.opengl.EGLContext
    private val destino: android.opengl.EGLSurface
    private val programa: Int
    private val textura: Int
    private val origen: SurfaceTexture
    val superficie: Surface
    private val hilo = HandlerThread("cuadros").apply { start() }
    private val llego = Semaphore(0)
    private val giro = FloatArray(16)

    init {
        val v = IntArray(2)
        if (!EGL14.eglInitialize(pantalla, v, 0, v, 1)) throw IOException("El teléfono no pudo preparar la imagen")
        val opciones = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(
            pantalla,
            intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE),
            0, opciones, 0, 1, v, 0,
        )
        contexto = EGL14.eglCreateContext(pantalla, opciones[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        destino = EGL14.eglCreatePbufferSurface(pantalla, opciones[0], intArrayOf(EGL14.EGL_WIDTH, ancho, EGL14.EGL_HEIGHT, alto, EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(pantalla, destino, destino, contexto)) throw IOException("El teléfono no pudo preparar la imagen")
        programa = GLES20.glCreateProgram()
        for ((tipo, codigo) in listOf(GLES20.GL_VERTEX_SHADER to VERTICES, GLES20.GL_FRAGMENT_SHADER to COLORES)) {
            val s = GLES20.glCreateShader(tipo)
            GLES20.glShaderSource(s, codigo)
            GLES20.glCompileShader(s)
            GLES20.glAttachShader(programa, s)
        }
        GLES20.glLinkProgram(programa)
        GLES20.glGetProgramiv(programa, GLES20.GL_LINK_STATUS, v, 0)
        if (v[0] == 0) throw IOException("El teléfono no pudo preparar la imagen")
        GLES20.glGenTextures(1, v, 0)
        textura = v[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textura)
        for (p in listOf(GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER)) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, p, GLES20.GL_LINEAR)
        for (p in listOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T)) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, p, GLES20.GL_CLAMP_TO_EDGE)
        origen = SurfaceTexture(textura)
        origen.setOnFrameAvailableListener({ llego.release() }, Handler(hilo.looper))
        superficie = Surface(origen)
    }

    fun dibujar(): Bitmap {
        if (!llego.tryAcquire(5, TimeUnit.SECONDS)) throw IOException("El teléfono no pudo leer ese video")
        origen.updateTexImage()
        origen.getTransformMatrix(giro)
        // glReadPixels entrega las filas de abajo hacia arriba: se dibuja dado vuelta para que lleguen derechas.
        val m = FloatArray(16)
        val vuelta = FloatArray(16).also { Matrix.setIdentityM(it, 0); Matrix.translateM(it, 0, 0f, 1f, 0f); Matrix.scaleM(it, 0, 1f, -1f, 1f) }
        Matrix.multiplyMM(m, 0, giro, 0, vuelta, 0)
        GLES20.glViewport(0, 0, ancho, alto)
        GLES20.glUseProgram(programa)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(programa, "giro"), 1, false, m, 0)
        // Cuatro lecturas por punto, para que un video grande no quede dentado al achicarlo.
        GLES20.glUniform2f(GLES20.glGetUniformLocation(programa, "paso"), .25f / ancho, .25f / alto)
        val a = GLES20.glGetAttribLocation(programa, "p")
        GLES20.glEnableVertexAttribArray(a)
        GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 0, ESQUINAS.apply { position(0) })
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        pixeles.rewind()
        GLES20.glReadPixels(0, 0, ancho, alto, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixeles)
        if (GLES20.glGetError() != GLES20.GL_NO_ERROR) throw IOException("El teléfono no pudo leer la imagen del video")
        pixeles.rewind()
        mapa.copyPixelsFromBuffer(pixeles)
        return mapa
    }

    fun cerrar() {
        superficie.release()
        origen.release()
        hilo.quitSafely()
        EGL14.eglMakeCurrent(pantalla, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(pantalla, destino)
        EGL14.eglDestroyContext(pantalla, contexto)
        EGL14.eglReleaseThread()
    }

    private companion object {
        val ESQUINAS = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)) }
        const val VERTICES = """attribute vec2 p; uniform mat4 giro; uniform vec2 paso; varying vec2 a; varying vec2 b; varying vec2 c; varying vec2 d;
            vec2 en(vec2 q) { return (giro * vec4(q, 0.0, 1.0)).xy; }
            void main() { gl_Position = vec4(p, 0.0, 1.0); vec2 t = p * 0.5 + 0.5; a = en(t + paso); b = en(t - paso);
            c = en(t + vec2(paso.x, -paso.y)); d = en(t + vec2(-paso.x, paso.y)); }"""
        const val COLORES = """#extension GL_OES_EGL_image_external : require
            precision mediump float; uniform samplerExternalOES s; varying vec2 a; varying vec2 b; varying vec2 c; varying vec2 d;
            void main() { gl_FragColor = vec4(0.25 * (texture2D(s, a) + texture2D(s, b) + texture2D(s, c) + texture2D(s, d)).rgb, 1.0); }"""
    }
}
