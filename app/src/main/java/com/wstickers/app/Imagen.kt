package com.wstickers.app

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Un sticker, del APK o del teléfono. Se mueve si [vivo]; antes de Android 9 se ve quieto, pero en WhatsApp se mueve igual. */
@Composable
fun Imagen(ruta: String, vivo: Boolean, lado: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var dibujo by remember(ruta, lado) { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(ruta, lado) { dibujo = withContext(Dispatchers.IO) { leer(context, ruta, lado) } }
    DisposableEffect(dibujo, vivo) {
        val d = dibujo
        if (Build.VERSION.SDK_INT >= 28 && d is AnimatedImageDrawable) if (vivo) d.start() else d.stop()
        onDispose { if (Build.VERSION.SDK_INT >= 28 && d is AnimatedImageDrawable) d.stop() }
    }
    AndroidView(::ImageView, modifier) { if (it.drawable !== dibujo) it.setImageDrawable(dibujo) }
}

private fun leer(context: Context, ruta: String, lado: Int): Drawable? = try {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeDrawable(if (ruta.startsWith("/")) ImageDecoder.createSource(File(ruta)) else ImageDecoder.createSource(context.assets, ruta)) { d, _, _ -> d.setTargetSize(lado, lado) }
    } else {
        BitmapDrawable(context.resources, leerRuta(context, ruta).let { BitmapFactory.decodeByteArray(it, 0, it.size) })
    }
} catch (_: java.io.IOException) {
    null
}
