package it.watchtracker.moderation;

import it.watchtracker.common.PublicationStatus;
import it.watchtracker.group.EpisodeComment;
import it.watchtracker.group.EpisodeCommentRepository;
import it.watchtracker.library.LibraryEntry;
import it.watchtracker.library.LibraryRepository;
import it.watchtracker.user.User;
import it.watchtracker.user.UserRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Trova l'oggetto di una segnalazione (recensione, commento a un episodio o profilo) con autore, testo e contesto,
 * e lo nasconde o lo ripristina (UC-35 passo 3, UC-36 passo 3, UC-38 passo 3).
 */
@Component
public class ContentResolver {

    /** Contenuto segnalato: available è falso se è già stato rimosso o nascosto (UC-35.1). */
    public record Target(TargetType type, Long id, User author, String text, String context, boolean available,
                         Long groupId) {}

    private final LibraryRepository library;
    private final EpisodeCommentRepository comments;
    private final UserRepository users;

    public ContentResolver(LibraryRepository library, EpisodeCommentRepository comments, UserRepository users) {
        this.library = library;
        this.comments = comments;
        this.users = users;
    }

    /** Vuoto se il contenuto non esiste più (cancellato dall'autore o eliminato con il gruppo). */
    public Optional<Target> find(TargetType type, Long id) {
        return switch (type) {
            case RECENSIONE -> library.findById(id)
                    .filter(e -> e.getReview() != null)
                    .map(e -> new Target(type, id, e.getUser(), e.getReview(),
                            "Recensione di " + e.getUser().displayName() + " su «" + e.getTitle() + "»"
                                    + (e.getRating() != null ? " (" + e.getRating() + "★)" : ""),
                            e.hasVisibleReview(), null));
            case COMMENTO_EPISODIO -> comments.findById(id)
                    .map(c -> new Target(type, id, c.getAuthor(), c.getText(), commentContext(c), c.isVisible(),
                            c.getTitle().getGroup().getId()));
            case PROFILO -> users.findById(id)
                    .map(u -> new Target(type, id, u, "Nickname: " + u.getNickname(), "Profilo di " + u.getNickname(),
                            !u.isPermanentlySuspended(), null));
        };
    }

    private static String commentContext(EpisodeComment c) {
        String where = c.getTitle().isSeries() ? " · S" + c.getSeason() + " E" + c.getEpisode() : "";
        return "Commento di " + c.getAuthor().displayName() + " nel gruppo «" + c.getTitle().getGroup().getName()
                + "» su «" + c.getTitle().getTitle() + "»" + where;
    }

    /** UC-36 passo 3: il contenuto non è più visibile agli altri utenti ma resta conservato per il ricorso. */
    public void remove(TargetType type, Long id) {
        switch (type) {
            case RECENSIONE -> library.findById(id).ifPresent(e -> e.setReviewStatus(PublicationStatus.RIMOSSA));
            case COMMENTO_EPISODIO -> comments.findById(id).ifPresent(c -> c.setStatus(PublicationStatus.RIMOSSA));
            case PROFILO -> { } // UC-36.2: il profilo non si rimuove
        }
    }

    /** UC-38 passo 3: ripristina il contenuto rimosso; false se non è più ripristinabile (UC-38.1). */
    public boolean restore(TargetType type, Long id) {
        return switch (type) {
            case RECENSIONE -> library.findById(id)
                    .filter(e -> e.getReview() != null && e.getReviewStatus() == PublicationStatus.RIMOSSA)
                    .map(e -> {
                        e.setReviewStatus(PublicationStatus.VISIBILE);
                        return true;
                    }).orElse(false);
            case COMMENTO_EPISODIO -> comments.findById(id)
                    .filter(c -> c.getStatus() == PublicationStatus.RIMOSSA)
                    .map(c -> {
                        c.setStatus(PublicationStatus.VISIBILE);
                        return true;
                    }).orElse(false);
            case PROFILO -> true;
        };
    }

    /** UC-42 passo 5: nasconde tutte le recensioni dell'utente. */
    public void hideReviews(User user) {
        for (LibraryEntry e : library.findByUserOrderByAddedAtDesc(user)) {
            if (e.hasVisibleReview()) {
                e.setReviewStatus(PublicationStatus.NASCOSTA);
            }
        }
    }
}
