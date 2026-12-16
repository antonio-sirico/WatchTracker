package it.watchtracker.group;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * RF 6.5–RF 6.7 / UC-29–UC-31: votazione del gruppo. Aperta, in attesa della scelta del proprietario dopo un
 * pareggio (entro 48 ore), chiusa con un vincitore oppure senza esito. Classe Votazione del RAD.
 */
@Entity
@Table(name = "group_polls")
public class GroupPoll {

    public enum Status { APERTA, PAREGGIO, CHIUSA, SENZA_ESITO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private WatchGroup group;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.APERTA;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt = Instant.now();

    @Column(name = "closed_at")
    private Instant closedAt;

    /** UC-31: termine entro cui il proprietario sceglie tra le proposte a pari merito. */
    @Column(name = "choice_deadline")
    private Instant choiceDeadline;

    /** Titolo scelto alla chiusura, se c'è un vincitore. */
    @Column(name = "winner_title", length = 255)
    private String winnerTitle;

    protected GroupPoll() {}

    public GroupPoll(WatchGroup group) {
        this.group = group;
    }

    public Long getId() { return id; }
    public WatchGroup getGroup() { return group; }
    public Status getStatus() { return status; }
    public Instant getOpenedAt() { return openedAt; }
    public Instant getClosedAt() { return closedAt; }
    public Instant getChoiceDeadline() { return choiceDeadline; }
    public String getWinnerTitle() { return winnerTitle; }

    public boolean isOpen() {
        return status == Status.APERTA;
    }

    public void tie(Instant deadline) {
        this.status = Status.PAREGGIO;
        this.closedAt = Instant.now();
        this.choiceDeadline = deadline;
    }

    public void close(String winnerTitle) {
        this.status = Status.CHIUSA;
        this.closedAt = closedAt == null ? Instant.now() : closedAt;
        this.winnerTitle = winnerTitle;
        this.choiceDeadline = null;
    }

    public void closeWithoutResult() {
        this.status = Status.SENZA_ESITO;
        this.closedAt = closedAt == null ? Instant.now() : closedAt;
        this.choiceDeadline = null;
    }
}
