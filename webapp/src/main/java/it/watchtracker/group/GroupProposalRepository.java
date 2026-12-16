package it.watchtracker.group;

import it.watchtracker.catalog.ContentSource;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupProposalRepository extends JpaRepository<GroupProposal, Long> {

    List<GroupProposal> findByGroupOrderByCreatedAtAsc(WatchGroup group);

    Optional<GroupProposal> findByGroupAndSourceAndExternalId(WatchGroup group, ContentSource source, String externalId);

    long countByGroup(WatchGroup group);
}
