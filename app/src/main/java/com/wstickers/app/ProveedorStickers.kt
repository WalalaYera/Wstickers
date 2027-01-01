package com.wstickers.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

/**
 * La puerta por la que WhatsApp lee los paquetes. Las rutas y los nombres de las columnas los fija WhatsApp
 * (github.com/WhatsApp/stickers): no se pueden cambiar.
 *
 *     metadata · metadata/{paquete} · stickers/{paquete} · stickers_asset/{paquete}/{archivo}
 */
class ProveedorStickers : ContentProvider() {
    override fun onCreate() = true

    private fun paquetes() = Paquetes.ofrecidos(context!!, callingPackage)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, orden: String?): Cursor {
        val p = uri.pathSegments
        val c = when {
            p.firstOrNull() == "metadata" && p.size == 1 -> datos(paquetes())
            p.firstOrNull() == "metadata" && p.size == 2 -> datos(paquetes().filter { it.id == p[1] })
            p.firstOrNull() == "stickers" && p.size == 2 -> stickers(paquetes().find { it.id == p[1] })
            else -> throw IllegalArgumentException("Dirección desconocida: $uri")
        }
        Registro.anotar(context!!, "$callingPackage pregunta ${uri.path}: ${c.count} filas")
        c.setNotificationUri(context!!.contentResolver, uri)
        return c
    }

    private fun datos(lista: List<Paquete>) = MatrixCursor(
        arrayOf(
            "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
            "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email", "sticker_pack_publisher_website",
            "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website",
            "image_data_version", "whatsapp_will_not_cache_stickers", "animated_sticker_pack",
        ),
    ).apply {
        for (p in lista) addRow(arrayOf<Any?>(p.id, p.nombre, p.autor, p.icono, "", "", "", "", "", "", p.version, 0, if (p.animado) 1 else 0))
    }

    private fun stickers(p: Paquete?) = MatrixCursor(
        arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text", "sticker_sound_file_name"),
    ).apply {
        // WhatsApp Business rechaza el paquete entero si trae sonidos (WhatsApp/stickers#1185): se le ofrece mudo.
        val mudo = callingPackage == WhatsApp.BUSINESS
        for (s in p?.stickers.orEmpty()) addRow(arrayOf<Any?>(s.archivo, s.emojis.joinToString(","), s.nombre, if (mudo) null else s.sonido))
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val f = try {
            entregar(uri, mode)
        } catch (e: Exception) {
            Registro.anotar(context!!, "$callingPackage pide ${uri.path}: ERROR $e")
            throw e
        }
        Registro.anotar(context!!, "$callingPackage pide ${uri.path}: ${f?.let { "${it.length} bytes" } ?: "NO EXISTE"}")
        return f
    }

    private fun entregar(uri: Uri, mode: String): AssetFileDescriptor? {
        val p = uri.pathSegments
        if (mode != "r" || p.size != 3 || p[0] != "stickers_asset") return null
        val paquete = paquetes().find { it.id == p[1] } ?: return null
        return paquete.abrir(context!!, p[2])
    }

    override fun getType(uri: Uri): String? {
        val autoridad = uri.authority
        val p = uri.pathSegments
        return when (p.firstOrNull()) {
            "metadata" -> "vnd.android.cursor.${if (p.size == 1) "dir" else "item"}/vnd.$autoridad.metadata"
            "stickers" -> "vnd.android.cursor.dir/vnd.$autoridad.stickers"
            "stickers_asset" -> when (p.last().substringAfterLast('.')) {
                "webp" -> "image/webp"
                "png" -> "image/png"
                "opus" -> "audio/ogg"
                "m4a" -> "audio/mp4"
                else -> null
            }
            else -> null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = throw UnsupportedOperationException()
}
