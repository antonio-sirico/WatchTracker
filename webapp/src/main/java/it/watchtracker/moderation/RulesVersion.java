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

/** RF 7.9 / UC-09, UC-40: versione del testo delle regole della community; la più recente è pubblicata. */
@Entity
@Table(name = "community_rules", uniqueConstraints =
        @UniqueConstraint(name = "uk_rules_number", columnNames = "number"))
public class RulesVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private int number;

    @Column(nullable = false, length = 10000)
    private String text;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    protected RulesVersion() {}

    public RulesVersion(int number, String text, User author) {
        this.number = number;
        this.text = text;
        this.author = author;
    }

    public Long getId() { return id; }
    public int getNumber() { return number; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
    public User getAuthor() { return author; }
}
