package com.wstickers.youtube;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonBuilder;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;
import com.grack.nanojson.JsonWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamInfoItemExtractor;
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamInfoItemLockupExtractor;
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor;

/**
 * Una búsqueda en YouTube, que se va trayendo por páginas. La consulta es la misma que hace su página web; se lee aquí y
 * no con el buscador de NewPipeExtractor porque ese se salta los Shorts, que vienen en un grupo aparte.
 */
public final class YoutubeBusqueda {
    /** Qué se busca. El código es el filtro «Tipo» de la página de YouTube. */
    public enum Tipo {
        TODO("8AEB"), SHORTS("EgIQCQ%3D%3D"), VIDEOS("EgIQAfABAQ%3D%3D");

        final String filtro;

        Tipo(final String filtro) { this.filtro = filtro; }
    }

    public static final class Video {
        public final String enlace;
        public final String titulo;
        /** De quién es y cuántas veces se ha visto, hasta donde YouTube lo diga. */
        public final String detalle;
        /** 0 en los Shorts: YouTube no dice cuánto duran. */
        public final long segundos;

        public Video(final String enlace, final String titulo, final String detalle, final long segundos) {
            this.enlace = enlace;
            this.titulo = titulo;
            this.detalle = detalle;
            this.segundos = segundos;
        }

        public boolean esShort() { return segundos == 0; }
    }

    /** Una respuesta de YouTube ya leída. */
    public static final class Pagina {
        public final List<Video> videos = new ArrayList<>();
        /** Con qué se pide la que sigue, o null. */
        public String siguiente;
        /** Lo que YouTube buscó en vez de lo escrito, si corrigió algo. */
        public String corregido;
    }

    private final String texto;
    private final Tipo tipo;
    private boolean empezo;
    private String siguiente;
    private volatile String corregido;

    public YoutubeBusqueda(final String texto, final Tipo tipo) { this.texto = texto; this.tipo = tipo; }

    public boolean hayMas() { return !empezo || siguiente != null; }
    public String corregido() { return corregido; }

    /** La página que sigue; vacía solo si no hay más. */
    public List<Video> mas() throws IOException {
        // Una página puede venir sin nada que sirva, como puras transmisiones en vivo: se pasa a la otra.
        for (int i = 0; i < 4 && hayMas(); i++) {
            final Pagina p = pedir();
            if (!p.videos.isEmpty()) return p.videos;
        }
        siguiente = null;
        return new ArrayList<>();
    }

    private Pagina pedir() throws IOException {
        YoutubeVideo.iniciar();
        try {
            final Localization idioma = NewPipe.getPreferredLocalization();
            final JsonBuilder<JsonObject> cuerpo = YoutubeParsingHelper.prepareDesktopJsonBuilder(idioma, NewPipe.getPreferredContentCountry());
            if (empezo) cuerpo.value("continuation", siguiente);
            else cuerpo.value("query", texto).value("params", tipo.filtro);
            final Pagina p = leer(YoutubeParsingHelper.getJsonPostResponse(
                    "search", JsonWriter.string(cuerpo.done()).getBytes(StandardCharsets.UTF_8), idioma));
            if (!empezo) corregido = p.corregido;
            empezo = true;
            siguiente = p.siguiente;
            return p;
        } catch (final Exception e) {
            throw YoutubeVideo.fallo(e);
        }
    }

    public static Pagina leer(final String json) throws JsonParserException, ParsingException { return leer(JsonParser.object().from(json)); }

    private static Pagina leer(final JsonObject respuesta) throws ParsingException {
        if (!respuesta.has("contents") && !respuesta.has("onResponseReceivedCommands")) throw new ParsingException("Respuesta desconocida");
        final Pagina p = new Pagina();
        recorrer(respuesta, p);
        return p;
    }

    /** YouTube cambia seguido dónde mete cada cosa, pero no cómo se llama: se busca por nombre, en orden, en toda la respuesta. */
    private static void recorrer(final Object nodo, final Pagina p) {
        if (nodo instanceof JsonArray) {
            for (final Object x : (JsonArray) nodo) recorrer(x, p);
            return;
        }
        if (!(nodo instanceof JsonObject)) return;
        final JsonObject o = (JsonObject) nodo;
        for (final String clave : o.keySet()) {
            final Object v = o.get(clave);
            if (!(v instanceof JsonObject)) { recorrer(v, p); continue; }
            final JsonObject x = (JsonObject) v;
            switch (clave) {
                case "videoRenderer": poner(p, deVideo(new YoutubeStreamInfoItemExtractor(x, null), vistas(x), x.toString().contains("reelWatchEndpoint"))); break;
                case "lockupViewModel":
                    if ("LOCKUP_CONTENT_TYPE_VIDEO".equals(x.getString("contentType"))) poner(p, deVideo(new YoutubeStreamInfoItemLockupExtractor(x, null), "", false));
                    break;
                case "shortsLockupViewModel": poner(p, deShort(x)); break;
                case "reelItemRenderer": poner(p, armar(x.getString("videoId"), texto(x.getObject("headline")), texto(x.getObject("viewCountText")))); break;
                case "continuationItemRenderer": {
                    final String t = x.getObject("continuationEndpoint").getObject("continuationCommand").getString("token");
                    if (t != null && !t.isEmpty()) p.siguiente = t;
                    break;
                }
                case "showingResultsForRenderer": p.corregido = texto(x.getObject("correctedQuery")); break;
                // Publicidad y sugerencias: no son resultados.
                case "adSlotRenderer": case "secondaryContents": case "header": case "topbar": break;
                default: recorrer(x, p);
            }
        }
    }

    private static void poner(final Pagina p, final Video v) { if (v != null) p.videos.add(v); }

    private static Video deVideo(final StreamInfoItemExtractor v, final String vistas, final boolean corto) {
        try {
            final long s = v.getDuration();
            // Sin duración es una transmisión en vivo: no hay un video que bajar. Un Short puede venir sin ella.
            if (s <= 0 && !corto) return null;
            String canal = "";
            try { canal = v.getUploaderName(); } catch (final ParsingException e) { /* no es indispensable */ }
            final String detalle = canal == null || canal.isEmpty() ? vistas : vistas.isEmpty() ? canal : canal + " · " + vistas;
            return new Video(v.getUrl(), v.getName(), detalle, Math.max(0, s));
        } catch (final ParsingException | RuntimeException e) {
            return null; // uno que no se entiende no echa a perder el resto
        }
    }

    private static Video deShort(final JsonObject x) {
        final JsonObject datos = x.getObject("overlayMetadata");
        String id = x.getObject("onTap").getObject("innertubeCommand").getObject("reelWatchEndpoint").getString("videoId");
        if (id == null) id = x.getObject("inlinePlayerData").getObject("onVisible").getObject("innertubeCommand").getObject("watchEndpoint").getString("videoId");
        String vistas = datos.getObject("secondRow").getArray("metadataParts").getObject(0).getObject("text").getString("content");
        if (vistas == null) vistas = datos.getObject("secondaryText").getString("content", "");
        return armar(id, datos.getObject("primaryText").getString("content"), vistas);
    }

    private static Video armar(final String id, final String titulo, final String vistas) {
        if (id == null || !id.matches("[\\w-]{11}")) return null;
        return new Video("https://www.youtube.com/watch?v=" + id, titulo == null || titulo.isEmpty() ? "Short" : titulo, vistas == null ? "" : vistas, 0);
    }

    private static String vistas(final JsonObject x) {
        final String t = texto(x.getObject("shortViewCountText"));
        return t.isEmpty() ? texto(x.getObject("viewCountText")) : t;
    }

    private static String texto(final JsonObject o) {
        final String simple = o.getString("simpleText", o.getString("content"));
        if (simple != null) return simple;
        final StringBuilder s = new StringBuilder();
        for (final Object r : o.getArray("runs")) if (r instanceof JsonObject) s.append(((JsonObject) r).getString("text", ""));
        return s.toString();
    }
}
