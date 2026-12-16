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

/** RF 7.6, RF 7.7 / UC-37, UC-38: ricorso contro un provvedimento, uno solo per provvedimento (Ricorso del RAD). */
@Entity
@Table(name = "appeals", uniqueConstraints =
        @UniqueConstraint(name = "uk_appeal_sanction", columnNames = "sanction_id"))
public class Appeal {

    public enum Status { IN_ATTESA, ACCOLTO, RESPINTO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "sanction_id", nullable = false)
    private Sanction sanction;

    @Column(nullable = false, length = 1000)
    private String observations;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.IN_ATTESA;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected Appeal() {}

    public Appeal(Sanction sanction, String observations) {
        this.sanction = sanction;
        this.observations = observations;
    }

    public Long getId() { return id; }
    public Sanction getSanction() { return sanction; }
    public String getObservations() { return observations; }
    public Instant getCreatedAt() { return createdAt; }
    public Status getStatus() { return status; }
    public String getDecisionReason() { return decisionReason; }
    public User getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }

    /** UC-38 passo 4: registra esito, motivazione, gestore e data. */
    public void decide(boolean accepted, String reason, User manager) {
        this.status = accepted ? Status.ACCOLTO : Status.RESPINTO;
        this.decisionReason = reason;
        this.decidedBy = manager;
        this.decidedAt = Instant.now();
    }
}
