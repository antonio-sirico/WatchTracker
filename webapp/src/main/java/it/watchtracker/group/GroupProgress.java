package it.watchtracker.group;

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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * RF 6.8 / UC-32: episodio visto da un membro per un contenuto del gruppo. L'avanzamento di un membro è
 * l'unione di questi episodi e di quelli della sua libreria personale.
 */
@Entity
@Table(name = "group_progress", uniqueConstraints =
        @UniqueConstraint(name = "uk_group_progress", columnNames = {"title_id", "user_id", "season", "episode"}))
public class GroupProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "title_id", nullable = false)
    private GroupTitle title;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private int season;

    @Column(nullable = false)
    private int episode;

    @Column(name = "watched_at", nullable = false)
    private Instant watchedAt = Instant.now();

    protected GroupProgress() {}

    public GroupProgress(GroupTitle title, User user, int season, int episode) {
        this.title = title;
        this.user = user;
        this.season = season;
        this.episode = episode;
    }

    public Long getId() { return id; }
    public GroupTitle getTitle() { return title; }
    public User getUser() { return user; }
    public int getSeason() { return season; }
    public int getEpisode() { return episode; }
}
