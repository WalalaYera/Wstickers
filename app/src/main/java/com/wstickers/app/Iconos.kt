package com.wstickers.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun circulo(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** Íconos de trazo, en un cuadro de 24 x 24. */
enum class Ic(val trazo: String, val relleno: Boolean = false) {
    AJUSTES(circulo(12f, 12f, 3.2f) + "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.2 2.2M16.2 16.2l2.2 2.2M18.4 5.6l-2.2 2.2M7.8 16.2l-2.2 2.2"),
    VOLVER("M14.5 5l-7 7l7 7"), MAS("M12 5v14M5 12h14"), CERRAR("M6 6l12 12M18 6L6 18"),
    TOCAR("M8 5v14l11 -7z", true), PAUSA("M8 6v12M16 6v12"),
    SONIDO("M4 9.5v5h4l5 4v-13l-5 4zM16.5 9a4 4 0 0 1 0 6M19 6.5a8 8 0 0 1 0 11"),
    VIDEO("M5.5 6h7.5a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-7.5a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5zM15.5 11l5.5 -3v8l-5.5 -3z"),
    FOTO("M6 4.5h12a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-12a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5z" + circulo(9f, 10f, 1.8f) + "M4 17.5l5 -4l3.5 2.5l3.5 -3.5l4.5 4"),
    BUSCAR(circulo(10.5f, 10.5f, 6.5f) + "M15.5 15.5l5 5"),
    CORTAR(circulo(6.5f, 6.5f, 2.8f) + circulo(6.5f, 17.5f, 2.8f) + "M8.8 8.2L20 17M8.8 15.8L20 7"),
    TEXTO("M5 7V5h14v2M12 5v14M9 19h6"),
    FONDO(circulo(12f, 8.5f, 3.5f) + "M5 20c0 -4 3 -6.5 7 -6.5s7 2.5 7 6.5M3 3l2 2M21 3l-2 2"),
    LISTO("M5 12.5l4.5 4.5l9.5 -9.5"), OPCIONES("M12 5.5v.01M12 12v.01M12 18.5v.01"),
    EMOJIS(circulo(12f, 12f, 8.5f) + "M8.5 14.5c1.8 2.2 5.2 2.2 7 0M9 9.5v.01M15 9.5v.01"),
}

@Composable
fun Icono(cual: Ic, color: Int = LocalColores.current.tinta, lado: Dp = 24.dp, grosor: Float = 2.1f) {
    val p = remember(cual) { PathParser().parsePathString(cual.trazo).toPath() }
    Canvas(Modifier.size(lado)) {
        scale(size.width / 24, size.height / 24, Offset.Zero) {
            if (cual.relleno) drawPath(p, color.c)
            drawPath(p, color.c, style = Stroke(grosor, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
