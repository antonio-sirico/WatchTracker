package it.watchtracker.library;

import com.fasterxml.jackson.annotation.JsonInclude;
import it.watchtracker.catalog.ContentSource;
import it.watchtracker.catalog.ContentType;
import it.watchtracker.catalog.Continuation;
import it.watchtracker.common.PublicationStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Un contenuto della libreria come viene restituito al client (RF 2.8). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LibraryEntryDto(
        Long id,
        ContentSource source,
        String externalId,
        ContentType type,
        String title,
        Integer year,
        String posterUrl,
        List<String> genres,
        Integer runtimeMinutes,
        Integer seasonCount,
        Integer episodeCount,
        WatchStatus status,
        /** Numero di episodi visti (per serie TV e anime). */
        int watchedEpisodes,
        ContinuationDto continuation,
        /** Nuovi episodi usciti e non ancora visti (punto 8): ordine della libreria. */
        boolean newEpisodes,
        Integer rating,
        String review,
        /** Stato della recensione: VISIBILE, RIMOSSA (UC-36) o NASCOSTA (UC-42). */
        PublicationStatus reviewStatus,
        Instant reviewUpdatedAt,
        Instant addedAt,
        Instant updatedAt,
        Instant completedAt,
        /** Elenco degli episodi visti; presente solo nelle risposte relative a un singolo contenuto. */
        List<EpisodeRef> watched) {

    public record ContinuationDto(Continuation.Status status, LocalDate nextDate, String label) {
        static ContinuationDto from(Continuation c) {
            return new ContinuationDto(c.status(), c.nextDate(), c.label());
        }
    }

    public static LibraryEntryDto summary(LibraryEntry e, int watchedEpisodes) {
        return build(e, watchedEpisodes, null, true);
    }

    /** Profilo pubblico (UC-08): una recensione rimossa o nascosta non è mostrata agli altri utenti. */
    public static LibraryEntryDto publicSummary(LibraryEntry e, int watchedEpisodes) {
        return build(e, watchedEpisodes, null, false);
    }

    public static LibraryEntryDto full(LibraryEntry e) {
        List<EpisodeRef> refs = e.getWatched().stream().map(EpisodeProgress::ref).sorted().toList();
        return build(e, refs.size(), refs, true);
    }

    private static LibraryEntryDto build(LibraryEntry e, int watchedEpisodes, List<EpisodeRef> refs, boolean owner) {
        boolean showReview = owner || e.hasVisibleReview();
        return new LibraryEntryDto(e.getId(), e.getSource(), e.getExternalId(), e.getType(), e.getTitle(),
                e.getYear(), e.getPosterUrl(), e.genreList(), e.getRuntimeMinutes(), e.getSeasonCount(),
                e.getEpisodeCount(), e.getStatus(), watchedEpisodes,
                e.continuation().map(ContinuationDto::from).orElse(null),
                e.hasNewEpisodes(watchedEpisodes),
                e.getRating(), showReview ? e.getReview() : null, e.getReviewStatus(),
                showReview ? e.getReviewUpdatedAt() : null,
                e.getAddedAt(), e.getUpdatedAt(), e.getCompletedAt(), refs);
    }
}
