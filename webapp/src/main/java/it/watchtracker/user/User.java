package it.watchtracker.user;

import it.watchtracker.common.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import org.springframework.http.HttpStatus;

/** Utente registrato. */
@Entity
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = "uk_users_nickname", columnNames = "nickname"),
        @UniqueConstraint(name = "uk_users_email", columnNames = "email")
})
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String nickname;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 72)
    private String passwordHash;

    /** RF 1.4: profilo pubblico o privato (privato per default, UC-01 passo 4). */
    @Column(name = "public_profile", nullable = false)
    private boolean publicProfile = false;

    /** RF 1.4: sezioni del profilo pubblico che il proprietario rende visibili. */
    @Column(name = "show_library", nullable = false)
    private boolean showLibrary = true;

    @Column(name = "show_stats", nullable = false)
    private boolean showStats = true;

    @Column(name = "show_reviews", nullable = false)
    private boolean showReviews = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Ruolo: utente, moderatore o gestore utenti (UC-39, UC-46). Null nelle righe precedenti equivale a UTENTE. */
    public enum Role { UTENTE, MODERATORE, GESTORE_UTENTI }

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Role role = Role.UTENTE;

    /** RF 7.5, RF 7.12 / UC-36: fine della sospensione temporanea; nel passato o null se non sospeso. */
    @Column(name = "suspended_until")
    private Instant suspendedUntil;

    /** RF 7.11, RF 7.13 / UC-42: sospensione permanente, che impedisce l'accesso. */
    @Column(name = "permanently_suspended")
    private Boolean permanentlySuspended;

    /** RF 7.10 / UC-41: motivazione dell'obbligo di cambiare il nickname; null se non c'è obbligo. */
    @Column(name = "nickname_change_reason", length = 500)
    private String nicknameChangeReason;

    /** Nickname contestato, che il nuovo deve essere diverso (UC-05 passo 3). */
    @Column(name = "contested_nickname", length = 20)
    private String contestedNickname;

    protected User() {}

    public User(String nickname, String email, String passwordHash) {
        this.nickname = nickname;
        this.email = email;
        this.passwordHash = passwordHash;
    }

    public Long getId() { return id; }
    public String getNickname() { return nickname; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isPublicProfile() { return publicProfile; }
    public boolean isShowLibrary() { return showLibrary; }
    public boolean isShowStats() { return showStats; }
    public boolean isShowReviews() { return showReviews; }
    public Instant getCreatedAt() { return createdAt; }

    public void setPublicProfile(boolean publicProfile) { this.publicProfile = publicProfile; }
    public void setShowLibrary(boolean showLibrary) { this.showLibrary = showLibrary; }
    public void setShowStats(boolean showStats) { this.showStats = showStats; }
    public void setShowReviews(boolean showReviews) { this.showReviews = showReviews; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public Role getRole() { return role == null ? Role.UTENTE : role; }
    public void setRole(Role role) { this.role = role; }
    public Instant getSuspendedUntil() { return suspendedUntil; }
    public void setSuspendedUntil(Instant suspendedUntil) { this.suspendedUntil = suspendedUntil; }
    public String getNicknameChangeReason() { return nicknameChangeReason; }
    public String getContestedNickname() { return contestedNickname; }

    /** Moderatore oppure gestore utenti: entrambi esaminano le segnalazioni (UC-35, UC-36). */
    public boolean isModerator() {
        return getRole() != Role.UTENTE;
    }

    public boolean isUserManager() {
        return getRole() == Role.GESTORE_UTENTI;
    }

    /** Sospensione temporanea in corso (RF 7.12). */
    public boolean isSuspended() {
        return suspendedUntil != null && suspendedUntil.isAfter(Instant.now());
    }

    public boolean isPermanentlySuspended() {
        return Boolean.TRUE.equals(permanentlySuspended);
    }

    public void suspendPermanently() {
        this.permanentlySuspended = true;
    }

    public boolean mustChangeNickname() {
        return nicknameChangeReason != null;
    }

    /** UC-41 passo 4: obbligo di cambio con motivazione; il nickname contestato è conservato. */
    public void requireNicknameChange(String reason) {
        this.nicknameChangeReason = reason;
        this.contestedNickname = nickname;
    }

    /** UC-05 passo 4: nuovo nickname e fine dell'obbligo. */
    public void changeNickname(String nickname) {
        this.nickname = nickname;
        this.nicknameChangeReason = null;
        this.contestedNickname = null;
    }

    /** Nome mostrato agli altri utenti: con un obbligo di cambio in sospeso è «utente{id}» (UC-41 passo 4). */
    public String displayName() {
        return mustChangeNickname() ? "utente" + id : nickname;
    }

    /**
     * RF 7.12 / UC-C1: durante una sospensione temporanea non si pubblicano recensioni e commenti, non si vota,
     * non si propongono contenuti e non si inviano segnalazioni.
     */
    public void ensureNotSuspended() {
        if (isSuspended()) {
            throw new ApiException(HttpStatus.FORBIDDEN, suspensionMessage(suspendedUntil),
                    java.util.Map.of("suspension", suspendedUntil.toString()));
        }
    }

    public static String suspensionMessage(Instant until) {
        String date = java.time.format.DateTimeFormatter.ofPattern("d/M/yyyy 'alle' HH:mm")
                .withZone(java.time.ZoneId.systemDefault()).format(until);
        return "Account sospeso fino al " + date + ": non puoi pubblicare recensioni e commenti, votare, "
                + "proporre contenuti, seguire utenti e inviare segnalazioni";
    }
}
