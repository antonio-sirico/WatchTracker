package it.watchtracker.group;

import it.watchtracker.user.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupProgressRepository extends JpaRepository<GroupProgress, Long> {

    List<GroupProgress> findByTitle(GroupTitle title);

    Optional<GroupProgress> findByTitleAndUserAndSeasonAndEpisode(GroupTitle title, User user, int season, int episode);

    /** UC-27: l'avanzamento di un membro uscito dal gruppo non conta più per l'avanzamento comune. */
    @Modifying
    @Query("delete from GroupProgress p where p.title.group = :group and p.user = :user")
    void deleteByGroupAndUser(@Param("group") WatchGroup group, @Param("user") User user);
}
