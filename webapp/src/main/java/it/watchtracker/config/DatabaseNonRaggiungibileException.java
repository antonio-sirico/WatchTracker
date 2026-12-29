package it.watchtracker.config;

/** UC-49.1: all'avvio il database non risponde. */
public class DatabaseNonRaggiungibileException extends RuntimeException {

    public DatabaseNonRaggiungibileException(Throwable cause) {
        super("Database non raggiungibile: avvio interrotto", cause);
    }
}
