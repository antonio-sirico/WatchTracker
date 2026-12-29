package it.watchtracker.user;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserService users;
    private final CurrentUser currentUser;
    private final PasswordResetService passwordReset;

    public AuthController(UserService users, CurrentUser currentUser, PasswordResetService passwordReset) {
        this.users = users;
        this.currentUser = currentUser;
        this.passwordReset = passwordReset;
    }

    /** UC-01: registrazione. L'account nasce con libreria vuota e profilo privato. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto register(@Valid @RequestBody RegisterRequest request, HttpSession session) {
        User user = users.register(request);
        currentUser.login(session, user);
        return UserDto.from(user);
    }

    /** UC-02: accesso. */
    @PostMapping("/login")
    public UserDto login(@Valid @RequestBody LoginRequest request, HttpSession session) {
        User user = users.authenticate(request.nickname(), request.password());
        currentUser.login(session, user);
        return UserDto.from(user);
    }

    /** UC-02 passo 5: disconnessione. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpSession session) {
        session.invalidate();
    }

    public record ResetRequest(String email) {}

    public record NewPasswordRequest(String password, String confirmPassword) {}

    public record MessageDto(String message) {}

    /** UC-03 passi 1–3: richiesta del link di recupero. */
    @PostMapping("/password-reset")
    public MessageDto requestPasswordReset(@RequestBody ResetRequest request) {
        return new MessageDto(passwordReset.request(request.email()));
    }

    /** UC-03 passo 4: il link aperto è ancora valido (UC-03.2)? */
    @GetMapping("/password-reset/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void checkPasswordReset(@PathVariable String token) {
        passwordReset.check(token);
    }

    /** UC-03 passi 5–7: nuova password. */
    @PostMapping("/password-reset/{token}")
    public MessageDto resetPassword(@PathVariable String token, @RequestBody NewPasswordRequest request) {
        return new MessageDto(passwordReset.reset(token, request.password(), request.confirmPassword()));
    }

    @GetMapping("/me")
    public UserDto me(HttpSession session) {
        return UserDto.from(currentUser.requireAllowingNicknameChange(session));
    }

    public record NicknameRequest(String nickname) {}

    /** UC-05: cambio del nickname imposto dal gestore utenti (UC-41). */
    @PostMapping("/me/nickname")
    public UserDto changeNickname(@RequestBody NicknameRequest request, HttpSession session) {
        return UserDto.from(users.changeNickname(currentUser.requireAllowingNicknameChange(session), request.nickname()));
    }

    /** UC-04: visibilità del profilo e sezioni condivise (RF 1.4, RF 4.1, RF 4.4). */
    @PatchMapping("/me/visibility")
    public UserDto visibility(@RequestBody VisibilityRequest request, HttpSession session) {
        User user = currentUser.require(session);
        return UserDto.from(users.setVisibility(user, request));
    }
}
