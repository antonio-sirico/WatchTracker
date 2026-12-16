package it.watchtracker.user;

import it.watchtracker.common.ApiException;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    /** UC-02: credenziali errate senza indicare quale campo è sbagliato (RF 1.1). */
    public static final String BAD_CREDENTIALS = "Nickname o password non corretti";

    /** UC-02.2: account sospeso in modo permanente. */
    public static final String PERMANENTLY_SUSPENDED = "Questo account è stato sospeso in modo permanente";
    public static final String SAME_NICKNAME = "Il nuovo nickname deve essere diverso da quello contestato";

    private final UserRepository repository;
    private final PasswordEncoder encoder;
    private final RoleProperties roles;

    public UserService(UserRepository repository, PasswordEncoder encoder, RoleProperties roles) {
        this.repository = repository;
        this.encoder = encoder;
        this.roles = roles;
    }

    /** RF 0.1 / UC-01: registrazione con nickname ed e-mail univoci e conferma della password. */
    @Transactional
    public User register(RegisterRequest request) {
        if (!request.passwordsMatch()) {
            throw ApiException.badRequest("Dati non validi", "confirmPassword", RegisterRequest.CONFIRM_MESSAGE);
        }
        String nickname = request.nickname().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (repository.existsByNicknameIgnoreCase(nickname)) {
            throw new ApiException(HttpStatus.CONFLICT, RegisterRequest.NICKNAME_TAKEN,
                    java.util.Map.of("nickname", RegisterRequest.NICKNAME_TAKEN));
        }
        if (repository.existsByEmailIgnoreCase(email)) {
            throw new ApiException(HttpStatus.CONFLICT, RegisterRequest.EMAIL_TAKEN,
                    java.util.Map.of("email", RegisterRequest.EMAIL_TAKEN));
        }
        User user = new User(nickname, email, encoder.encode(request.password()));
        User.Role role = roles.roleOf(nickname);
        if (role != null) {
            user.setRole(role);
        }
        return repository.save(user);
    }

    /** RF 1.1: autenticazione con nickname e password. */
    @Transactional(readOnly = true)
    public User authenticate(String nickname, String password) {
        User user = repository.findByNicknameIgnoreCase(nickname.trim())
                .filter(u -> encoder.matches(password, u.getPasswordHash()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, BAD_CREDENTIALS));
        if (user.isPermanentlySuspended()) {
            throw new ApiException(HttpStatus.FORBIDDEN, PERMANENTLY_SUSPENDED);
        }
        return user;
    }

    @Transactional(readOnly = true)
    public User require(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Accesso richiesto"));
    }

    @Transactional(readOnly = true)
    public Optional<User> findByNickname(String nickname) {
        return repository.findByNicknameIgnoreCase(nickname == null ? "" : nickname.trim());
    }

    /** RF 1.4 / UC-04: visibilità del profilo e sezioni mostrate. */
    @Transactional
    public User setVisibility(User user, VisibilityRequest request) {
        if (!request.valid()) {
            throw ApiException.badRequest("Dati non validi", "sections", VisibilityRequest.NO_SECTION);
        }
        user.setPublicProfile(request.publicProfile());
        user.setShowLibrary(request.library());
        user.setShowStats(request.stats());
        user.setShowReviews(request.reviews());
        return repository.save(user);
    }

    /**
     * RF 7.10 / UC-05: nuovo nickname con i vincoli di UC-01, non in uso e diverso da quello contestato;
     * l'obbligo di modifica viene rimosso.
     */
    @Transactional
    public User changeNickname(User user, String nickname) {
        String n = nickname == null ? "" : nickname.trim();
        if (!user.mustChangeNickname()) {
            throw ApiException.conflict("Non hai un cambio di nickname da completare");
        }
        if (!n.matches(RegisterRequest.NICKNAME_PATTERN)) {
            throw ApiException.badRequest(RegisterRequest.NICKNAME_MESSAGE, "nickname", RegisterRequest.NICKNAME_MESSAGE);
        }
        if (n.equalsIgnoreCase(user.getContestedNickname())) {
            throw ApiException.badRequest(SAME_NICKNAME, "nickname", SAME_NICKNAME);
        }
        if (repository.findByNicknameIgnoreCase(n).filter(u -> !u.getId().equals(user.getId())).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, RegisterRequest.NICKNAME_TAKEN,
                    java.util.Map.of("nickname", RegisterRequest.NICKNAME_TAKEN));
        }
        user.changeNickname(n);
        return repository.save(user);
    }

    /** Usato dall'importazione del backup per riportare le impostazioni salvate (RF 4.7). */
    @Transactional
    public User save(User user) {
        return repository.save(user);
    }
}
