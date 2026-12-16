package it.watchtracker.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import it.watchtracker.FakeCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Scenario 5 del RAD: gruppo di visione dalla creazione alla discussione degli episodi (UC-25–UC-33). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeCatalog.class)
class GroupFlowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JdbcTemplate jdbc;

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

    private long proposal(JsonNode group, String externalId) {
        for (JsonNode p : group.path("proposals")) {
            if (p.path("externalId").asText().equals(externalId)) {
                return p.path("id").asLong();
            }
        }
        throw new AssertionError("proposta " + externalId + " assente");
    }

    @Test
    void watchGroupFromCreationToEpisodeDiscussion() throws Exception {
        MockHttpSession antonio = register("g_antonio");
        MockHttpSession martina = register("g_martina");
        MockHttpSession nicola = register("g_nicola");

        // UC-25: vincoli sul nome, poi creazione con proprietario e primo membro
        send(post("/api/groups"), antonio, "{\"name\":\"ab\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.name").value(GroupService.NAME_LENGTH));
        JsonNode group = json(send(post("/api/groups"), antonio,
                "{\"name\":\"Serate anime\",\"description\":\"Anime del venerdì\"}").andExpect(status().isCreated()));
        long id = group.path("id").asLong();
        assertThat(group.path("owner").asBoolean()).isTrue();
        assertThat(group.path("members")).hasSize(1);
        String base = "/api/groups/" + id;

        // UC-26 e UC-26.1
        send(post(base + "/invitations"), antonio, "{\"nickname\":\"nessuno\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(GroupService.NO_USER));
        send(post(base + "/invitations"), antonio, "{\"nickname\":\"g_antonio\"}")
                .andExpect(jsonPath("$.message").value("g_antonio fa già parte del gruppo"));
        send(post(base + "/invitations"), antonio, "{\"nickname\":\"g_martina\"}").andExpect(status().isOk());
        send(post(base + "/invitations"), antonio, "{\"nickname\":\"G_MARTINA\"}")
                .andExpect(jsonPath("$.message").value("g_martina ha già un invito in attesa"));
        send(post(base + "/invitations"), antonio, "{\"nickname\":\"g_nicola\"}").andExpect(status().isOk());

        long martinaInvite = json(send(get("/api/groups"), martina, null)).path("invitations").get(0).path("id").asLong();
        send(post("/api/groups/invitations/" + martinaInvite + "/accept"), martina, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.members.length()").value(2));
        long nicolaInvite = json(send(get("/api/groups"), nicola, null)).path("invitations").get(0).path("id").asLong();
        send(post("/api/groups/invitations/" + nicolaInvite + "/reject"), nicola, null).andExpect(status().isNoContent());
        // UC-26.2: l'invito non è più valido
        send(post("/api/groups/invitations/" + nicolaInvite + "/accept"), nicola, null).andExpect(status().isGone())
                .andExpect(jsonPath("$.message").value(GroupService.INVITATION_INVALID));
        send(get(base), nicola, null).andExpect(status().isForbidden());
        // il proprietario è informato
        JsonNode notes = json(send(get("/api/notifications"), antonio, null));
        assertThat(notes.toString()).contains("g_martina è entrato").contains("g_nicola ha rifiutato");

        // UC-28 e UC-28.1
        send(post(base + "/proposals"), martina, "{\"source\":\"MAL\",\"externalId\":\"21\"}").andExpect(status().isOk());
        send(post(base + "/proposals"), antonio, "{\"source\":\"MAL\",\"externalId\":\"21\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(GroupService.ALREADY_PROPOSED));
        // UC-29.1: servono due proposte; solo il proprietario apre
        send(post(base + "/poll"), antonio, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(GroupService.TOO_FEW_PROPOSALS));
        group = json(send(post(base + "/proposals"), antonio, "{\"source\":\"MAL\",\"externalId\":\"5114\"}"));
        send(post(base + "/poll"), martina, null).andExpect(status().isForbidden());
        send(post(base + "/poll"), antonio, null).andExpect(status().isOk()).andExpect(jsonPath("$.poll.status").value("APERTA"));
        send(post(base + "/poll"), antonio, null).andExpect(jsonPath("$.message").value(GroupService.POLL_ALREADY_OPEN));

        // UC-29.2: chiusura senza voti, proposte conservate
        send(post(base + "/poll/close"), antonio, null).andExpect(jsonPath("$.outcome").value("SENZA_VOTI"))
                .andExpect(jsonPath("$.group.proposals.length()").value(2));

        // UC-30, UC-30.1 e UC-31: pareggio risolto dal proprietario
        send(post(base + "/poll"), antonio, null).andExpect(status().isOk());
        long onePiece = proposal(group, "21");
        long fma = proposal(group, "5114");
        send(post(base + "/proposals/" + fma + "/vote"), martina, null).andExpect(jsonPath("$.myVote").value(fma));
        send(post(base + "/proposals/" + onePiece + "/vote"), martina, null).andExpect(jsonPath("$.myVote").value(onePiece));
        send(delete(base + "/vote"), martina, null).andExpect(jsonPath("$.myVote").doesNotExist());
        send(post(base + "/proposals/" + fma + "/vote"), martina, null).andExpect(status().isOk());
        send(post(base + "/proposals/" + onePiece + "/vote"), antonio, null).andExpect(status().isOk());
        send(post(base + "/poll/close"), antonio, null).andExpect(jsonPath("$.outcome").value("PAREGGIO"))
                .andExpect(jsonPath("$.group.poll.status").value("PAREGGIO"));
        send(post(base + "/poll"), antonio, null).andExpect(jsonPath("$.message").value(GroupService.POLL_ALREADY_OPEN));
        JsonNode chosen = json(send(post(base + "/poll/choose"), antonio, "{\"proposalId\":" + onePiece + "}"));
        assertThat(chosen.path("outcome").asText()).isEqualTo("VINCITORE");
        assertThat(chosen.path("group").path("proposals")).isEmpty();
        assertThat(chosen.path("group").path("titles")).hasSize(1);
        long title = chosen.path("group").path("titles").get(0).path("id").asLong();
        String titleBase = base + "/titles/" + title;

        // UC-32 e UC-32.1: avanzamento personale, di ciascun membro e comune
        send(post(titleBase + "/progress"), antonio,
                "{\"watched\":true,\"episodes\":[{\"season\":1,\"episode\":1},{\"season\":1,\"episode\":2}]}")
                .andExpect(jsonPath("$.inLibrary").value(false))
                .andExpect(jsonPath("$.commonProgress").value("nessun episodio visto da tutti"));
        send(post(titleBase + "/progress"), martina,
                "{\"watched\":true,\"addToLibrary\":true,\"episodes\":[{\"season\":1,\"episode\":1}]}")
                .andExpect(jsonPath("$.inLibrary").value(true))
                .andExpect(jsonPath("$.commonProgress").value("S1 E1"));
        send(get("/api/library/entry").param("source", "MAL").param("externalId", "21"), martina, null)
                .andExpect(jsonPath("$.status").value("IN_CORSO")).andExpect(jsonPath("$.watchedEpisodes").value(1));
        // un episodio segnato nella libreria personale conta anche nel gruppo
        send(post("/api/library/episodes"), martina,
                "{\"source\":\"MAL\",\"externalId\":\"21\",\"watched\":true,\"episodes\":[{\"season\":1,\"episode\":2}]}")
                .andExpect(status().isOk());
        send(get(titleBase), antonio, null).andExpect(jsonPath("$.commonProgress").value("S1 E2"));

        // UC-33 e UC-33.1: discussione per episodio con avviso spoiler
        send(post(titleBase + "/episodes/1/3/comments"), antonio, "{\"text\":\"   \"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(GroupService.COMMENT_LENGTH));
        send(post(titleBase + "/episodes/1/3/comments"), antonio, "{\"text\":\"Che finale!\"}")
                .andExpect(jsonPath("$.comments[0].author").value("g_antonio"));
        send(get(titleBase + "/episodes/1/3/comments"), martina, null).andExpect(jsonPath("$.spoiler").value(true));
        send(get(titleBase + "/episodes/1/2/comments"), martina, null).andExpect(jsonPath("$.spoiler").value(false));

        // UC-27: il proprietario non esce; un membro esce e il proprietario è informato
        long antonioId = json(send(get("/api/auth/me"), antonio, null)).path("id").asLong();
        long martinaId = json(send(get("/api/auth/me"), martina, null)).path("id").asLong();
        send(delete(base + "/members/" + antonioId), antonio, null).andExpect(status().isConflict());
        send(delete(base + "/members/" + antonioId), martina, null).andExpect(status().isForbidden());
        send(delete(base + "/members/" + martinaId), martina, null).andExpect(status().isNoContent());
        send(get(base), martina, null).andExpect(status().isForbidden());
        send(get(titleBase), antonio, null).andExpect(jsonPath("$.commonProgress").value("S1 E2"))
                .andExpect(jsonPath("$.members.length()").value(1));
        assertThat(json(send(get("/api/notifications"), antonio, null)).toString()).contains("g_martina è uscito");
    }

    @Test
    void tieWithoutChoiceWithin48HoursEndsWithoutResult() throws Exception {
        MockHttpSession owner = register("t_owner");
        MockHttpSession member = register("t_member");
        long id = json(send(post("/api/groups"), owner, "{\"name\":\"Pareggio\"}")).path("id").asLong();
        String base = "/api/groups/" + id;
        send(post(base + "/invitations"), owner, "{\"nickname\":\"t_member\"}").andExpect(status().isOk());
        long invite = json(send(get("/api/groups"), member, null)).path("invitations").get(0).path("id").asLong();
        send(post("/api/groups/invitations/" + invite + "/accept"), member, null).andExpect(status().isOk());
        send(post(base + "/proposals"), owner, "{\"source\":\"MAL\",\"externalId\":\"21\"}").andExpect(status().isOk());
        JsonNode group = json(send(post(base + "/proposals"), member, "{\"source\":\"TMDB_MOVIE\",\"externalId\":\"550\"}"));
        send(post(base + "/poll"), owner, null).andExpect(status().isOk());
        send(post(base + "/proposals/" + proposal(group, "21") + "/vote"), owner, null).andExpect(status().isOk());
        send(post(base + "/proposals/" + proposal(group, "550") + "/vote"), member, null).andExpect(status().isOk());
        send(post(base + "/poll/close"), owner, null).andExpect(jsonPath("$.outcome").value("PAREGGIO"));

        // UC-31.1: trascorse le 48 ore la votazione resta senza esito, le proposte restano e i membri sono informati
        jdbc.update("update group_polls set choice_deadline = ? where group_id = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)), id);
        send(get(base), member, null).andExpect(jsonPath("$.poll.status").value("SENZA_ESITO"))
                .andExpect(jsonPath("$.proposals.length()").value(2));
        assertThat(json(send(get("/api/notifications"), member, null)).toString()).contains("senza esito");
        send(post(base + "/poll/choose"), owner, "{\"proposalId\":" + proposal(group, "21") + "}")
                .andExpect(status().isConflict());
        send(post(base + "/poll"), owner, null).andExpect(jsonPath("$.poll.status").value("APERTA"));
    }
}
