package it.watchtracker.user;

import it.watchtracker.common.ApiException;
import it.watchtracker.mail.EmailService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** UC-03 Recupero password, con UC-03.1, UC-03.2 e UC-C4. */
@Service
public class PasswordResetService {

    public static final Duration VALIDITY = Duration.ofMinutes(30);

    /** UC-03 passo 3 e UC-03.1: lo stesso messaggio, registrato o no l'indirizzo (RNF-R8). */
    public static final String SENT = "Se l'indirizzo è registrato riceverai un'e-mail con le istruzioni. "
            + "Il link è valido per 30 minuti e può essere usato una sola volta.";
    public static final String MAIL_FAILED = "Non è stato possibile inviare l'e-mail: riprova tra qualche minuto";
    public static final String LINK_INVALID = "Il link non è più valido: richiedi un nuovo recupero";
    public static final String PASSWORD_CHANGED = "Password aggiornata: accedi con la nuova password";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder encoder;
    private final EmailService email;

    public PasswordResetService(UserRepository users, PasswordResetTokenRepository tokens, PasswordEncoder encoder,
                                EmailService email) {
        this.users = users;
        this.tokens = tokens;
        this.encoder = encoder;
        this.email = email;
    }

    /** Passi 1–3. Un account sospeso in modo permanente non riceve il link, perché non potrebbe comunque accedere. */
    @Transactional
    public String request(String address) {
        String a = address == null ? "" : address.trim().toLowerCase(Locale.ROOT);
        if (a.length() > 254 || !a.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw ApiException.badRequest("Dati non validi", "email", RegisterRequest.EMAIL_MESSAGE);
        }
        User user = users.findByEmailIgnoreCase(a).filter(u -> !u.isPermanentlySuspended()).orElse(null);
        if (user == null) {
            return SENT; // UC-03.1
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokens.save(new PasswordResetToken(user, hash(token), Instant.now().plus(VALIDITY)));
        String link = EmailService.appUrl() + "/#/reset/" + token;
        boolean sent = email.send(user.getEmail(), "WatchTracker: recupero della password",
                "Ciao " + user.getNickname() + ",\n\n"
                        + "abbiamo ricevuto una richiesta di recupero della password del tuo account WatchTracker.\n"
                        + "Per impostare una nuova password apri questo link entro 30 minuti:\n\n" + link + "\n\n"
                        + "Il link si può usare una sola volta. Se non hai chiesto tu il recupero, ignora questa e-mail: "
                        + "la tua password non cambia.\n");
        if (!sent) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, MAIL_FAILED); // UC-C4, il link non viene salvato
        }
        return SENT;
    }

    /** Passo 4 e UC-03.2: il link è ancora valido? */
    @Transactional(readOnly = true)
    public void check(String token) {
        valid(token);
    }

    /** Passi 5–7. */
    @Transactional
    public String reset(String token, String password, String confirmPassword) {
        PasswordResetToken t = valid(token);
        if (password == null || !password.matches(RegisterRequest.PASSWORD_PATTERN)) {
            throw ApiException.badRequest("Dati non validi", "password", RegisterRequest.PASSWORD_MESSAGE);
        }
        if (!password.equals(confirmPassword)) {
            throw ApiException.badRequest("Dati non validi", "confirmPassword", RegisterRequest.CONFIRM_MESSAGE);
        }
        User user = t.getUser();
        user.setPasswordHash(encoder.encode(password));
        tokens.findByUser(user).forEach(PasswordResetToken::use); // anche gli altri link richiesti prima
        return PASSWORD_CHANGED;
    }

    private PasswordResetToken valid(String token) {
        return tokens.findByTokenHash(hash(token == null ? "" : token))
                .filter(PasswordResetToken::isValid)
                .orElseThrow(() -> new ApiException(HttpStatus.GONE, LINK_INVALID));
    }

    private static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
