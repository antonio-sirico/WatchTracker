package it.watchtracker.group;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupPollRepository extends JpaRepository<GroupPoll, Long> {

    /** Ultima votazione del gruppo (aperta, in pareggio o già chiusa). */
    Optional<GroupPoll> findFirstByGroupOrderByOpenedAtDescIdDesc(WatchGroup group);

    List<GroupPoll> findByGroup(WatchGroup group);
}
