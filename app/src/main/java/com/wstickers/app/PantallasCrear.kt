package com.wstickers.app

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun segundos(ms: Long) = if (ms < 60_000) "${ms / 1000},${ms / 100 % 10} s" else "${ms / 60_000}:${"%02d".format(ms / 1000 % 60)},${ms / 100 % 10}"

/** Todo el camino de un sticker nuevo. Arriba lo que se ve, abajo siempre la tecla para seguir. */
@Composable
fun ColumnScope.PantallaCrear(a: MainActivity, c: Creacion) {
    var salir by remember { mutableStateOf(false) }
    val atras = { if (!c.volver()) salir = true }
    BackHandler(onBack = atras)
    Cabecera(c.paso.titulo, atras)
    when (c.paso) {
        Paso.RECORTAR -> Recortar(c)
        Paso.ENCUADRAR -> Encuadrar(c)
        Paso.CORREGIR -> Corregir(c)
        Paso.SONIDO -> Sonido(a, c)
        Paso.TEXTO -> PonerTexto(c)
        Paso.REVISAR -> Revisar(c)
        Paso.GUARDAR -> Guardar(a, c)
    }
    if (salir) androidx.compose.ui.window.Dialog({ salir = false }) {
        Column(Modifier.background(LocalColores.current.cuerpo.c, FormaTarjeta).padding(18.dp), Arrangement.spacedBy(14.dp)) {
            Titulo2("¿Descartar este sticker?")
            Texto("Lo que llevas hecho se pierde.", lineas = 2)
            BotonColor("Descartar", LocalColores.current.uno, { salir = false; a.descartar() }, Modifier.fillMaxWidth())
            BotonTexto("Seguir editando") { salir = false }
        }
    }
}

/** Tapa la pantalla mientras hay que esperar. */
@Composable
fun PanelEspera(e: Espera, cancelar: () -> Unit) {
    val c = LocalColores.current
    BackHandler(onBack = cancelar)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).clickable(remember { MutableInteractionSource() }, null) {}, Alignment.Center) {
        Column(Modifier.padding(24.dp).widthIn(max = 420.dp).background(c.cuerpo.c, FormaTarjeta).padding(18.dp), Arrangement.spacedBy(14.dp)) {
            Lcd(e.que, e.parte?.let { "${(it * 100).roundToInt()} %" }.orEmpty())
            Box(Modifier.fillMaxWidth().height(14.dp).hueco(c.pozo.c, c.borde.c, CircleShape)) {
                if (e.parte != null) Box(Modifier.fillMaxWidth(e.parte.coerceIn(.04f, 1f)).fillMaxHeight().background(c.uno.cara.c, CircleShape))
            }
            BotonTexto("Cancelar", cancelar)
        }
    }
}

@Composable
private fun ColumnScope.Cuerpo(contenido: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp), content = contenido)

@Composable
private fun Seguir(texto: String = "Seguir", alTocar: () -> Unit) =
    BotonColor(texto, LocalColores.current.uno, alTocar, Modifier.fillMaxWidth().padding(bottom = 6.dp))

/* ---------- recortar ---------- */

@Composable
private fun ColumnScope.Recortar(c: Creacion) {
    val t = c.trozo
    val video = c.video ?: return
    val context = LocalContext.current
    Cuerpo {
        VistaDeVideo(video, c.sonidoDelVideo, c.ancho, c.alto, t)
        Lcd("de ${segundos(t.inicio)}", segundos(t.ms))
        val tira = remember(t.desde, t.hasta) { mutableStateMapOf<Int, ImageBitmap>() }
        LaunchedEffect(t.desde, t.hasta) { delay(150); tiras(context, video, t.desde, t.hasta, TIRAS) { i, b -> tira[i] = b.asImageBitmap() } }
        Cinta(t) {
            val w = size.width / TIRAS
            for ((i, b) in tira) clipRect(i * w, 0f, (i + 1) * w, size.height) {
                val e = maxOf(w / b.width, size.height / b.height)
                val s = IntSize((b.width * e).roundToInt(), (b.height * e).roundToInt())
                drawImage(b, dstOffset = IntOffset((i * w + (w - s.width) / 2).roundToInt(), ((size.height - s.height) / 2).roundToInt()), dstSize = s)
            }
        }
        BotonesDeCinta(t)
        val largos = listOf(3_000L, 6_000L, 10_000L)
        Opciones(listOf("3 s", "6 s", "10 s"), largos.indexOf(t.ms), Modifier.padding(bottom = 4.dp)) { t.largo(largos[it]) }
        Texto(
            when { t.ms > 6_500 -> "Hasta 10 segundos. Entre más largo, menos nítido, porque WhatsApp acepta 500 KB."; t.ms > 3_500 -> "Buen equilibrio: hasta unos 6 segundos la imagen se ve bien."; else -> "Corto y nítido." },
            size = 16.sp, lineas = 3, alto = 1.25f,
        )
    }
    Seguir { c.seguir() }
}

private const val TIRAS = 7

@Composable
private fun BotonesDeCinta(t: Trozo) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((nombre, mover) in listOf<Pair<String, (Int) -> Unit>>("Inicio" to { s -> t.moverInicio(t.inicio + s * 100) }, "Final" to { s -> t.moverFin(t.fin + s * 100) })) Row(
            Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Tecla("−", "$nombre un poco antes") { mover(-1) }
            Texto(nombre, size = 16.sp, modifier = Modifier.weight(1f), align = androidx.compose.ui.text.style.TextAlign.Center)
            Tecla("+", "$nombre un poco después") { mover(1) }
        }
    }
    if (t.totalMs > 12_000) Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
        if (t.cerca) Tecla("‹", "Ver más atrás") { t.pasear(-1) }
        BotonGris({ if (t.cerca) t.alejar() else t.acercar() }, Forma, Modifier.weight(1f).height(44.dp)) { Texto(if (t.cerca) "Ver todo" else "Acercar", size = 16.sp) }
        if (t.cerca) Tecla("›", "Ver más adelante") { t.pasear(1) }
    }
}

@Composable
private fun Tecla(signo: String, nombre: String, alTocar: () -> Unit) =
    BotonGris(alTocar, Forma, Modifier.size(44.dp).semantics { contentDescription = nombre }) { Texto(signo, size = 24.sp) }

/** La tira con el trozo elegido. Se arrastran los topes, o el medio para correrlo entero. */
@Composable
private fun Cinta(t: Trozo, fondo: DrawScope.() -> Unit) {
    val c = LocalColores.current
    Canvas(
        Modifier.fillMaxWidth().height(70.dp).clip(Forma).background(c.lcd.c).semantics { contentDescription = "Trozo elegido" }
            .pointerInput(t) {
                val borde = 24.dp.toPx()
                fun x(ms: Long) = (ms - t.desde).toFloat() / (t.hasta - t.desde) * size.width
                var que = 0
                var agarre = 0f
                detectHorizontalDragGestures(onDragStart = { p ->
                    val i = abs(p.x - x(t.inicio)); val f = abs(p.x - x(t.fin))
                    que = if (minOf(i, f) <= borde) (if (i < f) -1 else 1) else 0
                    agarre = x(if (que == 1) t.fin else t.inicio) - p.x
                }) { g, _ ->
                    g.consume()
                    val ms = t.desde + ((g.position.x + agarre) / size.width * (t.hasta - t.desde)).toLong()
                    when (que) { -1 -> t.moverInicio(ms); 1 -> t.moverFin(ms); else -> t.correr(ms) }
                }
            },
    ) {
        fondo()
        fun x(ms: Long) = (ms - t.desde).toFloat() / (t.hasta - t.desde) * size.width
        val a = x(t.inicio); val b = x(t.fin)
        val tope = 12.dp.toPx()
        drawRect(Color.Black.copy(alpha = .55f), size = Size(a.coerceAtLeast(0f), size.height))
        drawRect(Color.Black.copy(alpha = .55f), Offset(b, 0f), Size((size.width - b).coerceAtLeast(0f), size.height))
        val g = 4.dp.toPx()
        drawRect(c.uno.cara.c, Offset(a, 0f), Size(b - a, g)); drawRect(c.uno.cara.c, Offset(a, size.height - g), Size(b - a, g))
        for (p in listOf(a, b - tope)) {
            val q = p.coerceIn(0f, maxOf(0f, size.width - tope))
            drawRoundRect(c.uno.cara.c, Offset(q, 0f), Size(tope, size.height), CornerRadius(g))
            drawRect(c.uno.letra.c, Offset(q + tope / 2 - g / 4, size.height * .35f), Size(g / 2, size.height * .3f))
        }
    }
}

/** El trozo en bucle, con su sonido. Tocar lo detiene. */
@Composable
private fun VistaDeVideo(video: Uri, sonido: Uri?, ancho: Int, alto: Int, t: Trozo) {
    val context = LocalContext.current
    val c = LocalColores.current
    var anda by remember { mutableStateOf(true) }
    val r = remember(video) { Bucle(context, video, sonido) }
    DisposableEffect(r) { onDispose { r.cerrar() } }
    LaunchedEffect(r, anda, t.inicio, t.fin) {
        r.pausar()
        r.saltar(t.inicio)
        if (!anda) return@LaunchedEffect
        delay(250) // mientras se arrastra, solo se muestra el cuadro
        r.andar()
        while (true) { delay(30); if (r.ms >= t.fin || r.termino) { r.saltar(t.inicio); r.andar() } }
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(250.dp).hueco(c.pozo.c, c.borde.c, FormaTarjeta)
            .clickable(role = Role.Button) { anda = !anda }.semantics { contentDescription = if (anda) "Detener" else "Reproducir" }.padding(8.dp),
        Alignment.Center,
    ) {
        val e = minOf(maxWidth / ancho, maxHeight / alto)
        AndroidView(
            { TextureView(it).apply { surfaceTextureListener = r } }, Modifier.size(e * ancho, e * alto).clip(Forma),
        )
        if (!anda) Canvas(Modifier.size(64.dp)) {
            drawCircle(Color.Black.copy(alpha = .55f))
            val u = size.width / 24
            drawPath(Path().apply { moveTo(9 * u, 7 * u); lineTo(18 * u, 12 * u); lineTo(9 * u, 17 * u); close() }, Color.White)
        }
    }
}

private class Bucle(context: android.content.Context, video: Uri, sonido: Uri?) : TextureView.SurfaceTextureListener {
    private var listos = 0
    private var quiere = false
    private var pendiente = 0L
    var termino = false
        private set
    private val todos = listOfNotNull(video, sonido).mapNotNull { u ->
        try { MediaPlayer().apply { setDataSource(context, u) } } catch (_: java.io.IOException) { null } catch (_: RuntimeException) { null }
    }
    private var vivo = true

    init {
        for (p in todos) {
            p.setOnPreparedListener { listos++; if (listos == todos.size) { saltar(pendiente); if (quiere) andar() } }
            p.setOnErrorListener { _, _, _ -> true }
            p.setOnCompletionListener { termino = true }
            p.prepareAsync()
        }
    }

    private val sirve get() = vivo && todos.isNotEmpty() && listos == todos.size
    val ms get() = if (sirve) todos[0].currentPosition.toLong() else 0
    fun saltar(a: Long) { pendiente = a; termino = false; if (sirve) for (p in todos) p.seekTo(a, MediaPlayer.SEEK_CLOSEST) }
    fun andar() { quiere = true; if (sirve) for (p in todos) p.start() }
    fun pausar() { quiere = false; if (sirve) for (p in todos) if (p.isPlaying) p.pause() }
    fun cerrar() { vivo = false; for (p in todos) p.release() }

    override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { if (vivo) todos.firstOrNull()?.setSurface(Surface(s)) }
    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
    override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { if (vivo) todos.firstOrNull()?.setSurface(null); return true }
    override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
}

/* ---------- encuadrar ---------- */

@Composable
private fun ColumnScope.Encuadrar(c: Creacion) {
    val col = LocalColores.current
    Cuerpo {
        Box(
            Modifier.align(Alignment.CenterHorizontally).widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).hueco(col.pozo.c, col.borde.c, FormaTarjeta)
                .pointerInput(c) {
                    detectTransformGestures { centro, corre, crece, _ ->
                        val e = c.encuadre
                        // Lo que está entre los dedos se queda entre los dedos.
                        val px = centro.x / size.width - .5f; val py = centro.y / size.height - .5f
                        c.encuadrar(e.copy(zoom = e.zoom * crece, dx = px + (e.dx - px) * crece + corre.x / size.width, dy = py + (e.dy - py) * crece + corre.y / size.height))
                    }
                }.semantics { contentDescription = "Vista previa" },
        ) { VistaPrevia(c, false) }
        Opciones(listOf("Sin fondo", "Con fondo"), if (c.silueta) 0 else 1, Modifier.padding(bottom = 4.dp)) { c.conSilueta(it == 0) }
        if (c.silueta) {
            Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
                if (c.esFoto) BotonGris({ c.irA(Paso.CORREGIR) }, Forma, Modifier.weight(1f).height(48.dp)) { Texto("Corregir con el dedo", size = 16.sp) }
                BotonGris(c::centrarSilueta, Forma, Modifier.weight(1f).height(48.dp)) { Texto("Centrar", size = 16.sp) }
            }
            Texto(
                if (c.esFoto) "Se agrega un borde blanco para que se vea bien en cualquier chat."
                else "Aquí ves el primer cuadro. En video se recorta cada uno: tarda más, y el borde puede temblar un poco.",
                size = 16.sp, lineas = 3, alto = 1.25f,
            )
        } else {
            val e = c.encuadre
            Opciones(listOf("Llenar", if (c.esFoto) "Foto completa" else "Video completo"), if (e.llenar) 0 else 1, Modifier.padding(bottom = 4.dp)) {
                c.encuadrar(e.copy(llenar = it == 0, zoom = 1f, dx = 0f, dy = 0f))
            }
            Opciones(Forma512.entries.map { it.nombre }, e.forma.ordinal, Modifier.padding(bottom = 4.dp)) { c.encuadrar(e.copy(forma = Forma512.entries[it])) }
        }
        Texto("Mueve con un dedo y acerca con dos.", size = 16.sp, lineas = 2)
    }
    Seguir { if (c.aLaVista != null) c.seguir() }
}

/** El sticker como va quedando, hecho con lo mismo que arma el definitivo. */
@Composable
private fun VistaPrevia(c: Creacion, conTexto: Boolean) {
    val context = LocalContext.current
    val b = c.aLaVista ?: return
    val e = c.encuadre
    val f = if (conTexto) c.frase else Frase()
    val s = c.silueta
    var imagen by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(b, e, f, s) { imagen = withContext(Dispatchers.Default) { Compositor(context, e, f, s).componer(b, c.ancho, c.alto).asImageBitmap() } }
    Canvas(Modifier.fillMaxSize().padding(10.dp)) { imagen?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) } }
}

/* ---------- corregir la silueta ---------- */

@Composable
private fun ColumnScope.Corregir(c: Creacion) {
    val col = LocalColores.current
    val foto = c.foto ?: return
    var que by remember { mutableStateOf(if (c.recorte == null || c.recorte === foto) Dedo.RODEAR else Dedo.BORRAR) }
    var grueso by remember { mutableIntStateOf(1) }
    val puntos = remember { mutableStateListOf<Offset>() }
    val fondo = remember(foto) { foto.asImageBitmap() }
    val recorte = remember(c.recorte) { c.recorte?.asImageBitmap() }
    val parte = floatArrayOf(.025f, .06f, .13f)[grueso]
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().hueco(col.pozo.c, col.borde.c, FormaTarjeta).padding(8.dp), Alignment.Center) {
        val e = minOf(maxWidth / foto.width, maxHeight / foto.height)
        Canvas(
            Modifier.size(e * foto.width, e * foto.height).semantics { contentDescription = "Foto para corregir" }.pointerInput(foto) {
                awaitEachGesture {
                    val d = awaitFirstDown()
                    puntos.clear(); puntos += d.position
                    drag(d.id) { it.consume(); puntos += it.position }
                    val k = foto.width / size.width.toFloat()
                    val salen = puntos.flatMap { listOf(it.x * k, it.y * k) }
                    puntos.clear()
                    if (que != Dedo.RODEAR || salen.size >= 12) c.trazar(Trazo(que, floatArrayOf(.025f, .06f, .13f)[grueso] * maxOf(foto.width, foto.height), salen))
                }
            },
        ) {
            val todo = IntSize(size.width.roundToInt(), size.height.roundToInt())
            // Lo que se va a borrar queda a la vista, apagado, para poder recuperarlo.
            drawImage(fondo, dstSize = todo, alpha = .28f)
            recorte?.let { drawImage(it, dstSize = todo) }
            if (puntos.isNotEmpty()) {
                val p = Path().apply { moveTo(puntos[0].x, puntos[0].y); for (x in puntos) lineTo(x.x, x.y) }
                if (que == Dedo.RODEAR) {
                    drawPath(p, Color.Black, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(p, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else drawPath(p, (if (que == Dedo.BORRAR) Color.Red else Color.Green).copy(alpha = .45f), style = Stroke(parte * maxOf(size.width, size.height), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
    Texto(
        when (que) { Dedo.BORRAR -> "Pasa el dedo por lo que sobra."; Dedo.RECUPERAR -> "Pasa el dedo por lo que falta."; Dedo.RODEAR -> "Rodea con el dedo lo que quieres dejar." },
        size = 16.sp, lineas = 2,
    )
    Opciones(Dedo.entries.map { it.nombre }, que.ordinal, Modifier.padding(bottom = 4.dp)) { que = Dedo.entries[it] }
    if (que != Dedo.RODEAR) Opciones(listOf("Fino", "Medio", "Grueso"), grueso, Modifier.padding(bottom = 4.dp)) { grueso = it }
    Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
        BotonGris({ if (c.hayTrazos) c.deshacer() }, Forma, Modifier.weight(1f).height(58.dp)) { Texto("Deshacer", if (c.hayTrazos) col.tinta else col.rejilla) }
        BotonColor("Listo", col.uno, { c.centrarSilueta(); c.irA(Paso.ENCUADRAR) }, Modifier.weight(1.5f))
    }
}

/* ---------- sonido ---------- */

@Composable
private fun ColumnScope.Sonido(a: MainActivity, c: Creacion) {
    val col = LocalColores.current
    val o = c.otro
    // Lo que cambia mientras se arrastra se vuelve a calcular al soltar.
    val clave = listOf(c.deDonde, c.volumen, c.efectos, o?.trozo?.inicio, o?.trozo?.fin)
    LaunchedEffect(clave) { c.callar(); c.prepararOnda() }
    Cuerpo {
        Lcd(
            when (c.deDonde) { DeDonde.NADA -> "Sin sonido"; DeDonde.VIDEO -> "Sonido del video"; DeDonde.OTRO -> o?.nombre.orEmpty() },
            when (c.deDonde) { DeDonde.NADA -> ""; DeDonde.VIDEO -> segundos(minOf(MAXIMO_MS, c.efectos.duracion(c.trozo.ms))); DeDonde.OTRO -> segundos(minOf(MAXIMO_MS, c.efectos.duracion(o?.trozo?.ms ?: 0))) },
        )
        if (c.deDonde != DeDonde.NADA) {
            Canvas(Modifier.fillMaxWidth().height(80.dp).hueco(col.lcd.c, col.borde.c, Forma).padding(12.dp, 10.dp)) {
                val barras = c.ondaLista ?: return@Canvas
                val w = size.width / barras.size
                for ((i, v) in barras.withIndex()) { val h = v.coerceAtLeast(.03f) * size.height; drawRect(col.lcdTinta.c, Offset(i * w, (size.height - h) / 2), Size(w * .7f, h)) }
            }
        }
        val quedan = if (c.tieneSonido) listOf(DeDonde.VIDEO, DeDonde.OTRO, DeDonde.NADA) else listOf(DeDonde.OTRO, DeDonde.NADA)
        Opciones(quedan.map { when (it) { DeDonde.VIDEO -> "Del video"; DeDonde.OTRO -> "Otro"; DeDonde.NADA -> "Mudo" } }, quedan.indexOf(c.deDonde), Modifier.padding(bottom = 4.dp)) {
            if (quedan[it] == DeDonde.OTRO && c.otro == null) a.elegirSonido = true else c.usarSonido(quedan[it])
        }
        if (c.deDonde == DeDonde.NADA) Texto("Queda como un sticker de siempre, sin sonido.", size = 16.sp, lineas = 2)
        if (c.deDonde == DeDonde.OTRO && o != null) {
            BotonTexto("Cambiar el audio") { a.elegirSonido = true }
            if (o.trozo.totalMs > 1_000) {
                Cinta(o.trozo) {
                    val t = o.trozo
                    val n = 90
                    val w = size.width / n
                    for (i in 0 until n) {
                        val desde = (t.desde + (t.hasta - t.desde) * i / n) * o.onda.size / t.totalMs
                        val h = o.onda.getOrElse(desde.toInt()) { 0f }.coerceAtLeast(.04f) * size.height * .9f
                        drawRect(col.lcdTinta.c, Offset(i * w, (size.height - h) / 2), Size(w * .7f, h))
                    }
                }
                BotonesDeCinta(o.trozo)
            }
        }
        if (c.deDonde != DeDonde.NADA) {
            val f = c.efectos
            Deslizador("Volumen", c.volumen, 0..200, 100, "${c.volumen} %", listOf("0", "100", "200")) { c.volumen = it }
            Deslizador("Tono", f.tono, -12..12, 0, if (f.tono == 0) "Normal" else if (f.tono > 0) "+${f.tono}" else "−${-f.tono}", listOf("Grave", "Agudo")) { c.efectos = f.copy(tono = it) }
            Deslizador("Velocidad", f.velocidad, 50..200, 100, if (f.velocidad == 100) "Normal" else "${f.velocidad / 100},${"%02d".format(f.velocidad % 100)}×", listOf("Lento", "Rápido")) { c.efectos = f.copy(velocidad = it) }
            Opciones(listOf("Sin eco", "Poco eco", "Mucho"), f.eco, Modifier.padding(bottom = 4.dp)) { c.efectos = f.copy(eco = it) }
            BotonGris({ c.efectos = f.copy(reves = !f.reves) }, Forma, Modifier.fillMaxWidth().height(48.dp).padding(bottom = 4.dp).semantics { selected = f.reves }, encendido = f.reves) {
                Texto("Al revés", if (f.reves) col.dos.letra else col.tinta)
            }
        }
    }
    Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
        if (c.deDonde != DeDonde.NADA) BotonColor(if (c.sonando) "Parar" else "Oír", col.dos, c::oir, Modifier.weight(1f))
        BotonColor("Seguir", col.uno, c::seguir, Modifier.weight(1.4f))
    }
}

/** De dónde sacar otro audio: del teléfono o de los efectos que trae la app. */
@Composable
fun ColumnScope.ElegirSonido(a: MainActivity, c: Creacion) {
    val context = LocalContext.current
    val efectos = remember { context.assets.open("sonidos/indice.txt").use { it.readBytes().decodeToString() }.lines().filter { it.isNotBlank() }.map { it.split('|') } }
    Titulo2("Otro audio")
    BotonColor("Del teléfono", LocalColores.current.uno, { a.elegirSonido = false; a.buscarAudio() }, Modifier.fillMaxWidth())
    Texto("Sirve un audio, o un video para usar su sonido.", size = 15.sp, lineas = 2)
    Texto("Efectos de sonido", fuerte = true)
    for (fila in efectos.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (e in fila) BotonGris(
            { a.elegirSonido = false; c.ponerAudio(Uri.parse("file:///android_asset/sonidos/${e[0]}.ogg"), e[1]) }, Forma, Modifier.weight(1f).height(48.dp),
        ) { Texto(e[1], size = 16.sp) }
        if (fila.size == 1) Spacer(Modifier.weight(1f))
    }
    BotonTexto("Cerrar") { a.elegirSonido = false }
}

/* ---------- texto ---------- */

@Composable
private fun ColumnScope.PonerTexto(c: Creacion) {
    val col = LocalColores.current
    val foco = LocalFocusManager.current
    val f = c.frase
    Cuerpo {
        Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f).hueco(col.pozo.c, col.borde.c, FormaTarjeta).semantics { contentDescription = "Vista previa" }) { VistaPrevia(c, true) }
        Campo(f.texto, { c.frase = f.copy(texto = it.take(40)) }, "Texto del sticker", ejemplo = "Sin texto") { foco.clearFocus() }
        if (f.texto.isNotBlank()) {
            Opciones(listOf("Arriba", "Abajo"), if (f.arriba) 0 else 1, Modifier.padding(bottom = 4.dp)) { c.frase = f.copy(arriba = it == 0) }
            Opciones(Letra.entries.map { it.nombre }, f.letra.ordinal, Modifier.padding(bottom = 4.dp)) { c.frase = f.copy(letra = Letra.entries[it]) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((i, x) in COLORES_DE_FRASE.withIndex()) Box(
                    Modifier.weight(1f).height(44.dp).clip(Forma).background(Color(x)).border(if (x == f.color) 4.dp else 1.dp, if (x == f.color) col.uno.cara.c else col.borde.c, Forma)
                        .clickable(role = Role.RadioButton) { c.frase = f.copy(color = x) }
                        .semantics { contentDescription = listOf("Blanco", "Amarillo", "Coral", "Verde", "Celeste", "Morado")[i]; selected = x == f.color },
                )
            }
        } else Texto("Escribe una frase corta, o sigue sin texto.", size = 16.sp, lineas = 2)
    }
    Seguir { foco.clearFocus(); c.seguir() }
}

/* ---------- revisar y guardar ---------- */

private val EMOJIS = "😂 🤣 😭 😍 😡 😱 😎 🥳 😴 🤔 🙄 😏 😬 🤯 🥺 😈 🙂 😅 👍 👎 👏 🙏 👋 💪 🔥 ❤️ 💔 🎉 🎶 📣 🐱 🐶 🦆 🐸 💀 👀".split(' ')

@Composable
private fun ColumnScope.Revisar(c: Creacion) {
    val col = LocalColores.current
    val listo = c.listo
    LaunchedEffect(listo) { if (listo != null && c.deDonde != DeDonde.NADA && !c.sonando) c.oir() }
    Cuerpo {
        Box(
            Modifier.align(Alignment.CenterHorizontally).widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f).hueco(col.pozo.c, col.borde.c, FormaTarjeta)
                .clickable(role = Role.Button) { if (listo != null && c.deDonde != DeDonde.NADA) c.oir() }.semantics { contentDescription = "Así queda el sticker" }.padding(10.dp),
        ) { if (listo != null) Imagen(listo.path, true, 512, Modifier.fillMaxSize()) }
        val tope = if (c.esFoto) 100 else 500
        Lcd(if (c.deDonde == DeDonde.NADA) "Sin sonido" else "Toca para oírlo", if (listo != null) "${c.pesoKb.roundToInt()} de $tope KB" else "")
        if (!c.esFoto) Opciones(Reparto.entries.map { it.nombre }, c.reparto.ordinal, Modifier.padding(bottom = 4.dp)) { c.repartir(Reparto.entries[it]) }
        Texto("Emojis", fuerte = true)
        ElegirEmojis(c.emojis) { c.emojis = it }
    }
    if (listo != null) Seguir("Guardar en un paquete") { c.irA(Paso.GUARDAR) } else Seguir("Armar el sticker") { c.irA(Paso.REVISAR) }
}

/** De 1 a 3: WhatsApp los exige y los usa para buscar. */
@Composable
fun ElegirEmojis(elegidos: List<String>, cambiar: (List<String>) -> Unit) {
    val col = LocalColores.current
    Texto("Elige de 1 a 3. WhatsApp los usa para buscar el sticker.", size = 15.sp, lineas = 2)
    for (fila in EMOJIS.chunked(6)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (e in fila) {
            val si = e in elegidos
            Box(
                Modifier.weight(1f).height(46.dp).clip(Forma).background(if (si) col.dos.cara.c else col.tarjeta.c)
                    .clickable(role = Role.Checkbox) { if (!si) cambiar((elegidos + e).takeLast(3)) else if (elegidos.size > 1) cambiar(elegidos - e) }
                    .semantics { selected = si },
                Alignment.Center,
            ) { Texto(e, size = 23.sp, alto = 1.2f) }
        }
    }
}

@Composable
private fun ColumnScope.Guardar(a: MainActivity, c: Creacion) {
    val col = LocalColores.current
    var nuevo by remember { mutableStateOf(a.propios.none { sirve(it, c) == null }) }
    var nombre by remember { mutableStateOf("") }
    var fotos by remember { mutableStateOf(false) }
    val listo = c.listo ?: return
    Cuerpo {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Imagen(listo.path, true, 192, Modifier.size(84.dp).clip(Forma).background(col.pozo.c).padding(6.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Texto(if (c.esFoto) "Es una foto" else "Tiene movimiento", fuerte = true)
                Texto(if (c.esFoto) "Cabe en un paquete de fotos o en uno con movimiento." else "Va en un paquete con movimiento.", size = 15.sp, lineas = 3, alto = 1.2f)
            }
        }
        for (p in a.propios) {
            val no = sirve(p, c)
            Row(
                Modifier.fillMaxWidth().clip(FormaTarjeta).background(col.tarjeta.c.copy(alpha = if (no == null) 1f else .5f))
                    .clickable(enabled = no == null, role = Role.Button) { a.guardarSticker(c, p.id) }.padding(12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Imagen(p.rutaIcono, false, 96, Modifier.size(48.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Texto(p.nombre, fuerte = true)
                    Texto(no ?: "${if (p.animado) "Con movimiento" else "Fotos"}, ${p.stickers.size} de 30", size = 15.sp, lineas = 2)
                }
            }
        }
        if (nuevo) Tarjeta {
            Texto("Paquete nuevo", fuerte = true)
            Campo(nombre, { nombre = it.take(MisPaquetes.LARGO_NOMBRE) }, "Nombre del paquete", ejemplo = "Nombre del paquete") {}
            if (c.esFoto) {
                Opciones(listOf("Con movimiento", "Solo fotos"), if (fotos) 1 else 0, Modifier.padding(bottom = 4.dp)) { fotos = it == 1 }
                Texto(if (fotos) "Aquí no podrás agregar videos: WhatsApp no deja mezclar." else "Aquí podrás juntar fotos y videos.", size = 15.sp, lineas = 3, alto = 1.2f)
            }
            BotonColor("Crear y guardar", col.uno, { a.guardarEnNuevo(c, nombre.trim().ifEmpty { "Mi paquete" }, !(c.esFoto && fotos)) }, Modifier.fillMaxWidth().padding(bottom = 4.dp))
        } else BotonTexto("Paquete nuevo") { nuevo = true }
    }
}

/** Null si el sticker cabe en el paquete; si no, por qué. */
private fun sirve(p: Paquete, c: Creacion): String? = when {
    p.stickers.size >= MisStickers.MAXIMO -> "Está lleno: tiene 30"
    !p.animado && !c.esFoto -> "Es de fotos: WhatsApp no deja mezclar"
    else -> null
}
