package com.wstickers.app

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun App(a: MainActivity, oscuro: Boolean) {
    val colores = remember(a.ajustes.paleta, oscuro) { coloresDe(a.ajustes.paleta, oscuro) }
    var donde by rememberSaveable { mutableStateOf("inicio") }
    var abierto by remember { mutableStateOf<Sticker?>(null) }
    val paquetes = a.propios + listOfNotNull(a.mios) + Paquetes.incluidos(LocalContext.current)
    val cerrar = { abierto = null; a.callar() }
    LaunchedEffect(a.irAPaquete) { a.irAPaquete?.let { donde = it; a.irAPaquete = null } }
    val aqui = a.irAPaquete ?: donde
    val origenes = remember { mutableMapOf<String, Rect>() }
    CompositionLocalProvider(LocalColores provides colores, LocalOrigenes provides origenes) {
        BackHandler(aqui != "inicio") { donde = if (donde == "licencias" || donde == "informe") "ajustes" else "inicio" }
        Box(Modifier.fillMaxSize().background(colores.fondo.c)) {
            val p = paquetes.find { it.id == aqui }
            val nuevo = a.creando
            val buscador = a.buscador
            val inicio = { donde = "inicio" }
            val ajustes = { donde = "ajustes" }
            Pantallas(
                when {
                    nuevo != null -> Pantalla("crear-${System.identityHashCode(nuevo)}", 3, Llegada.SUBE) { PantallaCrear(a, nuevo) }
                    buscador != null -> Pantalla("buscar", 2, Llegada.EXPANDE) { PantallaBuscador(a, buscador) }
                    p != null -> Pantalla(p.id, 1, Llegada.EXPANDE) { PantallaPaquete(a, p, inicio) { abierto = it; a.tocar(it) } }
                    aqui == "ajustes" -> Pantalla("ajustes", 1, Llegada.DESLIZA) { PantallaAjustes(a, inicio) { donde = it } }
                    aqui == "informe" -> Pantalla("informe", 2, Llegada.DESLIZA) { PantallaInforme(a, ajustes) }
                    aqui == "licencias" -> Pantalla("licencias", 2, Llegada.DESLIZA) { PantallaLicencias(ajustes) }
                    else -> Pantalla("inicio", 0, Llegada.DESLIZA) { Inicio(a, paquetes) { donde = it } }
                },
                Modifier.systemBarsPadding().imePadding().padding(horizontal = MARGEN_LATERAL).padding(top = 8.dp),
            )
            // Con su colección: si se borra, la hoja se retira mostrando lo que tenía.
            Hoja(abierto?.let { s -> s to paquetes.find { p -> p.propio && p.stickers.any { it.archivo == s.archivo } } }, cerrar) { (s, suyo) ->
                if (suyo != null) StickerPropio(a, suyo, suyo.stickers.first { it.archivo == s.archivo }, cerrar) else StickerGrande(a, s, cerrar)
            }
            Hoja(Unit.takeIf { a.nuevaColeccion }, { a.nuevaColeccion = false }) { NuevaColeccion(a) }
            Hoja(Unit.takeIf { a.nuevoSticker }, { a.nuevoSticker = false }) { NuevoSticker(a) }
            PanelEspera(nuevo?.espera) { a.creando?.cancelar() }
            PanelEspera(a.abriendo?.espera, a::dejarDeAbrir)
            PanelEspera(a.actualizando, a::dejarDeActualizar)
            Hoja(a.porPoner, { a.porPoner = null }) { p ->
                Titulo2("¿A cuál lo agrego?")
                for (w in a.whatsapps) Boton(w.nombre, { a.porPoner = null; a.ponerEn(w, p) }, Modifier.fillMaxWidth())
                BotonTexto("Cancelar") { a.porPoner = null }
            }
            Hoja(a.aviso, { a.aviso = null }) { v ->
                Titulo2(v.titulo)
                Texto(v.texto, lineas = 14, alto = 1.35f)
                if (v.boton != null) Boton(v.boton, { a.aviso = null; v.alTocar() }, Modifier.fillMaxWidth())
                if (v.otro != null) BotonTexto(v.otro) { a.aviso = null; v.alTocarOtro() }
                BotonTexto("Cerrar") { a.aviso = null }
            }
        }
    }
}

/* ---------- inicio ---------- */

@Composable
private fun ColumnScope.Inicio(a: MainActivity, paquetes: List<Paquete>, ir: (String) -> Unit) {
    Box(Modifier.weight(1f)) {
        Column(Modifier.fillMaxSize().aSangre().verticalScroll(rememberScrollState()).padding(horizontal = MARGEN_LATERAL).padding(bottom = 76.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Texto("Wstickers", size = 18.sp, modifier = Modifier.weight(1f), fuerte = true)
                BotonIcono("Ajustes", Ic.AJUSTES, Modifier.offset(x = 10.dp), 25.dp, 1.9f) { ir("ajustes") }
            }
            TituloGrande("¿Qué quieres convertir en sticker?", Modifier.padding(top = 18.dp, bottom = 20.dp))
            Partidas(a)
            Spacer(Modifier.height(22.dp))
            for (p in paquetes) {
                Linea(Modifier.aSangre())
                Column(Modifier.aSangre().origenDe(p.id).clickable(role = Role.Button) { ir(p.id) }.padding(top = 16.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.padding(horizontal = MARGEN_LATERAL), Arrangement.spacedBy(12.dp)) {
                        Texto(p.nombre, size = 20.sp, modifier = Modifier.weight(1f).alignByBaseline(), fuerte = true, junto = -.01f)
                        Texto(
                            if (a.enTodos(p)) "En WhatsApp" else if (MisStickers.es(p.id)) "Falta agregarlo" else cuantos(p.stickers.size),
                            LocalColores.current.gris, 15.sp, Modifier.alignByBaseline(),
                        )
                    }
                    if (p.stickers.isEmpty()) Ayuda("Vacía. Agrégale tu primer sticker.", Modifier.padding(horizontal = MARGEN_LATERAL))
                    else LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(p.stickers, { _, s -> s.archivo }) { i, s -> Imagen(s.ruta, i == 0, 256, Modifier.size(112.dp)) }
                    }
                }
            }
            Linea(Modifier.aSangre())
            BotonTexto("Abrir una colección guardada", Modifier.padding(vertical = 20.dp), alTocar = a::abrirPaquete)
        }
        // En tinta: en amarillo se confunde con los patos. Encima de la lista: se puede crear una sin bajar hasta el final.
        val c = LocalColores.current
        Row(
            Modifier.align(Alignment.BottomEnd).padding(bottom = 14.dp).height(54.dp).tocable { a.nuevaColeccion = true }.background(c.tinta.c, CircleShape).padding(start = 16.dp, end = 22.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) { Icono(Ic.MAS, c.fondo); Texto("Nueva colección", c.fondo, fuerte = true) }
    }
}

@Composable
private fun NuevaColeccion(a: MainActivity) {
    var nombre by rememberSaveable { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    Titulo2("Nueva colección")
    Campo(nombre, { nombre = it.take(MisPaquetes.LARGO_NOMBRE) }, "Nombre de la colección", Modifier.focusRequester(foco), "Ponle un nombre") { a.crearColeccion(nombre) }
    Boton("Crear", { a.crearColeccion(nombre) }, Modifier.fillMaxWidth(), true)
    BotonTexto("Cancelar") { a.nuevaColeccion = false }
}

private fun cuantos(n: Int) = if (n == 1) "1 sticker" else "$n stickers"

/** Las tres maneras de partir: buscar o pegar un enlace, un video o una foto. */
@Composable
private fun Partidas(a: MainActivity) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).origenDe("buscar").tocable(alTocar = a::abrirBuscador).border(2.dp, c.tinta.c, Forma).padding(horizontal = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) { Icono(Ic.BUSCAR); Texto("Busca o pega un enlace", c.gris) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Boton("Video", a::buscarVideo, Modifier.weight(1f), true, Ic.VIDEO, 56.dp)
            Boton("Foto", a::buscarFoto, Modifier.weight(1f), true, Ic.FOTO, 56.dp)
        }
    }
}

@Composable
private fun NuevoSticker(a: MainActivity) {
    Titulo2("Crear sticker")
    Partidas(a)
    BotonTexto("Cerrar") { a.nuevoSticker = false }
}

/* ---------- paquete ---------- */

/** Uno que WhatsApp ya tiene, pero que cambió desde entonces, se actualiza. */
private fun MainActivity.agregarOActualizar(p: Paquete) = if (whatsapps.any { loTiene(it, p) }) "Actualizar en WhatsApp" else "Agregar a WhatsApp"

private fun MainActivity.enTodos(p: Paquete) = whatsapps.isNotEmpty() && whatsapps.all { tiene(it, p) }

private fun resumen(p: Paquete): String {
    val n = p.stickers.size
    val s = p.stickers.count { it.sonido != null }
    return when { n == 0 -> "Todavía está vacía"; s == 0 -> "${cuantos(n)}, sin sonido"; s == n -> "${cuantos(n)} con sonido"; else -> "${cuantos(n)}, $s con sonido" } + if (p.animado) "" else ", solo fotos"
}

@Composable
private fun ColumnScope.PantallaPaquete(a: MainActivity, p: Paquete, volver: () -> Unit, abrir: (Sticker) -> Unit) {
    val c = LocalColores.current
    val mio = MisStickers.es(p.id)
    // Null: tocar un sticker lo abre. Con lista: tocar lo marca, para agregarlo (o quitarlo, en «Mis stickers»).
    var marcados by remember(p.id) { mutableStateOf<List<Sticker>?>(null) }
    BackHandler(marcados != null) { marcados = null }
    var opciones by remember(p.id) { mutableStateOf(false) }
    Cabecera("", { if (marcados != null) marcados = null else volver() }) {
        if (p.propio) BotonIcono("Opciones de la colección", Ic.OPCIONES, Modifier.offset(x = 10.dp), 27.dp, 3.2f) { opciones = true }
    }
    if (opciones) Dialogo({ opciones = false }) { OpcionesDePaquete(a, p, volver) { opciones = false } }
    val vibrar = LocalHapticFeedback.current
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                TituloGrande(p.nombre)
                Texto(
                    if (marcados != null) (if (mio) "Marca los que quieras quitar." else "Marca los que quieras agregar.") else resumen(p),
                    c.gris, lineas = 2,
                )
                if (marcados == null) Avisos(a, p)
            }
        }
        items(p.stickers, key = { it.archivo }) { s ->
            val marcado = marcados?.contains(s) == true
            Column(
                Modifier.animateItem().tocable(rol = if (marcados == null) Role.Button else Role.Checkbox) {
                    if (a.ajustes.vibrar) vibrar.performHapticFeedback(HapticFeedbackType.LongPress)
                    val m = marcados
                    if (m == null) abrir(s) else marcados = if (marcado) m - s else m + s
                }.semantics { contentDescription = s.nombre; selected = marcado },
                Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(152.dp).then(if (marcado) Modifier.background(c.suave.c, FormaVista) else Modifier)) {
                    Imagen(s.ruta, true, 384, Modifier.fillMaxSize())
                    if (marcados != null) Marca(marcado, Modifier.align(Alignment.TopEnd).padding(6.dp))
                }
                if (p.conSonido) Row(Modifier.heightIn(min = 22.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                    if (s.sonido != null) Icono(Ic.SONIDO, c.gris, 18.dp)
                    Texto(if (s.sonido == null) "Sin sonido" else duracionDe(s) ?: "Con sonido", c.gris, 15.sp)
                }
            }
        }
        if (p.propio && p.stickers.size < MisStickers.MAXIMO) item {
            Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
                Column(
                    Modifier.padding(top = 10.dp).size(132.dp).tocable { a.nuevoSticker = true }.background(c.suave.c, FormaVista),
                    Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) { Icono(Ic.MAS, lado = 32.dp); Texto(if (p.stickers.isEmpty()) "Crear sticker" else "Crear otro", size = 16.sp, peso = FontWeight.SemiBold) }
            }
        }
    }
    Column(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        val m = marcados
        if (m != null) {
            if (m.isNotEmpty()) Boton(if (mio) "Quitar ${m.size}" else "Agregar ${m.size} a WhatsApp", {
                marcados = null
                if (!mio) a.ponerSueltos(m) else { a.quitar(m); if (m.size == p.stickers.size) volver() }
            }, Modifier.fillMaxWidth())
            BotonTexto("Cancelar") { marcados = null }
        } else if (p.stickers.isNotEmpty()) Acciones(a, p, mio) { marcados = emptyList() }
    }
}

/** Lo que conviene saber antes de agregarlo. */
@Composable
private fun Avisos(a: MainActivity, p: Paquete) {
    if (a.conRelleno(p)) Ayuda("Tu WhatsApp pide 3 por colección: mientras tengas menos, verás espacios vacíos al lado.")
    // Un WhatsApp sin sonidos agrega el paquete igual, pero mudo: hay que decirlo antes, o parece que la app falla.
    if (p.conSonido) for (w in a.whatsapps.filter { !it.leeSonidos }) {
        if (w.paquete == WhatsApp.BUSINESS) Ayuda("WhatsApp Business todavía no acepta sonidos: ahí van mudos.")
        else Nota("Tienes ${w.nombre} ${w.version}. Para que suenen necesita la $VERSION_CON_SONIDO o una más nueva.", "Actualizar") { a.tienda(w.paquete) }
    }
}

/** Lo que se puede hacer con un paquete entero, abajo. */
@Composable
private fun Acciones(a: MainActivity, p: Paquete, mio: Boolean, elegir: () -> Unit) {
    val ancho = Modifier.fillMaxWidth()
    val listo = a.enTodos(p)
    when {
        a.whatsapps.isEmpty() -> Nota("WhatsApp no está instalado en este teléfono.")
        listo -> { Ayuda("Ya está en WhatsApp."); Boton("Abrir WhatsApp", { a.abrir(a.whatsapps[0]) }, ancho) }
        mio || p.propio -> Boton(a.agregarOActualizar(p), { a.poner(p) }, ancho)
        else -> { Boton("Elegir stickers", elegir, ancho); BotonTexto("Agregar los ${p.stickers.size} a WhatsApp") { a.poner(p) } }
    }
    if (mio) BotonTexto("Quitar stickers", alTocar = elegir)
}

private val duraciones = ConcurrentHashMap<String, String>()

/** Cuánto dura el sonido de [s]. Null mientras se averigua, o si el teléfono no lo sabe. */
@Composable
private fun duracionDe(s: Sticker): String? {
    val context = LocalContext.current
    val ruta = s.rutaSonido ?: return null
    return produceState(duraciones[ruta], ruta) { if (value == null) value = withContext(Dispatchers.IO) { medir(context, ruta) }?.also { duraciones[ruta] = it } }.value
}

private fun medir(context: Context, ruta: String): String? {
    val m = MediaMetadataRetriever()
    return try {
        abrirRuta(context, ruta).use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }?.let(::segundos)
    } catch (_: java.io.IOException) { null } catch (_: RuntimeException) { null } finally { m.release() }
}

@Composable
private fun OpcionesDePaquete(a: MainActivity, p: Paquete, volver: () -> Unit, cerrar: () -> Unit) {
    var nombre by remember { mutableStateOf(p.nombre) }
    var autor by remember { mutableStateOf(if (p.autor == "Wstickers") "" else p.autor) }
    var borrar by remember { mutableStateOf(false) }
    if (borrar) {
        Titulo2("¿Borrar «${p.nombre}»?")
        Texto("Se borran sus ${p.stickers.size} stickers de Wstickers. Si la agregaste a WhatsApp, quítala también ahí.", lineas = 5, alto = 1.35f)
        Boton("Borrar", { cerrar(); volver(); a.borrarPaquete(p) }, Modifier.fillMaxWidth())
        BotonTexto("Cancelar") { borrar = false }
    } else {
        Titulo2("Editar colección")
        Texto("Nombre", peso = FontWeight.SemiBold)
        Campo(nombre, { nombre = it.take(MisPaquetes.LARGO_NOMBRE) }, "Nombre de la colección", ejemplo = p.nombre) {}
        Texto("Autor", peso = FontWeight.SemiBold)
        Campo(autor, { autor = it.take(MisPaquetes.LARGO_NOMBRE) }, "Autor", ejemplo = "Wstickers") {}
        Boton("Guardar cambios", { a.renombrar(p, nombre, autor); cerrar() }, Modifier.fillMaxWidth())
        if (p.stickers.isNotEmpty()) {
            BotonTexto("Compartir colección") { cerrar(); a.mandar(p) }
            BotonTexto("Guardar en el teléfono") { cerrar(); a.copiar(p) }
        }
        BotonTexto("Borrar colección") { borrar = true }
        BotonTexto("Cerrar", alTocar = cerrar)
    }
}

/* ---------- un sticker ---------- */

/** El sticker en grande. Tocarlo repite su sonido. */
@Composable
private fun ColumnScope.EnGrande(a: MainActivity, s: Sticker) {
    val vibrar = LocalHapticFeedback.current
    Box(
        Modifier.align(Alignment.CenterHorizontally).widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f).clickable(enabled = s.sonido != null) {
            if (a.ajustes.vibrar) vibrar.performHapticFeedback(HapticFeedbackType.LongPress)
            a.tocar(s)
        }.semantics { contentDescription = s.nombre },
    ) { Imagen(s.ruta, true, 512, Modifier.fillMaxSize()) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        val gris = LocalColores.current.gris
        if (s.sonido != null) Icono(Ic.SONIDO, gris, 20.dp)
        Texto((if (s.sonido != null) "Tócalo para repetir" else "Sin sonido") + "  " + s.emojis.joinToString(" "), gris, 16.sp)
    }
}

@Composable
private fun ColumnScope.StickerPropio(a: MainActivity, p: Paquete, s: Sticker, cerrar: () -> Unit) {
    var emojis by remember(s.archivo) { mutableStateOf(false) }
    var borrar by remember(s.archivo) { mutableStateOf(false) }
    val i = p.stickers.indexOfFirst { it.archivo == s.archivo }
    Titulo2(if (emojis) "Emojis" else s.nombre)
    if (emojis) { ElegirEmojis(s.emojis) { a.ponerEmojis(p, s, it) }; Boton("Listo", { emojis = false }, Modifier.fillMaxWidth()); return }
    EnGrande(a, s)
    if (borrar) {
        Texto("¿Borrar este sticker? No se puede deshacer.", lineas = 2)
        Boton("Borrar", { cerrar(); a.borrarSticker(p, s) }, Modifier.fillMaxWidth())
        BotonTexto("Cancelar") { borrar = false }
        return
    }
    if (p.stickers.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((t, d) in listOf("Mover antes" to -1, "Mover después" to 1)) BotonTexto(t, Modifier.weight(1f), activo = i + d in p.stickers.indices) { a.mover(p, s, d) }
    }
    BotonTexto("Cambiar emojis") { emojis = true }
    BotonTexto("Borrar sticker") { borrar = true }
    BotonTexto("Cerrar", alTocar = cerrar)
}

@Composable
private fun ColumnScope.StickerGrande(a: MainActivity, s: Sticker, cerrar: () -> Unit) {
    Titulo2(s.nombre)
    EnGrande(a, s)
    val mios = a.mios
    if (mios != null && mios.stickers.any { it.archivo == s.archivo } && a.enTodos(mios)) Ayuda("Ya está en WhatsApp, en «Mis stickers».")
    else Boton("Agregar a WhatsApp", { cerrar(); a.ponerSueltos(listOf(s)) }, Modifier.fillMaxWidth())
    BotonTexto("Cerrar", alTocar = cerrar)
}

/** El círculo de la esquina al elegir varios. */
@Composable
private fun Marca(puesta: Boolean, modifier: Modifier) {
    val c = LocalColores.current
    Canvas(modifier.size(28.dp)) {
        val u = size.width / 24
        drawCircle(if (puesta) c.acento.c else c.fondo.c)
        drawCircle(if (puesta) c.sobreAcento.c else c.tinta.c, 11 * u, style = Stroke(2 * u))
        if (puesta) {
            drawLine(c.sobreAcento.c, Offset(7 * u, 12.5f * u), Offset(10.5f * u, 16 * u), 2.6f * u, StrokeCap.Round)
            drawLine(c.sobreAcento.c, Offset(10.5f * u, 16 * u), Offset(17 * u, 8.5f * u), 2.6f * u, StrokeCap.Round)
        }
    }
}

/* ---------- ajustes ---------- */

@Composable
private fun ColumnScope.PantallaAjustes(a: MainActivity, volver: () -> Unit, ir: (String) -> Unit) {
    val c = LocalColores.current
    val x = a.ajustes
    Cabecera("Ajustes", volver)
    Column(Modifier.weight(1f).aSangre().verticalScroll(rememberScrollState()).padding(horizontal = MARGEN_LATERAL)) {
        Seccion("Tema") { Opciones(Tema.entries.map { it.nombre }, x.tema.ordinal) { a.cambiar(x.copy(tema = Tema.entries[it])) } }
        Seccion("Color: ${x.paleta.nombre.lowercase()}") {
            for (fila in Paleta.entries.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in fila) Box(
                    Modifier.weight(1f).height(48.dp).tocable(rol = Role.RadioButton) { a.cambiar(x.copy(paleta = p)) }.background(p.color.c, Forma)
                        .semantics { contentDescription = p.nombre; selected = p == x.paleta },
                    Alignment.Center,
                ) { if (p == x.paleta) Icono(Ic.LISTO, c.sobreAcento, grosor = 3f) }
            }
        }
        Seccion("Al usar la app") {
            Interruptor("Vibrar al tocar", x.vibrar) { a.cambiar(x.copy(vibrar = it)) }
            Interruptor("Igualar el volumen de los sonidos", x.parejo) { a.cambiar(x.copy(parejo = it)) }
        }
        Seccion("Wstickers ${BuildConfig.VERSION_NAME}") {
            for (w in a.whatsapps) Ayuda("${w.nombre} ${w.version}: ${if (w.leeSonidos) "acepta sonido" else "todavía sin sonido"}")
            Boton("Buscar actualización", a::actualizar, Modifier.fillMaxWidth(), alto = 52.dp)
            BotonTexto("Informe de WhatsApp") { ir("informe") }
            BotonTexto("Licencias") { ir("licencias") }
        }
    }
}

@Composable
private fun ColumnScope.PantallaInforme(a: MainActivity, volver: () -> Unit) {
    val texto = remember { Registro.informe(a) }
    Cabecera("Informe", volver)
    Ayuda("Lo que pasó entre Wstickers y WhatsApp. No sale del teléfono si no lo copias.")
    Column(Modifier.weight(1f).clip(Forma).background(LocalColores.current.suave.c).verticalScroll(rememberScrollState()).padding(14.dp)) {
        Texto(texto, size = 13.sp, lineas = Int.MAX_VALUE, alto = 1.4f)
    }
    Boton("Copiar informe", a::copiarInforme, Modifier.fillMaxWidth().padding(bottom = 14.dp))
}

@Composable
private fun ColumnScope.PantallaLicencias(volver: () -> Unit) {
    val context = LocalContext.current
    val textos = remember {
        listOf("avisos.txt", "HankenGrotesk-OFL.txt", "Archivo-OFL.txt", "Barlow-OFL.txt", "Handjet-OFL.txt", "Lilita-OFL.txt", "OggOpus-MIT.txt", "Textos-fuentes.txt", "Apache-2.0.txt", "GPL-3.0.txt").flatMap { f ->
            context.assets.open("licencias/$f").use { it.readBytes().decodeToString() }.split("\n\n")
        }
    }
    Cabecera("Licencias", volver)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        for (t in textos) Texto(t, size = 14.sp, lineas = Int.MAX_VALUE, alto = 1.35f)
    }
}
