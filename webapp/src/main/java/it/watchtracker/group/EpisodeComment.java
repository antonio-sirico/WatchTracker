package it.watchtracker.group;

import it.watchtracker.common.PublicationStatus;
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
import java.time.Instant;

/** RF 6.9 / UC-33: commento nello spazio di discussione di un episodio. Classe CommentoEpisodio del RAD. */
@Entity
@Table(name = "group_episode_comments")
public class EpisodeComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "title_id", nullable = false)
    private GroupTitle title;

    @Column(nullable = false)
    private int season;

    @Column(nullable = false)
    private int episode;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(nullable = false, length = 1000)
    private String text;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Rimosso da un moderatore (UC-36) o nascosto (UC-42); null se visibile. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private PublicationStatus status;

    protected EpisodeComment() {}

    public EpisodeComment(GroupTitle title, int season, int episode, User author, String text) {
        this.title = title;
        this.season = season;
        this.episode = episode;
        this.author = author;
        this.text = text;
    }

    public Long getId() { return id; }
    public GroupTitle getTitle() { return title; }
    public int getSeason() { return season; }
    public int getEpisode() { return episode; }
    public User getAuthor() { return author; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
    public PublicationStatus getStatus() { return status == null ? PublicationStatus.VISIBILE : status; }
    public void setStatus(PublicationStatus status) { this.status = status; }
    public boolean isVisible() { return PublicationStatus.visible(status); }
}
