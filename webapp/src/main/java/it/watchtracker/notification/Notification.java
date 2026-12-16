package it.watchtracker.notification;

import it.watchtracker.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** Messaggio che il sistema mostra a un utente nell'applicazione (classe Notifica del RAD): inviti, votazioni, gruppi. */
@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 300)
    private String text;

    /** Gruppo a cui si riferisce, per aprirlo dalla notifica; null se non riguarda un gruppo. */
    @Column(name = "group_id")
    private Long groupId;

    /** Pagina da aprire dalla notifica, per esempio il ricorso «#/appeal/12» (UC-37); null se non serve. */
    @Column(length = 100)
    private String link;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "is_read", nullable = false)
    private boolean read;

    protected Notification() {}

    public Notification(User user, String text, Long groupId, String link) {
        this.user = user;
        this.text = text.length() > 300 ? text.substring(0, 297) + "..." : text;
        this.groupId = groupId;
        this.link = link;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getText() { return text; }
    public Long getGroupId() { return groupId; }
    public String getLink() { return link; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isRead() { return read; }

    public void markRead() {
        this.read = true;
    }
}
