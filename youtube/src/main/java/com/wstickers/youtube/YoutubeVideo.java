package com.wstickers.youtube;

import com.grack.nanojson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException;
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.services.youtube.ItagItem;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.services.youtube.YoutubeStreamHelper;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.AudioTrackType;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

/** Encuentra y baja un video de YouTube. Con YoutubeBusqueda, es lo único que la app conoce de este módulo. */
public final class YoutubeVideo {
    private static final int LADO = 720;
    /** Para los largos: baja en menos de la mitad del tiempo, y un sticker mide 512. */
    private static final int LADO_LARGO = 480;
    private static final long LARGO = 90;
    private static final long COMODO = 80L << 20;
    private static final long MAXIMO = 200L << 20;

    public final String titulo;
    private final List<Opcion> opciones;
    private final Renovar renovar;

    /** Cuántas veces se le piden direcciones nuevas a YouTube cuando niega las que dio. */
    private static final int RENOVACIONES = 4;

    /** Una forma de bajarlo. YouTube suele dar el sonido aparte: entonces [audio] no es null. */
    public static final class Opcion {
        public final String video;
        public final String audio;

        public Opcion(final String video, final String audio) { this.video = video; this.audio = audio; }
    }

    /** Devuelve false para cancelar la descarga. */
    public interface Avance { boolean seguir(float parte); }

    /** Pide direcciones nuevas para el mismo video. [vez] parte en 1. */
    public interface Renovar { List<Opcion> pedir(int vez) throws IOException; }

    /** Falla con un mensaje para mostrar tal cual. */
    public static final class Fallo extends IOException {
        Fallo(final String mensaje, final Throwable causa) { super(mensaje, causa); }
    }

    public YoutubeVideo(final String titulo, final List<Opcion> opciones, final Renovar renovar) {
        this.titulo = titulo;
        this.opciones = opciones;
        this.renovar = renovar;
    }

    public static YoutubeVideo buscar(final String enlace) throws IOException {
        iniciar();
        // Se turnan: a veces YouTube niega lo que le da a un cliente y no lo que le da al otro.
        final Renovar renovar = vez -> (vez % 2 == 1 ? delProductor(enlace) : normal(enlace)).opciones;
        YoutubeVideo v;
        try {
            v = normal(enlace);
        } catch (final Fallo e) {
            if (!(e.getCause() instanceof SignInConfirmNotBotException)) throw e;
            try { v = delProductor(enlace); } catch (final IOException otro) { throw e; }
        }
        return new YoutubeVideo(v.titulo, v.opciones, renovar);
    }

    /** Como lo busca NewPipe. */
    private static YoutubeVideo normal(final String enlace) throws Fallo {
        try {
            final StreamInfo info = StreamInfo.getInfo(enlace);
            if (info.getDuration() <= 0) throw new Fallo(EN_VIVO, null);
            return new YoutubeVideo(info.getName(), elegir(info.getVideoStreams(), info.getVideoOnlyStreams(), info.getAudioStreams(), info.getDuration()), null);
        } catch (final Exception e) {
            throw fallo(e);
        }
    }

    private static final String EN_VIVO = "Ese video está en vivo. Prueba cuando termine";

    /**
     * Como lo ve la app de YouTube para quienes publican videos. Da menos calidades, todas en H.264 y AAC, pero sus
     * direcciones son otras: sirve cuando YouTube niega las del cliente de siempre (NewPipe#13824, yt-dlp#18323).
     */
    public static YoutubeVideo delProductor(final String enlace) throws Fallo {
        try {
            final Matcher m = Pattern.compile("v=([\\w-]{11})").matcher(enlace);
            if (!m.find()) throw new Fallo("Ese enlace no es de un video de YouTube", null);
            final String cpn = cpn();
            final JsonObject o = YoutubeStreamHelper.getIosProducerPlayerResponse(new ContentCountry("CL"), new Localization("es", "CL"), m.group(1), cpn);
            final JsonObject detalles = o.getObject("videoDetails");
            final JsonObject datos = o.getObject("streamingData");
            if (!"OK".equals(o.getObject("playabilityStatus").getString("status"))) {
                final String motivo = o.getObject("playabilityStatus").getString("reason");
                throw new Fallo(motivo == null ? "Ese video no está disponible" : "YouTube dice: " + motivo, null);
            }
            final long segundos = Long.parseLong(detalles.getString("lengthSeconds", "0"));
            if (segundos <= 0) throw new Fallo(EN_VIVO, null);
            final List<VideoStream> juntos = new ArrayList<>();
            final List<VideoStream> solos = new ArrayList<>();
            final List<AudioStream> audios = new ArrayList<>();
            for (final Object f : datos.getArray("formats")) leer((JsonObject) f, cpn, juntos, null);
            for (final Object f : datos.getArray("adaptiveFormats")) leer((JsonObject) f, cpn, solos, audios);
            return new YoutubeVideo(detalles.getString("title", "").trim(), elegir(juntos, solos, audios, segundos), null);
        } catch (final Exception e) {
            throw fallo(e);
        }
    }

    /** Agrega un formato a la lista que le toca. [audios] es null en los que traen imagen y sonido juntos. */
    private static void leer(final JsonObject f, final String cpn, final List<VideoStream> videos, final List<AudioStream> audios) {
        final String url = f.getString("url");
        final ItagItem i;
        try { i = ItagItem.getItag(f.getInt("itag")); } catch (final ParsingException e) { return; } // uno que no se conoce
        if (url == null) return;
        final String tipo = f.getString("mimeType", "");
        final String direccion = url + "&cpn=" + cpn;
        i.setBitrate(f.getInt("bitrate"));
        i.setContentLength(Long.parseLong(f.getString("contentLength", "-1")));
        if (tipo.startsWith("audio/")) {
            if (audios == null) return;
            final String pista = f.getObject("audioTrack").getString("id");
            audios.add(new AudioStream.Builder().setId(String.valueOf(f.getInt("itag"))).setContent(direccion, true).setMediaFormat(i.getMediaFormat())
                    .setAverageBitrate(f.getInt("averageBitrate", f.getInt("bitrate")) / 1000)
                    // «es.4» es la pista original; los doblajes terminan en otro número.
                    .setAudioTrackType(pista == null ? null : pista.endsWith(".4") ? AudioTrackType.ORIGINAL : AudioTrackType.DUBBED).build());
            return;
        }
        i.setWidth(f.getInt("width"));
        i.setHeight(f.getInt("height"));
        final Matcher c = Pattern.compile("codecs=\"([^\",]+)").matcher(tipo);
        if (c.find()) i.setCodec(c.group(1));
        videos.add(new VideoStream.Builder().setId(String.valueOf(f.getInt("itag"))).setContent(direccion, true).setIsVideoOnly(audios != null)
                .setMediaFormat(i.getMediaFormat()).setResolution(f.getString("qualityLabel", "")).setItagItem(i).build());
    }

    private static String cpn() {
        final String letras = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        final Random azar = new Random();
        final StringBuilder b = new StringBuilder();
        for (int k = 0; k < 16; k++) b.append(letras.charAt(azar.nextInt(letras.length())));
        return b.toString();
    }

    /**
     * Baja el video y, si viene aparte, su sonido. Devuelve si hay algo en [audio]. Si YouTube niega una dirección, aunque sea
     * a medio bajar, prueba otra, y después pide nuevas. Lo que ya bajó se aprovecha cuando el archivo es el mismo.
     */
    public boolean bajar(final File video, final File audio, final Avance avance) throws IOException {
        final Parcial v = new Parcial(video);
        final Parcial a = new Parcial(audio);
        List<Opcion> lista = opciones;
        Fallo ultimo = null;
        for (int vez = 0; ; ) {
            for (final Opcion o : lista) {
                try {
                    final float corte = o.audio == null ? 1f : .9f;
                    bajar(o.video, v, p -> avance.seguir(p * corte));
                    if (o.audio != null) bajar(o.audio, a, p -> avance.seguir(corte + p * (1 - corte)));
                    return o.audio != null;
                } catch (final Fallo e) {
                    ultimo = e;
                } catch (final IOException e) {
                    throw fallo(e);
                }
            }
            lista = List.of();
            while (lista.isEmpty()) {
                if (++vez > RENOVACIONES) throw ultimo;
                if (!avance.seguir(0f)) throw new InterruptedIOException();
                try { lista = renovar.pedir(vez); } catch (final Fallo e) { /* se cuenta el motivo de la descarga, que es el de verdad */ }
            }
        }
    }

    /** Un archivo a medio bajar, y de cuál de los de YouTube es. */
    private static final class Parcial {
        final File archivo;
        String cual = "";
        long van;
        long total = -1;

        Parcial(final File archivo) { this.archivo = archivo; }

        /** Parte de cero, salvo que [direccion] lleve al mismo archivo: mismo formato, mismo peso y misma fecha. */
        void para(final String direccion) {
            final String nuevo = dato(direccion, "itag") + "|" + dato(direccion, "clen") + "|" + dato(direccion, "lmt");
            if (nuevo.equals(cual) && !nuevo.contains("?")) return;
            cual = nuevo;
            van = 0;
            total = -1;
        }

        private static String dato(final String direccion, final String nombre) {
            final Matcher m = Pattern.compile("[?&]" + nombre + "=([^&]+)").matcher(direccion);
            return m.find() ? m.group(1) : "?";
        }
    }

    /**
     * Hasta tres formas de bajarlo, de la mejor a la peor. Un sticker mide 512 por lado: más de 720 no se notaría, y en los largos basta con 480.
     * Se prefiere H.264, que todos los Android leen bien, y que no pese demasiado para bajarlo entero.
     */
    public static List<Opcion> elegir(final List<VideoStream> juntos, final List<VideoStream> solos, final List<AudioStream> audios, final long segundos) throws IOException {
        final AudioStream audio = audioDe(audios);
        final int tope = segundos > LARGO ? LADO_LARGO : LADO;
        final List<VideoStream> todos = new ArrayList<>();
        for (final VideoStream v : juntos) if (sirve(v)) todos.add(v);
        for (final VideoStream v : solos) if (sirve(v)) todos.add(v);
        if (todos.isEmpty()) throw new Fallo("Ese video no se puede bajar", null);
        todos.removeIf(v -> peso(v, segundos) > MAXIMO);
        if (todos.isEmpty()) throw new Fallo("Ese video es demasiado largo para bajarlo. Prueba con uno más corto", null);
        todos.sort(Comparator.<VideoStream>comparingInt(v -> peso(v, segundos) <= COMODO ? 0 : 1)
                // Sin su sonido, uno que viene separado vale menos.
                .thenComparingInt(v -> v.isVideoOnly() && audio == null ? 1 : 0)
                .thenComparingInt(v -> codec(v))
                .thenComparingInt(v -> lado(v) <= tope ? -lado(v) : lado(v))
                .thenComparingInt(v -> v.isVideoOnly() ? 1 : 0)
                .thenComparingLong(v -> peso(v, segundos)));
        final List<Opcion> salen = new ArrayList<>();
        salen.add(opcion(todos.get(0), audio));
        // Si YouTube niega la primera, puede que deje bajar la que trae todo junto.
        for (final VideoStream v : todos) if (!v.isVideoOnly() && v != todos.get(0)) { salen.add(opcion(v, audio)); break; }
        if (todos.size() > 1 && todos.get(1).isVideoOnly()) salen.add(opcion(todos.get(1), audio));
        return salen;
    }

    private static Opcion opcion(final VideoStream v, final AudioStream a) {
        return new Opcion(v.getContent(), v.isVideoOnly() && a != null ? a.getContent() : null);
    }

    private static boolean sirve(final VideoStream v) {
        return v.isUrl() && v.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP;
    }

    private static int codec(final VideoStream v) {
        final String c = v.getCodec() == null ? "" : v.getCodec();
        if (c.startsWith("avc") || (c.isEmpty() && v.getFormat() == MediaFormat.MPEG_4)) return 0;
        return c.startsWith("vp") ? 1 : 2;
    }

    /** El lado más corto, para que valga igual en los videos verticales. */
    private static int lado(final VideoStream v) {
        final int menor = Math.min(v.getWidth(), v.getHeight());
        if (menor > 0) return menor;
        final String n = v.getResolution() == null ? "" : v.getResolution().replaceAll("p.*", "");
        return n.matches("\\d{2,4}") ? Integer.parseInt(n) : 0;
    }

    private static long peso(final VideoStream v, final long segundos) {
        final long dicho = v.getItagItem() == null ? -1 : v.getItagItem().getContentLength();
        return dicho > 0 ? dicho : Math.max(0, v.getBitrate()) / 8L * segundos;
    }

    static void iniciar() {
        if (NewPipe.getDownloader() == null) NewPipe.init(new Red(), new Localization("es", "CL"));
    }

    static Fallo fallo(final Exception e) {
        if (e instanceof Fallo) return (Fallo) e;
        if (e instanceof SignInConfirmNotBotException || e instanceof ReCaptchaException) {
            return new Fallo("YouTube pide comprobar que no eres un robot. Prueba más tarde o con otra red", e);
        }
        if (e instanceof AgeRestrictedContentException) {
            return new Fallo("Ese video tiene restricción de edad y no se puede bajar", e);
        }
        if (e instanceof ContentNotAvailableException) {
            // El motivo de YouTube viene entre comillas: Got error UNPLAYABLE: "..."
            final String m = String.valueOf(e.getMessage());
            final int a = m.indexOf('"');
            final int b = m.lastIndexOf('"');
            return new Fallo(b > a + 1 ? "YouTube dice: " + m.substring(a + 1, b) : "Ese video no está disponible", e);
        }
        if (e instanceof IOException) return new Fallo("No hay conexión con YouTube", e);
        return new Fallo("YouTube cambió algo y la app necesita actualizarse", e);
    }

    /** El sonido original antes que los doblajes; después M4A, que todos los Android leen bien, y mejor calidad. */
    private static AudioStream audioDe(final List<AudioStream> todos) {
        return todos.stream()
                .filter(a -> a.isUrl() && a.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP)
                .max(Comparator.<AudioStream>comparingInt(a -> a.getAudioTrackType() == null || a.getAudioTrackType() == AudioTrackType.ORIGINAL ? 1 : 0)
                        .thenComparingInt(a -> a.getFormat() == MediaFormat.M4A ? 1 : 0)
                        .thenComparingInt(AudioStream::getAverageBitrate))
                .orElse(null);
    }

    /** YouTube espera que lo baje el mismo cliente que lo pidió. */
    private static String navegador(final String direccion) {
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(direccion)) return YoutubeParsingHelper.getVisionOsUserAgent(null);
        if (direccion.contains("c=IOS_PRODUCER")) return YoutubeParsingHelper.getIosProducerUserAgent();
        return Red.NAVEGADOR;
    }

    /** Baja por trozos: YouTube frena las descargas pedidas de una sola vez. Sigue desde donde quedó [f]. */
    private static void bajar(final String direccion, final Parcial f, final Avance avance) throws IOException {
        final int trozo = 4 * 1024 * 1024;
        final byte[] b = new byte[64 * 1024];
        f.para(direccion);
        try (OutputStream salida = new FileOutputStream(f.archivo, f.van > 0)) {
            while (f.total < 0 || f.van < f.total) {
                final HttpURLConnection c = (HttpURLConnection) new URL(direccion).openConnection();
                c.setConnectTimeout(15_000);
                c.setReadTimeout(20_000);
                c.setRequestProperty("User-Agent", navegador(direccion));
                c.setRequestProperty("Accept-Encoding", "identity");
                c.setRequestProperty("Range", "bytes=" + f.van + "-" + (f.van + trozo - 1));
                try {
                    final int codigo = c.getResponseCode();
                    if (codigo != 206 && !(codigo == 200 && f.van == 0)) {
                        throw new Fallo("YouTube no dejó bajar el video (error " + codigo + ")", null);
                    }
                    if (codigo == 200) {
                        f.total = c.getContentLengthLong();
                    } else {
                        final String rango = c.getHeaderField("Content-Range");
                        final String n = rango == null ? "" : rango.substring(rango.lastIndexOf('/') + 1);
                        f.total = n.matches("\\d+") ? Long.parseLong(n) : -1;
                    }
                    final long antes = f.van;
                    try (InputStream entrada = c.getInputStream()) {
                        for (int n = entrada.read(b); n >= 0; n = entrada.read(b)) {
                            salida.write(b, 0, n);
                            f.van += n;
                            if (!avance.seguir(f.total > 0 ? (float) f.van / f.total : 0f)) throw new InterruptedIOException();
                        }
                    }
                    if (codigo == 200) return;
                    if (f.van == antes) throw new Fallo("La descarga se cortó", null);
                    if (f.total < 0 && f.van - antes < trozo) return;
                } finally {
                    c.disconnect();
                }
            }
        }
    }

    private static final class Red extends Downloader {
        static final String NAVEGADOR = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0";

        @Override
        public Response execute(final Request r) throws IOException, ReCaptchaException {
            final HttpURLConnection c = (HttpURLConnection) new URL(r.url()).openConnection();
            c.setConnectTimeout(15_000);
            c.setReadTimeout(20_000);
            c.setRequestMethod(r.httpMethod());
            c.setRequestProperty("User-Agent", NAVEGADOR);
            for (final Map.Entry<String, List<String>> h : r.headers().entrySet()) {
                for (int i = 0; i < h.getValue().size(); i++) {
                    if (i == 0) c.setRequestProperty(h.getKey(), h.getValue().get(i));
                    else c.addRequestProperty(h.getKey(), h.getValue().get(i));
                }
            }
            try {
                final byte[] datos = r.dataToSend();
                if (datos != null) {
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(datos.length);
                    try (OutputStream o = c.getOutputStream()) { o.write(datos); }
                }
                final int codigo = c.getResponseCode();
                if (codigo == 429) throw new ReCaptchaException("Demasiadas consultas", r.url());
                String cuerpo = "";
                final InputStream e = codigo >= 400 ? c.getErrorStream() : c.getInputStream();
                if (e != null && !"HEAD".equals(r.httpMethod())) {
                    try (e) {
                        final ByteArrayOutputStream todo = new ByteArrayOutputStream();
                        final byte[] b = new byte[16 * 1024];
                        for (int n = e.read(b); n >= 0; n = e.read(b)) todo.write(b, 0, n);
                        cuerpo = new String(todo.toByteArray(), StandardCharsets.UTF_8);
                    }
                }
                return new Response(codigo, c.getResponseMessage(), c.getHeaderFields(), cuerpo, c.getURL().toString());
            } finally {
                c.disconnect();
            }
        }
    }
}
