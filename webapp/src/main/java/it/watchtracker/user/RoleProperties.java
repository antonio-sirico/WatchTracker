package it.watchtracker.user;

import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Ruoli iniziali indicati per nickname in local.properties (watchtracker.roles.user-managers e
 * watchtracker.roles.moderators, elenchi separati da virgole). Il gestore utenti nomina poi gli altri moderatori
 * dall'interfaccia (UC-39); la nomina del gestore utenti spetta all'amministratore (UC-46), non realizzato.
 */
@ConfigurationProperties(prefix = "watchtracker.roles")
public record RoleProperties(List<String> userManagers, List<String> moderators) {

    /** Ruolo configurato per il nickname, se presente. */
    public User.Role roleOf(String nickname) {
        String n = nickname.toLowerCase(Locale.ROOT);
        if (contains(userManagers, n)) {
            return User.Role.GESTORE_UTENTI;
        }
        if (contains(moderators, n)) {
            return User.Role.MODERATORE;
        }
        return null;
    }

    private static boolean contains(List<String> list, String nickname) {
        return list != null && list.stream().anyMatch(s -> s != null && s.trim().toLowerCase(Locale.ROOT).equals(nickname));
    }
}
