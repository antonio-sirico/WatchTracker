package it.watchtracker.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.util.List;

/** Scheda completa di un contenuto (RF 0.4, RF 3.2, RF 3.7). */
public record ContentDetail(
        ContentSource source,
        String externalId,
        ContentType type,
        String title,
        String originalTitle,
        Integer year,
        String posterUrl,
        String overview,
        List<String> genres,
        /** Durata del film oppure durata media di un episodio, in minuti. */
        Integer runtimeMinutes,
        Integer seasonCount,
        Integer episodeCount,
        List<Season> seasons,
        /** Stato grezzo riportato dal catalogo (es. "Ended", "Currently Airing"). */
        String status,
        Continuation continuation) {

    /** Una stagione con tutti gli episodi previsti dal catalogo (RF 3.2). */
    public record Season(int number, String name, int episodeCount, List<Episode> episodes) {}

    /** stillUrl: miniatura dell'episodio (punto 1); null se il catalogo non la fornisce, come Jikan. */
    public record Episode(int number, String name, LocalDate airDate, Integer runtimeMinutes, String stillUrl) {}

    @JsonProperty("sourceName")
    public String sourceName() {
        return source.label();
    }

    /**
     * Episodi già disponibili alla data indicata, oppure null se il numero non è noto. Gli episodi sono
     * in ordine di uscita: dal primo con data futura in poi non sono ancora usciti. Quelli senza data
     * (per esempio gli anime di MyAnimeList) si considerano disponibili.
     */
    public Integer availableEpisodes(LocalDate today) {
        if (listedEpisodes() == 0) {
            return episodeCount;
        }
        int count = 0;
        for (Season s : seasons) {
            for (Episode e : s.episodes()) {
                if (e.airDate() != null && e.airDate().isAfter(today)) {
                    return count;
                }
                count++;
            }
        }
        return count;
    }

    /** Numero totale di episodi effettivamente elencati nelle stagioni. */
    public int listedEpisodes() {
        return seasons.stream().mapToInt(s -> s.episodes().size()).sum();
    }
}
