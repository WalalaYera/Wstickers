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
import com.wstickers.youtube.YoutubeBusqueda.Video
import androidx.activity.compose.BackHandler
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

private val REDONDA = RoundedCornerShape(10.dp)
private val FILA = RoundedCornerShape(14.dp)

/** Una búsqueda en curso. Sin [texto] todavía no se busca nada. */
class Buscador(val texto: String) {
    val busqueda = YoutubeBusqueda(texto)
    var videos by mutableStateOf(emptyList<Video>())
    var cargando by mutableStateOf(false)
    var fallo by mutableStateOf<String?>(null)
    val lista = LazyListState()
    var trabajo: Job? = null
}

/** Resultados de YouTube. Tocar uno trae el video y abre el recorte. */
@Composable
fun ColumnScope.PantallaBuscador(a: MainActivity, b: Buscador) {
    val c = LocalColores.current
    val foco = LocalFocusManager.current
    var texto by rememberSaveable { mutableStateOf(b.texto) }
    val ir = { foco.clearFocus(); a.buscar(texto) }
    BackHandler(onBack = a::cerrarBuscador)
    // Pide la página que sigue un poco antes de llegar al final. Si falló, espera a que toquen el mensaje.
    LaunchedEffect(b) {
        snapshotFlow {
            val ultimo = b.lista.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            !b.cargando && b.fallo == null && b.videos.isNotEmpty() && ultimo >= b.videos.size - 4
        }.collect { if (it) a.masVideos() }
    }
    Cabecera("YouTube", a::cerrarBuscador)
    Campo(texto, { texto = it }, "Buscar en YouTube", ejemplo = "Nombre o enlace", accion = ImeAction.Search, listo = ir)
    BotonColor("Buscar", c.uno, ir, Modifier.fillMaxWidth())
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), b.lista, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(b.videos, { it.enlace }) { Fila(it) { foco.clearFocus(); a.traer(it.enlace) } }
        val fallo = b.fallo
        when {
            fallo != null -> item { Mensaje("$fallo. Toca para reintentar", a::masVideos) }
            b.cargando -> item { Mensaje(if (b.videos.isEmpty()) "Buscando..." else "Buscando más...") }
            b.texto.isEmpty() -> item { Texto("Toca un video para elegir el momento que será tu sticker. Los cortos llegan más rápido.", lineas = 4, alto = 1.25f) }
            b.videos.isEmpty() && !b.busqueda.hayMas() -> item { Mensaje("No hay videos con ese nombre") }
        }
    }
}

@Composable
private fun Mensaje(texto: String, tocar: (() -> Unit)? = null) {
    val c = LocalColores.current
    Box(
        Modifier.fillMaxWidth().hueco(c.lcd.c, c.borde.c, REDONDA, .45f)
            .then(if (tocar == null) Modifier else Modifier.clickable(role = Role.Button, onClick = tocar)).padding(14.dp),
    ) { Texto(texto, c.lcdTinta, 22.sp, fuente = Pantalla, lineas = 3) }
}

@Composable
private fun Fila(v: Video, elegir: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(FILA).background(LocalColores.current.tarjeta.c).clickable(role = Role.Button, onClick = elegir).padding(8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(128.dp, 72.dp).clip(REDONDA).background(LocalColores.current.lcd.c), Alignment.BottomEnd) {
        val imagen by produceState(Miniaturas.lista(v), v) { if (value == null) value = Miniaturas.traer(v) }
        Canvas(Modifier.fillMaxSize()) {
            imagen?.let { drawImage(it, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
        }
        Texto(
            duracion(v.segundos), 0xFFFFFFFF.toInt(), 14.sp,
            Modifier.padding(4.dp).background(Color.Black.copy(alpha = .78f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
        Texto(v.titulo, lineas = 2)
        Texto(v.canal, size = 14.sp)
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
