package it.watchtracker.group;

import it.watchtracker.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {

    List<GroupMember> findByGroupOrderByJoinedAtAsc(WatchGroup group);

    List<GroupMember> findByUserOrderByJoinedAtDesc(User user);

    Optional<GroupMember> findByGroupAndUser(WatchGroup group, User user);

    boolean existsByGroupAndUser(WatchGroup group, User user);
}
