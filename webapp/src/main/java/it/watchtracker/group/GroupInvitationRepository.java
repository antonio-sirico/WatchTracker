package it.watchtracker.group;

import it.watchtracker.user.User;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupInvitationRepository extends JpaRepository<GroupInvitation, Long> {

    List<GroupInvitation> findByGroupOrderByCreatedAtAsc(WatchGroup group);

    List<GroupInvitation> findByInviteeOrderByCreatedAtDesc(User invitee);

    boolean existsByGroupAndInvitee(WatchGroup group, User invitee);
}
