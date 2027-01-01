package com.wstickers.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** La primera versión de WhatsApp para Android que lee sonidos en los stickers. */
const val VERSION_CON_SONIDO = "2.26.48.10"

/** Uno de los WhatsApp del teléfono (el normal o el Business). */
class WhatsApp(val paquete: String, val version: String) {
    val nombre get() = if (paquete == BUSINESS) "WhatsApp Business" else "WhatsApp"
    val leeSonidos get() = paquete == NORMAL && compararVersiones(version, VERSION_CON_SONIDO) >= 0

    companion object {
        const val NORMAL = "com.whatsapp"
        const val BUSINESS = "com.whatsapp.w4b"

        fun instalados(context: Context): List<WhatsApp> = listOf(NORMAL, BUSINESS).mapNotNull { p ->
            try {
                val i = context.packageManager.getPackageInfo(p, 0)
                if (i.applicationInfo?.enabled == true) WhatsApp(p, i.versionName.orEmpty()) else null
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }

    // Un WhatsApp que no responde se trata como si no lo tuviera: a lo más, se vuelve a ofrecer.
    fun yaTiene(context: Context, p: Paquete) = consultar(context, p) == "1"

    /** Lo que contesta WhatsApp sobre un paquete: 1 si lo tiene, 0 si no, o por qué no se supo. */
    fun consultar(context: Context, p: Paquete): String = try {
        val uri = Uri.Builder().scheme("content").authority("$paquete.provider.sticker_whitelist_check").appendPath("is_whitelisted")
            .appendQueryParameter("authority", autoridad(context)).appendQueryParameter("identifier", p.id).build()
        context.contentResolver.query(uri, null, null, null, null).use {
            if (it == null) "sin respuesta" else if (!it.moveToFirst()) "respuesta vacía" else it.getString(it.getColumnIndexOrThrow("result")).orEmpty()
        }
    } catch (e: Exception) {
        "error $e"
    }

    /** Abre la confirmación de WhatsApp para agregar el paquete. */
    fun pedirAgregar(context: Context, p: Paquete): Intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
        .setPackage(paquete)
        .putExtra("sticker_pack_id", p.id)
        .putExtra("sticker_pack_authority", autoridad(context))
        .putExtra("sticker_pack_name", p.nombre)
}

private fun autoridad(context: Context) = "${context.packageName}.stickers"

/** Compara por partes: 2.26.48.10 es posterior a 2.26.5.99. */
fun compararVersiones(a: String, b: String): Int {
    fun partes(v: String) = v.split('.').map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val x = partes(a)
    val y = partes(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
        if (d != 0) return d
    }
    return 0
}
