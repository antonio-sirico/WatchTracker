package it.watchtracker.moderation;

import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.watchtracker.FakeCatalog;
import it.watchtracker.library.LibraryService;
import it.watchtracker.user.CurrentUser;
import it.watchtracker.user.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Scenari 6 e 7 del RAD: segnalazione, revisione, rimozione con sospensione, ricorso accolto, gestione dei
 * moderatori e delle regole, cambio nickname imposto e sospensione permanente (UC-34–UC-42, UC-05, UC-09).
 */
@SpringBootTest(properties = {
        "watchtracker.roles.user-managers=m_martina",
        "watchtracker.roles.moderators=m_nicola"
})
@AutoConfigureMockMvc
@Import(FakeCatalog.class)
class ModerationFlowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    private MockHttpSession register(String nickname) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/register").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"" + nickname + "\",\"email\":\"" + nickname
                                + "@example.com\",\"password\":\"password1\",\"confirmPassword\":\"password1\"}"))
                .andExpect(status().isCreated());
        return session;
    }

    private ResultActions send(MockHttpServletRequestBuilder req, MockHttpSession s, String json) throws Exception {
        return mvc.perform(req.session(s).contentType(MediaType.APPLICATION_JSON).content(json == null ? "" : json));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return mapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void reportReviewAppealAndUserManagement() throws Exception {
        MockHttpSession martina = register("m_martina"); // gestore utenti da configurazione
        MockHttpSession nicola = register("m_nicola");   // moderatore da configurazione
        MockHttpSession arianna = register("m_arianna");
        MockHttpSession luca = register("m_luca");
        MockHttpSession autore = register("m_autore");
        send(get("/api/auth/me"), martina, null).andExpect(jsonPath("$.role").value("GESTORE_UTENTI"));
        send(get("/api/auth/me"), nicola, null).andExpect(jsonPath("$.role").value("MODERATORE"));
        long autoreId = json(send(get("/api/auth/me"), autore, null)).path("id").asLong();

        // l'autore completa un film, lo recensisce e rende pubblico il profilo
        send(post("/api/library"), autore, "{\"source\":\"TMDB_MOVIE\",\"externalId\":\"550\"}").andExpect(status().isCreated());
        send(post("/api/library/film"), autore, "{\"source\":\"TMDB_MOVIE\",\"externalId\":\"550\",\"watched\":true}")
                .andExpect(status().isOk());
        long entryId = json(send(get("/api/library"), autore, null)).get(0).path("id").asLong();
        send(put("/api/library/" + entryId + "/rating"), autore, "{\"rating\":1,\"review\":\"Recensione piena di insulti.\"}")
                .andExpect(status().isOk());
        send(patch("/api/auth/me/visibility"), autore,
                "{\"publicProfile\":true,\"showLibrary\":true,\"showStats\":true,\"showReviews\":true}").andExpect(status().isOk());
        assertThat(json(send(get("/api/profiles/m_autore"), arianna, null)).path("reviews").get(0).path("entryId").asLong())
                .isEqualTo(entryId);

        // UC-34 con i vincoli del modulo, UC-34.1 e la segnalazione di un proprio contenuto
        String review = "{\"targetType\":\"RECENSIONE\",\"targetId\":" + entryId;
        send(post("/api/reports"), arianna, review + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.reason").value(ModerationService.REASON_REQUIRED));
        send(post("/api/reports"), arianna, review + ",\"reason\":\"ALTRO\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.description").value(ModerationService.DESCRIPTION_REQUIRED));
        send(post("/api/reports"), arianna, review + ",\"reason\":\"LINGUAGGIO_OFFENSIVO\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(ModerationService.REPORT_SENT));
        send(post("/api/reports"), arianna, review + ",\"reason\":\"SPAM\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(ModerationService.ALREADY_REPORTED));
        send(post("/api/reports"), autore, review + ",\"reason\":\"SPAM\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(ModerationService.OWN_CONTENT));
        send(post("/api/reports"), luca, review + ",\"reason\":\"ALTRO\",\"description\":\"Insulti a un attore\"}")
                .andExpect(status().isOk());

        // UC-35: solo i moderatori; una riga per contenuto con il numero di segnalazioni
        send(get("/api/moderation/reports"), arianna, null).andExpect(status().isForbidden());
        JsonNode queue = json(send(get("/api/moderation/reports"), nicola, null));
        assertThat(queue.path("items")).hasSize(1);
        assertThat(queue.path("items").get(0).path("reports").asInt()).isEqualTo(2);
        long reportId = queue.path("items").get(0).path("reportId").asLong();
        send(get("/api/moderation/reports/" + reportId), nicola, null).andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.reports.length()").value(2))
                .andExpect(jsonPath("$.text").value("Recensione piena di insulti."));
        // UC-35.2: in esame da un altro moderatore
        send(get("/api/moderation/reports/" + reportId), martina, null).andExpect(jsonPath("$.readOnly").value(true))
                .andExpect(jsonPath("$.examinedBy").value("m_nicola"));
        send(post("/api/moderation/reports/" + reportId + "/dismiss"), martina, null).andExpect(status().isConflict());

        // UC-36: vincoli, poi rimozione con sospensione di 7 giorni
        send(post("/api/moderation/reports/" + reportId + "/remove"), nicola,
                "{\"rule\":\"1. Rispetto\",\"reason\":\"corta\",\"sanction\":\"AVVISO\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.reason").value(ModerationService.MOTIVATION_LENGTH));
        send(post("/api/moderation/reports/" + reportId + "/remove"), nicola,
                "{\"rule\":\"1. Rispetto\",\"reason\":\"Insulti rivolti a un attore\",\"sanction\":\"SOSPENSIONE_7G\"}")
                .andExpect(status().isOk());
        assertThat(json(send(get("/api/profiles/m_autore"), arianna, null)).path("reviews")).isEmpty();
        assertThat(json(send(get("/api/moderation/reports"), nicola, null)).path("items")).isEmpty();
        assertThat(json(send(get("/api/notifications"), arianna, null)).toString()).contains("è stata accolta");
        JsonNode notice = json(send(get("/api/notifications"), autore, null)).get(0);
        assertThat(notice.path("text").asText()).contains("rimosso dalla moderazione").contains("ricorso");
        String appealPath = "/api/appeals/" + notice.path("link").asText().replace("#/appeal/", "");
        JsonNode me = json(send(get("/api/auth/me"), autore, null));
        assertThat(me.path("suspendedUntil").isNull()).isFalse();
        send(get("/api/library/entry?source=TMDB_MOVIE&externalId=550"), autore, null)
                .andExpect(jsonPath("$.reviewStatus").value("RIMOSSA"));

        // UC-C1: durante la sospensione non si pubblica e non si segnala; UC-18.1
        send(put("/api/library/" + entryId + "/rating"), autore, "{\"rating\":2,\"review\":\"Nuovo testo della recensione\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.fields.suspension").exists());
        send(post("/api/reports"), autore, "{\"targetType\":\"PROFILO\",\"targetId\":" + autoreId + ",\"reason\":\"SPAM\"}")
                .andExpect(status().isForbidden());
        send(delete("/api/library/" + entryId + "/review"), autore, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(LibraryService.REVIEW_REMOVED));

        // UC-37 e UC-37.1
        send(post(appealPath), autore, "{\"observations\":\"breve\"}").andExpect(status().isBadRequest());
        send(post(appealPath), autore, "{\"observations\":\"Era una critica al film, non un insulto.\"}")
                .andExpect(jsonPath("$.message").value(ModerationService.APPEAL_SENT));
        send(post(appealPath), autore, "{\"observations\":\"Secondo ricorso sullo stesso contenuto.\"}")
                .andExpect(status().isConflict());
        send(get(appealPath), arianna, null).andExpect(status().isNotFound());

        // UC-38: ricorso accolto, contenuto ripristinato e sospensione annullata
        send(get("/api/moderation/appeals"), nicola, null).andExpect(status().isForbidden());
        JsonNode appeals = json(send(get("/api/moderation/appeals"), martina, null));
        assertThat(appeals).hasSize(1);
        long appealId = appeals.get(0).path("id").asLong();
        send(post("/api/moderation/appeals/" + appealId + "/decision"), martina,
                "{\"accept\":true,\"reason\":\"La recensione critica il film senza offendere\"}")
                .andExpect(jsonPath("$.message").value(startsWith("Ricorso accolto")));
        send(post("/api/moderation/appeals/" + appealId + "/decision"), martina,
                "{\"accept\":false,\"reason\":\"Seconda decisione sullo stesso ricorso\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(ModerationService.APPEAL_DECIDED));
        assertThat(json(send(get("/api/profiles/m_autore"), arianna, null)).path("reviews")).hasSize(1);
        assertThat(json(send(get("/api/auth/me"), autore, null)).path("suspendedUntil").isNull()).isTrue();
        assertThat(json(send(get("/api/notifications"), nicola, null)).toString()).contains("accolto");
        send(get(appealPath), autore, null).andExpect(jsonPath("$.appealStatus").value("Accolto"));

        // UC-35.1: il contenuto segnalato viene eliminato dall'autore prima della revisione
        send(post("/api/reports"), martina, review + ",\"reason\":\"SPOILER\"}").andExpect(status().isOk());
        send(delete("/api/library/" + entryId + "/review"), autore, null).andExpect(status().isOk());
        queue = json(send(get("/api/moderation/reports"), nicola, null));
        assertThat(queue.path("items")).isEmpty();
        assertThat(queue.path("autoArchived")).hasSize(1);

        // UC-36.2: segnalazione di un profilo inoltrata al gestore utenti
        send(post("/api/reports"), arianna, "{\"targetType\":\"PROFILO\",\"targetId\":" + autoreId
                + ",\"reason\":\"INAPPROPRIATO\"}").andExpect(status().isOk());
        long profileReport = json(send(get("/api/moderation/reports"), nicola, null)).path("items").get(0).path("reportId").asLong();
        send(get("/api/moderation/reports/" + profileReport), nicola, null).andExpect(jsonPath("$.targetType").value("PROFILO"));
        send(post("/api/moderation/reports/" + profileReport + "/forward"), nicola, null).andExpect(status().isOk());
        assertThat(json(send(get("/api/moderation/forwarded"), martina, null)).get(0).path("nickname").asText())
                .isEqualTo("m_autore");

        // UC-39 e UC-39.1
        send(post("/api/moderation/moderators"), martina, "{\"nickname\":\"nessuno\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(ModerationService.NO_ACTIVE_USER));
        send(post("/api/moderation/moderators"), martina, "{\"nickname\":\"M_NICOLA\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("m_nicola è già moderatore"));
        send(post("/api/moderation/moderators"), martina, "{\"nickname\":\"m_luca\"}").andExpect(status().isOk());
        send(get("/api/moderation/reports"), luca, null).andExpect(status().isOk());
        long lucaId = json(send(get("/api/auth/me"), luca, null)).path("id").asLong();
        send(post("/api/moderation/moderators/" + lucaId + "/revoke"), martina, null).andExpect(status().isOk());
        send(get("/api/moderation/reports"), luca, null).andExpect(status().isForbidden());

        // UC-09, UC-09.1, UC-40 e UC-40.1
        mvc.perform(get("/api/rules")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(ModerationService.RULES_NOT_PUBLISHED));
        String rules = "1. Rispetta gli altri utenti.\\n2. Niente spoiler senza avviso nelle recensioni e nei commenti.";
        send(post("/api/moderation/rules"), martina, "{\"text\":\"troppo corto\"}").andExpect(status().isBadRequest());
        send(post("/api/moderation/rules"), martina, "{\"text\":\"" + rules + "\"}").andExpect(jsonPath("$.number").value(1));
        send(post("/api/moderation/rules"), martina, "{\"text\":\"" + rules + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(ModerationService.RULES_UNCHANGED));
        mvc.perform(get("/api/rules")).andExpect(jsonPath("$.number").value(1));

        // UC-41 e UC-05
        send(post("/api/moderation/users/" + autoreId + "/nickname-change"), martina,
                "{\"reason\":\"Il nickname richiama un insulto\"}").andExpect(status().isOk());
        send(get("/api/library"), autore, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CurrentUser.NICKNAME_CHANGE_REQUIRED));
        send(get("/api/auth/me"), autore, null).andExpect(jsonPath("$.nicknameChangeReason").value("Il nickname richiama un insulto"));
        mvc.perform(get("/api/profiles/m_autore")).andExpect(status().isNotFound());
        send(post("/api/auth/me/nickname"), autore, "{\"nickname\":\"M_AUTORE\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.nickname").value(UserService.SAME_NICKNAME));
        send(post("/api/auth/me/nickname"), autore, "{\"nickname\":\"m_luca\"}").andExpect(status().isConflict());
        send(post("/api/auth/me/nickname"), autore, "{\"nickname\":\"m_critico\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("m_critico"));
        send(get("/api/library"), autore, null).andExpect(status().isOk());

        // UC-42 e UC-42.1: un gruppo condiviso passa al membro più anziano, quello senza altri membri è eliminato
        long shared = json(send(post("/api/groups"), autore, "{\"name\":\"Gruppo condiviso\"}")).path("id").asLong();
        send(post("/api/groups/" + shared + "/invitations"), autore, "{\"nickname\":\"m_arianna\"}").andExpect(status().isOk());
        long invite = json(send(get("/api/groups"), arianna, null)).path("invitations").get(0).path("id").asLong();
        send(post("/api/groups/invitations/" + invite + "/accept"), arianna, null).andExpect(status().isOk());
        long solo = json(send(post("/api/groups"), autore, "{\"name\":\"Gruppo solitario\"}")).path("id").asLong();
        send(post("/api/moderation/users/" + autoreId + "/suspend"), martina, "{\"reason\":\"Recidivo\"}")
                .andExpect(status().isBadRequest());
        send(post("/api/moderation/users/" + autoreId + "/suspend"), martina,
                "{\"reason\":\"Commenti offensivi dopo due sospensioni\"}").andExpect(status().isOk());
        send(get("/api/auth/me"), autore, null).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"m_critico\",\"password\":\"password1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(UserService.PERMANENTLY_SUSPENDED));
        JsonNode groups = json(send(get("/api/groups"), arianna, null)).path("groups");
        assertThat(groups).hasSize(1);
        assertThat(groups.get(0).path("id").asLong()).isEqualTo(shared);
        assertThat(groups.get(0).path("owner").asBoolean()).isTrue();
        assertThat(json(send(get("/api/notifications"), arianna, null)).toString())
                .contains("ora il proprietario è m_arianna");
        send(get("/api/groups/" + solo), martina, null).andExpect(status().isNotFound());
        // l'utente sospeso non è più nominabile né invitabile
        send(post("/api/moderation/moderators"), martina, "{\"nickname\":\"m_critico\"}").andExpect(status().isNotFound());
    }
}
