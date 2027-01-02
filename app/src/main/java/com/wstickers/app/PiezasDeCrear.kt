package com.wstickers.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/* Piezas para llenar y ajustar cosas. */

/** Campo de texto. Con [borrar] muestra una equis para vaciarlo. */
@Composable
fun Campo(
    valor: String, cambiar: (String) -> Unit, nombre: String, modifier: Modifier = Modifier,
    ejemplo: String = "", accion: ImeAction = ImeAction.Done, lineas: Int = 1, borrar: String? = null, listo: () -> Unit,
) {
    val c = LocalColores.current
    BasicTextField(
        valor, cambiar, modifier.fillMaxWidth().semantics { contentDescription = nombre }, singleLine = lineas == 1, maxLines = lineas,
        textStyle = TextStyle(color = c.tinta.c, fontSize = 18.sp, fontFamily = Normal, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(c.tinta.c),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = accion),
        keyboardActions = KeyboardActions(onDone = { listo() }, onSearch = { listo() }),
    ) { dentro ->
        Row(Modifier.heightIn(min = 56.dp).background(c.fondo.c, Forma).border(2.dp, c.tinta.c, Forma).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(vertical = 10.dp), Alignment.CenterStart) {
                if (valor.isEmpty()) Texto(ejemplo, c.gris, 18.sp)
                dentro()
            }
            if (borrar != null && valor.isNotEmpty()) BotonIcono(borrar, Ic.CERRAR, lado = 21.dp) { cambiar("") }
        }
    }
}

/** Lo que mide cada nombre, para saber si caben todos en una fila. */
@Composable
private fun anchosDe(nombres: List<String>): List<Dp> {
    val medidor = rememberTextMeasurer()
    val densidad = LocalDensity.current
    return nombres.map { with(densidad) { medidor.measure(it, TextStyle(fontSize = 16.sp, fontFamily = Normal, fontWeight = FontWeight.SemiBold), maxLines = 1).size.width.toDp() } }
}

/** Fila de pastillas en que solo una queda elegida. Si no caben, se desliza. */
@Composable
fun Opciones(nombres: List<String>, elegida: Int, modifier: Modifier = Modifier, elegir: (Int) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val anchos = anchosDe(nombres).map { it + 16.dp }
    val caben = anchos.all { it <= (maxWidth - 8.dp * (nombres.size - 1)) / nombres.size }
    val desliz = rememberScrollState()
    Row((if (caben) Modifier else Modifier.horizontalScroll(desliz)).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        nombres.forEachIndexed { i, nombre ->
            val si = i == elegida
            Pastilla(nombre, { elegir(i) }, (if (caben) Modifier.weight(1f) else Modifier.width(anchos[i] + 12.dp)).semantics { selected = si }, si, Role.RadioButton)
        }
    }
}

/** Pestañas: la activa en negrita, con una raya de color. */
@Composable
fun Pestanas(nombres: List<String>, elegida: Int, elegir: (Int) -> Unit) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(22.dp)) {
            nombres.forEachIndexed { i, nombre ->
                val si = i == elegida
                val raya by animateFloatAsState(if (si) 1f else 0f, label = "raya")
                Box(
                    Modifier.height(46.dp).widthIn(min = 44.dp).tocable(rol = Role.Tab) { elegir(i) }.semantics { selected = si }
                        .drawBehind { if (raya > 0f) drawRect(c.acento.c, Offset(size.width * (1 - raya) / 2, size.height - 4.dp.toPx()), Size(size.width * raya, 4.dp.toPx())) },
                    Alignment.Center,
                ) { Texto(nombre, if (si) c.tinta else c.gris, fuerte = si) }
            }
        }
        Linea(Modifier.aSangre())
    }
}

/** Perilla deslizante. Cerca de [centro] se queda ahí, para volver fácil al valor normal. */
@Composable
fun Deslizador(nombre: String, valor: Int, rango: IntRange, centro: Int, muestra: String, marcas: List<String>, poner: (Int) -> Unit) {
    val c = LocalColores.current
    val cambiar by rememberUpdatedState(poner)
    val largo = rango.last - rango.first
    fun en(x: Float, ancho: Int, medio: Float): Int {
        val v = (rango.first + (x - medio) / (ancho - 2 * medio) * largo).roundToInt().coerceIn(rango)
        return if (abs(v - centro) <= largo / 60) centro else v
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Texto(nombre, peso = FontWeight.SemiBold)
            Texto(muestra, c.gris, 16.sp)
        }
        Canvas(
            Modifier.fillMaxWidth().height(44.dp)
                .semantics {
                    contentDescription = nombre
                    progressBarRangeInfo = ProgressBarRangeInfo(valor.toFloat(), rango.first.toFloat()..rango.last.toFloat())
                    setProgress { cambiar(it.roundToInt().coerceIn(rango)); true }
                }
                .pointerInput(rango) {
                    detectHorizontalDragGestures { cambio, _ -> cambio.consume(); cambiar(en(cambio.position.x, size.width, 14.dp.toPx())) }
                }
                .pointerInput(rango) { detectTapGestures { cambiar(en(it.x, size.width, 14.dp.toPx())) } },
        ) {
            val y = size.height / 2
            val r = 14.dp.toPx()
            val g = 6.dp.toPx()
            fun x(v: Int) = r + (v - rango.first) / largo.toFloat() * (size.width - 2 * r)
            drawRoundRect(c.linea.c, Offset(0f, y - g / 2), Size(size.width, g), CornerRadius(g / 2))
            // La parte llena parte del valor normal: se ve cuánto se cambió, y hacia qué lado.
            val de = x(centro.coerceIn(rango)); val a = x(valor)
            drawRect(c.tinta.c, Offset(minOf(de, a), y - g / 2), Size(abs(a - de), g))
            drawCircle(c.tinta.c, r, Offset(a, y))
            drawCircle(c.acento.c, r - 3.dp.toPx(), Offset(a, y))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for (n in marcas) Texto(n, c.gris, 14.sp) }
    }
}
