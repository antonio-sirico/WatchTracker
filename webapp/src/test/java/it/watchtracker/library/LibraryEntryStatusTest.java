package it.watchtracker.library;

import static org.assertj.core.api.Assertions.assertThat;

import it.watchtracker.catalog.ContentDetail;
import it.watchtracker.catalog.ContentSource;
import it.watchtracker.catalog.ContentType;
import it.watchtracker.catalog.Continuation;
import it.watchtracker.user.User;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Stato di visione calcolato dagli episodi visti. */
class LibraryEntryStatusTest {

    private final User user = new User("anna", "anna@example.com", "hash");

    private static ContentDetail series(int aired, int future) {
        LocalDate today = LocalDate.now();
        List<ContentDetail.Episode> list = new ArrayList<>();
        for (int i = 1; i <= aired + future; i++) {
            list.add(new ContentDetail.Episode(i, null, i <= aired ? today : today.plusDays(i), null, null));
        }
        return new ContentDetail(ContentSource.TMDB_TV, "1", ContentType.SERIE_TV, "Serie", "Serie", 2026, null, "",
                List.of(), 50, 1, list.size(), List.of(new ContentDetail.Season(1, "S1", list.size(), list)),
                "Returning Series", Continuation.PROSSIMAMENTE);
    }

    /** RF 2.3 e RF 3.1: un film d'animazione giapponese di TMDB è un anime ma si segna come film. */
    @org.junit.jupiter.api.Test
    void tmdbAnimeMovieIsTrackedAsFilm() {
        LibraryEntry movie = new LibraryEntry(user, ContentSource.TMDB_MOVIE, "129", ContentType.ANIME,
                "La città incantata");
        assertThat(movie.isSeries()).isFalse();
        movie.setStatus(WatchStatus.COMPLETATO);
        movie.recalculateStatus();
        assertThat(movie.getStatus()).isEqualTo(WatchStatus.COMPLETATO);

        LibraryEntry malAnime = new LibraryEntry(user, ContentSource.MAL, "21", ContentType.ANIME, "One Piece");
        assertThat(malAnime.isSeries()).isTrue();
    }

    private static void mark(LibraryEntry e, int episode) {
        e.markWatched(new EpisodeRef(1, episode), Instant.now());
        e.resume();
        e.recalculateStatus();
    }

    private static void unmark(LibraryEntry e, int episode) {
        e.markUnwatched(new EpisodeRef(1, episode));
        e.recalculateStatus();
    }

    @Test
    void statusFollowsWatchedEpisodesAndNewReleases() {
        LibraryEntry e = LibraryEntry.from(user, series(2, 1));
        assertThat(e.getStatus()).isEqualTo(WatchStatus.DA_VEDERE);
        mark(e, 1);
        assertThat(e.getStatus()).isEqualTo(WatchStatus.IN_CORSO);
        mark(e, 2); // il terzo episodio non è ancora uscito
        assertThat(e.getStatus()).isEqualTo(WatchStatus.COMPLETATO);
        e.setRating(4, Instant.now());

        e.applySnapshot(series(3, 0)); // esce il terzo episodio
        e.recalculateStatus();
        assertThat(e.getStatus()).isEqualTo(WatchStatus.IN_CORSO);
        assertThat(e.getRating()).isEqualTo(4);

        unmark(e, 1);
        unmark(e, 2);
        assertThat(e.getStatus()).isEqualTo(WatchStatus.DA_VEDERE);
    }

    @Test
    void abandonedChangesOnlyWhenAnEpisodeIsMarked() {
        LibraryEntry e = LibraryEntry.from(user, series(3, 0));
        mark(e, 1);
        mark(e, 2);
        e.setStatus(WatchStatus.ABBANDONATO);
        e.applySnapshot(series(4, 0));
        e.recalculateStatus();
        assertThat(e.getStatus()).isEqualTo(WatchStatus.ABBANDONATO);
        unmark(e, 2);
        assertThat(e.getStatus()).isEqualTo(WatchStatus.ABBANDONATO);
        mark(e, 2);
        assertThat(e.getStatus()).isEqualTo(WatchStatus.IN_CORSO);
    }
}
