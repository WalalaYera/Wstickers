package com.wstickers.app

import android.content.Context
import android.net.Uri
import com.wstickers.youtube.YoutubeVideo
import java.io.File
import java.io.IOException

/** El enlace de YouTube que venga dentro de un texto compartido, o null. */
fun enlaceYoutube(texto: String): String? = Regex(
    """(?:https?://)?(?:(?:www|m|music)\.)?(?:youtube\.com/(?:watch\?\S*?v=|shorts/|live/|embed/)|youtu\.be/)([\w-]{11})(?![\w-])""",
).find(texto)?.let { "https://www.youtube.com/watch?v=${it.groupValues[1]}" }

/** El primer enlace a un video que la app sepa traer, o null. */
fun enlaceDeVideo(texto: String): String? = enlaceYoutube(texto) ?: enlaceTiktok(texto) ?: enlaceInstagram(texto)

/** De dónde es un enlace que devolvió [enlaceDeVideo]. */
fun sitioDe(enlace: String) = when { enlaceYoutube(enlace) != null -> "YouTube"; enlaceTiktok(enlace) != null -> "TikTok"; else -> "Instagram" }

/** Un video ya bajado. [sonido] es null si viene dentro del video. */
class VideoTraido(val titulo: String, val video: File, val sonido: File?)

/** Baja el video de [enlace] en [carpeta]. Espera: no se puede llamar desde el hilo principal. [avance] devuelve false para cancelar. */
fun traerVideo(context: Context, enlace: String, carpeta: File, avance: (Float?) -> Boolean): VideoTraido {
    val video = File(carpeta, "traido.mp4")
    fun del(s: SitioDeVideos, buscar: () -> VideoHallado): VideoTraido {
        val v = buscar()
        avance(0f)
        s.bajar(v, video, avance)
        return VideoTraido(v.titulo, video, null)
    }
    if (enlaceTiktok(enlace) != null) return Tiktok().let { t -> del(t) { t.buscar(enlace) } }
    if (enlaceInstagram(enlace) != null) return Instagram(conNavegador = { p, v -> leerConNavegador(context, p, Instagram.guion(v)) }).let { i -> del(i) { i.buscar(enlace) } }
    val y = YoutubeVideo.buscar(enlaceYoutube(enlace) ?: throw IOException("Ese enlace no es de YouTube, TikTok ni Instagram"))
    avance(0f)
    val sonido = File(carpeta, "traido.m4a")
    return VideoTraido(y.titulo, video, if (y.bajar(video, sonido) { avance(it) }) sonido else null)
}

fun File.uri(): Uri = Uri.fromFile(this)
