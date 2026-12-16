package it.watchtracker.group;

import it.watchtracker.user.User;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EpisodeCommentRepository extends JpaRepository<EpisodeComment, Long> {

    List<EpisodeComment> findByTitleAndSeasonAndEpisodeOrderByCreatedAtAscIdAsc(GroupTitle title, int season, int episode);

    List<EpisodeComment> findByTitle(GroupTitle title);

    List<EpisodeComment> findByAuthor(User author);
}
