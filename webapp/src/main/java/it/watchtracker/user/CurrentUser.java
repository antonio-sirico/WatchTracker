package it.watchtracker.user;

import it.watchtracker.common.ApiException;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Risolve l'utente autenticato dalla sessione HTTP. */
@Component
public class CurrentUser {

    static final String SESSION_KEY = "userId";

    private final UserService users;

    public CurrentUser(UserService users) {
        this.users = users;
    }

    public void login(HttpSession session, User user) {
        session.setAttribute(SESSION_KEY, user.getId());
    }

    /** UC-05: finché il nickname non è cambiato l'utente non può usare le funzioni riservate. */
    public static final String NICKNAME_CHANGE_REQUIRED = "Devi scegliere un nuovo nickname prima di continuare";

    /** RF 0.7: le operazioni riservate richiedono un utente autenticato e senza cambio di nickname in sospeso. */
    public User require(HttpSession session) {
        User user = requireAllowingNicknameChange(session);
        if (user.mustChangeNickname()) {
            throw new ApiException(HttpStatus.FORBIDDEN, NICKNAME_CHANGE_REQUIRED,
                    java.util.Map.of("nicknameChange", user.getNicknameChangeReason()));
        }
        return user;
    }

    /** Utente autenticato anche con il cambio di nickname in sospeso: per /me e per UC-05. */
    public User requireAllowingNicknameChange(HttpSession session) {
        return find(session).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Accesso richiesto"));
    }

    /** Utente autenticato, se presente: per le pagine consultabili anche dal visitatore. */
    public Optional<User> find(HttpSession session) {
        Object id = session.getAttribute(SESSION_KEY);
        if (!(id instanceof Long userId)) {
            return Optional.empty();
        }
        try {
            // UC-42 passo 4: la sospensione permanente chiude le sessioni attive
            return Optional.of(users.require(userId)).filter(u -> !u.isPermanentlySuspended());
        } catch (ApiException e) {
            return Optional.empty();
        }
    }
}
