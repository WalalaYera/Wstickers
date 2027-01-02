package com.wstickers.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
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

val LocalColores = staticCompositionLocalOf { coloresDe(Paleta.ORIGINAL, oscuro = false, negro = false) }

val Titular = FontFamily(Font(R.font.archivo_expanded, FontWeight.ExtraBold))
val Normal = FontFamily(Font(R.font.barlow_600, FontWeight.SemiBold), Font(R.font.barlow_700, FontWeight.Bold))
val Pantalla = FontFamily(Font(R.font.handjet, FontWeight.Medium))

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
    alto: Float = 1.05f,
) = BasicText(
    texto,
    modifier,
    TextStyle(
        color = color.c, fontSize = size, fontFamily = fuente, textAlign = align, lineHeight = size * alto,
        fontWeight = if (fuerte) FontWeight.Bold else FontWeight.SemiBold,
    ),
    maxLines = lineas,
    overflow = TextOverflow.Ellipsis,
)

@Composable
fun Titulo(texto: String, modifier: Modifier = Modifier) = BasicText(
    texto,
    modifier,
    TextStyle(
        color = LocalColores.current.tinta.c, fontSize = 30.sp, fontFamily = Titular,
        fontWeight = FontWeight.ExtraBold, letterSpacing = (-.04).em,
    ),
    maxLines = 1,
)

/** Resorte de las teclas: se hunden rápido y vuelven con un rebote corto. */
@Composable
fun hundido(abajo: Boolean) = animateFloatAsState(
    if (abajo) 1f else 0f,
    spring(dampingRatio = if (abajo) .7f else .42f, stiffness = if (abajo) 3000f else 700f),
    label = "tecla",
)

/** El relieve de una tecla: costado fijo abajo y cara que baja al hundirse. No recorta ni ocupa espacio extra. */
@Composable
fun Tecla(
    color: ColorTecla,
    brillo: Color,
    forma: Shape,
    alto: Dp,
    hundido: () -> Float,
    modifier: Modifier = Modifier,
    sombra: Boolean = false,
    contenido: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.drawWithCache {
            val p = Path().apply { addOutline(forma.createOutline(size, layoutDirection, this@drawWithCache)) }
            onDrawBehind {
                if (sombra) for (i in 1..4) {
                    val crece = i * 1.5f * density
                    translate(top = alto.toPx() + 3.dp.toPx()) {
                        scale((size.width + crece) / size.width, (size.height + crece) / size.height) {
                            drawPath(p, Color.Black.copy(alpha = .07f))
                        }
                    }
                }
                translate(top = alto.toPx()) { drawPath(p, color.costado.c) }
            }
        },
    ) {
        Box(
            Modifier.matchParentSize().graphicsLayer {
                translationY = hundido() * (alto - 1.dp).toPx()
            }.drawWithCache {
                val p = Path().apply { addOutline(forma.createOutline(size, layoutDirection, this@drawWithCache)) }
                onDrawBehind {
                    drawPath(p, brillo)
                    clipPath(p) { translate(top = 1.5.dp.toPx()) { drawPath(p, color.cara.c) } }
                }
            },
            content = contenido,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** Tecla gris de la carcasa (secciones, opciones, parar). Encendida, queda hundida y con el color dos. */
@Composable
fun BotonGris(
    alTocar: () -> Unit,
    forma: Shape,
    modifier: Modifier = Modifier,
    encendido: Boolean = false,
    alto: Dp = 4.dp,
    rol: Role = Role.Button,
    alMantener: (() -> Unit)? = null,
    contenido: @Composable BoxScope.() -> Unit,
) {
    val c = LocalColores.current
    val fuente = remember { MutableInteractionSource() }
    val tocado by fuente.collectIsPressedAsState()
    val h by hundido(tocado || encendido)
    Tecla(
        if (encendido) c.dos else ColorTecla(c.tecla, c.teclaCostado, c.tinta),
        if (encendido) c.dos.cara.c else c.brillo.c,
        forma, alto, { h },
        modifier.combinedClickable(fuente, null, role = rol, onLongClick = alMantener, onClick = alTocar),
    ) { Box(Modifier.fillMaxSize(), Alignment.Center, content = contenido) }
}

/** Tecla grande de color, para la acción principal. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BotonColor(
    texto: String, color: ColorTecla, alTocar: () -> Unit, modifier: Modifier = Modifier, icono: (@Composable (Int) -> Unit)? = null,
) {
    val fuente = remember { MutableInteractionSource() }
    val tocado by fuente.collectIsPressedAsState()
    val h by hundido(tocado)
    Tecla(
        color, aclarar(color.cara, .35f), RoundedCornerShape(10.dp), 6.dp, { h },
        modifier.height(58.dp).combinedClickable(fuente, null, role = Role.Button, onClick = alTocar),
    ) {
        Row(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            icono?.invoke(color.letra)
            if (texto.isNotEmpty()) Texto(texto, color.letra, 20.sp, fuerte = true)
        }
    }
}

/** Hueco hundido en la carcasa: pantalla, pozo de las teclas, interruptores. */
fun Modifier.hueco(fondo: Color, borde: Color, forma: Shape, sombra: Float = .35f) = drawWithCache {
    val p = Path().apply { addOutline(forma.createOutline(size, layoutDirection, this@drawWithCache)) }
    val alto = 9.dp.toPx()
    val degradado = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = sombra), .4f to Color.Black.copy(alpha = sombra * .35f), 1f to Color.Transparent,
        endY = alto,
    )
    val lado = 4.dp.toPx()
    val izq = Brush.horizontalGradient(0f to Color.Black.copy(alpha = sombra * .4f), 1f to Color.Transparent, endX = lado)
    val der = Brush.horizontalGradient(
        0f to Color.Transparent, 1f to Color.Black.copy(alpha = sombra * .4f), startX = size.width - lado, endX = size.width,
    )
    onDrawBehind {
        translate(top = 1.dp.toPx()) { drawPath(p, borde) }
        clipPath(p) {
            drawPath(p, fondo)
            drawRect(degradado, size = Size(size.width, alto))
            drawRect(izq)
            drawRect(der)
        }
    }
}

fun aclarar(color: Int, cuanto: Float) = lerp(color.c, Color.White, cuanto)
