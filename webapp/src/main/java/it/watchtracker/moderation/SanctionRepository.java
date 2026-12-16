package it.watchtracker.moderation;

import it.watchtracker.user.User;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SanctionRepository extends JpaRepository<Sanction, Long> {

    List<Sanction> findByUserOrderByCreatedAtDescIdDesc(User user);
}
