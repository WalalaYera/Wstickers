package com.wstickers.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/* Piezas que vienen de Womitas, con pocos cambios. */

private val REDONDA = RoundedCornerShape(10.dp)

/** Campo de texto con aspecto de pantallita. */
@Composable
fun Campo(
    valor: String, cambiar: (String) -> Unit, nombre: String, modifier: Modifier = Modifier,
    ejemplo: String = "", accion: ImeAction = ImeAction.Done, lineas: Int = 1, listo: () -> Unit,
) {
    val c = LocalColores.current
    BasicTextField(
        valor, cambiar, modifier.fillMaxWidth().semantics { contentDescription = nombre }, singleLine = lineas == 1, maxLines = lineas,
        textStyle = TextStyle(color = c.lcdTinta.c, fontSize = 24.sp, fontFamily = Pantalla, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(c.lcdTinta.c),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences, imeAction = accion,
        ),
        keyboardActions = KeyboardActions(onDone = { listo() }, onSearch = { listo() }),
    ) { dentro ->
        Box(Modifier.hueco(c.lcd.c, c.borde.c, REDONDA, .45f).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.CenterStart) {
            if (valor.isEmpty()) Texto(ejemplo, c.lcdTinta, 22.sp, fuente = Pantalla)
            dentro()
        }
    }
}

private fun formaOpcion(i: Int, n: Int): Shape {
    val a = if (i == 0) 24.dp else 8.dp
    val b = if (i == n - 1) 24.dp else 8.dp
    return RoundedCornerShape(a, b, b, a)
}

/** Lo que mide una tecla para que su nombre quepa entero. */
@Composable
private fun anchoDe(nombre: String): Dp {
    val medidor = rememberTextMeasurer()
    val px = medidor.measure(nombre, TextStyle(fontSize = 17.sp, fontFamily = Normal, fontWeight = FontWeight.Bold), maxLines = 1).size.width
    return with(LocalDensity.current) { px.toDp() + 28.dp }.coerceAtLeast(64.dp)
}

/** Fila de teclas unidas en que solo una queda encendida. Si son muchas, se desliza. */
@Composable
fun Opciones(nombres: List<String>, elegida: Int, modifier: Modifier = Modifier, elegir: (Int) -> Unit) {
    val c = LocalColores.current
    val muchas = nombres.size > 4
    val desliz = rememberScrollState()
    Row((if (muchas) Modifier.horizontalScroll(desliz) else Modifier).then(modifier).fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
        nombres.forEachIndexed { i, nombre ->
            val si = i == elegida
            BotonGris(
                { elegir(i) }, formaOpcion(i, nombres.size),
                (if (muchas) Modifier.width(anchoDe(nombre)) else Modifier.weight(1f)).height(48.dp).semantics { selected = si }, si,
                rol = Role.RadioButton,
            ) { Texto(nombre, if (si) c.dos.letra else c.tinta, modifier = Modifier.padding(horizontal = 5.dp), fuerte = si, align = TextAlign.Center) }
        }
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
    Column(
        Modifier.fillMaxWidth().hueco(c.pozo.c, c.borde.c, RoundedCornerShape(18.dp)).padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Texto(nombre, size = 20.sp, fuerte = true)
            Texto(muestra, size = 20.sp, fuerte = true)
        }
        Canvas(
            Modifier.fillMaxWidth().height(66.dp)
                .semantics {
                    contentDescription = nombre
                    progressBarRangeInfo = ProgressBarRangeInfo(valor.toFloat(), rango.first.toFloat()..rango.last.toFloat())
                    setProgress { cambiar(it.roundToInt().coerceIn(rango)); true }
                }
                .pointerInput(rango) {
                    detectHorizontalDragGestures { cambio, _ -> cambio.consume(); cambiar(en(cambio.position.x, size.width, 19.dp.toPx())) }
                }
                .pointerInput(rango) { detectTapGestures { cambiar(en(it.x, size.width, 19.dp.toPx())) } },
        ) {
            val y = size.height / 2
            drawRoundRect(c.surco.c, Offset(0f, y - 6.dp.toPx()), Size(size.width, 12.dp.toPx()), CornerRadius(6.dp.toPx()))
            val w = 38.dp.toPx()
            val h = 52.dp.toPx()
            val x = (valor - rango.first) / largo.toFloat() * (size.width - w)
            val r = CornerRadius(7.dp.toPx())
            val arriba = y - h / 2 - 2.dp.toPx()
            drawRoundRect(Color.Black.copy(alpha = .2f), Offset(x, arriba + 8.dp.toPx()), Size(w, h), r)
            drawRoundRect(c.teclaCostado.c, Offset(x, arriba + 5.dp.toPx()), Size(w, h), r)
            drawRoundRect(c.tecla.c, Offset(x, arriba), Size(w, h), r)
            drawRect(c.uno.cara.c, Offset(x + w / 2 - 2.dp.toPx(), arriba), Size(4.dp.toPx(), h))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for (n in marcas) Texto(n, size = 15.sp) }
    }
}
