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
 * UC-26: invito in stato In attesa. Accettato diventa una partecipazione, rifiutato o ritirato viene eliminato,
 * quindi esiste solo finché è in attesa. Classe Invito del RAD.
 */
@Entity
@Table(name = "group_invitations", uniqueConstraints =
        @UniqueConstraint(name = "uk_invitation_group_user", columnNames = {"group_id", "invitee_id"}))
public class GroupInvitation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id", nullable = false)
    private WatchGroup group;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "invitee_id", nullable = false)
    private User invitee;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected GroupInvitation() {}

    public GroupInvitation(WatchGroup group, User invitee) {
        this.group = group;
        this.invitee = invitee;
    }

    public Long getId() { return id; }
    public WatchGroup getGroup() { return group; }
    public User getInvitee() { return invitee; }
    public Instant getCreatedAt() { return createdAt; }
}
