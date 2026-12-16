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

/** RF 6.6 / UC-30: voto di un membro su una proposta; uno solo per membro e per votazione. Classe Voto del RAD. */
@Entity
@Table(name = "group_votes", uniqueConstraints =
        @UniqueConstraint(name = "uk_vote_poll_user", columnNames = {"poll_id", "user_id"}))
public class GroupVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "poll_id", nullable = false)
    private GroupPoll poll;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "proposal_id", nullable = false)
    private GroupProposal proposal;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "voted_at", nullable = false)
    private Instant votedAt = Instant.now();

    protected GroupVote() {}

    public GroupVote(GroupPoll poll, GroupProposal proposal, User user) {
        this.poll = poll;
        this.proposal = proposal;
        this.user = user;
    }

    public Long getId() { return id; }
    public GroupPoll getPoll() { return poll; }
    public GroupProposal getProposal() { return proposal; }
    public User getUser() { return user; }

    public void moveTo(GroupProposal proposal) {
        this.proposal = proposal;
        this.votedAt = Instant.now();
    }
}
