package it.watchtracker.moderation;

/** Oggetto di una segnalazione (RF 7.1): una recensione, un commento a un episodio oppure un profilo. */
public enum TargetType {
    RECENSIONE("Recensione"), COMMENTO_EPISODIO("Commento"), PROFILO("Profilo");

    private final String label;

    TargetType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
