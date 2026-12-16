package it.watchtracker.notification;

import it.watchtracker.user.User;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Notifiche nell'applicazione: il sistema «informa» un utente (per esempio UC-26, UC-27, UC-29). */
@Service
public class NotificationService {

    public record NotificationDto(Long id, String text, Long groupId, String link, Instant createdAt, boolean read) {}

    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void notify(User user, String text, Long groupId) {
        repository.save(new Notification(user, text, groupId, null));
    }

    /** Notifica con un collegamento a una pagina dell'applicazione (per esempio il ricorso, UC-37). */
    @Transactional
    public void notifyWithLink(User user, String text, String link) {
        repository.save(new Notification(user, text, null, link));
    }

    @Transactional
    public void notifyAll(Collection<User> users, String text, Long groupId) {
        users.forEach(u -> notify(u, text, groupId));
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> list(User user) {
        return repository.findTop50ByUserOrderByCreatedAtDescIdDesc(user).stream()
                .map(n -> new NotificationDto(n.getId(), n.getText(), n.getGroupId(), n.getLink(), n.getCreatedAt(), n.isRead()))
                .toList();
    }

    @Transactional
    public void markAllRead(User user) {
        repository.findByUserAndReadFalse(user).forEach(Notification::markRead);
    }
}
