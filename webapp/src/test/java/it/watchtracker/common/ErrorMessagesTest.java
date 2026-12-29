package it.watchtracker.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import it.watchtracker.FakeCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** SDD 3.7.3: messaggi degli errori del framework. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeCatalog.class)
class ErrorMessagesTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void unknownResource() throws Exception {
        mvc.perform(get("/api/risorsa-inesistente"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("La pagina o la risorsa richiesta non esiste"));
    }

    @Test
    void wrongMethod() throws Exception {
        mvc.perform(delete("/api/auth/register"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").value("Operazione non consentita"));
    }

    @Test
    void wrongMediaType() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.message").value("Richiesta non valida"));
    }
}
