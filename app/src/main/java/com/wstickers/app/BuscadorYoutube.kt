package com.wstickers.app

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wstickers.youtube.YoutubeBusqueda.Tipo
import com.wstickers.youtube.YoutubeBusqueda.Video
import androidx.compose.foundation.layout.width
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import com.wstickers.youtube.YoutubeBusqueda
import kotlinx.coroutines.Job
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MINIATURA = RoundedCornerShape(14.dp)

/** Una búsqueda en curso. Sin [texto] todavía no se busca nada. */
class Buscador(val texto: String, val tipo: Tipo = Tipo.TODO) {
    val busqueda = YoutubeBusqueda(texto, tipo)
    var videos by mutableStateOf(emptyList<Video>())
    var cargando by mutableStateOf(false)
    var fallo by mutableStateOf<String?>(null)
    var corregido by mutableStateOf<String?>(null)
    val lista = LazyListState()
    var trabajo: Job? = null
}

/** Resultados de YouTube. Tocar uno trae el video y abre el editor. También recibe enlaces. */
@Composable
fun ColumnScope.PantallaBuscador(a: MainActivity, b: Buscador) {
    val foco = LocalFocusManager.current
    var texto by rememberSaveable { mutableStateOf(b.texto) }
    val ir = { foco.clearFocus(); a.buscar(texto, b.tipo) }
    val campo = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (b.texto.isEmpty()) campo.requestFocus() }
    BackHandler(onBack = a::cerrarBuscador)
    // Pide la página que sigue un poco antes de llegar al final. Si falló, espera a que toquen el mensaje.
    LaunchedEffect(b) {
        snapshotFlow {
            val ultimo = b.lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            !b.cargando && b.fallo == null && b.videos.isNotEmpty() && ultimo >= b.videos.size - 4
        }.collect { if (it) a.masVideos() }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono("Volver", Ic.VOLVER, Modifier.offset(x = (-10).dp), 27.dp, alTocar = a::cerrarBuscador)
        Campo(texto, { texto = it }, "Qué buscar", Modifier.weight(1f).focusRequester(campo), "Busca o pega un enlace", ImeAction.Search, borrar = "Borrar búsqueda", listo = ir)
    }
    Pestanas(listOf("Todo", "Shorts", "Videos"), b.tipo.ordinal) { a.filtrarBusqueda(texto, Tipo.entries[it]) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), b.lista, contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // El botón de buscar del teclado no siempre se nota: esto hace lo mismo.
        val nuevo = texto.trim()
        if (nuevo.isNotEmpty() && nuevo != b.texto) item { Renglon(if ("://" in nuevo) "Abrir el enlace" else "Buscar «$nuevo»", ir) }
        if (b.corregido != null) item { Ayuda("Resultados de «${b.corregido}»") }
        items(b.videos, { it.enlace }) { Box(Modifier.animateItem()) { Fila(it) { foco.clearFocus(); a.traer(it.enlace) } } }
        val fallo = b.fallo
        when {
            fallo != null -> item { Nota("$fallo.", "Probar otra vez", a::masVideos) }
            b.cargando -> item { Ayuda(if (b.videos.isEmpty()) "Buscando..." else "Buscando más...") }
            b.texto.isEmpty() -> {
                item { Nota("Los resultados son de YouTube. Para TikTok o Instagram, pega el enlace arriba, o toca Compartir en esas apps y elige Wstickers.", "Pegar enlace copiado", a::pegarEnlace) }
                if (a.recientes.isNotEmpty()) item { Texto("Búsquedas recientes", size = 20.sp, fuerte = true, junto = -.01f) }
                items(a.recientes) { r -> Renglon(r) { texto = r; foco.clearFocus(); a.buscar(r, b.tipo) } }
            }
            b.videos.isEmpty() && !b.busqueda.hayMas() -> item { Nota(if (b.tipo == Tipo.TODO) "No encontré nada con eso. Prueba con otras palabras." else "Nada con eso. Prueba en «Todo».") }
        }
    }
}

@Composable
private fun Renglon(texto: String, alTocar: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 44.dp).tocable(alTocar = alTocar), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) { Icono(Ic.BUSCAR, LocalColores.current.gris, 22.dp); Texto(texto, lineas = 2) }

@Composable
private fun Fila(v: Video, elegir: () -> Unit) = Row(
    Modifier.fillMaxWidth().tocable(alTocar = elegir), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    val c = LocalColores.current
    Box(Modifier.size(132.dp, 84.dp).clip(MINIATURA).background(c.suave.c), Alignment.BottomEnd) {
        val imagen by produceState(Miniaturas.lista(v), v) { if (value == null) value = Miniaturas.traer(v) }
        Canvas(Modifier.fillMaxSize()) {
            imagen?.let {
                // Llena el cuadro; lo que sobra a los lados no se ve.
                val e = maxOf(size.width / it.width, size.height / it.height)
                val w = (it.width * e).roundToInt(); val h = (it.height * e).roundToInt()
                drawImage(it, dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w, h))
            }
        }
        Texto(
            if (v.esShort()) "Short" else duracion(v.segundos), BLANCO, 13.sp,
            Modifier.padding(6.dp).background(TINTA.c, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp), peso = FontWeight.SemiBold,
        )
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Texto(v.titulo, lineas = 2, alto = 1.2f, peso = FontWeight.SemiBold)
        if (v.detalle.isNotEmpty()) Texto(v.detalle, c.gris, 15.sp)
    }
}

/** 75 → 1:15; 3725 → 1:02:05. */
fun duracion(s: Long): String {
    val fin = "%02d".format(s % 60)
    return if (s < 3600) "${s / 60}:$fin" else "${s / 3600}:${"%02d".format(s / 60 % 60)}:$fin"
}

private object Miniaturas {
    private val guardadas = LruCache<String, ImageBitmap>(40)

    fun lista(v: Video): ImageBitmap? = guardadas[v.enlace]

    suspend fun traer(v: Video): ImageBitmap? = withContext(Dispatchers.IO) {
        val id = enlaceYoutube(v.enlace)?.substringAfter("v=") ?: return@withContext null
        try {
            val c = URL("https://i.ytimg.com/vi/$id/mqdefault.jpg").openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            try {
                c.inputStream.use(BitmapFactory::decodeStream)?.asImageBitmap()?.also { guardadas.put(v.enlace, it) }
            } finally {
                c.disconnect()
            }
        } catch (_: IOException) {
            null
        }
    }
}
