# Módulo de YouTube

- `libs/extractor-v0.27.2.jar`: NewPipeExtractor v0.27.2 más `videos-para-ninos.patch` (propuesta 1597 de ese proyecto). Licencia GPL-3.0 o posterior: por eso Wstickers también se reparte bajo GPL-3.0, y quien reciba la app puede pedir su código.
  Fuente: https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.2
- `libs/nanojson.jar`: https://github.com/TeamNewPipe/nanojson, versión e9d656ddb49a412a5a0a5d5ef20ca7ef09549996.

Viene de Womitas, donde solo traía el audio. Si YouTube deja de funcionar, casi siempre basta con compilar la última
versión de NewPipeExtractor (`gradle :extractor:jar`), reemplazar el jar y revisar las versiones de `build.gradle.kts`.

La búsqueda no usa el extractor de NewPipe, porque se salta los Shorts: `YoutubeBusqueda.java` hace la misma consulta que
la página de YouTube y lee la respuesta. Si deja de mostrar resultados, hay que revisar ese archivo con una respuesta nueva;
las de las pruebas están en `app/src/test/resources/youtube/` y vienen de NewPipeExtractor (GPL-3.0).

Desde fines de 2026 YouTube niega a ratos (error 403) las direcciones del cliente VISIONOS, que es el que usa NewPipeExtractor
(TeamNewPipe/NewPipe#13824, yt-dlp/yt-dlp#18323). `YoutubeVideo.bajar` sigue entonces desde donde iba con direcciones nuevas,
turnando ese cliente con IOS_PRODUCER. Si vuelve a fallar siempre, lo que recomienda yt-dlp es el cliente `tv_samsung`, que
necesita ejecutar el JavaScript del reproductor.
