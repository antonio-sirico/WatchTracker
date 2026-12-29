package it.watchtracker.config;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** UC-49.1: messaggio sulla console quando l'avvio si interrompe perché il database non risponde. */
public class DatabaseFailureAnalyzer extends AbstractFailureAnalyzer<DatabaseNonRaggiungibileException> {

    public static final String AZIONE = "Controlla che il database sia avviato e che indirizzo e credenziali in "
            + "application.properties o local.properties siano corretti, poi avvia di nuovo il server.";

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, DatabaseNonRaggiungibileException cause) {
        return new FailureAnalysis(cause.getMessage(), AZIONE, cause);
    }
}
