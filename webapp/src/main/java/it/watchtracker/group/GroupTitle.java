package it.watchtracker.group;

import it.watchtracker.catalog.ContentSource;
import it.watchtracker.catalog.ContentType;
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

/** RF 6.7: contenuto scelto con una votazione e inserito nella libreria del gruppo (LibreriaDiGruppo del RAD). */
@Entity
@Table(name = "group_titles", uniqueConstraints =
        @UniqueConstraint(name = "uk_group_title_content", columnNames = {"group_id", "source", "external_id"}))
public class GroupTitle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private WatchGroup group;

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

    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt = Instant.now();

    protected GroupTitle() {}

    public GroupTitle(WatchGroup group, GroupProposal winner) {
        this.group = group;
        this.source = winner.getSource();
        this.externalId = winner.getExternalId();
        this.type = winner.getType();
        this.title = winner.getTitle();
        this.posterUrl = winner.getPosterUrl();
    }

    public Long getId() { return id; }
    public WatchGroup getGroup() { return group; }
    public ContentSource getSource() { return source; }
    public String getExternalId() { return externalId; }
    public ContentType getType() { return type; }
    public String getTitle() { return title; }
    public String getPosterUrl() { return posterUrl; }
    public Instant getAddedAt() { return addedAt; }

    public boolean isSeries() {
        return source != ContentSource.TMDB_MOVIE;
    }
}
