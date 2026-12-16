package it.watchtracker.moderation;

import it.watchtracker.user.User;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** RegistroSegnalazioni del RAD. */
public interface ReportRepository extends JpaRepository<Report, Long> {

    boolean existsByReporterAndTargetTypeAndTargetId(User reporter, TargetType type, Long targetId);

    List<Report> findByStatusInOrderByCreatedAtAscIdAsc(Collection<Report.Status> statuses);

    List<Report> findByTargetTypeAndTargetIdAndStatusIn(TargetType type, Long targetId, Collection<Report.Status> statuses);

    List<Report> findByExaminedByAndStatus(User moderator, Report.Status status);

    List<Report> findByForwardedTrueAndAuthorOrderByCreatedAtDesc(User author);

    List<Report> findByForwardedTrueOrderByCreatedAtDesc();
}
