package it.watchtracker.group;

import it.watchtracker.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupVoteRepository extends JpaRepository<GroupVote, Long> {

    List<GroupVote> findByPoll(GroupPoll poll);

    Optional<GroupVote> findByPollAndUser(GroupPoll poll, User user);

    List<GroupVote> findByProposal(GroupProposal proposal);
}
