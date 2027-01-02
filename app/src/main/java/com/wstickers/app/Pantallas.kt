package com.wstickers.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Forma = RoundedCornerShape(10.dp)
val FormaTarjeta = RoundedCornerShape(14.dp)

@Composable
fun App(a: MainActivity, oscuro: Boolean) {
    val colores = remember(a.ajustes.paleta, oscuro) { coloresDe(a.ajustes.paleta, oscuro, false) }
    var donde by rememberSaveable { mutableStateOf("inicio") }
    var abierto by remember { mutableStateOf<Sticker?>(null) }
    val paquetes = a.propios + listOfNotNull(a.mios) + Paquetes.incluidos(LocalContext.current)
    val cerrar = { abierto = null; a.callar() }
    LaunchedEffect(a.irAPaquete) { a.irAPaquete?.let { donde = it; a.irAPaquete = null } }
    CompositionLocalProvider(LocalColores provides colores) {
        BackHandler(donde != "inicio") { donde = if (donde == "licencias" || donde == "informe") "ajustes" else "inicio" }
        Box(Modifier.fillMaxSize().background(colores.cuerpo.c)) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp), Arrangement.spacedBy(14.dp)) {
                val p = paquetes.find { it.id == donde }
                val nuevo = a.creando
                when {
                    nuevo != null -> PantallaCrear(a, nuevo)
                    a.buscador != null -> PantallaBuscador(a, a.buscador!!)
                    p != null -> PantallaPaquete(a, p, { donde = "inicio" }) { abierto = it; a.tocar(it) }
                    donde == "ajustes" -> PantallaAjustes(a, { donde = "inicio" }) { donde = it }
                    donde == "informe" -> PantallaInforme(a) { donde = "ajustes" }
                    donde == "licencias" -> PantallaLicencias { donde = "ajustes" }
                    else -> Inicio(a, paquetes) { donde = it }
                }
            }
            abierto?.let { s ->
                val suyo = paquetes.find { p -> p.propio && p.stickers.any { it.archivo == s.archivo } }
                Hoja(cerrar) { if (suyo != null) StickerPropio(a, suyo, suyo.stickers.first { it.archivo == s.archivo }, cerrar) else StickerGrande(a, s, cerrar) }
            }
            if (a.nuevoSticker) Hoja({ a.nuevoSticker = false }) { NuevoSticker(a) }
            a.creando?.let { n ->
                if (a.elegirSonido) Hoja({ a.elegirSonido = false }) { ElegirSonido(a, n) }
                n.espera?.let { PanelEspera(it, n::cancelar) }
            }
            a.abriendo?.espera?.let { PanelEspera(it, a::dejarDeAbrir) }
            a.actualizando?.let { PanelEspera(it, a::dejarDeActualizar) }
            a.porPoner?.let { p ->
                Hoja({ a.porPoner = null }) {
                    Titulo2("¿A cuál lo agrego?")
                    for (w in a.whatsapps) BotonColor(w.nombre, colores.uno, { a.porPoner = null; a.ponerEn(w, p) }, Modifier.fillMaxWidth())
                    BotonTexto("Cancelar") { a.porPoner = null }
                }
            }
            a.aviso?.let { v ->
                Hoja({ a.aviso = null }) {
                    Titulo2(v.titulo)
                    Texto(v.texto, lineas = 14, alto = 1.3f)
                    if (v.boton != null) BotonColor(v.boton, colores.uno, { a.aviso = null; v.alTocar() }, Modifier.fillMaxWidth())
                    if (v.otro != null) BotonTexto(v.otro) { a.aviso = null; v.alTocarOtro() }
                    BotonTexto("Cerrar") { a.aviso = null }
                }
            }
        }
    }
}

/* ---------- inicio ---------- */

@Composable
private fun ColumnScope.Inicio(a: MainActivity, paquetes: List<Paquete>, ir: (String) -> Unit) {
    val c = LocalColores.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Titulo("Wstickers", Modifier.weight(1f))
        BotonIcono("Ajustes", { ir("ajustes") }) { Engranaje(c.tinta) }
    }
    Lcd(if (paquetes.size == 1) "1 paquete" else "${paquetes.size} paquetes", "${paquetes.filter { !MisStickers.es(it.id) }.sumOf { it.stickers.size }} stickers")
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
        for (p in paquetes) Column(
            Modifier.fillMaxWidth().clip(FormaTarjeta).background(c.tarjeta.c).clickable(role = Role.Button) { ir(p.id) }.padding(12.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Texto(p.nombre, size = 19.sp, modifier = Modifier.weight(1f), fuerte = true)
                Texto(if (p.propio) (if (a.enTodos(p)) "En WhatsApp" else if (p.animado) "Con movimiento" else "Fotos") else if (a.enTodos(p)) "En WhatsApp" else if (MisStickers.es(p.id)) "Falta agregarlo" else "Incluido", size = 14.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((i, s) in p.stickers.take(4).withIndex()) Imagen(
                    s.ruta, i == 0, 192, Modifier.weight(1f).aspectRatio(1f).clip(Forma).background(c.pozo.c).padding(5.dp),
                )
                repeat(4 - p.stickers.size) { Spacer(Modifier.weight(1f)) } // con menos de 4, que no se agranden
            }
        }
    }
    BotonColor("Crear sticker", c.uno, { a.nuevoSticker = true }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(2.dp))
}

@Composable
private fun ColumnScope.NuevoSticker(a: MainActivity) {
    val c = LocalColores.current
    Titulo2("Crear sticker")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotonColor("Video", c.uno, a::buscarVideo, Modifier.weight(1f))
        BotonColor("Foto", c.uno, a::buscarFoto, Modifier.weight(1f))
    }
    BotonTexto("Buscar en YouTube", a::abrirBuscador)
    BotonTexto("Pegar enlace copiado", a::pegarEnlace)
    Texto("También puedes tocar Compartir en YouTube, TikTok, Instagram o la galería, y elegir Wstickers.", size = 16.sp, lineas = 3, alto = 1.25f)
    BotonTexto("Abrir un paquete guardado", a::abrirPaquete)
    BotonTexto("Cerrar") { a.nuevoSticker = false }
}

/* ---------- paquete ---------- */

/** Uno que WhatsApp ya tiene, pero que cambió desde entonces, se actualiza. */
private fun MainActivity.agregarOActualizar(p: Paquete) = if (whatsapps.any { loTiene(it, p) }) "Actualizar en WhatsApp" else "Agregar a WhatsApp"

private fun MainActivity.enTodos(p: Paquete) = whatsapps.isNotEmpty() && whatsapps.all { tiene(it, p) }

@Composable
private fun ColumnScope.PantallaPaquete(a: MainActivity, p: Paquete, volver: () -> Unit, abrir: (Sticker) -> Unit) {
    val c = LocalColores.current
    val mio = MisStickers.es(p.id)
    // Null: tocar un sticker lo abre. Con lista: tocar lo marca, para ponerlo (o quitarlo, en «Mis stickers»).
    var marcados by remember(p.id) { mutableStateOf<List<Sticker>?>(null) }
    BackHandler(marcados != null) { marcados = null }
    var opciones by remember(p.id) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { Cabecera(p.nombre, { if (marcados != null) marcados = null else volver() }) }
        if (p.propio) BotonIcono("Opciones del paquete", { opciones = true }) { Canvas(Modifier.size(22.dp)) { for (i in 0..2) drawCircle(c.tinta.c, size.width * .1f, Offset(size.width / 2, size.height * (.18f + i * .32f))) } }
    }
    if (opciones) androidx.compose.ui.window.Dialog({ opciones = false }) { OpcionesDePaquete(a, p, volver) { opciones = false } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Imagen(p.rutaIcono, false, 192, Modifier.size(62.dp).clip(Forma).background(c.pozo.c).padding(6.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Texto(if (p.stickers.isEmpty()) "Paquete vacío" else (if (p.stickers.size == 1) "1 sticker" else "${p.stickers.size} stickers") + if (p.animado) " con movimiento" else ", solo fotos", fuerte = true, lineas = 2)
            Texto(
                if (p.stickers.isEmpty()) "Agrégale tu primer sticker."
                else if (marcados != null) (if (mio) "Marca los que quieras quitar." else "Marca los que quieras agregar.")
                else if (p.propio) "De ${p.autor}. Toca uno para verlo o editarlo." else if (p.conSonido) "Toca uno para escucharlo." else "Sin sonido. Toca uno para verlo en grande.",
                size = 15.sp, lineas = 2,
            )
        }
    }
    val vibrar = LocalHapticFeedback.current
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.weight(1f).clip(Forma),
        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(p.stickers, key = { it.archivo }) { s ->
            val marcado = marcados?.contains(s) == true
            Box(
                Modifier.aspectRatio(1f).clip(Forma).background(c.pozo.c)
                    .then(if (marcado) Modifier.border(4.dp, c.uno.cara.c, Forma) else Modifier)
                    .clickable(role = if (marcados == null) Role.Button else Role.Checkbox) {
                        if (a.ajustes.vibrar) vibrar.performHapticFeedback(HapticFeedbackType.LongPress)
                        val m = marcados
                        if (m == null) abrir(s) else marcados = if (marcado) m - s else m + s
                    }
                    .semantics { contentDescription = s.nombre; selected = marcado },
            ) {
                Imagen(s.ruta, true, 256, Modifier.fillMaxSize().padding(6.dp))
                if (marcados != null) Marca(marcado, Modifier.align(Alignment.TopEnd).padding(7.dp))
            }
        }
    }
    if (p.propio) { AccionesPropias(a, p, volver); return }
    val m = marcados
    if (m != null) {
        val cuantos = "${m.size}"
        if (m.isEmpty()) Lcd("Ninguno marcado")
        else BotonColor(if (mio) "Quitar $cuantos" else "Agregar $cuantos a WhatsApp", c.uno, {
            marcados = null
            if (!mio) a.ponerSueltos(m) else { a.quitar(m); if (m.size == p.stickers.size) volver() }
        }, Modifier.fillMaxWidth())
        BotonTexto("Cancelar") { marcados = null }
        return
    }
    if (mio && a.conRelleno(p)) Texto(
        "Tu WhatsApp pide 3 por paquete: mientras tengas menos, verás espacios vacíos al lado.", size = 15.sp, lineas = 4, alto = 1.25f,
    )
    if (a.whatsapps.isEmpty()) Lcd("WhatsApp no está instalado")
    // Un WhatsApp sin sonidos agrega el paquete igual, pero mudo: hay que decirlo antes, o parece que la app falla.
    if (p.conSonido) for (w in a.whatsapps.filter { !it.leeSonidos }) {
        if (w.paquete == WhatsApp.BUSINESS) Texto("WhatsApp Business todavía no acepta sonidos: ahí van mudos.", size = 15.sp, lineas = 3, alto = 1.25f)
        else Nota("Tienes ${w.nombre} ${w.version}. Para que suenen necesita la $VERSION_CON_SONIDO o una más nueva.", "Actualizar") { a.tienda(w.paquete) }
    }
    if (a.enTodos(p)) Lcd("Ya está en WhatsApp")
    if (a.enTodos(p)) BotonColor("Abrir WhatsApp", c.tres, { a.abrir(a.whatsapps[0]) }, Modifier.fillMaxWidth())
    else if (mio && a.whatsapps.isNotEmpty()) BotonColor(a.agregarOActualizar(p), c.uno, { a.poner(p) }, Modifier.fillMaxWidth())
    if (mio) BotonTexto("Quitar stickers") { marcados = emptyList() }
    else {
        if (!a.enTodos(p)) BotonColor("Elegir stickers", c.uno, { marcados = emptyList() }, Modifier.fillMaxWidth())
        if (!a.enTodos(p) && a.whatsapps.isNotEmpty()) BotonTexto("Agregar los ${p.stickers.size} a WhatsApp") { a.poner(p) }
    }
    Spacer(Modifier.height(2.dp))
}

/** Abajo de un paquete propio. */
@Composable
private fun ColumnScope.AccionesPropias(a: MainActivity, p: Paquete, volver: () -> Unit) {
    val c = LocalColores.current
    if (a.whatsapps.isEmpty()) Lcd("WhatsApp no está instalado")
    if (a.conRelleno(p)) Texto("Tu WhatsApp pide 3 por paquete: mientras tengas menos, verás espacios vacíos al lado.", size = 15.sp, lineas = 4, alto = 1.25f)
    if (p.conSonido) for (w in a.whatsapps.filter { !it.leeSonidos }) {
        if (w.paquete == WhatsApp.BUSINESS) Texto("WhatsApp Business todavía no acepta sonidos: ahí van mudos.", size = 15.sp, lineas = 3, alto = 1.25f)
        else Nota("Tienes ${w.nombre} ${w.version}. Para que suenen necesita la $VERSION_CON_SONIDO o una más nueva.", "Actualizar") { a.tienda(w.paquete) }
    }
    if (p.stickers.isEmpty()) { BotonColor("Crear sticker", c.uno, { a.nuevoSticker = true }, Modifier.fillMaxWidth()); Spacer(Modifier.height(2.dp)); return }
    if (a.enTodos(p)) Lcd("Ya está en WhatsApp")
    if (a.enTodos(p)) BotonColor("Abrir WhatsApp", c.tres, { a.abrir(a.whatsapps[0]) }, Modifier.fillMaxWidth())
    else if (a.whatsapps.isNotEmpty()) BotonColor(a.agregarOActualizar(p), c.uno, { a.poner(p) }, Modifier.fillMaxWidth())
    BotonTexto("Crear otro sticker") { a.nuevoSticker = true }
    Spacer(Modifier.height(2.dp))
}

@Composable
private fun OpcionesDePaquete(a: MainActivity, p: Paquete, volver: () -> Unit, cerrar: () -> Unit) {
    var nombre by remember { mutableStateOf(p.nombre) }
    var autor by remember { mutableStateOf(if (p.autor == "Wstickers") "" else p.autor) }
    var borrar by remember { mutableStateOf(false) }
    Column(Modifier.background(LocalColores.current.cuerpo.c, FormaTarjeta).verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(14.dp)) {
        if (borrar) {
            Titulo2("¿Borrar «${p.nombre}»?")
            Texto("Se borran sus ${p.stickers.size} stickers de Wstickers. Si lo pusiste en WhatsApp, quítalo también ahí.", lineas = 5, alto = 1.25f)
            BotonColor("Borrar", LocalColores.current.uno, { cerrar(); volver(); a.borrarPaquete(p) }, Modifier.fillMaxWidth())
            BotonTexto("Cancelar") { borrar = false }
        } else {
            Titulo2("Editar paquete")
            Texto("Nombre", fuerte = true)
            Campo(nombre, { nombre = it.take(MisPaquetes.LARGO_NOMBRE) }, "Nombre del paquete", ejemplo = p.nombre) {}
            Texto("Autor", fuerte = true)
            Campo(autor, { autor = it.take(MisPaquetes.LARGO_NOMBRE) }, "Autor", ejemplo = "Wstickers") {}
            BotonColor("Guardar cambios", LocalColores.current.uno, { a.renombrar(p, nombre, autor); cerrar() }, Modifier.fillMaxWidth())
            if (p.stickers.isNotEmpty()) {
                BotonTexto("Compartir paquete") { cerrar(); a.mandar(p) }
                BotonTexto("Guardar en el teléfono") { cerrar(); a.copiar(p) }
            }
            BotonTexto("Borrar paquete") { borrar = true }
            BotonTexto("Cerrar", cerrar)
        }
    }
}

@Composable
private fun StickerPropio(a: MainActivity, p: Paquete, s: Sticker, cerrar: () -> Unit) {
    val c = LocalColores.current
    var emojis by remember(s.archivo) { mutableStateOf(false) }
    var borrar by remember(s.archivo) { mutableStateOf(false) }
    val i = p.stickers.indexOfFirst { it.archivo == s.archivo }
    Titulo2(s.nombre)
    if (!emojis) Imagen(
        s.ruta, true, 512,
        Modifier.align().clip(FormaTarjeta).background(c.pozo.c).clickable(enabled = s.sonido != null) { a.tocar(s) }.semantics { contentDescription = s.nombre }.padding(12.dp),
    )
    Lcd(if (s.sonido != null) "Toca para repetir" else "Sin sonido", s.emojis.joinToString(" "))
    if (emojis) { ElegirEmojis(s.emojis) { a.ponerEmojis(p, s, it) }; BotonTexto("Listo") { emojis = false }; return }
    if (borrar) {
        Texto("¿Borrar este sticker? No se puede deshacer.", lineas = 2)
        BotonColor("Borrar", c.uno, { cerrar(); a.borrarSticker(p, s) }, Modifier.fillMaxWidth())
        BotonTexto("Cancelar") { borrar = false }
        return
    }
    if (p.stickers.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((t, d) in listOf("‹  Mover antes" to -1, "Mover después  ›" to 1)) BotonGris({ a.mover(p, s, d) }, Forma, Modifier.weight(1f).height(48.dp)) {
            Texto(t, if (i + d in p.stickers.indices) c.tinta else c.rejilla, fuerte = true)
        }
    }
    BotonTexto("Cambiar emojis") { emojis = true }
    BotonTexto("Borrar sticker") { borrar = true }
    BotonTexto("Cerrar", cerrar)
}

/** El círculo de la esquina al elegir varios. */
@Composable
private fun Marca(puesta: Boolean, modifier: Modifier) {
    val c = LocalColores.current
    Canvas(modifier.size(24.dp)) {
        val u = size.width / 24
        drawCircle(if (puesta) c.uno.cara.c else c.tarjeta.c)
        drawCircle(if (puesta) c.uno.letra.c else c.tinta.c, 11 * u, style = Stroke(2 * u))
        if (puesta) {
            drawLine(c.uno.letra.c, Offset(7 * u, 12.5f * u), Offset(10.5f * u, 16 * u), 2.6f * u, StrokeCap.Round)
            drawLine(c.uno.letra.c, Offset(10.5f * u, 16 * u), Offset(17 * u, 8.5f * u), 2.6f * u, StrokeCap.Round)
        }
    }
}

@Composable
private fun StickerGrande(a: MainActivity, s: Sticker, cerrar: () -> Unit) {
    val c = LocalColores.current
    val vibrar = LocalHapticFeedback.current
    Titulo2(s.nombre)
    Imagen(
        s.ruta, true, 512,
        Modifier.align().clip(FormaTarjeta).background(c.pozo.c)
            .clickable(enabled = s.sonido != null) { if (a.ajustes.vibrar) vibrar.performHapticFeedback(HapticFeedbackType.LongPress); a.tocar(s) }
            .semantics { contentDescription = s.nombre }.padding(12.dp),
    )
    Lcd(if (s.sonido != null) "Toca para repetir" else "Sin sonido", s.emojis.joinToString(" "))
    val mios = a.mios
    if (mios != null && mios.stickers.any { it.archivo == s.archivo } && a.enTodos(mios)) Texto("Ya está en WhatsApp, en «Mis stickers».", size = 16.sp, lineas = 2)
    else BotonColor("Agregar a WhatsApp", c.uno, { cerrar(); a.ponerSueltos(listOf(s)) }, Modifier.fillMaxWidth())
    BotonTexto("Cerrar", cerrar)
}

private fun Modifier.align() = fillMaxWidth().widthIn(max = 360.dp).aspectRatio(1f)

/* ---------- ajustes ---------- */

@Composable
private fun ColumnScope.PantallaAjustes(a: MainActivity, volver: () -> Unit, ir: (String) -> Unit) {
    val c = LocalColores.current
    val x = a.ajustes
    Cabecera("Ajustes", volver)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
        Tarjeta {
            Texto("Tema", fuerte = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in Tema.entries) BotonGris(
                    { a.cambiar(x.copy(tema = t)) }, Forma,
                    Modifier.weight(1f).height(46.dp).semantics { selected = x.tema == t }, encendido = x.tema == t, rol = Role.RadioButton,
                ) { Texto(t.nombre, if (x.tema == t) c.dos.letra else c.tinta, 16.sp, fuerte = true) }
            }
        }
        Tarjeta {
            Texto("Color de la app: ${x.paleta.nombre}", fuerte = true)
            for (fila in Paleta.entries.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in fila) {
                    val q = remember(p) { coloresDe(p, false, false) }
                    Canvas(
                        Modifier.weight(1f).height(48.dp).clip(Forma)
                            .then(if (p == x.paleta) Modifier.border(3.dp, c.tinta.c, Forma) else Modifier)
                            .clickable(role = Role.RadioButton) { a.cambiar(x.copy(paleta = p)) }
                            .semantics { contentDescription = p.nombre; selected = p == x.paleta },
                    ) {
                        drawRect(q.dos.cara.c)
                        drawRect(q.uno.cara.c, size = size.copy(height = size.height / 2))
                    }
                }
            }
        }
        Tarjeta {
            Interruptor("Vibrar al tocar", x.vibrar) { a.cambiar(x.copy(vibrar = it)) }
            Interruptor("Igualar el volumen de los sonidos", x.parejo) { a.cambiar(x.copy(parejo = it)) }
        }
        Tarjeta {
            Texto("Wstickers ${BuildConfig.VERSION_NAME}", fuerte = true)
            for (w in a.whatsapps) Texto(
                "${w.nombre} ${w.version}: ${if (w.leeSonidos) "acepta sonido" else "todavía sin sonido"}", size = 15.sp, lineas = 2,
            )
            BotonTexto("Buscar actualización", a::actualizar)
            BotonTexto("Informe de WhatsApp") { ir("informe") }
            BotonTexto("Licencias") { ir("licencias") }
        }
    }
}

@Composable
private fun ColumnScope.PantallaInforme(a: MainActivity, volver: () -> Unit) {
    val texto = remember { Registro.informe(a) }
    Cabecera("Informe", volver)
    Texto("Lo que pasó entre Wstickers y WhatsApp. No sale del teléfono si no lo copias.", size = 16.sp, lineas = 3, alto = 1.25f)
    Column(Modifier.weight(1f).clip(FormaTarjeta).background(LocalColores.current.tarjeta.c).verticalScroll(rememberScrollState()).padding(12.dp)) {
        Texto(texto, size = 13.sp, lineas = Int.MAX_VALUE, alto = 1.35f)
    }
    BotonColor("Copiar informe", LocalColores.current.uno, a::copiarInforme, Modifier.fillMaxWidth())
}

@Composable
private fun ColumnScope.PantallaLicencias(volver: () -> Unit) {
    val context = LocalContext.current
    val textos = remember {
        listOf("avisos.txt", "Archivo-OFL.txt", "Barlow-OFL.txt", "Handjet-OFL.txt", "Lilita-OFL.txt", "OggOpus-MIT.txt", "Textos-fuentes.txt", "Apache-2.0.txt", "GPL-3.0.txt").flatMap { f ->
            context.assets.open("licencias/$f").use { it.readBytes().decodeToString() }.split("\n\n")
        }
    }
    Cabecera("Licencias", volver)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        for (t in textos) Texto(t, size = 14.sp, lineas = Int.MAX_VALUE, alto = 1.35f)
    }
}

/* ---------- piezas ---------- */

@Composable
private fun Interruptor(texto: String, si: Boolean, cambiar: (Boolean) -> Unit) {
    val c = LocalColores.current
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).toggleable(si, role = Role.Switch, onValueChange = cambiar), verticalAlignment = Alignment.CenterVertically) {
        Texto(texto, modifier = Modifier.weight(1f), fuerte = true, lineas = 2)
        Box(
            Modifier.size(54.dp, 30.dp).clip(CircleShape).background(if (si) c.uno.cara.c else c.pozo.c).padding(4.dp),
            if (si) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(22.dp).background(Color.White, CircleShape)) }
    }
}

@Composable
fun Cabecera(titulo: String, volver: () -> Unit, derecha: String = "") {
    val c = LocalColores.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotonIcono("Volver", volver) {
            Canvas(Modifier.size(22.dp)) {
                val u = size.width / 22
                drawLine(c.tinta.c, Offset(14 * u, 4 * u), Offset(7 * u, 11 * u), 3 * u, StrokeCap.Round)
                drawLine(c.tinta.c, Offset(7 * u, 11 * u), Offset(14 * u, 18 * u), 3 * u, StrokeCap.Round)
            }
        }
        Titulo2(titulo, Modifier.weight(1f))
        if (derecha.isNotEmpty()) Texto(derecha, size = 16.sp)
    }
}

/** Título que puede ocupar dos líneas: los nombres de los paquetes son largos. */
@Composable
fun Titulo2(texto: String, modifier: Modifier = Modifier) =
    Texto(texto, size = 23.sp, modifier = modifier, fuente = Titular, lineas = 2, alto = 1.1f)

@Composable
fun BotonIcono(nombre: String, alTocar: () -> Unit, icono: @Composable () -> Unit) =
    BotonGris(alTocar, Forma, Modifier.size(48.dp).semantics { contentDescription = nombre }) { icono() }

@Composable
fun BotonTexto(texto: String, alTocar: () -> Unit) =
    BotonGris(alTocar, Forma, Modifier.fillMaxWidth().height(48.dp)) { Texto(texto, fuerte = true) }

@Composable
fun Lcd(izquierda: String, derecha: String = "") {
    val c = LocalColores.current
    Row(
        Modifier.fillMaxWidth().hueco(c.lcd.c, c.borde.c, Forma).padding(13.dp, 11.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Texto(izquierda, c.lcdTinta, 22.sp, Modifier.weight(1f), fuente = Pantalla, lineas = 2)
        if (derecha.isNotEmpty()) Texto(derecha, c.lcdTinta, 22.sp, fuente = Pantalla, align = TextAlign.End)
    }
}

@Composable
fun Tarjeta(contenido: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(FormaTarjeta).background(LocalColores.current.tarjeta.c).padding(12.dp, 12.dp, 12.dp, 16.dp),
    Arrangement.spacedBy(12.dp), content = contenido,
)

@Composable
private fun Nota(texto: String, boton: String, alTocar: () -> Unit) = Tarjeta {
    Texto(texto, size = 16.sp, lineas = 5, alto = 1.25f)
    BotonTexto(boton, alTocar)
}

@Composable
fun Hoja(cerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) {
    val c = LocalColores.current
    BackHandler(onBack = cerrar)
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).clickable(remember { MutableInteractionSource() }, null, onClick = cerrar))
        Column(
            Modifier.fillMaxWidth().background(c.cuerpo.c, RoundedCornerShape(24.dp, 24.dp))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp, 20.dp),
            Arrangement.spacedBy(14.dp), content = contenido,
        )
    }
}

@Composable
private fun Engranaje(color: Int, lado: Dp = 24.dp) = Canvas(Modifier.size(lado)) {
    val u = size.width / 24
    fun raya(x1: Int, x2: Int, y: Int) = drawLine(color.c, Offset(x1 * u, y * u), Offset(x2 * u, y * u), 2.4f * u, StrokeCap.Round)
    raya(3, 11, 7); raya(19, 21, 7); raya(3, 5, 17); raya(13, 21, 17)
    drawCircle(color.c, 3 * u, Offset(15 * u, 7 * u), style = Stroke(2.4f * u))
    drawCircle(color.c, 3 * u, Offset(9 * u, 17 * u), style = Stroke(2.4f * u))
}
