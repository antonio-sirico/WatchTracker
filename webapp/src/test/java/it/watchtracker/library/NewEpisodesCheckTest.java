package it.watchtracker.library;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.watchtracker.catalog.CatalogService;
import it.watchtracker.catalog.ContentDetail;
import it.watchtracker.catalog.ContentSource;
import it.watchtracker.catalog.ContentType;
import it.watchtracker.catalog.Continuation;
import it.watchtracker.catalog.SearchResponse;
import it.watchtracker.common.ApiException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Punto 8 dei miglioramenti: controllo dei nuovi episodi delle serie non Terminate, a ogni accesso e quando
 * l'utente segna un episodio, con data ed esito salvati sul server per utente e per serie.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(NewEpisodesCheckTest.Catalog.class)
class NewEpisodesCheckTest {

    /** Catalogo finto in cui il numero di episodi di una serie si può cambiare durante il test. */
    @TestConfiguration
    static class Catalog extends CatalogService {
        final Map<String, Integer> episodes = new HashMap<>();
        final Map<String, Continuation> continuation = new HashMap<>();
        final Map<String, Integer> calls = new HashMap<>();
        boolean unavailable;

        Catalog() {
            super(null, null);
        }

        @Bean
        @Primary
        CatalogService checkCatalog() {
            return this;
        }

        @Override
        public SearchResponse search(String query) {
            return new SearchResponse(query, List.of(), List.of());
        }

        @Override
        public ContentDetail detail(ContentSource source, String id) {
            calls.merge(id, 1, Integer::sum);
            if (unavailable || !episodes.containsKey(id)) {
                throw ApiException.notFound("Contenuto non trovato nel catalogo esterno");
            }
            int count = episodes.get(id);
            List<ContentDetail.Episode> list = new ArrayList<>();
            for (int i = 1; i <= count; i++) {
                list.add(new ContentDetail.Episode(i, "Episodio " + i, LocalDate.of(2020, 1, 1).plusWeeks(i), null, null));
            }
            return new ContentDetail(ContentSource.TMDB_TV, id, ContentType.SERIE_TV, "Serie " + id, "Serie " + id,
                    2020, null, "...", List.of("Dramma"), 45, 1, count,
                    List.of(new ContentDetail.Season(1, "Stagione 1", count, list)), "Returning Series",
                    continuation.getOrDefault(id, Continuation.PROSSIMAMENTE));
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private Catalog catalog;

    private static int users;

    @BeforeEach
    void reset() {
        catalog.episodes.clear();
        catalog.continuation.clear();
        catalog.calls.clear();
        catalog.unavailable = false;
    }

    private MockHttpSession register() throws Exception {
        String nickname = "check" + (++users);
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/api/auth/register").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"" + nickname + "\",\"email\":\"" + nickname
                                + "@example.com\",\"password\":\"password1\",\"confirmPassword\":\"password1\"}"))
                .andExpect(status().isCreated());
        return session;
    }

    private void markAll(MockHttpSession session, String id, int count) throws Exception {
        StringBuilder eps = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            eps.append(i > 1 ? "," : "").append("{\"season\":1,\"episode\":").append(i).append('}');
        }
        mvc.perform(post("/api/library/episodes").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"TMDB_TV\",\"externalId\":\"" + id + "\",\"watched\":true,\"episodes\":["
                                + eps + "]}"))
                .andExpect(status().isOk());
    }

    private ResultActions check(MockHttpSession session) throws Exception {
        return mvc.perform(post("/api/library/check-new-episodes").session(session)).andExpect(status().isOk());
    }

    private ResultActions entry(MockHttpSession session, String id) throws Exception {
        return mvc.perform(get("/api/library/entry").session(session).param("source", "TMDB_TV").param("externalId", id))
                .andExpect(status().isOk());
    }

    @Test
    void completedSeriesWithNewEpisodeGoesBackInProgressAndIsNotCheckedAgainTheSameDay() throws Exception {
        MockHttpSession user = register();
        catalog.episodes.put("100", 2);
        markAll(user, "100", 2);
        entry(user, "100").andExpect(jsonPath("$.status").value("COMPLETATO"))
                .andExpect(jsonPath("$.newEpisodes").value(false));

        // nessun episodio nuovo: la serie si interroga, l'esito è negativo
        check(user).andExpect(jsonPath("$.checked").value(1)).andExpect(jsonPath("$.found").value(0));
        // il controllo successivo, non avendo trovato nulla, interroga di nuovo
        check(user).andExpect(jsonPath("$.checked").value(1));

        // esce un nuovo episodio: Completato -> In corso, nuove puntate
        catalog.episodes.put("100", 3);
        check(user).andExpect(jsonPath("$.checked").value(1)).andExpect(jsonPath("$.found").value(1));
        entry(user, "100").andExpect(jsonPath("$.status").value("IN_CORSO"))
                .andExpect(jsonPath("$.newEpisodes").value(true));

        // stessa giornata: l'episodio è già stato trovato, la serie non si interroga più
        int calls = catalog.calls.get("100");
        check(user).andExpect(jsonPath("$.checked").value(0));
        assertThat(catalog.calls.get("100")).isEqualTo(calls);

        // visto il nuovo episodio, non ci sono più nuove puntate
        markAll(user, "100", 3);
        entry(user, "100").andExpect(jsonPath("$.status").value("COMPLETATO"))
                .andExpect(jsonPath("$.newEpisodes").value(false));
    }

    @Test
    void terminatedSeriesAreNeverChecked() throws Exception {
        MockHttpSession user = register();
        catalog.episodes.put("200", 2);
        catalog.continuation.put("200", Continuation.TERMINATA);
        markAll(user, "200", 1);
        int calls = catalog.calls.get("200");
        check(user).andExpect(jsonPath("$.checked").value(0));
        assertThat(catalog.calls.get("200")).isEqualTo(calls);
    }

    @Test
    void abandonedSeriesKeepsItsStatus() throws Exception {
        MockHttpSession user = register();
        catalog.episodes.put("300", 3);
        markAll(user, "300", 1);
        long id = Long.parseLong(entry(user, "300").andReturn().getResponse().getContentAsString()
                .replaceAll("(?s).*?\"id\":(\\d+).*", "$1"));
        mvc.perform(post("/api/library/" + id + "/abandon").session(user)).andExpect(status().isOk());
        catalog.episodes.put("300", 4);
        check(user).andExpect(jsonPath("$.found").value(1));
        entry(user, "300").andExpect(jsonPath("$.status").value("ABBANDONATO"));
    }

    @Test
    void unavailableCatalogLeavesTheSeriesToCheck() throws Exception {
        MockHttpSession user = register();
        catalog.episodes.put("400", 2);
        markAll(user, "400", 2);
        catalog.unavailable = true;
        check(user).andExpect(jsonPath("$.checked").value(0));
        catalog.unavailable = false;
        catalog.episodes.put("400", 3);
        check(user).andExpect(jsonPath("$.found").value(1));
    }

    @Test
    void checkRequiresAuthentication() throws Exception {
        mvc.perform(post("/api/library/check-new-episodes")).andExpect(status().isUnauthorized());
    }
}
