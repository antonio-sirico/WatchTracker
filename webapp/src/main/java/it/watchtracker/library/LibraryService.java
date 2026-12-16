package it.watchtracker.library;

import it.watchtracker.catalog.CatalogService;
import it.watchtracker.catalog.ContentDetail;
import it.watchtracker.catalog.ContentSource;
import it.watchtracker.common.ApiException;
import it.watchtracker.user.User;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LibraryService {

    /** UC-10 E1. */
    public static final String ALREADY_PRESENT = "Questo contenuto è già nella tua libreria";
    public static final String NOT_IN_LIBRARY = "Contenuto non presente in libreria";

    public static final String FILM_NOT_ABANDONABLE = "Un film non può essere abbandonato";
    /** UC-36: la recensione rimossa è conservata per il ricorso e non si modifica. */
    public static final String REVIEW_REMOVED = "Questo contenuto è stato rimosso dalla moderazione";

    public static final String NOT_IN_PROGRESS = "Puoi abbandonare solo una serie in corso, con almeno un episodio visto";

    /** Esito della registrazione di episodi o di un film: voce aggiornata, se è stata inserita ora (RF 3.17), modifiche. */
    public record MarkResult(LibraryEntryDto entry, boolean added, int changed) {}

    /** Esito del controllo dei nuovi episodi: serie interrogate e serie in cui è stato trovato un nuovo episodio. */
    public record CheckResult(int checked, int found) {}

    private final LibraryRepository repository;
    private final CatalogService catalog;
    private final TransactionTemplate transactions;

    public LibraryService(LibraryRepository repository, CatalogService catalog, PlatformTransactionManager txManager) {
        this.repository = repository;
        this.catalog = catalog;
        this.transactions = new TransactionTemplate(txManager);
    }

    /**
     * Controllo dei nuovi episodi (punto 8 dei miglioramenti), a ogni accesso e quando l'utente segna un episodio:
     * si interrogano le serie della libreria con nuovi episodi previsti, tranne quelle per cui oggi il controllo
     * ha già trovato il nuovo episodio. Le chiamate ai cataloghi avvengono fuori dalle transazioni; ogni serie si
     * salva per conto suo. Se un catalogo non risponde la serie resta da controllare.
     */
    public CheckResult checkNewEpisodes(User user) {
        LocalDate today = LocalDate.now();
        List<Long> due = transactions.execute(tx -> repository.findByUserOrderByAddedAtDesc(user).stream()
                .filter(e -> e.needsCheck(today))
                .map(LibraryEntry::getId)
                .toList());
        int checked = 0;
        int found = 0;
        for (Long id : due) {
            Optional<LibraryEntry> current = repository.findById(id);
            if (current.isEmpty()) {
                continue;
            }
            ContentDetail detail;
            try {
                detail = catalog.detail(current.get().getSource(), current.get().getExternalId());
            } catch (RuntimeException unavailable) {
                continue;
            }
            Boolean newEpisode = transactions.execute(tx -> repository.findById(id)
                    .map(entry -> {
                        boolean added = applyDetail(entry, detail);
                        entry.recordCheck(today, added);
                        repository.save(entry);
                        return added;
                    }).orElse(null));
            if (newEpisode != null) {
                checked++;
                if (newEpisode) {
                    found++;
                }
            }
        }
        return new CheckResult(checked, found);
    }

    /**
     * Aggiorna i dati di catalogo e lo stato; restituisce true se sono usciti nuovi episodi. Completato torna In
     * corso; lo stato di una serie Abbandonata non cambia.
     */
    private static boolean applyDetail(LibraryEntry entry, ContentDetail detail) {
        Integer before = entry.availableEpisodes();
        entry.applySnapshot(detail);
        Integer after = entry.availableEpisodes();
        if (after != null || !entry.isSeries()) {
            entry.recalculateStatus();
        }
        return entry.isSeries() && before != null && after != null && after > before;
    }

    /** RF 2.8: elenco dei contenuti in libreria con stato e avanzamento. */
    @Transactional(readOnly = true)
    public List<LibraryEntryDto> list(User user) {
        Map<Long, Integer> counts = watchedCounts(user);
        return repository.findByUserOrderByAddedAtDesc(user).stream()
                .map(e -> LibraryEntryDto.summary(e, counts.getOrDefault(e.getId(), 0)))
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<Long, Integer> watchedCounts(User user) {
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : repository.countWatchedByEntry(user)) {
            counts.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return counts;
    }

    /** La voce di libreria di un contenuto del catalogo, con gli episodi visti. */
    @Transactional(readOnly = true)
    public Optional<LibraryEntryDto> find(User user, ContentSource source, String externalId) {
        return repository.findByUserAndSourceAndExternalId(user, source, externalId).map(LibraryEntryDto::full);
    }

    /** RF 2.5 e RF 2.6 / UC-10: inserimento con stato iniziale "Da vedere" e dati letti dal catalogo. */
    @Transactional
    public LibraryEntryDto add(User user, ContentSource source, String externalId) {
        if (repository.existsByUserAndSourceAndExternalId(user, source, externalId)) {
            throw ApiException.conflict(ALREADY_PRESENT);
        }
        ContentDetail detail = catalog.detail(source, externalId);
        return LibraryEntryDto.full(repository.save(LibraryEntry.from(user, detail)));
    }

    /** UC-12: abbandono di una serie TV o di un anime, l'unico stato scelto dall'utente. */
    @Transactional
    public LibraryEntryDto abandon(User user, Long entryId) {
        LibraryEntry entry = find(user, entryId);
        if (!entry.isSeries()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, FILM_NOT_ABANDONABLE);
        }
        if (entry.getStatus() != WatchStatus.IN_CORSO || entry.watchedCount() == 0) {
            throw ApiException.conflict(NOT_IN_PROGRESS);
        }
        entry.setStatus(WatchStatus.ABBANDONATO);
        return LibraryEntryDto.full(repository.save(entry));
    }

    /** RF 3.1: film segnato come visto (Completato) o non visto (Da vedere); se assente viene inserito. */
    @Transactional
    public MarkResult markFilm(User user, MarkFilmRequest request) {
        Optional<LibraryEntry> existing =
                repository.findByUserAndSourceAndExternalId(user, request.source(), request.externalId());
        LibraryEntry entry = existing.orElseGet(
                () -> LibraryEntry.from(user, catalog.detail(request.source(), request.externalId())));
        if (entry.isSeries()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Per serie TV e anime si registrano gli episodi");
        }
        WatchStatus next = request.watched() ? WatchStatus.COMPLETATO : WatchStatus.DA_VEDERE;
        int changed = entry.getStatus() == next ? 0 : 1;
        if (changed > 0) {
            entry.setStatus(next);
        }
        return new MarkResult(LibraryEntryDto.full(repository.save(entry)), existing.isEmpty(), changed);
    }

    /** RF 2.11 / UC-12: rimozione, insieme ad avanzamento, rating e recensione. */
    @Transactional
    public void remove(User user, Long entryId) {
        repository.delete(find(user, entryId));
    }

    /**
     * RF 3.3, RF 3.4, RF 3.5, RF 3.17 / UC-13, UC-14, UC-15: registra la visione (o la annulla) di
     * uno o più episodi. Lo stato si ricalcola dagli episodi visti; una serie Abbandonata riprende
     * quando se ne registra uno.
     */
    @Transactional
    public MarkResult markEpisodes(User user, MarkEpisodesRequest request) {
        boolean added = false;
        Optional<LibraryEntry> existing =
                repository.findByUserAndSourceAndExternalId(user, request.source(), request.externalId());
        LibraryEntry entry;
        if (existing.isPresent()) {
            entry = existing.get();
        } else {
            entry = LibraryEntry.from(user, catalog.detail(request.source(), request.externalId()));
            added = true;
        }
        if (!entry.isSeries()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Un film non ha episodi da contrassegnare");
        }

        Instant now = Instant.now();
        int changed = 0;
        for (EpisodeRef ref : request.episodes()) {
            if (request.watched() ? entry.markWatched(ref, now) : entry.markUnwatched(ref)) {
                changed++;
            }
        }
        if (request.watched() && changed > 0) {
            entry.resume();
        }
        entry.recalculateStatus();
        entry = repository.save(entry);
        return new MarkResult(LibraryEntryDto.full(entry), added, changed);
    }

    /** RF 3.8 e RF 3.9 / UC-17: rating e recensione, solo per i contenuti completati. */
    @Transactional
    public LibraryEntryDto rate(User user, Long entryId, RatingRequest request) {
        LibraryEntry entry = find(user, entryId);
        if (entry.getStatus() != WatchStatus.COMPLETATO) {
            throw new ApiException(HttpStatus.CONFLICT, RatingRequest.NOT_COMPLETED);
        }
        user.ensureNotSuspended(); // UC-17 passo 3, UC-C1
        boolean removed = entry.getReview() != null && !entry.hasVisibleReview();
        if (removed && request.review() != null) {
            throw ApiException.conflict(REVIEW_REMOVED);
        }
        Instant now = Instant.now();
        entry.setRating(request.rating(), now);
        if (!removed && (request.review() != null || entry.getReview() == null)) {
            entry.setReview(request.review(), now);
        }
        return LibraryEntryDto.full(repository.save(entry));
    }

    /** UC-17 E4: rimozione del rating, eventualmente insieme alla recensione. */
    @Transactional
    public LibraryEntryDto removeRating(User user, Long entryId, boolean alsoReview) {
        LibraryEntry entry = find(user, entryId);
        entry.setRating(null, null);
        if (alsoReview && (entry.getReview() == null || entry.hasVisibleReview())) {
            entry.setReview(null, null);
        }
        return LibraryEntryDto.full(repository.save(entry));
    }

    /** RF 3.16 / UC-18: modifica o cancellazione della recensione. */
    @Transactional
    public LibraryEntryDto updateReview(User user, Long entryId, String review) {
        LibraryEntry entry = find(user, entryId);
        if (review != null && !review.isBlank() && (review.trim().length() < 10 || review.trim().length() > 2000)) {
            throw ApiException.badRequest("Dati non validi", "review", RatingRequest.REVIEW_MESSAGE);
        }
        if (review != null && !review.isBlank() && entry.getRating() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "Assegna prima un rating al contenuto");
        }
        if (review != null && !review.isBlank() && entry.getStatus() != WatchStatus.COMPLETATO) {
            throw new ApiException(HttpStatus.CONFLICT, RatingRequest.NOT_COMPLETED);
        }
        if (entry.getReview() != null && !entry.hasVisibleReview()) {
            throw ApiException.conflict(REVIEW_REMOVED);
        }
        if (review != null && !review.isBlank()) {
            user.ensureNotSuspended(); // UC-C1
        }
        entry.setReview(review, Instant.now());
        return LibraryEntryDto.full(repository.save(entry));
    }

    /** Quando la scheda viene riaperta si aggiornano i dati di catalogo e, con i nuovi episodi, lo stato. */
    @Transactional
    public Optional<LibraryEntryDto> refreshSnapshot(User user, ContentDetail detail) {
        return repository.findByUserAndSourceAndExternalId(user, detail.source(), detail.externalId())
                .map(entry -> {
                    if (applyDetail(entry, detail)) {
                        entry.recordCheck(LocalDate.now(), true);
                    }
                    return LibraryEntryDto.full(repository.save(entry));
                });
    }

    private LibraryEntry find(User user, Long entryId) {
        return repository.findByIdAndUser(entryId, user)
                .orElseThrow(() -> ApiException.notFound(NOT_IN_LIBRARY));
    }
}
