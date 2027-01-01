package com.wstickers.app

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray

/**
 * Abre [pagina] en el navegador del sistema, sin mostrarla, y repite [guion] hasta que devuelva un texto.
 * Null si no lo consigue a tiempo. Espera: no se puede llamar desde el hilo principal. [contenido] es para las pruebas.
 */
@SuppressLint("SetJavaScriptEnabled")
fun leerConNavegador(context: Context, pagina: String, guion: String, contenido: String? = null, segundos: Long = 25): String? {
    val principal = Handler(Looper.getMainLooper())
    val listo = CountDownLatch(1)
    var respuesta: String? = null
    var vista: WebView? = null
    val mirar = object : Runnable {
        override fun run() {
            val v = vista ?: return
            v.evaluateJavascript(guion) { r ->
                // Llega escrito como un valor de JavaScript.
                val texto = if (r == null || r == "null") null else JSONArray("[$r]").optString(0)
                if (texto == null) principal.postDelayed(this, 400) else { respuesta = texto; listo.countDown() }
            }
        }
    }
    principal.post {
        try {
            vista = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkImage = true
                settings.mediaPlaybackRequiresUserGesture = true
                settings.userAgentString = NAVEGADOR
                webViewClient = WebViewClient() // que los enlaces no salgan a otra app
                if (contenido == null) loadUrl(pagina) else loadDataWithBaseURL(pagina, contenido, "text/html", "utf-8", null)
            }
            principal.postDelayed(mirar, 800)
        } catch (_: RuntimeException) {
            listo.countDown() // hay teléfonos con el navegador del sistema desactivado
        }
    }
    try {
        listo.await(segundos, TimeUnit.SECONDS)
    } finally {
        principal.post { principal.removeCallbacks(mirar); vista?.destroy(); vista = null }
    }
    return respuesta
}
