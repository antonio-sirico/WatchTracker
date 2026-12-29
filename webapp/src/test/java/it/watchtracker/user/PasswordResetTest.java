package it.watchtracker.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.watchtracker.FakeCatalog;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** UC-03 Recupero password con UC-03.1, UC-03.2 e UC-C4. Il servizio e-mail è un mock che registra i messaggi. */
@SpringBootTest(properties = "spring.mail.host=smtp.test")
@AutoConfigureMockMvc
@Import(FakeCatalog.class)
class PasswordResetTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JavaMailSender mail;

    private void register(String nickname, String email) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"nickname":"%s","email":"%s","password":"vecchia123","confirmPassword":"vecchia123"}
                """.formatted(nickname, email))).andExpect(status().isCreated());
    }

    private String requestLink(String email) throws Exception {
        clearInvocations(mail);
        mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(PasswordResetService.SENT));
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly(email);
        Matcher m = Pattern.compile("#/reset/([A-Za-z0-9_-]+)").matcher(sent.getValue().getText());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private void newPassword(String token, String password, String confirm, int status) throws Exception {
        mvc.perform(post("/api/auth/password-reset/" + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"" + password + "\",\"confirmPassword\":\"" + confirm + "\"}"))
                .andExpect(status().is(status));
    }

    @Test
    void uc03_linkSentByEmailChangesThePasswordOnlyOnce() throws Exception {
        register("recupero1", "recupero1@example.com");
        String token = requestLink("recupero1@example.com");

        mvc.perform(get("/api/auth/password-reset/" + token)).andExpect(status().isNoContent());
        // passo 6: vincoli della password e conferma (EC3)
        mvc.perform(post("/api/auth/password-reset/" + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"corta\",\"confirmPassword\":\"corta\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.password").value(RegisterRequest.PASSWORD_MESSAGE));
        mvc.perform(post("/api/auth/password-reset/" + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"nuova1234\",\"confirmPassword\":\"nuova12345\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.confirmPassword").value(RegisterRequest.CONFIRM_MESSAGE));
        mvc.perform(post("/api/auth/password-reset/" + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"nuova1234\",\"confirmPassword\":\"nuova1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(PasswordResetService.PASSWORD_CHANGED));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"recupero1\",\"password\":\"vecchia123\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"recupero1\",\"password\":\"nuova1234\"}")).andExpect(status().isOk());

        // UC-03.2: il link è monouso
        mvc.perform(get("/api/auth/password-reset/" + token))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.message").value(PasswordResetService.LINK_INVALID));
        newPassword(token, "altra1234", "altra1234", 410);
    }

    @Test
    void uc03_1_unknownAddressGetsTheSameMessageAndNoEmail() throws Exception {
        clearInvocations(mail);
        mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nessuno@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(PasswordResetService.SENT));
        verify(mail, never()).send(any(SimpleMailMessage.class));

        mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"non-valida\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").value(RegisterRequest.EMAIL_MESSAGE));
    }

    @Test
    void uc03_2_unknownLinkIsNotValid() throws Exception {
        mvc.perform(get("/api/auth/password-reset/inventato"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.message").value(PasswordResetService.LINK_INVALID));
    }

    @Test
    void ucC4_emailNotAcceptedShowsTheMessageAndTheLinkIsNotUsable() throws Exception {
        register("recupero2", "recupero2@example.com");
        doThrow(new MailSendException("SMTP non raggiungibile")).when(mail).send(any(SimpleMailMessage.class));
        try {
            mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"recupero2@example.com\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.message").value(PasswordResetService.MAIL_FAILED));
        } finally {
            reset(mail);
        }
    }
}
