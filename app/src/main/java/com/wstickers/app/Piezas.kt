package com.wstickers.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/* Piezas del diseño «Limpio»: fondo liso, letras grandes, sin relieve ni sombras. */

val LocalColores = staticCompositionLocalOf { coloresDe(Paleta.AMARILLO, oscuro = false) }

val Normal = FontFamily(Font(R.font.hanken_500, FontWeight.Medium), Font(R.font.hanken_600, FontWeight.SemiBold), Font(R.font.hanken_700, FontWeight.Bold))

val Forma = RoundedCornerShape(16.dp)
val FormaVista = RoundedCornerShape(28.dp)
val MARGEN_LATERAL = 20.dp

val Int.c get() = Color(this)

@Composable
fun Texto(
    texto: String,
    color: Int = LocalColores.current.tinta,
    size: TextUnit = 17.sp,
    modifier: Modifier = Modifier,
    fuerte: Boolean = false,
    fuente: FontFamily = Normal,
    lineas: Int = 1,
    align: TextAlign = TextAlign.Start,
    alto: Float = 1.25f,
    peso: FontWeight = if (fuerte) FontWeight.Bold else FontWeight.Medium,
    junto: Float = 0f,
) = BasicText(
    texto, modifier,
    TextStyle(color = color.c, fontSize = size, fontFamily = fuente, textAlign = align, lineHeight = size * alto, fontWeight = peso, letterSpacing = junto.em),
    maxLines = lineas, overflow = TextOverflow.Ellipsis,
)

/** Explicaciones y datos menos importantes. */
@Composable
fun Ayuda(texto: String, modifier: Modifier = Modifier, lineas: Int = 5) = Texto(texto, LocalColores.current.gris, 16.sp, modifier, lineas = lineas, alto = 1.35f)

@Composable
fun TituloGrande(texto: String, modifier: Modifier = Modifier) =
    Texto(texto, size = 40.sp, modifier = modifier.semantics { heading() }, fuerte = true, lineas = 4, alto = 1.02f, junto = -.035f)

@Composable
fun Titulo2(texto: String, modifier: Modifier = Modifier) =
    Texto(texto, size = 26.sp, modifier = modifier.semantics { heading() }, fuerte = true, lineas = 3, alto = 1.1f, junto = -.02f)

/** Se achica apenas mientras se toca. */
fun Modifier.tocable(activo: Boolean = true, rol: Role = Role.Button, alTocar: () -> Unit) = composed {
    val fuente = remember { MutableInteractionSource() }
    val tocado by fuente.collectIsPressedAsState()
    val e by animateFloatAsState(if (tocado) .96f else 1f, label = "tocado")
    graphicsLayer { scaleX = e; scaleY = e }.clickable(fuente, null, activo, role = rol, onClick = alTocar)
}

/** Llega hasta los bordes de la pantalla, pasando por encima del margen. */
fun Modifier.aSangre(margen: Dp = MARGEN_LATERAL) = layout { m, k ->
    val x = margen.roundToPx()
    val p = m.measure(k.copy(minWidth = k.maxWidth + 2 * x, maxWidth = k.maxWidth + 2 * x))
    layout(k.maxWidth, p.height) { p.place(-x, 0) }
}

@Composable
fun Linea(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(LocalColores.current.linea.c))

/** La acción principal. En tinta, o [amarillo] cuando se trata de crear. */
@Composable
fun Boton(texto: String, alTocar: () -> Unit, modifier: Modifier = Modifier, amarillo: Boolean = false, icono: Ic? = null, alto: Dp = 60.dp) {
    val c = LocalColores.current
    val letra = if (amarillo) c.sobreAcento else c.fondo
    Row(
        modifier.heightIn(min = alto).tocable(alTocar = alTocar).clip(Forma).background(if (amarillo) c.acento.c else c.tinta.c).padding(horizontal = 14.dp, vertical = 8.dp),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icono != null) Icono(icono, letra)
        Texto(texto, letra, 18.sp, fuerte = true, lineas = 2, align = TextAlign.Center, alto = 1.15f)
    }
}

/** Una acción secundaria. */
@Composable
fun BotonTexto(texto: String, modifier: Modifier = Modifier, icono: Ic? = null, activo: Boolean = true, alTocar: () -> Unit) {
    val c = LocalColores.current
    val letra = if (activo) c.tinta else c.gris.let { it and 0xFFFFFF or (0x90 shl 24) }
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).tocable(activo, alTocar = alTocar).clip(Forma).background(c.suave.c).padding(horizontal = 14.dp, vertical = 8.dp),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icono != null) Icono(icono, letra, 22.dp)
        Texto(texto, letra, lineas = 2, align = TextAlign.Center, alto = 1.15f, peso = FontWeight.SemiBold)
    }
}

/** Una opción entre varias, o un ajuste que se prende: la elegida lleva el borde en tinta. */
@Composable
fun Pastilla(
    texto: String, alTocar: () -> Unit, modifier: Modifier = Modifier, elegida: Boolean = false, rol: Role = Role.Button,
    size: TextUnit = 16.sp, fuente: FontFamily = Normal, nombre: String? = null,
) {
    val c = LocalColores.current
    val borde by animateColorAsState(if (elegida) c.tinta.c else c.linea.c, label = "borde")
    Box(
        modifier.height(46.dp).tocable(rol = rol, alTocar = alTocar).border(2.dp, borde, CircleShape)
            .then(if (nombre != null) Modifier.semantics { contentDescription = nombre } else Modifier).padding(horizontal = 7.dp),
        Alignment.Center,
    ) { Texto(texto, size = size, fuente = fuente, align = TextAlign.Center, peso = FontWeight.SemiBold) }
}

@Composable
fun BotonIcono(nombre: String, icono: Ic, modifier: Modifier = Modifier, lado: Dp = 26.dp, grosor: Float = 2.1f, alTocar: () -> Unit) =
    Box(modifier.size(44.dp).tocable(alTocar = alTocar).semantics { contentDescription = nombre }, Alignment.Center) { Icono(icono, lado = lado, grosor = grosor) }

/** Volver y, debajo, el título grande. [chica] lo deja al lado, para las pantallas que necesitan el espacio. */
@Composable
fun Cabecera(titulo: String, volver: () -> Unit, chica: Boolean = false, derecha: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BotonIcono("Volver", Ic.VOLVER, Modifier.offset(x = (-10).dp), alTocar = volver)
        if (chica) Texto(titulo, size = 20.sp, modifier = Modifier.weight(1f).semantics { heading() }, fuerte = true, junto = -.01f) else Spacer(Modifier.weight(1f))
        derecha()
    }
    if (!chica && titulo.isNotEmpty()) TituloGrande(titulo)
}

/** Un dato grande a la izquierda y su detalle a la derecha. */
@Composable
fun Dato(grande: String, detalle: String = "") = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Texto(grande, size = 34.sp, modifier = Modifier.alignByBaseline(), fuerte = true, alto = 1.05f, junto = -.03f)
    Texto(detalle, LocalColores.current.gris, 16.sp, Modifier.weight(1f).alignByBaseline(), lineas = 2, align = TextAlign.End)
}

/** Un aviso que se queda en la pantalla. */
@Composable
fun Nota(texto: String, boton: String = "", alTocar: () -> Unit = {}) {
    val c = LocalColores.current
    Column(Modifier.fillMaxWidth().background(c.suave.c, Forma).padding(16.dp, 14.dp), Arrangement.spacedBy(12.dp)) {
        Texto(texto, size = 16.sp, lineas = 6, alto = 1.35f)
        if (boton.isNotEmpty()) Pastilla(boton, alTocar, Modifier.fillMaxWidth(), elegida = true)
    }
}

/** Una parte de una pantalla larga, separada de la anterior por una línea. */
@Composable
fun Seccion(titulo: String, contenido: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    Linea(Modifier.aSangre())
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
        if (titulo.isNotEmpty()) Texto(titulo, size = 20.sp, fuerte = true, lineas = 2, junto = -.01f)
        contenido()
    }
}

@Composable
fun Interruptor(texto: String, si: Boolean, cambiar: (Boolean) -> Unit) {
    val c = LocalColores.current
    val corre by animateDpAsState(if (si) 22.dp else 0.dp, label = "corre")
    val pista by animateColorAsState(if (si) c.acento.c else c.linea.c, label = "pista")
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(si, role = Role.Switch, onValueChange = cambiar), verticalAlignment = Alignment.CenterVertically) {
        Texto(texto, modifier = Modifier.weight(1f).padding(end = 12.dp), lineas = 2)
        Box(
            Modifier.size(54.dp, 32.dp).clip(CircleShape).background(pista).padding(4.dp),
            Alignment.CenterStart,
        ) { Box(Modifier.offset(x = corre).size(24.dp).background(if (si) TINTA.c else c.gris.c, CircleShape)) }
    }
}

/** Sube desde abajo, encima de la pantalla, mientras [valor] no sea null. */
@Composable
fun <T : Any> Hoja(valor: T?, cerrar: () -> Unit, contenido: @Composable ColumnScope.(T) -> Unit) = Encima(valor) { v, p, seVa ->
    val c = LocalColores.current
    BackHandler { if (!seVa) cerrar() }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = p() }.background(Color.Black.copy(alpha = .5f)).clickable(remember { MutableInteractionSource() }, null, onClick = cerrar))
    Column(
        Modifier.align(Alignment.BottomCenter).statusBarsPadding().graphicsLayer { translationY = (1 - p()) * size.height }.fillMaxWidth().background(c.fondo.c, RoundedCornerShape(28.dp, 28.dp))
            .clickable(remember { MutableInteractionSource() }, null) {}
            .navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(MARGEN_LATERAL, 24.dp, MARGEN_LATERAL, 16.dp),
        Arrangement.spacedBy(12.dp),
    ) { contenido(v) }
}

/** Una pregunta o un formulario en el centro. Crece apenas al aparecer. */
@Composable
fun Dialogo(cerrar: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) = androidx.compose.ui.window.Dialog(cerrar) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(220)) }
    Column(
        Modifier.graphicsLayer { alpha = p.value; val e = .88f + .12f * p.value; scaleX = e; scaleY = e }.background(LocalColores.current.fondo.c, FormaVista).verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(12.dp), content = contenido,
    )
}
