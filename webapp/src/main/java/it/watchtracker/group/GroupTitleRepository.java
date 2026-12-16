package it.watchtracker.group;

import it.watchtracker.catalog.ContentSource;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupTitleRepository extends JpaRepository<GroupTitle, Long> {

    List<GroupTitle> findByGroupOrderByAddedAtDesc(WatchGroup group);

    Optional<GroupTitle> findByGroupAndSourceAndExternalId(WatchGroup group, ContentSource source, String externalId);
}
