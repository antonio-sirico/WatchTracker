package it.watchtracker.moderation;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** RegoleCommunity del RAD: tutte le versioni, la più recente è quella pubblicata. */
public interface RulesRepository extends JpaRepository<RulesVersion, Long> {

    Optional<RulesVersion> findFirstByOrderByNumberDesc();
}
