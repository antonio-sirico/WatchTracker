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

/** Partecipazione di un utente a un gruppo come membro (RF 6.2). Classe Partecipazione del RAD. */
@Entity
@Table(name = "group_members", uniqueConstraints =
        @UniqueConstraint(name = "uk_member_group_user", columnNames = {"group_id", "user_id"}))
public class GroupMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private WatchGroup group;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt = Instant.now();

    protected GroupMember() {}

    public GroupMember(WatchGroup group, User user) {
        this.group = group;
        this.user = user;
    }

    public Long getId() { return id; }
    public WatchGroup getGroup() { return group; }
    public User getUser() { return user; }
    public Instant getJoinedAt() { return joinedAt; }
}
