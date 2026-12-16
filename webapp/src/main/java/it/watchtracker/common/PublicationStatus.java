package it.watchtracker.common;

/**
 * Stato di una pubblicazione (recensione o commento, classe Pubblicazione del RAD): visibile, rimossa da un
 * moderatore (UC-36, ripristinabile con un ricorso accolto, UC-38) oppure nascosta per la sospensione permanente
 * dell'autore (UC-42).
 */
public enum PublicationStatus {
    VISIBILE, RIMOSSA, NASCOSTA;

    /** Null nelle righe precedenti equivale a VISIBILE. */
    public static boolean visible(PublicationStatus status) {
        return status == null || status == VISIBILE;
    }
}
