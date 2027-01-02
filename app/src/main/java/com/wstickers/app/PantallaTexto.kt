package com.wstickers.app

import android.graphics.Color as ColorDe
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.roundToInt

private val MARGEN = 10.dp // el mismo de VistaPrevia

/** El sticker siempre a la vista; abajo, las opciones del texto elegido. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.PonerTexto(c: Creacion) {
    val col = LocalColores.current
    val foco = LocalFocusManager.current
    val escribiendo = WindowInsets.isImeVisible
    val f = c.frase
    var pestana by remember { mutableIntStateOf(0) }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val lado = (if (escribiendo) min(maxWidth, maxHeight - 120.dp) else minOf(maxWidth, 340.dp, maxHeight * .5f)).coerceAtLeast(96.dp)
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(lado).clip(FormaVista).background(col.suave.c)) { VistaPrevia(c); Textos(c) }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Campo(f.texto, { c.frase = c.frase.copy(texto = it.take(Frase.MAXIMO)) }, "Texto del sticker", Modifier.weight(1f), "Escribe aquí", lineas = 3) { foco.clearFocus() }
                if (f.texto.isNotBlank() || c.frases.size > 1) BotonIcono("Quitar este texto", Ic.CERRAR, alTocar = c::quitarFrase)
                if (c.cabeOtraFrase) BotonIcono("Agregar otro texto", Ic.MAS, alTocar = c::otraFrase)
            }
            when {
                escribiendo -> {}
                f.texto.isBlank() -> Ayuda("Lo que escribas va encima del sticker. Es opcional.")
                else -> {
                    Pestanas(listOf("Letra", "Color", "Borde", "Tamaño"), pestana) { pestana = it }
                    Paginas(pestana, Modifier.weight(1f).fillMaxWidth(), { it }) { pestana ->
                        Column(Modifier.weight(1f).aSangre().verticalScroll(rememberScrollState()).padding(horizontal = MARGEN_LATERAL).padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                            when (pestana) {
                                0 -> Letras(f.letra) { c.frase = c.frase.copy(letra = it) }
                                1 -> Colores(f.tinta) { c.frase = c.frase.copy(tinta = it) }
                                2 -> Bordes(c)
                                else -> Medidas(c)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Los textos sobre la vista previa. Uno se toca para elegirlo, se arrastra con un dedo y con dos se agranda y se gira. */
@Composable
private fun Textos(c: Creacion) {
    val context = LocalContext.current
    val foco = LocalFocusManager.current
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = "Mover el texto" }.pointerInput(c) {
            awaitEachGesture {
                val d = awaitFirstDown()
                foco.clearFocus()
                val k = LADO / (size.width - 2 * MARGEN.toPx())
                val px = (d.position.x - MARGEN.toPx()) * k; val py = (d.position.y - MARGEN.toPx()) * k
                val otra = c.frases.lastOrNull { it.texto.isNotBlank() && Letrero(context, it).toca(px, py) }
                if (otra != null && !Letrero(context, c.frase.takeIf { it.texto.isNotBlank() } ?: otra).let { c.frase.texto.isNotBlank() && it.toca(px, py) }) c.elegirFrase(otra)
                if (c.frase.texto.isBlank()) return@awaitEachGesture
                val l = Letrero(context, c.frase)
                // Lo que marcan los dedos va aparte de lo que se muestra: si no, los imanes no dejarían salir.
                var x = l.cx / LADO; var y = l.cy / LADO; var talla = c.frase.talla; var giro = c.frase.giro
                var van = Offset.Zero
                var movio = false
                while (true) {
                    val e = awaitPointerEvent()
                    if (e.changes.none { it.pressed }) break
                    val corre = e.calculatePan()
                    van += corre
                    if (!movio && (van.getDistance() > viewConfiguration.touchSlop || e.changes.count { it.pressed } > 1)) movio = true
                    if (!movio) continue
                    x = (x + corre.x * k / LADO).coerceIn(0f, 1f); y = (y + corre.y * k / LADO).coerceIn(0f, 1f)
                    talla = (talla * e.calculateZoom()).coerceIn(Frase.TALLA_MINIMA, Frase.TALLA_MAXIMA)
                    giro += e.calculateRotation()
                    c.frase = c.frase.copy(lugar = Lugar.LIBRE, x = iman(x, .5f, .02f), y = iman(y, .5f, .02f), talla = talla, giro = derecho(giro))
                    for (i in e.changes) if (i.positionChanged()) i.consume()
                }
            }
        },
    ) {
        val m = MARGEN.toPx()
        val e = (size.width - 2 * m) / LADO
        val letreros = c.frases.filter { it.texto.isNotBlank() }.map { it to Letrero(context, it) }
        translate(m, m) {
            clipRect(0f, 0f, LADO * e, LADO * e) { scale(e, e, Offset.Zero) { drawIntoCanvas { for ((_, l) in letreros) l.pintar(it.nativeCanvas) } } }
            letreros.find { it.first === c.frase }?.let { (f, l) ->
                val w = (l.ancho / 2 + l.margen + 6) * e; val h = (l.alto / 2 + l.margen + 6) * e
                val centro = Offset(l.cx * e, l.cy * e)
                val d = Offset(w, h)
                // Dos tonos, para que se vea sobre cualquier imagen.
                val guiones = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
                clipRect(-m, -m, LADO * e + m, LADO * e + m) { rotate(f.giro, centro) { drawRect(Color.White, centro - d, Size(2 * w, 2 * h), style = Stroke(2.dp.toPx())); drawRect(Color(TINTA), centro - d, Size(2 * w, 2 * h), style = guiones) } }
            }
        }
    }
}

private fun iman(v: Float, a: Float, cerca: Float) = if (abs(v - a) < cerca) a else v

/** Entre -180 y 180, y cerca de un ángulo recto se endereza. */
private fun derecho(g: Float): Float {
    val v = ((g + 180) % 360 + 360) % 360 - 180
    for (r in listOf(-180f, -90f, 0f, 90f, 180f)) if (abs(v - r) < 4) return r
    return v
}

@Composable
private fun <T> Cuadricula(cosas: List<T>, porFila: Int, cada: @Composable RowScope.(T) -> Unit) {
    for (fila in cosas.chunked(porFila)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (x in fila) cada(x)
        repeat(porFila - fila.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Letras(elegida: Letra, elegir: (Letra) -> Unit) {
    Cuadricula(Letra.entries, 3) { l ->
        Pastilla(
            l.nombre, { elegir(l) }, Modifier.weight(1f).semantics { selected = l == elegida }, l == elegida, Role.RadioButton,
            if (l == Letra.ANCHA || l == Letra.LETRERO) 13.sp else 19.sp, remember(l) { FontFamily(Font(l.fuente)) },
        )
    }
}

@Composable
private fun Muestras(lista: List<ColorConNombre>, porFila: Int, elegida: Tinta?, prefijo: String = "", elegir: (Tinta) -> Unit) {
    val c = LocalColores.current
    Cuadricula(lista, porFila) { x ->
        val si = x.tinta == elegida
        Box(
            Modifier.weight(1f).height(44.dp).clip(Forma).background(Brush.verticalGradient(listOf(Color(x.tinta.a), Color(x.tinta.b))))
                .border(1.dp, c.linea.c, Forma)
                .clickable(role = Role.RadioButton) { elegir(x.tinta) }.semantics { contentDescription = prefijo + x.nombre; selected = si },
            Alignment.Center,
        ) { if (si) Box(Modifier.size(26.dp).background(Color.White, CircleShape), Alignment.Center) { Icono(Ic.LISTO, TINTA, 18.dp, 3f) } }
    }
}

@Composable
private fun Colores(t: Tinta, elegir: (Tinta) -> Unit) {
    Muestras(COLORES_DE_TEXTO, 6, t, elegir = elegir)
    Texto("Mezclas", fuerte = true)
    Muestras(MEZCLAS, 4, t, elegir = elegir)
    Texto("A tu gusto", fuerte = true)
    AGusto(t.a, "") { elegir(Tinta(it)) }
}

/** Cualquier color, con dos perillas. */
@Composable
private fun AGusto(color: Int, de: String, elegir: (Int) -> Unit) {
    // El tono no se puede leer de un blanco o de un negro: por eso se recuerda aparte.
    var mio by remember { mutableStateOf(0) }
    val hsl = remember { FloatArray(3) }
    var tono by remember { mutableIntStateOf(0) }
    var luz by remember { mutableIntStateOf(50) }
    if (color != mio) { ColorUtils.colorToHSL(color, hsl); if (hsl[1] > .05f) tono = hsl[0].roundToInt(); luz = (hsl[2] * 100).roundToInt(); mio = color }
    fun poner() { mio = ColorUtils.HSLToColor(floatArrayOf(tono.toFloat(), .9f, luz / 100f)); elegir(mio) }
    Row(Modifier.fillMaxWidth().height(14.dp).clip(Forma).background(Brush.horizontalGradient(List(13) { Color(ColorDe.HSVToColor(floatArrayOf(it * 30f % 360, .9f, 1f))) }))) {}
    Deslizador("Tono$de", tono, 0..360, -1_000, "", listOf("Rojo", "Verde", "Azul", "Rojo")) { tono = it; if (luz !in 12..88) luz = 50; poner() }
    Deslizador("Claridad$de", luz, 0..100, 50, "$luz %", listOf("Oscuro", "Claro")) { luz = it; poner() }
}

@Composable
private fun Bordes(c: Creacion) {
    val f = c.frase
    Cuadricula(Borde.entries, 4) { b ->
        Pastilla(b.nombre, { c.frase = c.frase.copy(borde = b) }, Modifier.weight(1f).semantics { selected = b == f.borde }, b == f.borde, Role.RadioButton, 15.sp)
    }
    if (f.borde == Borde.SIN) return
    Deslizador("Grosor", (f.grosor * 100).roundToInt(), 20..250, 100, "${(f.grosor * 100).roundToInt()} %", listOf("Fino", "Grueso")) { c.frase = c.frase.copy(grosor = it / 100f) }
    Texto("Color del borde", fuerte = true)
    Pastilla("Color automático", { c.frase = c.frase.copy(colorBorde = null) }, Modifier.fillMaxWidth().semantics { selected = f.colorBorde == null }, f.colorBorde == null, Role.RadioButton)
    Muestras(COLORES_DE_TEXTO, 6, f.colorBorde?.let { Tinta(it) }, "Borde ") { c.frase = c.frase.copy(colorBorde = it.a) }
    AGusto(f.colorBorde ?: COLORES_DE_TEXTO[3].tinta.a, " del borde") { c.frase = c.frase.copy(colorBorde = it) }
}

@Composable
private fun Medidas(c: Creacion) {
    val f = c.frase
    Ayuda("Arrastra el texto con un dedo. Con dos lo agrandas y lo giras.")
    val t = (f.talla * 100).roundToInt()
    Deslizador("Tamaño", t, 30..300, 100, "$t %", listOf("Chico", "Grande")) { c.frase = c.frase.copy(talla = it / 100f) }
    Deslizador("Giro", f.giro.roundToInt(), -180..180, 0, "${f.giro.roundToInt()}°", listOf("Izquierda", "Derecha")) { c.frase = c.frase.copy(giro = it.toFloat()) }
    Opciones(listOf(Lugar.ARRIBA, Lugar.CENTRO, Lugar.ABAJO).map { it.nombre }, f.lugar.ordinal) { c.frase = c.frase.copy(lugar = Lugar.entries[it], giro = 0f) }
}
