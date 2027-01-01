package com.wstickers.app

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lo que pasa entre la app y WhatsApp, para saber por qué un sticker no llega. Se queda en el teléfono: solo sale si
 * la persona copia el informe. No anota chats, contactos ni nada de otras apps.
 */
object Registro {
    private const val LINEAS = 150

    private fun archivo(context: Context) = File(context.filesDir, "registro.txt")

    /** Nunca debe estorbar a lo que se está anotando. */
    @Synchronized fun anotar(context: Context, que: String) {
        try {
            val f = archivo(context)
            val antes = if (f.exists()) f.readLines().takeLast(LINEAS - 1) else emptyList()
            f.writeText((antes + "${SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date())} ${que.replace('\n', ' ').take(400)}").joinToString("\n"))
        } catch (_: Exception) {
        }
    }

    @Synchronized fun leer(context: Context): String = try { archivo(context).readText() } catch (_: java.io.IOException) { "(vacío)" }

    /** Todo lo que WhatsApp devolvió, con sus nombres: el error puede venir en un campo sin documentar. */
    fun describir(i: Intent?): String {
        if (i == null) return "sin datos"
        val e = i.extras ?: return "datos vacíos, acción ${i.action}"
        @Suppress("DEPRECATION")
        return try { e.keySet().joinToString { "$it=${e.get(it)}" }.ifEmpty { "datos vacíos" } } catch (x: RuntimeException) { "datos ilegibles: $x" }
    }

    fun informe(context: Context): String = buildString {
        appendLine("Informe de Wstickers ${BuildConfig.VERSION_NAME}")
        appendLine("Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        val w = WhatsApp.instalados(context)
        if (w.isEmpty()) appendLine("WhatsApp: no se encuentra")
        for (x in w) {
            appendLine("${x.nombre} ${x.version}, acepta sonido: ${if (x.leeSonidos) "sí" else "no"}")
            for (p in Paquetes.ofrecidos(context, x.paquete)) appendLine("  ${p.id} (${p.stickers.size}, versión ${p.version}): lo tiene = ${x.consultar(context, p)}")
        }
        appendLine("Mis stickers: ${MisStickers(context).elegidos().joinToString { it.archivo }.ifEmpty { "ninguno" }}")
        appendLine("--- Lo que pasó ---")
        append(leer(context))
    }
}
