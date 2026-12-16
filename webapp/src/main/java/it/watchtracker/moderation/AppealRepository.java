package it.watchtracker.moderation;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** RegistroRicorsi del RAD. */
public interface AppealRepository extends JpaRepository<Appeal, Long> {

    Optional<Appeal> findBySanction(Sanction sanction);

    List<Appeal> findByStatusOrderByCreatedAtAscIdAsc(Appeal.Status status);
}
