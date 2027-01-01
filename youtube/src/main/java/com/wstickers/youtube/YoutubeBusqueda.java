package com.wstickers.youtube;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.search.SearchExtractor;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

/** Una búsqueda de videos en YouTube, que se va trayendo por páginas. */
public final class YoutubeBusqueda {
    public static final class Video {
        public final String enlace;
        public final String titulo;
        public final String canal;
        public final long segundos;

        public Video(final String enlace, final String titulo, final String canal, final long segundos) {
            this.enlace = enlace;
            this.titulo = titulo;
            this.canal = canal;
            this.segundos = segundos;
        }
    }

    private final String texto;
    private SearchExtractor extractor;
    private Page siguiente;

    public YoutubeBusqueda(final String texto) { this.texto = texto; }

    public boolean hayMas() { return extractor == null || Page.isValid(siguiente); }

    /** La página que sigue; vacía si no hay más. */
    public List<Video> mas() throws IOException {
        final List<Video> videos = new ArrayList<>();
        if (!hayMas()) return videos;
        YoutubeVideo.iniciar();
        try {
            final InfoItemsPage<InfoItem> pagina;
            if (extractor == null) {
                final SearchExtractor nuevo = ServiceList.YouTube.getSearchExtractor(
                        texto, List.of(YoutubeSearchQueryHandlerFactory.VIDEOS), "");
                nuevo.fetchPage();
                pagina = nuevo.getInitialPage();
                extractor = nuevo;
            } else {
                pagina = extractor.getPage(siguiente);
            }
            siguiente = pagina.getNextPage();
            for (final InfoItem i : pagina.getItems()) {
                // Sin duración es una transmisión en vivo: no hay un video que bajar.
                if (i instanceof StreamInfoItem && ((StreamInfoItem) i).getDuration() > 0) {
                    final StreamInfoItem v = (StreamInfoItem) i;
                    final String canal = v.getUploaderName();
                    videos.add(new Video(v.getUrl(), v.getName(), canal == null ? "" : canal, v.getDuration()));
                }
            }
            return videos;
        } catch (final SearchExtractor.NothingFoundException e) {
            siguiente = null;
            return videos;
        } catch (final Exception e) {
            throw YoutubeVideo.fallo(e);
        }
    }
}
