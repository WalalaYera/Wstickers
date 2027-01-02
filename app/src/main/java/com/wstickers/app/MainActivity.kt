package com.wstickers.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.PickVisualMediaRequest
import androidx.core.content.FileProvider
import com.wstickers.youtube.YoutubeBusqueda
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Lo que se muestra encima de la pantalla: un título, una explicación y a veces un botón. */
class Aviso(
    val titulo: String, val texto: String, val boton: String? = null,
    val otro: String? = null, val alTocarOtro: () -> Unit = {}, val alTocar: () -> Unit = {},
)

class MainActivity : ComponentActivity() {
    private val guardados by lazy { AjustesGuardados(this) }
    var ajustes by mutableStateOf(Ajustes())
        private set
    var whatsapps by mutableStateOf(emptyList<WhatsApp>())
        private set

    /** Por cada WhatsApp instalado, los paquetes que ya tiene. */
    var agregados by mutableStateOf(emptyMap<String, Set<String>>())
        private set
    private val mis by lazy { MisStickers(this) }

    /** El paquete «Mis stickers», o null si todavía no se elige ninguno. */
    var mios by mutableStateOf<Paquete?>(null)
        private set
    var aviso by mutableStateOf<Aviso?>(null)

    /** El paquete que espera que se elija en cuál de los WhatsApp ponerlo. */
    var porPoner by mutableStateOf<Paquete?>(null)
    private var sonando: MediaPlayer? = null

    private val mas by lazy { MisPaquetes(this) }

    /** Los paquetes que hizo la persona, del más nuevo al más viejo. */
    var propios by mutableStateOf(emptyList<Paquete>())
        private set
    private val tareas = MainScope()

    /** El sticker que se está haciendo, si hay uno. */
    var creando by mutableStateOf<Creacion?>(null)
        private set

    /** Lo que se está abriendo, antes de que haya algo que mostrar. */
    var abriendo by mutableStateOf<Creacion?>(null)
        private set
    var nuevoSticker by mutableStateOf(false)
    var nuevaColeccion by mutableStateOf(false)
    var elegirSonido by mutableStateOf(false)
    var buscador by mutableStateOf<Buscador?>(null)
        private set

    /** Lo último que se buscó en YouTube. Se queda en el teléfono. */
    var recientes by mutableStateOf(emptyList<String>())
        private set

    /** La pantalla a la que hay que ir después de guardar o abrir un paquete. */
    var irAPaquete by mutableStateOf<String?>(null)
    private var porCopiar: Paquete? = null

    private val elegirImagen = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::empezar) }
    private val elegirAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) creando?.ponerAudio(u, nombreDe(this, u)) }
    private val elegirPaquete = registerForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(::importar) }
    private val guardarCopia = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        val p = porCopiar ?: return@registerForActivityResult
        if (u != null) enFondo({ (contentResolver.openOutputStream(u) ?: throw IOException("No se pudo guardar ahí")).use { mas.exportar(p, it) } }) {
            aviso = Aviso("Copia guardada", "Para recuperarla, baja en el inicio hasta «Abrir una colección guardada».")
        }
    }

    private val agregar = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val (w, id) = mis.pedido ?: ("" to "")
        mis.pedido = null
        Registro.anotar(this, "WhatsApp respondió ${if (r.resultCode == Activity.RESULT_OK) "OK" else "código ${r.resultCode}"}: ${Registro.describir(r.data)}")
        if (r.resultCode != Activity.RESULT_CANCELED) (listOfNotNull(mios) + propios).find { it.id == id }?.let { mis.anotarEnviado(w, it) }
        revisarWhatsApp()
        val error = r.data?.getStringExtra("validation_error")
        val p = (listOfNotNull(mios) + propios).find { it.id == id }
        val whatsapp = whatsapps.find { it.paquete == w }
        // Rechazó uno de menos de 3: se prueba al tiro con vacíos, sin que la persona tenga que hacer nada.
        if (r.resultCode == Activity.RESULT_CANCELED && error != null && p != null && p.corto && whatsapp != null && !mis.rellena(w)) conVacios(whatsapp, p)
        else contar(w, id, r.resultCode != Activity.RESULT_CANCELED, error)
    }

    private fun conVacios(w: WhatsApp, p: Paquete) {
        Registro.anotar(this, "No aceptó ${p.stickers.size}: se completa con vacíos")
        mis.rellenar(w)
        ponerEn(w, p)
    }

    /** Dice si el paquete quedó o no en WhatsApp, según lo que contesta WhatsApp mismo. */
    private fun contar(w: String, id: String, acepto: Boolean, error: String?) {
        val p = (listOfNotNull(mios) + propios + Paquetes.incluidos(this)).find { it.id == id } ?: return
        val whatsapp = whatsapps.find { it.paquete == w } ?: return
        val quedo = id in agregados[w].orEmpty()
        Registro.anotar(this, "Después: $id lo tiene = ${whatsapp.consultar(this, p)}")
        aviso = if (acepto && quedo) Aviso(
            "Listo, ya está en WhatsApp",
            "Para usarlo, abre un chat, toca el botón de stickers y busca la colección «${p.nombre}» en la fila de iconos.", "Abrir WhatsApp",
        ) { abrir(whatsapp) }
        else Aviso(
            "No se agregó a WhatsApp",
            (error?.let { "Esto respondió: $it\n\n" } ?: "Si cancelaste, no pasa nada. Si no, ") +
                (if (error == null) "copia" else "Copia") + " el informe y pégalo en el chat del proyecto: muestra en qué paso falló.",
            "Copiar informe", if (p.corto && !mis.rellena(w)) "Completar con espacios vacíos" else if (MisStickers.es(id)) "Probar como colección nueva" else null,
            { if (p.corto && !mis.rellena(w)) conVacios(whatsapp, p) else { mis.empezarDeNuevo(); mios = mis.paquete(); mios?.let { ponerEn(whatsapp, it) } } },
        ) { copiarInforme() }
    }

    fun copiarInforme() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Informe de Wstickers", Registro.informe(this)))
        aviso = Aviso("Informe copiado", "Ahora pégalo en el chat del proyecto. Trae la versión de tu teléfono y de WhatsApp, y lo que pasó entre las dos apps. Nada de tus chats.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        ajustes = guardados.leer()
        mios = mis.paquete()
        propios = mas.todos()
        recientes = guardados.busquedas()
        File(cacheDir, "creando").deleteRecursively()
        if (savedInstanceState == null) recibir(intent)
        setContent {
            val oscuro = when (ajustes.tema) {
                Tema.SISTEMA -> isSystemInDarkTheme()
                Tema.CLARO -> false
                Tema.OSCURO -> true
            }
            LaunchedEffect(oscuro) {
                val barras = if (oscuro) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(barras, barras)
            }
            App(this, oscuro)
        }
    }

    override fun onResume() { super.onResume(); revisarWhatsApp() }
    override fun onStop() { callar(); creando?.callar(); super.onStop() }
    override fun onDestroy() { tareas.cancel(); creando?.cerrar(); super.onDestroy() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); recibir(intent) }

    /* ---------- crear ---------- */

    fun buscarVideo() { nuevoSticker = false; elegirImagen.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    fun buscarFoto() { nuevoSticker = false; elegirImagen.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    fun buscarAudio() = elegirAudio.launch(arrayOf("audio/*", "video/*", "application/ogg"))

    /** Lo que llega con Compartir desde otra app, o un paquete que se abre desde un chat o una carpeta. */
    private fun recibir(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type == "text/plain" && !i.hasExtra(Intent.EXTRA_STREAM)) {
            traerTexto(i.getStringExtra(Intent.EXTRA_TEXT).orEmpty(), "Ahí no hay un video", "Sirven los enlaces a videos de YouTube, TikTok e Instagram.")
            return
        }
        @Suppress("DEPRECATION")
        val u = when (i?.action) { Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM); Intent.ACTION_VIEW -> i.data; else -> null } ?: return
        val tipo = contentResolver.getType(u) ?: i?.type.orEmpty()
        if (tipo.startsWith("video/") || tipo.startsWith("image/")) empezar(u, tipo) else importar(u)
    }

    private fun empezar(u: Uri) = empezar(u, contentResolver.getType(u).orEmpty())

    private fun empezar(u: Uri, tipo: String) = abrir { c, listo -> if (tipo.startsWith("image/")) c.abrirImagen(u, listo) else c.abrirVideo(u, null, listo) }

    /** Trae el video de un enlace. Si no se puede, ofrece la otra salida: bajarlo aparte y elegirlo del teléfono. */
    fun traer(enlace: String) {
        abrir({ m -> Aviso("No se pudo bajar", "$m.\n\nSi ya lo tienes en el teléfono, elígelo desde ahí.", "Intentar de nuevo", "Elegir del teléfono", ::buscarVideo) { traer(enlace) } }) { c, listo ->
            c.abrirEnlace(enlace, listo)
        }
    }

    /** Abre el enlace que esté copiado. */
    fun pegarEnlace() {
        nuevoSticker = false
        val texto = getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        traerTexto(texto, "No hay un enlace copiado", "En YouTube, TikTok o Instagram toca Compartir y «Copiar enlace», y vuelve aquí. También puedes elegir Wstickers en ese mismo menú.")
    }

    private fun traerTexto(texto: String, titulo: String, explicacion: String) {
        val enlace = enlaceDeVideo(texto)
        if (enlace != null) traer(enlace) else aviso = Aviso(titulo, explicacion)
    }

    /* ---------- buscador ---------- */

    fun abrirBuscador() { nuevoSticker = false; buscador = Buscador("") }
    fun cerrarBuscador() { buscador?.trabajo?.cancel(); buscador = null }

    /** Un enlace escrito en el buscador se trae directo. */
    fun buscar(texto: String, tipo: YoutubeBusqueda.Tipo = YoutubeBusqueda.Tipo.TODO) {
        enlaceDeVideo(texto)?.let { traer(it); return }
        if ("://" in texto) { aviso = Aviso("Ese enlace no sirve", "Sirven los de videos de YouTube, TikTok e Instagram."); return }
        if (texto.isBlank()) return
        buscador?.trabajo?.cancel()
        buscador = Buscador(texto.trim(), tipo)
        recientes = (listOf(texto.trim()) + recientes).distinctBy { it.lowercase() }.take(8)
        guardados.guardarBusquedas(recientes)
        masVideos()
    }

    /** Cambia entre todo, Shorts y videos, y busca de nuevo si ya hay algo escrito. */
    fun filtrarBusqueda(texto: String, tipo: YoutubeBusqueda.Tipo) {
        if (texto.isNotBlank() && "://" !in texto) { buscar(texto, tipo); return }
        buscador?.trabajo?.cancel()
        buscador = Buscador("", tipo)
    }

    fun masVideos() {
        val b = buscador ?: return
        if (b.cargando || !b.busqueda.hayMas()) return
        b.cargando = true
        b.fallo = null
        b.trabajo = tareas.launch {
            try {
                val nuevos = withContext(Dispatchers.IO) { b.busqueda.mas() }
                b.corregido = b.busqueda.corregido()
                b.videos = (b.videos + nuevos).distinctBy { it.enlace }
            } catch (e: IOException) {
                b.fallo = e.message
            } finally {
                b.cargando = false
            }
        }
    }

    private fun abrir(explicar: (String) -> Aviso = { Aviso("No se pudo", "$it.") }, que: (Creacion, () -> Unit) -> Unit) {
        abriendo?.cerrar()
        val c = Creacion(this, tareas, { m -> aviso = explicar(m) }) { ajustes.parejo }
        abriendo = c
        // Desde aquí los fallos son de otra cosa: ya no sirve ofrecer traerlo de nuevo.
        que(c) { creando?.cerrar(); creando = c; abriendo = null }
    }

    fun dejarDeAbrir() { abriendo?.cerrar(); abriendo = null }
    fun descartar() { creando?.cerrar(); creando = null; elegirSonido = false }

    fun guardarEnNuevo(c: Creacion, nombre: String, animado: Boolean) = guardarSticker(c, mas.crear(nombre, ajustes.autor, animado))

    fun guardarSticker(c: Creacion, id: String) {
        val webp = c.listo ?: return
        c.callar()
        enFondo({
            val p = mas.buscar(id) ?: throw IOException("Esa colección ya no existe")
            val bytes = webp.readBytes().let { if (c.esFoto && p.animado) Webp.quietaPeroAnimada(it) else it }
            if (!mas.agregar(id, bytes, c.sonidoListo, c.frases.joinToString(" ") { it.texto.trim() }.replace('\n', ' ').trim().ifEmpty { c.titulo.take(40).trim() }.ifEmpty { "Sticker ${p.stickers.size + 1}" }, c.emojis)) throw IOException("Esa colección ya tiene 30 stickers")
        }) { descartar(); cerrarBuscador(); releer(); irAPaquete = id }
    }

    /** Algo con archivos, fuera del hilo principal. Si falla, lo dice. */
    private fun enFondo(que: () -> Unit, alTerminar: () -> Unit) {
        tareas.launch {
            try {
                withContext(Dispatchers.IO) { que() }
                alTerminar()
            } catch (e: IOException) {
                aviso = Aviso("No se pudo", "${e.message ?: "Algo falló"}.")
            } catch (_: SecurityException) {
                aviso = Aviso("No se pudo", "Android no dejó abrir ese archivo.")
            }
        }
    }

    private fun releer() { propios = mas.todos(); revisarWhatsApp() }

    /* ---------- actualizar ---------- */

    /** Lo que falta de una actualización, mientras se busca o se baja. */
    var actualizando by mutableStateOf<Espera?>(null)
        private set
    private var bajada: Job? = null

    /** Baja la última versión, si hay una más nueva, y abre el instalador de Android. */
    fun actualizar() {
        bajada?.cancel()
        actualizando = Espera("Buscando la última versión", null)
        bajada = tareas.launch {
            val yo = coroutineContext[Job]
            try {
                val red = Actualizador()
                val v = withContext(Dispatchers.IO) { red.ultima() }
                if (v == null) { aviso = Aviso("Nada nuevo por ahora", "Todavía no hay versiones publicadas."); return@launch }
                if (!esPosterior(v.numero, BuildConfig.VERSION_NAME)) { aviso = Aviso("Estás al día", "La ${BuildConfig.VERSION_NAME} es la última versión."); return@launch }
                val apk = File(File(cacheDir, "actualizar").apply { deleteRecursively(); mkdirs() }, "Wstickers-${v.numero}.apk")
                withContext(Dispatchers.IO) { red.bajar(v, apk) { p -> (yo?.isActive != false).also { if (it) actualizando = Espera("Bajando la ${v.numero}", p) } } }
                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(this@MainActivity, "$packageName.archivos", apk), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: IOException) {
                if (yo?.isActive != false) aviso = Aviso("No se pudo actualizar", "${e.message ?: "Algo falló"}.")
            } catch (_: ActivityNotFoundException) {
                aviso = Aviso("No se pudo actualizar", "Este teléfono no dejó abrir el instalador.")
            } finally {
                if (bajada === yo) actualizando = null
            }
        }
    }

    fun dejarDeActualizar() { bajada?.cancel(); bajada = null; actualizando = null }

    /* ---------- los paquetes propios ---------- */

    /** Parte vacía. Queda con movimiento porque así acepta fotos y videos: las fotos se adaptan, los videos no. */
    fun crearColeccion(nombre: String) {
        nuevaColeccion = false
        var id = ""
        enFondo({ id = mas.crear(nombre.trim().ifEmpty { "Mi colección" }, ajustes.autor, true) }) { releer(); irAPaquete = id }
    }

    fun renombrar(p: Paquete, nombre: String, autor: String) {
        mas.renombrar(p, nombre.trim().ifEmpty { p.nombre }, autor.trim())
        if (autor.isNotBlank()) cambiar(ajustes.copy(autor = autor.trim()))
        releer()
    }
    fun mover(p: Paquete, s: Sticker, lugares: Int) { mas.mover(p, s, lugares); releer() }
    fun ponerEmojis(p: Paquete, s: Sticker, e: List<String>) { mas.emojis(p, s, e); releer() }
    fun borrarSticker(p: Paquete, s: Sticker) { mas.quitar(p, s); releer() }
    fun borrarPaquete(p: Paquete) { mas.borrar(p); releer() }

    fun mandar(p: Paquete) {
        val f = File(File(cacheDir, "compartir").apply { deleteRecursively(); mkdirs() }, archivoDe(p))
        enFondo({ f.outputStream().use { mas.exportar(p, it) } }) {
            val u = FileProvider.getUriForFile(this, "$packageName.archivos", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, u) }, null)
                // La propia app también abre estos archivos: ofrecerla aquí solo duplicaría el paquete.
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(componentName)))
        }
    }

    fun copiar(p: Paquete) { porCopiar = p; guardarCopia.launch(archivoDe(p)) }
    fun abrirPaquete() { nuevoSticker = false; elegirPaquete.launch(arrayOf("*/*")) }

    private fun importar(u: Uri) {
        var id = ""
        enFondo({ id = (contentResolver.openInputStream(u) ?: throw IOException("No se pudo abrir ese archivo")).use(mas::importar) }) { releer(); irAPaquete = id }
    }

    private fun archivoDe(p: Paquete) = p.nombre.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "Coleccion" } + ".wstickers"

    fun cambiar(a: Ajustes) { ajustes = a; guardados.guardar(a) }

    private fun revisarWhatsApp() {
        whatsapps = WhatsApp.instalados(this).onEach(mis::revisarRelleno)
        agregados = whatsapps.associate { w -> w.paquete to Paquetes.ofrecidos(this, w.paquete).filter { w.yaTiene(this, it) }.map { it.id }.toSet() }
    }

    fun loTiene(w: WhatsApp, p: Paquete) = p.id in agregados[w.paquete].orEmpty()

    /** Lo tiene, y tal como está ahora. */
    fun tiene(w: WhatsApp, p: Paquete) =
        loTiene(w, p) && ((!MisStickers.es(p.id) && !p.propio) || mis.alDia(w.paquete, p))

    /** Algún WhatsApp de este teléfono pide 3 por paquete y a [p] le faltan. */
    fun conRelleno(p: Paquete) = p.corto && whatsapps.any { mis.rellena(it.paquete) }

    /** Suma los elegidos a «Mis stickers» y se lo pasa a WhatsApp. */
    fun ponerSueltos(lista: List<Sticker>) {
        if (!mis.agregar(lista)) {
            aviso = Aviso("No caben tantos", "WhatsApp acepta hasta ${MisStickers.MAXIMO} por colección y ya tienes ${mis.elegidos().size} en «Mis stickers». Quita alguno o elige menos.")
            return
        }
        mios = mis.paquete()
        poner(mios!!)
    }

    fun quitar(lista: List<Sticker>) { mis.quitar(lista); mios = mis.paquete(); revisarWhatsApp() }

    fun poner(p: Paquete) = when (whatsapps.size) {
        0 -> aviso = Aviso("WhatsApp no está instalado", "Instálalo en este teléfono y prueba de nuevo.")
        1 -> ponerEn(whatsapps[0], p)
        else -> porPoner = p
    }

    fun ponerEn(w: WhatsApp, p: Paquete) = try {
        mis.pedido = w.paquete to p.id
        Registro.anotar(this, "Se pide a ${w.nombre} ${w.version} poner ${p.id}, ${p.stickers.size} stickers, versión ${p.paraWhatsApp(mis.rellena(w.paquete)).version}; antes lo tiene = ${w.consultar(this, p)}")
        agregar.launch(w.pedirAgregar(this, p))
    } catch (e: ActivityNotFoundException) {
        Registro.anotar(this, "No se pudo abrir: $e")
        aviso = Aviso("${w.nombre} es muy antiguo", "Esta versión no recibe paquetes de stickers. Actualízala y prueba de nuevo.", "Actualizar") { tienda(w.paquete) }
    }

    fun abrir(w: WhatsApp) { packageManager.getLaunchIntentForPackage(w.paquete)?.let(::startActivity) }

    fun tienda(paquete: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$paquete")))
    } catch (_: ActivityNotFoundException) {
        aviso = Aviso("No se pudo abrir Google Play", "Busca WhatsApp en la tienda de tu teléfono y actualízalo desde ahí.")
    }

    fun tocar(s: Sticker) {
        callar()
        val sonido = s.rutaSonido ?: return
        sonando = try {
            MediaPlayer().apply {
                abrirRuta(this@MainActivity, sonido).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { callar() }
                prepare()
                start()
            }
        } catch (_: Exception) {
            aviso = Aviso("No se pudo reproducir aquí", "Tu teléfono no abrió este sonido en la app. En WhatsApp puede sonar igual.")
            null
        }
    }

    fun callar() { sonando?.release(); sonando = null }
}
