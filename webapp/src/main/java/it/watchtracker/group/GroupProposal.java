package it.watchtracker.group;

import it.watchtracker.catalog.ContentSource;
import it.watchtracker.catalog.ContentType;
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

/** RF 6.4 / UC-28: contenuto del catalogo proposto da un membro per la votazione. Classe Proposta del RAD. */
@Entity
@Table(name = "group_proposals", uniqueConstraints =
        @UniqueConstraint(name = "uk_proposal_group_content", columnNames = {"group_id", "source", "external_id"}))
public class GroupProposal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private WatchGroup group;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "proposer_id", nullable = false)
    private User proposer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContentSource source;

    @Column(name = "external_id", nullable = false, length = 32)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContentType type;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "poster_url", length = 512)
    private String posterUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected GroupProposal() {}

    public GroupProposal(WatchGroup group, User proposer, ContentSource source, String externalId, ContentType type,
                         String title, String posterUrl) {
        this.group = group;
        this.proposer = proposer;
        this.source = source;
        this.externalId = externalId;
        this.type = type;
        this.title = title;
        this.posterUrl = posterUrl;
    }

    public Long getId() { return id; }
    public WatchGroup getGroup() { return group; }
    public User getProposer() { return proposer; }
    public ContentSource getSource() { return source; }
    public String getExternalId() { return externalId; }
    public ContentType getType() { return type; }
    public String getTitle() { return title; }
    public String getPosterUrl() { return posterUrl; }
    public Instant getCreatedAt() { return createdAt; }
}
