package it.watchtracker.group;

import it.watchtracker.catalog.ContentDetail;
import it.watchtracker.catalog.ContentSource;
import it.watchtracker.catalog.ContentType;
import it.watchtracker.library.EpisodeRef;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Richieste e risposte delle API dei gruppi di visione (UC-25–UC-33). */
public final class GroupDtos {

    private GroupDtos() {}

    /* ----------------------------------------------------------------------------- richieste */

    /** UC-25: nome e descrizione; i vincoli sono controllati dal servizio per restituire i messaggi del RAD. */
    public record CreateGroupRequest(String name, String description) {}

    /** UC-26: nickname dell'utente da invitare. */
    public record InviteRequest(String nickname) {}

    /** UC-28: contenuto del catalogo da proporre. */
    public record ProposeRequest(
            @NotNull(message = "Sorgente obbligatoria") ContentSource source,
            @NotBlank(message = "Identificativo obbligatorio") @Size(max = 32) String externalId) {}

    /** UC-31: proposta scelta dal proprietario tra quelle a pari merito. */
    public record ChooseRequest(@NotNull(message = "Scegli una delle proposte") Long proposalId) {}

    /** UC-32: episodi segnati come visti o non visti; addToLibrary è la risposta a UC-32.1 (null se non chiesta). */
    public record ProgressRequest(
            @NotEmpty(message = "Indica almeno un episodio") @Valid List<EpisodeRef> episodes,
            boolean watched,
            Boolean addToLibrary) {}

    /** UC-33: testo del commento. */
    public record CommentRequest(String text) {}

    /* ----------------------------------------------------------------------------- risposte */

    public record GroupSummary(Long id, String name, String description, String ownerNickname, boolean owner,
                               int members, String pollStatus) {}

    public record InvitationDto(Long id, Long groupId, String groupName, String groupDescription,
                                String ownerNickname, Instant createdAt) {}

    public record GroupsOverview(List<GroupSummary> groups, List<InvitationDto> invitations) {}

    public record MemberDto(Long userId, String nickname, boolean owner, Instant joinedAt) {}

    public record PendingInvitationDto(Long id, String nickname, Instant createdAt) {}

    public record PollDto(Long id, String status, Instant openedAt, Instant closedAt, Instant choiceDeadline,
                          String winnerTitle, int totalVotes) {}

    public record ProposalDto(Long id, ContentSource source, String externalId, ContentType type, String title,
                              String posterUrl, String proposer, int votes, boolean votedByMe, boolean tied) {}

    public record GroupTitleDto(Long id, ContentSource source, String externalId, ContentType type, String title,
                                String posterUrl, String commonProgress, Instant addedAt) {}

    public record GroupDetail(Long id, String name, String description, String ownerNickname, boolean owner,
                              List<MemberDto> members, List<PendingInvitationDto> invitations, PollDto poll,
                              List<ProposalDto> proposals, Long myVote, List<GroupTitleDto> titles) {}

    /** UC-29: esito della chiusura (VINCITORE, PAREGGIO, SENZA_VOTI) con il gruppo aggiornato. */
    public record CloseResult(String outcome, String message, GroupDetail group) {}

    public record MemberProgressDto(String nickname, String lastEpisode, int watched) {}

    /** UC-32: contenuto del gruppo con avanzamento personale, di ogni membro e comune. */
    public record TitleDetail(Long groupId, String groupName, GroupTitleDto title, ContentDetail content,
                              String unavailable, List<EpisodeRef> myWatched, boolean inLibrary,
                              List<MemberProgressDto> members, String commonProgress, EpisodeRef commonEpisode,
                              Map<String, Integer> commentCounts) {}

    /** own: commento dell'utente stesso, che non può segnalarlo (UC-34). */
    public record CommentDto(Long id, String author, String text, Instant createdAt, boolean own) {}

    /** UC-33 e UC-33.1: commenti dell'episodio; spoiler se il membro non ha ancora visto l'episodio. */
    public record DiscussionDto(int season, int episode, boolean spoiler, List<CommentDto> comments) {}
}
