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

/**
 * RF 7.4, RF 7.5, RF 7.10, RF 7.11 / UC-36, UC-41, UC-42: provvedimento applicato a un utente, con l'eventuale
 * contenuto rimosso conservato per il ricorso (Provvedimento del RAD).
 */
@Entity
@Table(name = "sanctions")
public class Sanction {

    public enum Type {
        NESSUNO("Nessun provvedimento"), AVVISO("Avviso"), SOSPENSIONE("Sospensione temporanea"),
        SOSPENSIONE_PERMANENTE("Sospensione permanente"), CAMBIO_NICKNAME("Obbligo di cambio nickname");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Type type;

    @Column(name = "violated_rule", length = 200)
    private String rule;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Fine della sospensione temporanea. */
    @Column(name = "ends_at")
    private Instant endsAt;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "issued_by", nullable = false)
    private User issuedBy;

    /** UC-38: annullato dall'accoglimento del ricorso. */
    @Column(nullable = false)
    private boolean annulled;

    /** Contenuto rimosso (UC-36), null per i provvedimenti senza rimozione. */
    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", length = 20)
    private TargetType targetType;

    @Column(name = "target_id")
    private Long targetId;

    /** Testo del contenuto rimosso, conservato per il ricorso (UC-36 passo 3). */
    @Column(name = "content_text", length = 2000)
    private String contentText;

    /** Descrizione del contenuto nel suo contesto, per esempio «Recensione su «The Bear»». */
    @Column(name = "content_context", length = 300)
    private String contentContext;

    protected Sanction() {}

    public Sanction(User user, Type type, String rule, String reason, Instant endsAt, User issuedBy) {
        this.user = user;
        this.type = type;
        this.rule = rule;
        this.reason = reason;
        this.endsAt = endsAt;
        this.issuedBy = issuedBy;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public Type getType() { return type; }
    public String getRule() { return rule; }
    public String getReason() { return reason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getEndsAt() { return endsAt; }
    public User getIssuedBy() { return issuedBy; }
    public boolean isAnnulled() { return annulled; }
    public TargetType getTargetType() { return targetType; }
    public Long getTargetId() { return targetId; }
    public String getContentText() { return contentText; }
    public String getContentContext() { return contentContext; }

    public void setRemovedContent(TargetType type, Long id, String text, String context) {
        this.targetType = type;
        this.targetId = id;
        this.contentText = text;
        this.contentContext = context;
    }

    /** UC-38 passo 3: annulla il provvedimento, compresa la sospensione residua. */
    public void annul() {
        this.annulled = true;
    }
}
