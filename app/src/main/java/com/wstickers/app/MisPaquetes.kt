package com.wstickers.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Un sticker hecho en la app: sus archivos están en la memoria del teléfono y no en el APK. */
class Propio(private val dir: File, archivo: String, nombre: String, emojis: List<String>, sonido: String?) : Sticker(archivo, nombre, emojis, sonido, "") {
    override val ruta get() = File(dir, archivo).path
    override val rutaSonido get() = sonido?.let { File(dir, it).path }
    val mini get() = File(dir, "$archivo.png")
}

/** Los paquetes que arma la persona. Cada uno es una carpeta con sus archivos y un paquete.json. */
class MisPaquetes(private val context: Context) {
    private val raiz = File(context.filesDir, "paquetes")

    fun todos(): List<Paquete> = synchronized(MisPaquetes) {
        raiz.listFiles().orEmpty().filter { File(it, "paquete.json").exists() }.sortedByDescending { it.name }.mapNotNull {
            try { leer(it) } catch (_: JSONException) { null } catch (_: IOException) { null }
        }
    }

    fun buscar(id: String) = todos().find { it.id == id }

    /** Para WhatsApp: con menos de 3, se repite el primero hasta completar. Vacío no se ofrece. */
    fun paraWhatsApp(): List<Paquete> = todos().filter { it.stickers.isNotEmpty() }.map { it.completo() }

    fun crear(nombre: String, autor: String, animado: Boolean): String = synchronized(MisPaquetes) {
        var id = "mio-" + System.currentTimeMillis().toString(36)
        while (File(raiz, id).exists()) id += "x"
        guardar(id, nombre, autor, animado, 1, emptyList())
        id
    }

    /** Guarda un sticker terminado. Devuelve false, sin cambiar nada, si el paquete está lleno. */
    fun agregar(id: String, webp: ByteArray, sonido: File?, nombre: String, emojis: List<String>): Boolean = synchronized(MisPaquetes) {
        val p = buscar(id) ?: throw IOException("Ese paquete ya no existe")
        if (p.stickers.size >= MisStickers.MAXIMO) return false
        val dir = File(raiz, id)
        val base = "s-" + System.currentTimeMillis().toString(36)
        File(dir, "$base.webp").writeBytes(webp)
        miniatura(webp, File(dir, "$base.webp.png"))
        val s = sonido?.let { File(dir, "$base.${it.extension}").also { f -> it.copyTo(f, true) }.name }
        cambiar(p, p.stickers + Propio(dir, "$base.webp", nombre, emojis, s))
        true
    }

    fun renombrar(p: Paquete, nombre: String, autor: String) = guardar(p.id, nombre, autor, p.animado, p.vuelta + 1, p.stickers)
    fun emojis(p: Paquete, s: Sticker, nuevos: List<String>) =
        cambiar(p, p.stickers.map { if (it.archivo == s.archivo) Propio(File(raiz, p.id), it.archivo, it.nombre, nuevos, it.sonido) else it })

    /** Corre un sticker [lugares] puestos. El primero da el icono del paquete. */
    fun mover(p: Paquete, s: Sticker, lugares: Int) {
        val i = p.stickers.indexOfFirst { it.archivo == s.archivo }
        val j = i + lugares
        if (i >= 0 && j in p.stickers.indices) cambiar(p, p.stickers.toMutableList().apply { add(j, removeAt(i)) })
    }

    fun quitar(p: Paquete, s: Sticker) {
        cambiar(p, p.stickers.filter { it.archivo != s.archivo })
        for (f in listOfNotNull(s.ruta, s.rutaSonido, "${s.ruta}.png")) File(f).delete()
    }

    fun borrar(p: Paquete) { synchronized(MisPaquetes) { File(raiz, p.id).deleteRecursively() } }

    private fun cambiar(p: Paquete, lista: List<Sticker>) = guardar(p.id, p.nombre, p.autor, p.animado, p.vuelta + 1, lista)

    private fun guardar(id: String, nombre: String, autor: String, animado: Boolean, version: Int, lista: List<Sticker>) = synchronized(MisPaquetes) {
        val o = JSONObject().put("nombre", nombre).put("autor", autor).put("animado", animado).put("version", version).put("stickers", JSONArray().apply {
            for (s in lista) put(JSONObject().put("archivo", s.archivo).put("nombre", s.nombre).put("emojis", JSONArray(s.emojis)).put("sonido", s.sonido.orEmpty()))
        })
        val dir = File(raiz, id).apply { mkdirs() }
        // Aparte y renombrado: si el teléfono se apaga a medias, queda la lista anterior.
        val aparte = File(dir, "paquete.json.tmp").apply { writeText(o.toString()) }
        if (!aparte.renameTo(File(dir, "paquete.json"))) throw IOException("No se pudo guardar el paquete")
    }

    private fun leer(dir: File): Paquete {
        val o = JSONObject(File(dir, "paquete.json").readText())
        val lista = stickers(o).map { Propio(dir, it.archivo, it.nombre, it.emojis, it.sonido) }.filter { File(it.ruta).exists() }
        return Paquete(
            dir.name, o.getString("nombre"), lista.firstOrNull()?.mini?.path ?: "paquetes/relleno/icono.png", o.getBoolean("animado"),
            o.getInt("version").toString(), lista, o.optString("autor").ifEmpty { "Wstickers" }, true,
        )
    }

    /* ---------- en un archivo ---------- */

    fun exportar(p: Paquete, salida: OutputStream) = ZipOutputStream(salida).use { z ->
        fun poner(nombre: String, b: ByteArray) { z.putNextEntry(ZipEntry(nombre)); z.write(b); z.closeEntry() }
        poner("paquete.json", JSONObject(File(raiz, "${p.id}/paquete.json").readText()).put("formato", 1).toString().toByteArray())
        for (s in p.stickers) for (f in listOfNotNull(s.ruta, s.rutaSonido)) poner(File(f).name, File(f).readBytes())
    }

    /** Abre un paquete guardado. Viene de afuera: se revisa todo antes de guardar algo, porque un archivo malo hace que WhatsApp rechace el resto. */
    fun importar(entrada: InputStream): String {
        val malo = "Ese archivo no es un paquete de Wstickers"
        val archivos = HashMap<String, ByteArray>()
        try {
            ZipInputStream(entrada).use { z ->
                var total = 0
                while (true) {
                    val e = z.nextEntry ?: break
                    if (archivos.size > 70 || !Regex("[\\w.-]{1,80}").matches(e.name)) throw IOException(malo)
                    val s = ByteArrayOutputStream()
                    val b = ByteArray(16 * 1024)
                    while (true) { val n = z.read(b); if (n < 0) break; s.write(b, 0, n); total += n; if (total > 40 * 1024 * 1024) throw IOException(malo) }
                    archivos[e.name] = s.toByteArray()
                }
            }
            val o = JSONObject(archivos["paquete.json"]?.decodeToString() ?: throw IOException(malo))
            val animado = o.getBoolean("animado")
            val lista = stickers(o)
            if (lista.isEmpty() || lista.size > MisStickers.MAXIMO) throw IOException(malo)
            for (s in lista) {
                val w = archivos[s.archivo] ?: throw IOException(malo)
                val d = Webp.datos(w)
                if (d == null || !s.archivo.endsWith(".webp") || d.ancho != LADO || d.alto != LADO || (d.ms > 0) != animado || d.ms > MAXIMO_MS || w.size > (if (animado) MAXIMO_ANIMADO else MAXIMO_FIJO)) throw IOException("Uno de los stickers del archivo está dañado")
                s.sonido?.let { n ->
                    val x = archivos[n] ?: throw IOException(malo)
                    val sirve = x.size <= 256 * 1024 && (n.endsWith(".opus") && OggOpus.read(x)?.let { it.durationMs <= MAXIMO_MS } == true || n.endsWith(".m4a") && x.size > 12 && String(x, 4, 4, Charsets.US_ASCII) == "ftyp")
                    if (!sirve) throw IOException("Uno de los sonidos del archivo está dañado")
                }
            }
            val id = crear(o.getString("nombre").trim().take(LARGO_NOMBRE).ifEmpty { "Paquete" }, o.optString("autor").trim().take(LARGO_NOMBRE), animado)
            val dir = File(raiz, id)
            try {
                for (s in lista) {
                    File(dir, s.archivo).writeBytes(archivos[s.archivo]!!)
                    miniatura(archivos[s.archivo]!!, File(dir, "${s.archivo}.png"))
                    s.sonido?.let { File(dir, it).writeBytes(archivos[it]!!) }
                }
                cambiar(buscar(id)!!, lista)
            } catch (e: IOException) {
                dir.deleteRecursively()
                throw e
            }
            return id
        } catch (e: JSONException) {
            throw IOException(malo, e)
        } catch (e: java.util.zip.ZipException) {
            throw IOException(malo, e)
        }
    }

    private fun stickers(o: JSONObject): List<Sticker> {
        val l = o.getJSONArray("stickers")
        return List(l.length()) { i ->
            val s = l.getJSONObject(i)
            val e = s.getJSONArray("emojis")
            Sticker(s.getString("archivo"), s.getString("nombre").take(100), List(e.length(), e::getString).filter { it.length in 1..16 && ',' !in it }.take(3).ifEmpty { listOf("🙂") }, s.optString("sonido").ifEmpty { null }, "")
        }.distinctBy { it.archivo }
    }

    companion object {
        const val LARGO_NOMBRE = 40

        /** El icono de 96x96 que pide WhatsApp, y la imagen quieta de las listas. */
        private fun miniatura(webp: ByteArray, en: File) {
            val b = BitmapFactory.decodeByteArray(webp, 0, webp.size) ?: throw IOException("El teléfono no pudo leer el sticker")
            en.outputStream().use { Bitmap.createScaledBitmap(b, 96, 96, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
