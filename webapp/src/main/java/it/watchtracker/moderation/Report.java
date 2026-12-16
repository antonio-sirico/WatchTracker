package it.watchtracker.moderation;

import it.watchtracker.user.User;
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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/** RF 7.1–RF 7.3 / UC-34, UC-35: segnalazione di una recensione, di un commento o di un profilo (Segnalazione del RAD). */
@Entity
@Table(name = "reports", uniqueConstraints =
        @UniqueConstraint(name = "uk_report_reporter_target", columnNames = {"reporter_id", "target_type", "target_id"}))
public class Report {

    /** UC-34 passo 1: motivi della segnalazione. */
    public enum Reason {
        LINGUAGGIO_OFFENSIVO("Linguaggio offensivo"), SPAM("Spam"), SPOILER("Spoiler non segnalato"),
        INAPPROPRIATO("Contenuto inappropriato"), ALTRO("Altro");

        private final String label;

        Reason(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Status { IN_ATTESA, IN_ESAME, ARCHIVIATA }

    /** Esito dell'archiviazione. */
    public enum Outcome { NESSUNA_VIOLAZIONE, PROVVEDIMENTO, GIA_RIMOSSO, INOLTRATA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20)
    private TargetType targetType;

    /** Voce di libreria della recensione, commento oppure utente del profilo. */
    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Reason reason;

    @Column(length = 500)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.IN_ATTESA;

    /** UC-35.2: moderatore che sta esaminando la segnalazione e da quando. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "examined_by")
    private User examinedBy;

    @Column(name = "examined_at")
    private Instant examinedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Outcome outcome;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "archived_by")
    private User archivedBy;

    @Column(name = "archived_at")
    private Instant archivedAt;

    /** UC-36.2: segnalazione di un profilo inoltrata al gestore utenti (UC-41, UC-42). */
    @Column(name = "forwarded")
    private Boolean forwarded;

    protected Report() {}

    public Report(User reporter, TargetType targetType, Long targetId, User author, Reason reason, String description) {
        this.reporter = reporter;
        this.targetType = targetType;
        this.targetId = targetId;
        this.author = author;
        this.reason = reason;
        this.description = description;
    }

    public Long getId() { return id; }
    public User getReporter() { return reporter; }
    public TargetType getTargetType() { return targetType; }
    public Long getTargetId() { return targetId; }
    public User getAuthor() { return author; }
    public Reason getReason() { return reason; }
    public String getDescription() { return description; }
    public Instant getCreatedAt() { return createdAt; }
    public Status getStatus() { return status; }
    public User getExaminedBy() { return examinedBy; }
    public Instant getExaminedAt() { return examinedAt; }
    public Outcome getOutcome() { return outcome; }
    public User getArchivedBy() { return archivedBy; }
    public Instant getArchivedAt() { return archivedAt; }
    public boolean isForwarded() { return Boolean.TRUE.equals(forwarded); }

    public void examine(User moderator) {
        this.status = Status.IN_ESAME;
        this.examinedBy = moderator;
        this.examinedAt = Instant.now();
    }

    /** UC-39 passo 3: torna nell'elenco in attesa. */
    public void release() {
        this.status = Status.IN_ATTESA;
        this.examinedBy = null;
        this.examinedAt = null;
    }

    /** UC-35 passo 5, UC-36 passo 4, UC-35.1. */
    public void archive(Outcome outcome, User moderator) {
        this.status = Status.ARCHIVIATA;
        this.outcome = outcome;
        this.archivedBy = moderator;
        this.archivedAt = Instant.now();
    }

    public void forward() {
        this.forwarded = true;
    }
}
