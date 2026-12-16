package it.watchtracker.notification;

import it.watchtracker.user.User;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findTop50ByUserOrderByCreatedAtDescIdDesc(User user);

    List<Notification> findByUserAndReadFalse(User user);
}
