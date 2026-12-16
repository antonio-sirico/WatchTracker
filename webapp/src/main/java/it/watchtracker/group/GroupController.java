package it.watchtracker.group;

import it.watchtracker.group.GroupDtos.CloseResult;
import it.watchtracker.group.GroupDtos.DiscussionDto;
import it.watchtracker.group.GroupDtos.GroupDetail;
import it.watchtracker.group.GroupDtos.GroupsOverview;
import it.watchtracker.group.GroupDtos.TitleDetail;
import it.watchtracker.user.CurrentUser;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Gruppi di visione (UC-25–UC-33), raggiungibili dalla voce «Gruppi» del menu principale. */
@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groups;
    private final CurrentUser currentUser;

    public GroupController(GroupService groups, CurrentUser currentUser) {
        this.groups = groups;
        this.currentUser = currentUser;
    }

    /** Pagina Gruppi: gruppi dell'utente e inviti ricevuti. */
    @GetMapping
    public GroupsOverview overview(HttpSession session) {
        return groups.overview(currentUser.require(session));
    }

    /** UC-25: creazione del gruppo. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupDetail create(@RequestBody GroupDtos.CreateGroupRequest request, HttpSession session) {
        return groups.create(currentUser.require(session), request.name(), request.description());
    }

    @GetMapping("/{id}")
    public GroupDetail get(@PathVariable Long id, HttpSession session) {
        return groups.get(currentUser.require(session), id);
    }

    /** UC-26: invito di un utente. */
    @PostMapping("/{id}/invitations")
    public GroupDetail invite(@PathVariable Long id, @RequestBody GroupDtos.InviteRequest request,
                              HttpSession session) {
        return groups.invite(currentUser.require(session), id, request.nickname());
    }

    /** Ritiro di un invito in attesa da parte del proprietario. */
    @DeleteMapping("/{id}/invitations/{invitationId}")
    public GroupDetail withdrawInvitation(@PathVariable Long id, @PathVariable Long invitationId,
                                          HttpSession session) {
        return groups.withdrawInvitation(currentUser.require(session), id, invitationId);
    }

    /** UC-26 passi 4–5: accettazione dell'invito; restituisce la pagina del gruppo. */
    @PostMapping("/invitations/{invitationId}/accept")
    public GroupDetail accept(@PathVariable Long invitationId, HttpSession session) {
        return groups.answer(currentUser.require(session), invitationId, true).orElseThrow();
    }

    /** UC-26 passo 5: rifiuto dell'invito. */
    @PostMapping("/invitations/{invitationId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable Long invitationId, HttpSession session) {
        groups.answer(currentUser.require(session), invitationId, false);
    }

    /** UC-27: rimozione di un membro da parte del proprietario, oppure uscita (userId = utente stesso). */
    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<GroupDetail> removeMember(@PathVariable Long id, @PathVariable Long userId,
                                                    HttpSession session) {
        return groups.removeMember(currentUser.require(session), id, userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** UC-28: proposta di un contenuto del catalogo. */
    @PostMapping("/{id}/proposals")
    public GroupDetail propose(@PathVariable Long id, @Valid @RequestBody GroupDtos.ProposeRequest request,
                               HttpSession session) {
        return groups.propose(currentUser.require(session), id, request);
    }

    /** UC-29: apertura della votazione. */
    @PostMapping("/{id}/poll")
    public GroupDetail openPoll(@PathVariable Long id, HttpSession session) {
        return groups.openPoll(currentUser.require(session), id);
    }

    /** UC-29: chiusura della votazione. */
    @PostMapping("/{id}/poll/close")
    public CloseResult closePoll(@PathVariable Long id, HttpSession session) {
        return groups.closePoll(currentUser.require(session), id);
    }

    /** UC-31: scelta del proprietario dopo un pareggio. */
    @PostMapping("/{id}/poll/choose")
    public CloseResult choose(@PathVariable Long id, @Valid @RequestBody GroupDtos.ChooseRequest request,
                              HttpSession session) {
        return groups.chooseWinner(currentUser.require(session), id, request.proposalId());
    }

    /** UC-30: voto su una proposta. */
    @PostMapping("/{id}/proposals/{proposalId}/vote")
    public GroupDetail vote(@PathVariable Long id, @PathVariable Long proposalId, HttpSession session) {
        return groups.vote(currentUser.require(session), id, proposalId);
    }

    /** UC-30.1: ritiro del voto. */
    @DeleteMapping("/{id}/vote")
    public GroupDetail withdrawVote(@PathVariable Long id, HttpSession session) {
        return groups.withdrawVote(currentUser.require(session), id);
    }

    /** UC-32: contenuto della libreria del gruppo con l'avanzamento. */
    @GetMapping("/{id}/titles/{titleId}")
    public TitleDetail title(@PathVariable Long id, @PathVariable Long titleId, HttpSession session) {
        return groups.title(currentUser.require(session), id, titleId);
    }

    /** UC-32: aggiornamento dell'avanzamento. */
    @PostMapping("/{id}/titles/{titleId}/progress")
    public TitleDetail progress(@PathVariable Long id, @PathVariable Long titleId,
                                @Valid @RequestBody GroupDtos.ProgressRequest request, HttpSession session) {
        return groups.updateProgress(currentUser.require(session), id, titleId, request);
    }

    /** UC-33: commenti di un episodio. */
    @GetMapping("/{id}/titles/{titleId}/episodes/{season}/{episode}/comments")
    public DiscussionDto discussion(@PathVariable Long id, @PathVariable Long titleId, @PathVariable int season,
                                    @PathVariable int episode, HttpSession session) {
        return groups.discussion(currentUser.require(session), id, titleId, season, episode);
    }

    /** UC-33: nuovo commento. */
    @PostMapping("/{id}/titles/{titleId}/episodes/{season}/{episode}/comments")
    public DiscussionDto comment(@PathVariable Long id, @PathVariable Long titleId, @PathVariable int season,
                                 @PathVariable int episode, @RequestBody GroupDtos.CommentRequest request,
                                 HttpSession session) {
        return groups.comment(currentUser.require(session), id, titleId, season, episode, request.text());
    }
}
