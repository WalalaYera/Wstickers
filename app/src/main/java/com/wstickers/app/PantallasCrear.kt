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
import androidx.compose.ui.text.font.FontWeight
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

/** El editor: la vista arriba, las herramientas abajo y, entre medio, lo de la herramienta abierta. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.PantallaCrear(a: MainActivity, c: Creacion) {
    var salir by remember { mutableStateOf(false) }
    val atras = { if (!c.volver()) salir = true }
    BackHandler(onBack = atras)
    LaunchedEffect(c) { c.recordar() }
    when (c.paso) {
        Paso.CORREGIR -> { Cabecera(c.paso.titulo, atras, chica = true); Corregir(c) }
        Paso.GUARDAR -> { Cabecera(c.paso.titulo, atras, chica = true); Guardar(a, c) }
        else -> {
            val col = LocalColores.current
            val foco = LocalFocusManager.current
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                BotonIcono("Salir", Ic.CERRAR, Modifier.offset(x = (-10).dp)) { salir = true }
                Box(Modifier.heightIn(min = 44.dp).tocable(c.sePuedeDeshacer, alTocar = c::deshacer).padding(horizontal = 12.dp), Alignment.Center) {
                    Texto("Deshacer", if (c.sePuedeDeshacer) col.tinta else col.gris.let { it and 0xFFFFFF or (0x90 shl 24) }, 16.sp)
                }
                Box(
                    Modifier.heightIn(min = 46.dp).tocable { foco.clearFocus(); c.irA(Paso.GUARDAR) }.background(col.acento.c, CircleShape).padding(horizontal = 22.dp),
                    Alignment.Center,
                ) { Texto("Guardar", col.sobreAcento, fuerte = true) }
            }
            when (c.paso) {
                Paso.RECORTAR -> Recortar(c)
                Paso.ENCUADRAR -> Encuadrar(c)
                Paso.SONIDO -> Sonido(a, c)
                Paso.TEXTO -> PonerTexto(c)
                else -> Mesa(.5f, { VistaPrevia(c, true) }) { ElegirEmojis(c.emojis) { c.emojis = it } }
            }
            if (!WindowInsets.isImeVisible) Herramientas(c)
        }
    }
    if (salir) Dialogo({ salir = false }) {
        Titulo2("¿Descartar este sticker?")
        Texto("Lo que llevas hecho se pierde.", lineas = 2)
        Boton("Descartar", { salir = false; a.descartar() }, Modifier.fillMaxWidth())
        BotonTexto("Seguir editando") { salir = false }
    }
}

@Composable
private fun Herramientas(c: Creacion) {
    val col = LocalColores.current
    Column(Modifier.aSangre(8.dp)) {
        Linea()
        Row(Modifier.padding(top = 8.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
            for (p in c.herramientas) {
                val si = p == c.paso
                Column(
                    Modifier.weight(1f).heightIn(min = 68.dp).tocable(rol = Role.Tab) { if (!si) c.irA(p) }.semantics { selected = si }
                        .background(if (si) col.tinta.c else Color.Transparent, Forma),
                    Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    val letra = if (si) col.fondo else col.tinta
                    Icono(when (p) { Paso.RECORTAR -> Ic.CORTAR; Paso.ENCUADRAR -> Ic.FONDO; Paso.SONIDO -> Ic.SONIDO; Paso.TEXTO -> Ic.TEXTO; else -> Ic.EMOJIS }, letra, 25.dp, 2f)
                    Texto(p.titulo, letra, 14.sp, peso = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** La vista, que no se mueve, y debajo lo de la herramienta, que se desliza. [parte] es cuánto del alto puede tomar la vista. */
@Composable
private fun ColumnScope.Mesa(parte: Float, vista: @Composable BoxScope.() -> Unit, ancha: Boolean = false, panel: @Composable ColumnScope.() -> Unit) =
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val alto = minOf(392.dp, maxHeight * parte)
        val lado = minOf(maxWidth, alto)
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).then(if (ancha) Modifier.fillMaxWidth().height(alto) else Modifier.size(lado))
                    .clip(FormaVista).background(LocalColores.current.suave.c),
                Alignment.Center, content = vista,
            )
            Column(Modifier.weight(1f).aSangre().verticalScroll(rememberScrollState()).padding(horizontal = MARGEN_LATERAL).padding(bottom = 12.dp), Arrangement.spacedBy(14.dp), content = panel)
        }
    }

/** El botón redondo de la esquina de la vista. */
@Composable
private fun BoxScope.Redondo(nombre: String, icono: Ic, alTocar: () -> Unit) = Box(
    Modifier.align(Alignment.BottomEnd).padding(14.dp).size(56.dp).tocable(alTocar = alTocar).background(Color.White, CircleShape).semantics { contentDescription = nombre },
    Alignment.Center,
) { Icono(icono, TINTA, 26.dp) }

/** Tapa la pantalla mientras hay que esperar. */
@Composable
fun PanelEspera(e: Espera, cancelar: () -> Unit) {
    val c = LocalColores.current
    BackHandler(onBack = cancelar)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .5f)).clickable(remember { MutableInteractionSource() }, null) {}, Alignment.Center) {
        Column(Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().background(c.fondo.c, FormaVista).padding(20.dp), Arrangement.spacedBy(16.dp)) {
            if (e.parte != null) Dato("${(e.parte * 100).roundToInt()} %")
            Texto(e.que, lineas = 3, peso = FontWeight.SemiBold)
            Box(Modifier.fillMaxWidth().height(10.dp).background(c.linea.c, CircleShape)) {
                if (e.parte != null) Box(Modifier.fillMaxWidth(e.parte.coerceIn(.04f, 1f)).fillMaxHeight().background(c.acento.c, CircleShape))
            }
            BotonTexto("Cancelar", alTocar = cancelar)
        }
    }
}

/* ---------- recortar ---------- */

@Composable
private fun ColumnScope.Recortar(c: Creacion) {
    val t = c.trozo
    val video = c.video ?: return
    val context = LocalContext.current
    Mesa(.5f, { VistaDeVideo(video, c.sonidoDelVideo, c.ancho, c.alto, t) }, ancha = true) {
        Dato(segundos(t.ms), "de ${segundos(t.inicio)} a ${segundos(t.fin)}")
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
        val largos = listOf(3_000L, 6_000L, 10_000L)
        Opciones(listOf("3 s", "6 s", "10 s"), largos.indexOf(t.ms)) { t.largo(largos[it]) }
        BotonesDeCinta(t)
        Ayuda(
            when { t.ms > 6_500 -> "Entre más largo, menos nítido: WhatsApp acepta hasta 10 segundos y 500 KB."; t.ms > 3_500 -> "Buen equilibrio entre largo y nitidez."; else -> "Corto y nítido." },
        )
    }
}

private const val TIRAS = 7

/** Ajustes finos del trozo, de a una décima de segundo. */
@Composable
private fun BotonesDeCinta(t: Trozo) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((nombre, mover) in listOf<Pair<String, (Int) -> Unit>>("Inicio" to { s -> t.moverInicio(t.inicio + s * 100) }, "Final" to { s -> t.moverFin(t.fin + s * 100) })) Row(
            Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Signo("−", "$nombre un poco antes") { mover(-1) }
            Texto(nombre, size = 16.sp, modifier = Modifier.weight(1f), align = androidx.compose.ui.text.style.TextAlign.Center)
            Signo("+", "$nombre un poco después") { mover(1) }
        }
    }
    if (t.totalMs > 12_000) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (t.cerca) Signo("‹", "Ver más atrás") { t.pasear(-1) }
        Pastilla(if (t.cerca) "Ver todo" else "Ver de cerca", { if (t.cerca) t.alejar() else t.acercar() }, Modifier.weight(1f))
        if (t.cerca) Signo("›", "Ver más adelante") { t.pasear(1) }
    }
}

@Composable
private fun Signo(signo: String, nombre: String, alTocar: () -> Unit) =
    Box(Modifier.size(46.dp).tocable(alTocar = alTocar).background(LocalColores.current.suave.c, CircleShape).semantics { contentDescription = nombre }, Alignment.Center) { Texto(signo, size = 24.sp) }

/** La tira con el trozo elegido. Se arrastran los topes, o el medio para correrlo entero. */
@Composable
private fun Cinta(t: Trozo, fondo: DrawScope.() -> Unit) {
    val c = LocalColores.current
    Canvas(
        Modifier.fillMaxWidth().height(76.dp).clip(Forma).background(c.suave.c).semantics { contentDescription = "Trozo elegido" }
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
        val fuera = c.fondo.c.copy(alpha = .74f)
        drawRect(fuera, size = Size(a.coerceAtLeast(0f), size.height))
        drawRect(fuera, Offset(b, 0f), Size((size.width - b).coerceAtLeast(0f), size.height))
        // El marco: 5 arriba y abajo, 14 en los topes, que es de donde se toma.
        val g = 5.dp.toPx(); val tope = 14.dp.toPx(); val r = CornerRadius(14.dp.toPx())
        val marco = Path().apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            addRoundRect(androidx.compose.ui.geometry.RoundRect(a, 0f, b, size.height, r))
            if (b - a > 2 * tope) addRoundRect(androidx.compose.ui.geometry.RoundRect(a + tope, g, b - tope, size.height - g, CornerRadius(4.dp.toPx())))
        }
        drawPath(marco, c.acento.c)
        if (b - a > 2 * tope) for (x in listOf(a + tope / 2, b - tope / 2)) drawLine(c.sobreAcento.c, Offset(x, size.height * .36f), Offset(x, size.height * .64f), 2.dp.toPx(), StrokeCap.Round)
    }
}

/** El trozo en bucle, con su sonido. Tocar lo detiene. */
@Composable
private fun BoxScope.VistaDeVideo(video: Uri, sonido: Uri?, ancho: Int, alto: Int, t: Trozo) {
    val context = LocalContext.current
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
    BoxWithConstraints(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { anda = !anda }, Alignment.Center) {
        val e = minOf(maxWidth / ancho, maxHeight / alto)
        AndroidView({ TextureView(it).apply { surfaceTextureListener = r } }, Modifier.size(e * ancho, e * alto))
    }
    Redondo(if (anda) "Detener" else "Reproducir", if (anda) Ic.PAUSA else Ic.TOCAR) { anda = !anda }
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
    Mesa(.55f, {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(c) {
                    detectTransformGestures { centro, corre, crece, _ ->
                        val e = c.encuadre
                        // Lo que está entre los dedos se queda entre los dedos.
                        val px = centro.x / size.width - .5f; val py = centro.y / size.height - .5f
                        c.encuadrar(e.copy(zoom = e.zoom * crece, dx = px + (e.dx - px) * crece + corre.x / size.width, dy = py + (e.dy - py) * crece + corre.y / size.height))
                    }
                }.semantics { contentDescription = "Vista previa" },
        ) { VistaPrevia(c, true) }
    }) {
        Opciones(listOf("Con fondo", "Sin fondo"), if (c.silueta) 1 else 0) { c.conSilueta(it == 1) }
        if (c.silueta) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c.esFoto) BotonTexto("Corregir recorte", Modifier.weight(1f)) { c.irA(Paso.CORREGIR) }
                BotonTexto("Centrar", Modifier.weight(1f), alTocar = c::centrarSilueta)
            }
            Ayuda(
                if (c.esFoto) "Se agrega un borde blanco para que se vea bien en cualquier chat."
                else "Aquí ves el primer cuadro. En video se recorta cada uno: tarda más, y el borde puede temblar un poco.",
            )
        } else {
            val e = c.encuadre
            Opciones(listOf("Llenar todo", if (c.esFoto) "Foto completa" else "Video completo"), if (e.llenar) 0 else 1) {
                c.encuadrar(e.copy(llenar = it == 0, zoom = 1f, dx = 0f, dy = 0f))
            }
            Opciones(Forma512.entries.map { it.nombre }, e.forma.ordinal) { c.encuadrar(e.copy(forma = Forma512.entries[it])) }
        }
        Ayuda("Arrastra la imagen con un dedo para moverla y con dos para acercarla.")
    }
}

/** El sticker como va quedando, hecho con lo mismo que arma el definitivo. Los textos van solo si se pide: en «Texto» se dibujan aparte. */
@Composable
fun VistaPrevia(c: Creacion, conTextos: Boolean = false) {
    val context = LocalContext.current
    val b = c.aLaVista ?: return
    val e = c.encuadre
    val s = c.silueta
    var imagen by remember { mutableStateOf<ImageBitmap?>(null) }
    val t = if (conTextos) c.frases else emptyList()
    LaunchedEffect(b, e, s, t) { imagen = withContext(Dispatchers.Default) { Compositor(context, e, t, s).componer(b, c.ancho, c.alto).asImageBitmap() } }
    Canvas(Modifier.fillMaxSize().padding(10.dp)) { imagen?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) } }
}

/* ---------- corregir la silueta ---------- */

@Composable
private fun ColumnScope.Corregir(c: Creacion) {
    val foto = c.foto ?: return
    var que by remember { mutableStateOf(if (c.recorte == null || c.recorte === foto) Dedo.RODEAR else Dedo.BORRAR) }
    var grueso by remember { mutableIntStateOf(1) }
    val puntos = remember { mutableStateListOf<Offset>() }
    val fondo = remember(foto) { foto.asImageBitmap() }
    val recorte = remember(c.recorte) { c.recorte?.asImageBitmap() }
    val parte = floatArrayOf(.025f, .06f, .13f)[grueso]
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clip(FormaVista).background(LocalColores.current.suave.c).padding(8.dp), Alignment.Center) {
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
    Ayuda(
        when (que) { Dedo.BORRAR -> "Pasa el dedo por lo que sobra."; Dedo.RECUPERAR -> "Pasa el dedo por lo que falta."; Dedo.RODEAR -> "Rodea con el dedo lo que quieres dejar." },
    )
    Opciones(Dedo.entries.map { it.nombre }, que.ordinal) { que = Dedo.entries[it] }
    if (que != Dedo.RODEAR) Opciones(listOf("Fino", "Medio", "Grueso"), grueso) { grueso = it }
    Row(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        BotonTexto("Deshacer", Modifier.weight(1f).heightIn(min = 60.dp), activo = c.hayTrazos, alTocar = c::deshacerTrazo)
        Boton("Listo", { c.centrarSilueta(); c.irA(Paso.ENCUADRAR) }, Modifier.weight(1.5f))
    }
}

/* ---------- sonido ---------- */

@Composable
private fun ColumnScope.Sonido(a: MainActivity, c: Creacion) {
    val col = LocalColores.current
    val o = c.otro
    // Lo que cambia mientras se arrastra se vuelve a calcular al soltar.
    val clave = listOf(c.deDonde, c.volumen, c.efectos, o?.trozo?.inicio, o?.trozo?.fin)
    LaunchedEffect(clave, c.espera == null) { c.callar(); c.prepararOnda() }
    Mesa(.38f, {
        VistaPrevia(c, true)
        if (c.deDonde != DeDonde.NADA) Redondo(if (c.sonando) "Detener" else "Escuchar", if (c.sonando) Ic.PAUSA else Ic.TOCAR, c::oir)
    }) {
        if (c.deDonde != DeDonde.NADA) {
            Dato(
                segundos(minOf(MAXIMO_MS, c.efectos.duracion(if (c.deDonde == DeDonde.VIDEO) c.trozo.ms else o?.trozo?.ms ?: 0))),
                if (c.deDonde == DeDonde.VIDEO) "Sonido del video" else o?.nombre.orEmpty(),
            )
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                val barras = c.ondaLista ?: return@Canvas
                val w = size.width / barras.size
                for ((i, v) in barras.withIndex()) { val h = v.coerceAtLeast(.05f) * size.height; drawRoundRect(col.tinta.c, Offset(i * w, (size.height - h) / 2), Size(w * .62f, h), CornerRadius(w * .31f)) }
            }
        }
        val quedan = if (c.tieneSonido) listOf(DeDonde.VIDEO, DeDonde.OTRO, DeDonde.NADA) else listOf(DeDonde.OTRO, DeDonde.NADA)
        Opciones(quedan.map { when (it) { DeDonde.VIDEO -> "Del video"; DeDonde.OTRO -> if (c.esFoto) "Con sonido" else "Otro audio"; DeDonde.NADA -> "Sin sonido" } }, quedan.indexOf(c.deDonde)) {
            if (quedan[it] == DeDonde.OTRO && c.otro == null) a.elegirSonido = true else c.usarSonido(quedan[it])
        }
        if (c.deDonde == DeDonde.NADA) Ayuda("Será un sticker normal, sin sonido.")
        if (c.deDonde == DeDonde.OTRO && o != null) {
            BotonTexto("Cambiar audio") { a.elegirSonido = true }
            if (o.trozo.totalMs > 1_000) {
                Cinta(o.trozo) {
                    val t = o.trozo
                    val n = 90
                    val w = size.width / n
                    for (i in 0 until n) {
                        val desde = (t.desde + (t.hasta - t.desde) * i / n) * o.onda.size / t.totalMs
                        val h = o.onda.getOrElse(desde.toInt()) { 0f }.coerceAtLeast(.04f) * size.height * .9f
                        drawRect(col.tinta.c, Offset(i * w, (size.height - h) / 2), Size(w * .7f, h))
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
            Opciones(listOf("Sin eco", "Poco eco", "Mucho eco"), f.eco) { c.efectos = f.copy(eco = it) }
            Interruptor("Reproducir al revés", f.reves) { c.efectos = f.copy(reves = it) }
        }
    }
}

/** De dónde sacar otro audio: del teléfono o de los efectos que trae la app. */
@Composable
fun ColumnScope.ElegirSonido(a: MainActivity, c: Creacion) {
    val context = LocalContext.current
    val efectos = remember { context.assets.open("sonidos/indice.txt").use { it.readBytes().decodeToString() }.lines().filter { it.isNotBlank() }.map { it.split('|') } }
    Titulo2("Agregar sonido")
    Boton("Elegir del teléfono", { a.elegirSonido = false; a.buscarAudio() }, Modifier.fillMaxWidth())
    Ayuda("Puede ser un audio, o un video para usar su sonido.")
    Texto("Efectos de sonido", size = 20.sp, fuerte = true)
    for (fila in efectos.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (e in fila) BotonTexto(e[1], Modifier.weight(1f)) { a.elegirSonido = false; c.ponerAudio(Uri.parse("file:///android_asset/sonidos/${e[0]}.ogg"), e[1]) }
        if (fila.size == 1) Spacer(Modifier.weight(1f))
    }
    BotonTexto("Cerrar") { a.elegirSonido = false }
}

/* ---------- emojis y guardar ---------- */

private val EMOJIS = "😂 🤣 😭 😍 😡 😱 😎 🥳 😴 🤔 🙄 😏 😬 🤯 🥺 😈 🙂 😅 👍 👎 👏 🙏 👋 💪 🔥 ❤️ 💔 🎉 🎶 📣 🐱 🐶 🦆 🐸 💀 👀".split(' ')

/** De 1 a 3: WhatsApp los exige y los usa para buscar. */
@Composable
fun ElegirEmojis(elegidos: List<String>, cambiar: (List<String>) -> Unit) {
    val col = LocalColores.current
    Ayuda("Elige de 1 a 3. WhatsApp los usa para buscar el sticker.")
    for (fila in EMOJIS.chunked(6)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (e in fila) {
            val si = e in elegidos
            Box(
                Modifier.weight(1f).height(46.dp).clip(Forma).background(if (si) col.acento.c else col.suave.c)
                    .clickable(role = Role.Checkbox) { if (!si) cambiar((elegidos + e).takeLast(3)) else if (elegidos.size > 1) cambiar(elegidos - e) }
                    .semantics { selected = si },
                Alignment.Center,
            ) { Texto(e, size = 24.sp) }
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
    LaunchedEffect(listo) { if (c.deDonde != DeDonde.NADA && !c.sonando) c.oir() }
    Column(Modifier.weight(1f).aSangre().verticalScroll(rememberScrollState()).padding(horizontal = MARGEN_LATERAL).padding(bottom = 20.dp), Arrangement.spacedBy(14.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 260.dp).fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Así queda el sticker" }) {
            Imagen(listo.path, true, 512, Modifier.fillMaxSize())
            if (c.deDonde != DeDonde.NADA) Redondo(if (c.sonando) "Detener" else "Escuchar", if (c.sonando) Ic.PAUSA else Ic.TOCAR, c::oir)
        }
        Ayuda("${if (c.deDonde == DeDonde.NADA) "Sin sonido" else "Con sonido"}, ${c.pesoKb.roundToInt()} de ${if (c.esFoto) 100 else 500} KB", Modifier.align(Alignment.CenterHorizontally))
        if (!c.esFoto) Opciones(Reparto.entries.map { it.nombre }, c.reparto.ordinal) { c.repartir(Reparto.entries[it]) }
        Titulo2(if (a.propios.isEmpty()) "Ponle nombre a tu primera colección" else "¿En qué colección lo guardas?", Modifier.padding(top = 6.dp))
        for (p in a.propios) {
            val no = sirve(p, c)
            Row(
                Modifier.fillMaxWidth().tocable(no == null) { a.guardarSticker(c, p.id) }.background(col.suave.c.copy(alpha = if (no == null) 1f else .5f), Forma).padding(12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Imagen(p.rutaIcono, false, 96, Modifier.size(52.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Texto(p.nombre, fuerte = true, color = if (no == null) col.tinta else col.gris)
                    Texto(no ?: "${if (p.animado) "Con movimiento" else "Fotos"}, ${p.stickers.size} de 30", col.gris, 15.sp, lineas = 2)
                }
            }
        }
        if (nuevo) {
            Campo(nombre, { nombre = it.take(MisPaquetes.LARGO_NOMBRE) }, "Nombre de la colección", ejemplo = "Nombre de la colección") {}
            if (c.esFoto) {
                Opciones(listOf("Con movimiento", "Solo fotos"), if (fotos) 1 else 0) { fotos = it == 1 }
                Ayuda(if (fotos) "Aquí no podrás agregar videos: WhatsApp no deja mezclar." else "Aquí podrás juntar fotos y videos.")
            }
            Boton("Crear colección y guardar", { a.guardarEnNuevo(c, nombre.trim().ifEmpty { "Mi colección" }, !(c.esFoto && fotos)) }, Modifier.fillMaxWidth(), true)
        } else BotonTexto("Nueva colección") { nuevo = true }
    }
}

/** Null si el sticker cabe en el paquete; si no, por qué. */
private fun sirve(p: Paquete, c: Creacion): String? = when {
    p.stickers.size >= MisStickers.MAXIMO -> "Está llena: tiene 30"
    !p.animado && !c.esFoto -> "Es de fotos: WhatsApp no deja mezclar"
    else -> null
}
