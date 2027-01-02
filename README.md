# Wstickers

App de Android que crea stickers de WhatsApp, con o sin sonido, desde videos y fotos del teléfono o desde enlaces de YouTube, TikTok e Instagram. Recorta, encuadra, quita el fondo, pone texto, cambia el audio y guarda los paquetes en un archivo. Trae dos paquetes de un pato y sus amigos.

**Bajar la app:** el instalador está en la rama [descargas](../../tree/descargas).

Wstickers no pertenece a WhatsApp, YouTube, TikTok ni Instagram.

## Licencia

GPL-3.0 o posterior (ver `LICENSE`), porque usa [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor). Las demás piezas y sus licencias están en `app/src/main/assets/licencias/`.

## Compilar

Con el SDK de Android (plataforma 35) y Gradle 8.14:

    gradle testDebugUnitTest assembleRelease

La llave de firma no está en el código: su ruta va en `WSTICKERS_LLAVE` y su clave en `WSTICKERS_CLAVE`. Todas las versiones deben llevar la misma llave, o Android no las instala encima de la anterior.

## Partes

- `ProveedorStickers.kt`: la puerta por la que WhatsApp lee los paquetes.
- `Paquetes.kt`: los paquetes incluidos. Al cambiar uno hay que subir su versión.
- `MisStickers.kt`: el paquete de los elegidos; uno solo va tal cual, y se completa con vacíos si WhatsApp lo rechaza.
- `Movimiento.kt`: cómo entran y salen las pantallas, las páginas y las hojas.
- `WhatsApp.kt`: qué WhatsApp hay, si lee sonidos y cómo pedirle que agregue un paquete.
- `Creacion.kt`, `Componer.kt`, `Cuadros.kt`, `Fondo.kt`, `Sonoro.kt`, `Webp.kt`: del video o la foto al sticker.
- `MisPaquetes.kt`: los paquetes de la persona y su archivo `.wstickers`.
- `Enlaces.kt`, `Tiktok.kt`, `Instagram.kt`, `youtube/`: traer videos.
- `Actualizador.kt`: busca la última versión en la rama `descargas`.
- `herramientas/`: dibuja y arma el paquete con sonido. Los sonidos son los de Womitas.
- `Paleta.kt`, `Piezas.kt`, `PiezasDeCrear.kt`, `Iconos.kt`: el diseño «Limpio». La letra es Hanken Grotesk (OFL).
- Las demás letras para el texto de los stickers vienen de Google Fonts; sus licencias están en `app/src/main/assets/licencias/`.
