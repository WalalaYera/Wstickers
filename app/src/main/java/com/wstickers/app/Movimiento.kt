package com.wstickers.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

/* Cómo aparecen y se van las pantallas. Si el teléfono tiene las animaciones apagadas, Compose las salta solo. */

private const val MS_PANTALLA = 380
private const val MS_HOJA = 300

/** Parte rápido y frena suave. */
private val FRENA = CubicBezierEasing(.2f, 0f, 0f, 1f)

/** DESLIZA: desde la derecha. SUBE: desde abajo. EXPANDE: crece desde lo que se tocó. */
enum class Llegada { DESLIZA, SUBE, EXPANDE }

/** Una pantalla. Las de más [nivel] quedan encima: llegan al entrar y se retiran al volver. */
class Pantalla(val clave: String, val nivel: Int, val llegada: Llegada, val contenido: @Composable ColumnScope.() -> Unit)

/** Dónde está cada cosa que se puede expandir, según el nombre de la pantalla que abre. */
val LocalOrigenes = staticCompositionLocalOf { mutableMapOf<String, Rect>() }

/** Desde aquí se expande la pantalla [clave]. */
@Composable
fun Modifier.origenDe(clave: String): Modifier {
    val origenes = LocalOrigenes.current
    return onGloballyPositioned { origenes[clave] = Rect(it.positionInRoot(), it.size.toSize()) }
}

/** No deja pasar ningún toque: lo que ya se está yendo no se puede apretar dos veces. */
private fun Modifier.sordo() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) for (c in awaitPointerEvent(PointerEventPass.Initial).changes) c.consume() }
}

private val NADA_MAS = ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)

/** Cuánto se ve lo que está adentro: 0 afuera, 1 en su lugar. El contenido que se va queda vivo hasta que llega a 0. */
@Composable
private fun AnimatedContentScope.avance(ms: Int) = transition.animateFloat({ tween(ms, easing = FRENA) }, "avance") { if (it == EnterExitState.Visible) 1f else 0f }

private class Viaje(val arriba: String, val llegada: Llegada)

/** Muestra [actual] y, al cambiar, mueve la de arriba sobre la de abajo. [dentro] pone los márgenes. */
@Composable
fun Pantallas(actual: Pantalla, dentro: Modifier) {
    val origenes = LocalOrigenes.current
    val fondo = LocalColores.current.fondo.c
    // Lo que estaba a medio recorrer en la lista sigue ahí al volver.
    val guardado = rememberSaveableStateHolder()
    val antes = remember { arrayOfNulls<Pantalla>(1) }
    val viaje = remember(actual.clave) {
        val a = antes[0]
        val arriba = if (a != null && a.nivel > actual.nivel) a else actual
        antes[0] = actual
        Viaje(arriba.clave, arriba.llegada)
    }
    AnimatedContent(actual.clave, Modifier.fillMaxSize(), { ContentTransform(EnterTransition.None, ExitTransition.None, actual.nivel.toFloat(), null) }, label = "pantallas") { clave ->
        // La que se va conserva lo último que mostró, aunque ya no exista.
        val suya = remember { arrayOf(actual) }
        if (clave == actual.clave) suya[0] = actual
        val p by avance(MS_PANTALLA)
        val arriba = clave == viaje.arriba
        val mueve = if (!arriba) Modifier.graphicsLayer { if (viaje.llegada == Llegada.DESLIZA) translationX = -(1 - p) * size.width * .25f }
            .drawWithContent { drawContent(); if (p < 1f) drawRect(Color.Black, alpha = .22f * (1 - p)) }
        else when (viaje.llegada) {
            Llegada.DESLIZA -> Modifier.graphicsLayer { translationX = (1 - p) * size.width }
            Llegada.SUBE -> Modifier.graphicsLayer { translationY = (1 - p) * size.height }
            Llegada.EXPANDE -> Modifier.graphicsLayer {
                if (p < 1f) { clip = true; shape = Hueco(origenes[clave] ?: Rect(0f, size.height * .4f, size.width, size.height * .6f), p, 28.dp.toPx()) }
            }
        }
        Box(Modifier.fillMaxSize().then(mueve).background(fondo).then(if (clave != actual.clave) Modifier.sordo() else Modifier)) {
            val crece = if (arriba && viaje.llegada == Llegada.EXPANDE) Modifier.graphicsLayer {
                translationY = (origenes[clave]?.top ?: 0f) * (1 - p)
                alpha = (p / .45f).coerceAtMost(1f)
            } else Modifier
            val pinta = suya[0]
            Column(Modifier.fillMaxSize().then(crece).then(dentro), androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                if (pinta.nivel == 0) guardado.SaveableStateProvider(clave) { pinta.contenido(this) } else pinta.contenido(this)
            }
            if (clave != actual.clave) BackHandler {}
        }
    }
}

/** El hueco por el que se ve una pantalla que crece desde [desde] hasta ocuparlo todo. */
private class Hueco(private val desde: Rect, private val p: Float, private val radio: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(lerp(desde, Rect(0f, 0f, size.width, size.height), p), CornerRadius(radio * (1 - p))))
}

/** Páginas lado a lado, en el orden de [lugar]: al cambiar, una empuja a la otra. */
@Composable
fun <T> Paginas(actual: T, modifier: Modifier, lugar: (T) -> Int, contenido: @Composable ColumnScope.(T) -> Unit) {
    val antes = remember { intArrayOf(lugar(actual), 1) }
    val hacia = remember(actual) {
        val l = lugar(actual)
        if (l != antes[0]) antes[1] = if (l > antes[0]) 1 else -1
        antes[0] = l
        antes[1]
    }
    AnimatedContent(actual, modifier, { NADA_MAS }, label = "paginas") { esta ->
        val p by avance(MS_HOJA)
        val lado = if (esta == actual) hacia else -hacia
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = (1 - p) * lado * (size.width + 2 * MARGEN_LATERAL.toPx())
                alpha = p
            }.then(if (esta != actual) Modifier.sordo() else Modifier),
            androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
        ) { contenido(esta) }
    }
}

/**
 * Algo que se pone encima mientras [valor] no es null. Al quitarlo se retira mostrando lo último que tenía.
 * [contenido] recibe el valor, cuánto ha llegado (de 0 a 1) y si ya se está yendo.
 */
@Composable
fun <T : Any> Encima(valor: T?, contenido: @Composable BoxScope.(T, () -> Float, Boolean) -> Unit) {
    val estado = remember { MutableTransitionState(false) }
    estado.targetState = valor != null
    val ultimo = remember { arrayOfNulls<Any>(1) }
    if (valor != null) ultimo[0] = valor
    if (!estado.currentState && !estado.targetState) { ultimo[0] = null; return }
    val p = rememberTransition(estado, "encima").animateFloat({ tween(MS_HOJA, easing = FRENA) }, "llega") { if (it) 1f else 0f }
    @Suppress("UNCHECKED_CAST")
    Box(Modifier.fillMaxSize().then(if (valor == null) Modifier.sordo() else Modifier)) { contenido(ultimo[0] as T, { p.value }, valor == null) }
}
