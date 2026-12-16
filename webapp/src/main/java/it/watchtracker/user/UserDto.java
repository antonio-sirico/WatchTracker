package it.watchtracker.user;

import java.time.Instant;

/** Utente come viene restituito al client, con le impostazioni di visibilità (RF 1.4). */
public record UserDto(
        Long id,
        String nickname,
        String email,
        boolean publicProfile,
        boolean showLibrary,
        boolean showStats,
        boolean showReviews,
        /** RF 4.1: percorso del profilo pubblico (relativo alla radice dell'applicazione). */
        String profilePath,
        /** Ruolo (UTENTE, MODERATORE, GESTORE_UTENTI): il client mostra l'area Moderazione. */
        User.Role role,
        /** UC-02.3 / UC-C1: fine della sospensione temporanea in corso, altrimenti null. */
        Instant suspendedUntil,
        /** UC-05: motivazione dell'obbligo di cambiare il nickname, altrimenti null. */
        String nicknameChangeReason) {

    public static UserDto from(User u) {
        return new UserDto(u.getId(), u.getNickname(), u.getEmail(), u.isPublicProfile(),
                u.isShowLibrary(), u.isShowStats(), u.isShowReviews(), profilePath(u), u.getRole(),
                u.isSuspended() ? u.getSuspendedUntil() : null, u.getNicknameChangeReason());
    }

    public static String profilePath(User u) {
        return "/#/u/" + u.getNickname();
    }
}
