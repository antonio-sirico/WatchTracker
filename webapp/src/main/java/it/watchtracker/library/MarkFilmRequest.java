package it.watchtracker.library;

import it.watchtracker.catalog.ContentSource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Segna un film come visto o non visto; se non è ancora in libreria viene inserito. */
public record MarkFilmRequest(
        @NotNull(message = "Sorgente obbligatoria") ContentSource source,
        @NotBlank(message = "Identificativo obbligatorio") @Size(max = 32) String externalId,
        boolean watched) {}
