package com.wstickers.app

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Las herramientas del editor, que se abren en cualquier orden, y las dos pantallas que salen de él. */
enum class Paso(val titulo: String) {
    RECORTAR("Cortar"), ENCUADRAR("Fondo"), SONIDO("Sonido"), TEXTO("Texto"), EMOJIS("Emojis"), CORREGIR("Corregir recorte"), GUARDAR("Guardar sticker")
}

/** Un trozo de algo que dura [totalMs]: nunca más de lo que acepta WhatsApp ni menos de [minimo]. */
class Trozo(val totalMs: Long, private val minimo: Long, largo: Long = 6_000) {
    var inicio by mutableStateOf(0L)
        private set
    var fin by mutableStateOf(minOf(totalMs, largo))
        private set

    /** Lo que se ve en la cinta. */
    var desde by mutableStateOf(0L)
        private set
    var hasta by mutableStateOf(totalMs)
        private set
    val ms get() = fin - inicio
    val cerca get() = hasta - desde < totalMs

    init { if (totalMs > 60_000) acercar() }

    fun moverInicio(ms: Long) { inicio = ms.coerceIn(maxOf(0, fin - MAXIMO_MS), maxOf(0, fin - minimo)) }
    fun moverFin(ms: Long) { fin = ms.coerceIn(minOf(totalMs, inicio + minimo), minOf(totalMs, inicio + MAXIMO_MS)) }
    /** Vuelve a un trozo que ya se había elegido. */
    fun volverA(i: Long, f: Long) { inicio = i; fin = f }
    fun correr(ms: Long) { val l = this.ms; inicio = ms.coerceIn(0, totalMs - l); fin = inicio + l }

    /** Cambia el largo sin mover el inicio, salvo que no quepa. */
    fun largo(ms: Long) { val l = minOf(ms, totalMs); inicio = minOf(inicio, totalMs - l); fin = inicio + l }
    fun acercar() { val v = minOf(totalMs, maxOf(ms * 3, 12_000)); desde = ((inicio + fin) / 2 - v / 2).coerceIn(0, totalMs - v); hasta = desde + v }
    fun alejar() { desde = 0; hasta = totalMs }

    /** Corre lo que se ve, para recorrer algo largo sin alejarse. */
    fun pasear(sentido: Int) { val v = hasta - desde; desde = (desde + sentido * v * 2 / 3).coerceIn(0, totalMs - v); hasta = desde + v; if (inicio < desde || fin > hasta) correr((desde + (v - ms) / 2)) }
}

/** Un sonido que no es el del video. */
class Audio(val uri: Uri, val nombre: String, val trozo: Trozo, val onda: List<Float>)

enum class DeDonde { VIDEO, OTRO, NADA }

/** Lo que se está haciendo mientras hay que esperar. */
class Espera(val que: String, val parte: Float?)

/** Un sticker a medio hacer: todo lo elegido y lo ya calculado. Vive hasta que se guarda o se descarta. */
class Creacion(private val context: Context, private val tareas: CoroutineScope, private val alFallar: (String) -> Unit, private val parejo: () -> Boolean) {
    /* ---------- de dónde sale ---------- */
    var video: Uri? = null
        private set
    /** Los videos de YouTube traen el sonido aparte. */
    var sonidoDelVideo: Uri? = null
        private set
    var foto: Bitmap? = null
        private set
    var ancho = 1; private set
    var alto = 1; private set
    lateinit var trozo: Trozo
        private set
    val esFoto get() = foto != null
    private val carpeta = File(context.cacheDir, "creando/${System.nanoTime()}").apply { mkdirs() }

    /** El nombre que traía el video, si llegó por un enlace. */
    var titulo = ""
        private set

    var paso by mutableStateOf(Paso.RECORTAR)
/** La última herramienta: ahí se vuelve desde «Guardar». */
    private var antes = Paso.ENCUADRAR
    val herramientas get() = Paso.entries.filter { it < Paso.CORREGIR && !(esFoto && it == Paso.RECORTAR) }

    /* ---------- deshacer ---------- */
    private data class Estado(
        val trozo: Pair<Long, Long>?, val silueta: Boolean, val encuadre: Encuadre, val trazos: List<Trazo>, val frases: List<Frase>, val cual: Int,
        val deDonde: DeDonde, val otro: Audio?, val trozoDelOtro: Pair<Long, Long>?, val volumen: Int, val efectos: Efectos, val emojis: List<String>,
    )
    private fun estado() = Estado(if (esFoto) null else trozo.inicio to trozo.fin, silueta, encuadre, trazos, frases, cual, deDonde, otro, otro?.trozo?.let { it.inicio to it.fin }, volumen, efectos, emojis)
    private var historia by mutableStateOf(emptyList<Estado>())
    val sePuedeDeshacer get() = historia.size > 1

    /** Recuerda cada cambio cuando la mano se detiene: un arrastre cuenta como uno solo. */
    suspend fun recordar() = snapshotFlow { if (espera == null) estado() else null }.collectLatest { e ->
        if (e == null) return@collectLatest
        delay(350)
        if (e != historia.lastOrNull()) historia = (historia + e).takeLast(60)
    }

    fun deshacer() {
        if (estado() == historia.lastOrNull()) { if (historia.size < 2) return; historia = historia.dropLast(1) }
        val e = historia.lastOrNull() ?: return
        callar()
        e.trozo?.let { trozo.volverA(it.first, it.second) }
        e.trozoDelOtro?.let { e.otro?.trozo?.volverA(it.first, it.second) }
        silueta = e.silueta; encuadre = e.encuadre; trazos = e.trazos; frases = e.frases; cual = e.cual
        deDonde = e.deDonde; otro = e.otro; volumen = e.volumen; efectos = e.efectos; emojis = e.emojis
        if (silueta && sinCorregir != null) tareas.launch { usarSilueta() }
        prepararMuestra()
        prepararOnda()
    }

    /* ---------- imagen ---------- */
    /** La foto, o el primer cuadro del trozo: con ella se elige el encuadre. */
    var muestra by mutableStateOf<Bitmap?>(null)
        private set
    private var muestraDe = -1L
    /** La muestra sin su fondo y ya corregida. */
    var recorte by mutableStateOf<Bitmap?>(null)
        private set
    private var sinCorregir: Bitmap? = null
    var silueta by mutableStateOf(false)
        private set
    var encuadre by mutableStateOf(Encuadre())
        private set
    private var trazos by mutableStateOf(emptyList<Trazo>())
    val hayTrazos get() = trazos.isNotEmpty()
    /** Los textos, del que está más atrás al que está más adelante. Siempre hay al menos uno, aunque esté vacío. */
    var frases by mutableStateOf(listOf(Frase()))
        private set
    private var cual by mutableStateOf(0)
    var frase: Frase
        get() = frases[cual]
        set(f) { frases = frases.toMutableList().also { it[cual] = f.dentro() } }

    /** Pasa a editar otro. Los que quedaron vacíos se van. */
    fun elegirFrase(f: Frase) { frases = frases.filter { it === f || it.texto.isNotBlank() }; cual = frases.indexOfFirst { it === f }.coerceAtLeast(0) }
    val cabeOtraFrase get() = frases.size < 5 && frase.texto.isNotBlank()

    /** Un texto más, con el mismo aspecto del que se estaba editando y en un lugar desocupado. */
    fun otraFrase() {
        if (!cabeOtraFrase) return
        val lugar = listOf(Lugar.ABAJO, Lugar.ARRIBA, Lugar.CENTRO).firstOrNull { l -> frases.none { it.lugar == l } } ?: Lugar.CENTRO
        val nueva = frase.copy(texto = "", lugar = lugar, talla = 1f, giro = 0f)
        frases = frases + nueva
        cual = frases.lastIndex
    }

    fun quitarFrase() {
        val quedan = frases - frase
        frases = quedan.ifEmpty { listOf(frase.copy(texto = "")) }
        cual = frases.lastIndex
    }

    /* ---------- sonido ---------- */
    var deDonde by mutableStateOf(DeDonde.NADA)
        private set
    var otro by mutableStateOf<Audio?>(null)
        private set
    var volumen by mutableStateOf(100)
    var efectos by mutableStateOf(Efectos())
    var ondaLista by mutableStateOf<List<Float>?>(null)
        private set
    var sonando by mutableStateOf(false)
        private set
    private var pista: AudioTrack? = null
    private var preparado: Pair<PlanDeSonido, ShortArray>? = null
    var tieneSonido = false
        private set

    /* ---------- resultado ---------- */
    var reparto by mutableStateOf(Reparto.PAREJO)
        private set
    var emojis by mutableStateOf(listOf("😂"))
    var espera by mutableStateOf<Espera?>(null)
        private set
    var listo by mutableStateOf<File?>(null)
        private set
    var pesoKb by mutableFloatStateOf(0f)
        private set
    var sonidoListo: File? = null
        private set
    private var rollo: Pair<Any, Rollo>? = null
    private var hechoCon: Any? = null
    private var trabajo: Job? = null
    private var vuelta = 0

    /* ---------- partir ---------- */

    fun abrirVideo(uri: Uri, sonido: Uri? = null, alTerminar: () -> Unit) = trabajar("Abriendo el video") { ponerVideo(uri, sonido); alTerminar() }

    /** Trae un video de YouTube, TikTok o Instagram y lo abre. */
    fun abrirEnlace(enlace: String, alTerminar: () -> Unit) = trabajar("Buscando en ${sitioDe(enlace)}") {
        val yo = vuelta
        val v = leyendo { traerVideo(context, enlace, carpeta) { p -> (yo == vuelta).also { if (it) espera = Espera("Bajando de ${sitioDe(enlace)}", p) } } }
        titulo = v.titulo
        ponerVideo(v.video.uri(), v.sonido?.uri())
        alTerminar()
    }

    private suspend fun ponerVideo(uri: Uri, sonido: Uri?) {
        val d = withContext(Dispatchers.IO) { datosDeVideo(context, uri) }
        if (d.ms < 300) throw IOException("Ese video es demasiado corto")
        video = uri; sonidoDelVideo = sonido; ancho = d.ancho; alto = d.alto
        trozo = Trozo(d.ms, 300)
        tieneSonido = d.conSonido || sonido != null
        deDonde = if (tieneSonido) DeDonde.VIDEO else DeDonde.NADA
        paso = Paso.RECORTAR
        historia = listOf(estado())
    }

    fun abrirImagen(uri: Uri, alTerminar: () -> Unit) = trabajar("Abriendo la foto") {
        val b = withContext(Dispatchers.IO) { abrirFoto(context, uri) }
        foto = b; muestra = b; ancho = b.width; alto = b.height
        emojis = listOf("🙂")
        paso = Paso.ENCUADRAR
        historia = listOf(estado())
        alTerminar()
    }

    /* ---------- pasos ---------- */

    fun irA(p: Paso) {
        callar()
        if (paso < Paso.CORREGIR) antes = paso
        paso = p
        if (p != Paso.RECORTAR && p != Paso.GUARDAR) prepararMuestra()
        if (p == Paso.SONIDO) prepararOnda()
        if (p == Paso.GUARDAR) terminar()
    }

    /** False si ya no hay a dónde volver: lo que queda es salir del editor. */
    fun volver(): Boolean {
        when { espera != null -> cancelar(); paso == Paso.CORREGIR -> irA(Paso.ENCUADRAR); paso == Paso.GUARDAR -> irA(antes); else -> return false }
        return true
    }

    fun cancelar() {
        vuelta++
        trabajo?.cancel()
        espera = null
        if (paso == Paso.GUARDAR && listo == null) irA(antes)
    }

    /** Hace algo largo, de a uno, mostrando cómo va. [que] corre en el hilo principal. */
    private fun trabajar(nombre: String, que: suspend () -> Unit) {
        trabajo?.cancel()
        val yo = ++vuelta
        espera = Espera(nombre, null)
        trabajo = tareas.launch {
            try {
                que()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (yo == vuelta) alFallar(e.message ?: "Algo falló")
            } catch (_: OutOfMemoryError) {
                if (yo == vuelta) alFallar("Al teléfono no le alcanzó la memoria. Prueba con un trozo más corto")
            } finally {
                if (yo == vuelta) espera = null
            }
        }
    }

    private suspend fun <T> leyendo(que: () -> T): T = runInterruptible(Dispatchers.IO) { que() }

    /* ---------- encuadrar ---------- */

    private fun prepararMuestra() {
        val v = video ?: return
        if (muestraDe == trozo.inicio) { if (silueta && recorte == null) trabajar("Quitando el fondo") { quitarFondo() }; return }
        trabajar("Buscando el cuadro") {
            val (w, h) = tamanoDeLectura(1f)
            var b: Bitmap? = null
            leyendo { leerCuadros(context, v, listOf(trozo.inicio), w, h) { _, m -> b = m.copy(Bitmap.Config.ARGB_8888, false); true } }
            muestra = b
            muestraDe = trozo.inicio
            sinCorregir = null
            recorte = null
            if (silueta) quitarFondo()
        }
    }

    /** El tamaño en que conviene leer el video: lo justo para que el sticker salga nítido. */
    private fun tamanoDeLectura(zoom: Float): Pair<Int, Int> {
        val e = minOf(1f, Encuadre(true, maxOf(1.25f, zoom)).escala(ancho, alto), 1600f / maxOf(ancho, alto))
        return maxOf(2, (ancho * e).toInt()) to maxOf(2, (alto * e).toInt())
    }

    fun conSilueta(si: Boolean) {
        if (si == silueta) return
        if (!si) { silueta = false; encuadre = encuadre.copy(zoom = 1f, dx = 0f, dy = 0f); return }
        if (muestra == null) return
        trabajar("Quitando el fondo") { quitarFondo() }
    }

    private suspend fun quitarFondo() {
        val b = muestra ?: return
        if (sinCorregir == null) try {
            val yo = vuelta
            Recortador { avisar(BAJANDO, null, yo) }.use { sinCorregir = it.recortar(b) }
        } catch (e: IOException) {
            silueta = false
            if (!esFoto) throw e
            // Una foto se puede recortar a mano desde cero.
            sinCorregir = b
            alFallar("${e.message}. Rodea con el dedo lo que quieres dejar")
            usarSilueta()
            irA(Paso.CORREGIR)
            return
        }
        usarSilueta()
    }

    private suspend fun usarSilueta() {
        val base = sinCorregir ?: return
        val f = muestra ?: return
        val t = trazos
        val r = withContext(Dispatchers.Default) { corregir(f, base, t) }
        recorte = r
        if (!silueta) encuadre = withContext(Dispatchers.Default) { centrar(r, encuadre) } ?: encuadre
        silueta = true
    }

    fun trazar(t: Trazo) { trazos = trazos + t; tareas.launch { usarSilueta() } }
    fun deshacerTrazo() { trazos = trazos.dropLast(1); tareas.launch { usarSilueta() } }
    fun centrarSilueta() { recorte?.let { r -> centrar(r, encuadre)?.let { encuadre = it } } }

    fun encuadrar(e: Encuadre) { encuadre = e.dentro(ancho, alto, silueta) }

    /** La imagen con que se arma la vista previa. */
    val aLaVista get() = if (silueta) recorte else muestra

    /* ---------- sonido ---------- */

    private fun plan(): PlanDeSonido? = when (deDonde) {
        DeDonde.NADA -> null
        DeDonde.VIDEO -> video?.let { PlanDeSonido(sonidoDelVideo ?: it, trozo.inicio, trozo.fin, volumen, parejo(), efectos) }
        DeDonde.OTRO -> otro?.let { PlanDeSonido(it.uri, it.trozo.inicio, it.trozo.fin, volumen, parejo(), efectos) }
    }

    fun usarSonido(d: DeDonde) { callar(); deDonde = d; prepararOnda() }

    fun ponerAudio(uri: Uri, nombre: String) = trabajar("Abriendo el audio") {
        val medidor = MedidorDePicos()
        leyendo {
            decodificar(context, uri, 0, 20 * 60_000) { d, n, f -> medidor.sumar(d, n, f); !Thread.currentThread().isInterrupted }
        }
        val ms = medidor.duracionMs
        val picos = medidor.terminar()
        if (ms < 100) throw IOException("Ese audio es demasiado corto")
        otro = Audio(uri, nombre, Trozo(ms, 100, MAXIMO_MS), barras(picos, 0, ms, minOf(4000, maxOf(60, (ms / 50).toInt()))))
        deDonde = DeDonde.OTRO
        callar()
        actualizarOnda()
    }

    private var ondaDe: PlanDeSonido? = null

    /** Vuelve a calcular la onda un momento después del último cambio. */
    fun prepararOnda() {
        if (espera != null) return
        tareas.launch { val p = plan(); delay(250); if (p == plan()) try { actualizarOnda() } catch (e: IOException) { alFallar(e.message.orEmpty()) } }
    }

    private suspend fun actualizarOnda() {
        val p = plan()
        if (p == null) { ondaLista = null; ondaDe = null; return }
        if (p == ondaDe) return
        val x = sonidoDe(p)
        ondaDe = p
        ondaLista = onda(x, 48)
    }

    private suspend fun sonidoDe(p: PlanDeSonido): ShortArray =
        preparado?.takeIf { it.first == p }?.second ?: leyendo { preparar(context, p) }.also { preparado = p to it }

    fun oir() {
        if (sonando) { callar(); return }
        val p = plan() ?: return
        tareas.launch {
            try {
                val x = sonidoDe(p)
                callar()
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(x.size * 2).build()
                t.write(x, 0, x.size)
                t.play()
                pista = t
                sonando = true
                delay(x.size / 48L + 150)
                if (pista === t) callar()
            } catch (e: IOException) {
                alFallar(e.message ?: "No se pudo reproducir")
            } catch (_: IllegalStateException) {
                alFallar("El teléfono no pudo reproducir ese sonido")
            } catch (_: UnsupportedOperationException) {
                alFallar("El teléfono no pudo reproducir ese sonido")
            }
        }
    }

    fun callar() { pista?.release(); pista = null; sonando = false }

    /* ---------- terminar ---------- */

    fun repartir(r: Reparto) { if (r != reparto) { reparto = r; terminar() } }

    /** Deja hechos el WebP y el sonido. Lo que no cambió desde la última vez no se vuelve a calcular. */
    private fun terminar() {
        val p = plan()
        val clave = listOf(if (esFoto) 0L to 0L else trozo.inicio to trozo.fin, encuadre, silueta, trazos, frases, reparto, p)
        if (clave == hechoCon && listo != null) return
        listo = null
        trabajar("Creando el sticker") {
            val webp = if (esFoto) {
                val b = aLaVista ?: throw IOException("Falta la foto")
                withContext(Dispatchers.Default) { Webp.fija(Compositor(context, encuadre, frases, silueta).componer(b, ancho, alto)) }
            } else {
                val r = filmar(clave.take(5))
                val yo = vuelta
                avisar("Ajustando el peso", 0f, yo)
                val como = reparto
                leyendo { Webp.animar(r, como) { avisar("Ajustando el peso", it, yo) } }
            }
            val sonido = p?.let { espera = Espera("Preparando el sonido", null); sonidoDe(it) }
            leyendo {
                sonidoListo = sonido?.let { guardarSonido(it, carpeta, "sonido") }
                // Con otro nombre cada vez, para que la vista previa no muestre el anterior.
                carpeta.listFiles { f -> f.extension == "webp" }?.forEach { it.delete() }
                listo = File(carpeta, "sticker-${System.nanoTime()}.webp").apply { writeBytes(webp) }
            }
            pesoKb = webp.size / 1024f
            hechoCon = clave
        }
    }

    /** Quien informa puede ir atrasado: si ya se canceló, no se le hace caso. */
    private fun avisar(que: String, parte: Float?, yo: Int) { if (yo == vuelta) espera = Espera(que, parte) }

    /** Lee el trozo, le hace todo lo pedido a cada cuadro y los deja en el disco. */
    private suspend fun filmar(clave: Any): Rollo {
        rollo?.let { if (it.first == clave) return it.second }
        rollo?.second?.borrar()
        rollo = null
        val v = video ?: throw IOException("Falta el video")
        // Quitar el fondo toma tiempo en cada cuadro: con menos, la espera es razonable.
        val paso = if (silueta) 83 else if (trozo.ms <= 5_000) 50 else 66
        // Solo los que caben enteros: con uno de más, un trozo de 10 s se pasaría de lo que acepta WhatsApp.
        val tiempos = List(maxOf(2, (trozo.ms / paso).toInt())) { trozo.inicio + it * paso }
        val r = Rollo(File(carpeta, "cuadros"), paso)
        val c = Compositor(context, encuadre, frases, silueta)
        val (w, h) = tamanoDeLectura(encuadre.zoom)
        val nombre = if (silueta) "Quitando el fondo, cuadro por cuadro" else "Leyendo el video"
        val yo = vuelta
        val recortador = if (silueta) Recortador { avisar(BAJANDO, null, yo) } else null
        avisar(nombre, 0f, yo)
        try {
            leyendo {
                leerCuadros(context, v, tiempos, w, h) { i, b ->
                    val limpio = if (recortador != null) runBlocking { recortador.recortar(b, true) } else b
                    val x = c.componer(limpio, ancho, alto)
                    if (limpio !== b) limpio.recycle()
                    r.agregar(x)
                    x.recycle()
                    avisar(nombre, (i + 1f) / tiempos.size, yo)
                    !Thread.currentThread().isInterrupted
                }
            }
        } catch (e: IOException) {
            // A veces el objeto aparece recién más adelante en el trozo.
            throw if (e.message == Recortador.SIN_SILUETA) IOException("${e.message} al comienzo del trozo. Empieza donde ya se vea lo que quieres dejar", e) else e
        } finally {
            recortador?.close()
        }
        rollo = clave to r
        return r
    }

    fun cerrar() { vuelta++; trabajo?.cancel(); callar(); carpeta.deleteRecursively() }
}

private const val BAJANDO = "Bajando el recorte automático. Solo pasa la primera vez"

/** Imágenes chicas repartidas entre dos momentos del video, para la cinta del recorte. */
suspend fun tiras(context: Context, uri: Uri, desde: Long, hasta: Long, cuantas: Int, alLlegar: (Int, Bitmap) -> Unit) = withContext(Dispatchers.IO) {
    val m = MediaMetadataRetriever()
    try {
        m.setDataSource(context, uri)
        for (i in 0 until cuantas) {
            coroutineContext.ensureActive()
            val us = (desde + (hasta - desde) * (2 * i + 1) / (2 * cuantas)) * 1000
            val b = if (Build.VERSION.SDK_INT >= 27) m.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160) else m.getFrameAtTime(us)
            if (b != null) withContext(Dispatchers.Main) { alLlegar(i, b) }
        }
    } catch (_: RuntimeException) {
        // Sin imágenes la cinta igual sirve.
    } finally {
        m.release()
    }
}

/** El nombre con que la persona conoce el archivo. */
fun nombreDe(context: Context, uri: Uri): String = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
} catch (_: RuntimeException) { null }?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Audio"
