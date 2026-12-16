package it.watchtracker.moderation;

import it.watchtracker.common.ApiException;
import it.watchtracker.moderation.ModerationDtos.AppealItem;
import it.watchtracker.moderation.ModerationDtos.AppealView;
import it.watchtracker.moderation.ModerationDtos.ForwardedItem;
import it.watchtracker.moderation.ModerationDtos.MessageDto;
import it.watchtracker.moderation.ModerationDtos.ModeratorDto;
import it.watchtracker.moderation.ModerationDtos.QueueDto;
import it.watchtracker.moderation.ModerationDtos.ReportDetail;
import it.watchtracker.moderation.ModerationDtos.RulesDto;
import it.watchtracker.moderation.ModerationDtos.UserCard;
import it.watchtracker.user.CurrentUser;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** API dell'area Moderazione e gestione degli utenti (UC-34–UC-42) e delle regole della community (UC-09). */
@RestController
public class ModerationController {

    private final ModerationService moderation;
    private final CurrentUser currentUser;

    public ModerationController(ModerationService moderation, CurrentUser currentUser) {
        this.moderation = moderation;
        this.currentUser = currentUser;
    }

    /** UC-09 e UC-09.1: consultabili anche dal visitatore. */
    @GetMapping("/api/rules")
    public RulesDto rules() {
        return moderation.currentRules().orElseThrow(() -> ApiException.notFound(ModerationService.RULES_NOT_PUBLISHED));
    }

    /** UC-34. */
    @PostMapping("/api/reports")
    public MessageDto report(@RequestBody ModerationDtos.ReportRequest request, HttpSession session) {
        return new MessageDto(moderation.report(currentUser.require(session), request));
    }

    /** UC-37 passo 1. */
    @GetMapping("/api/appeals/{sanctionId}")
    public AppealView appealView(@PathVariable Long sanctionId, HttpSession session) {
        return moderation.appealView(currentUser.require(session), sanctionId);
    }

    /** UC-37. */
    @PostMapping("/api/appeals/{sanctionId}")
    public MessageDto appeal(@PathVariable Long sanctionId, @RequestBody ModerationDtos.AppealRequest request,
                             HttpSession session) {
        return new MessageDto(moderation.appeal(currentUser.require(session), sanctionId, request.observations()));
    }

    /** UC-18.1: provvedimento con cui è stato rimosso un proprio contenuto. */
    @GetMapping("/api/appeals/removal")
    public Map<String, Long> removal(@RequestParam TargetType type, @RequestParam Long id, HttpSession session) {
        Long sanction = moderation.removalOf(currentUser.require(session), type, id)
                .orElseThrow(() -> ApiException.notFound("Provvedimento non trovato"));
        return Map.of("sanctionId", sanction);
    }

    /* ---------------------------------------------------------------- moderatori (UC-35, UC-36) */

    @GetMapping("/api/moderation/reports")
    public QueueDto queue(HttpSession session) {
        return moderation.queue(currentUser.require(session));
    }

    @GetMapping("/api/moderation/reports/{id}")
    public ReportDetail open(@PathVariable Long id, HttpSession session) {
        return moderation.open(currentUser.require(session), id);
    }

    @PostMapping("/api/moderation/reports/{id}/dismiss")
    public MessageDto dismiss(@PathVariable Long id, HttpSession session) {
        return new MessageDto(moderation.dismiss(currentUser.require(session), id));
    }

    @PostMapping("/api/moderation/reports/{id}/remove")
    public MessageDto remove(@PathVariable Long id, @RequestBody ModerationDtos.RemoveRequest request,
                             HttpSession session) {
        return new MessageDto(moderation.remove(currentUser.require(session), id, request));
    }

    @PostMapping("/api/moderation/reports/{id}/forward")
    public MessageDto forward(@PathVariable Long id, HttpSession session) {
        return new MessageDto(moderation.forward(currentUser.require(session), id));
    }

    /* ---------------------------------------------------------------- gestore utenti (UC-38–UC-42) */

    @GetMapping("/api/moderation/appeals")
    public List<AppealItem> appeals(HttpSession session) {
        return moderation.pendingAppeals(currentUser.require(session));
    }

    @PostMapping("/api/moderation/appeals/{id}/decision")
    public MessageDto decide(@PathVariable Long id, @RequestBody ModerationDtos.DecisionRequest request,
                             HttpSession session) {
        return new MessageDto(moderation.decide(currentUser.require(session), id, request));
    }

    @GetMapping("/api/moderation/moderators")
    public List<ModeratorDto> moderators(HttpSession session) {
        return moderation.moderators(currentUser.require(session));
    }

    @PostMapping("/api/moderation/moderators")
    public MessageDto nominate(@RequestBody ModerationDtos.NominateRequest request, HttpSession session) {
        return new MessageDto(moderation.nominate(currentUser.require(session), request.nickname()));
    }

    @PostMapping("/api/moderation/moderators/{userId}/revoke")
    public MessageDto revoke(@PathVariable Long userId, HttpSession session) {
        return new MessageDto(moderation.revoke(currentUser.require(session), userId));
    }

    @PostMapping("/api/moderation/rules")
    public RulesDto publishRules(@RequestBody ModerationDtos.RulesRequest request, HttpSession session) {
        return moderation.publishRules(currentUser.require(session), request.text());
    }

    @GetMapping("/api/moderation/users")
    public UserCard user(@RequestParam String nickname, HttpSession session) {
        return moderation.userCard(currentUser.require(session), nickname);
    }

    @GetMapping("/api/moderation/forwarded")
    public List<ForwardedItem> forwarded(HttpSession session) {
        return moderation.forwarded(currentUser.require(session));
    }

    @PostMapping("/api/moderation/users/{id}/nickname-change")
    public MessageDto nicknameChange(@PathVariable Long id, @RequestBody ModerationDtos.ReasonRequest request,
                                     HttpSession session) {
        return new MessageDto(moderation.requireNicknameChange(currentUser.require(session), id, request.reason()));
    }

    @PostMapping("/api/moderation/users/{id}/suspend")
    public MessageDto suspend(@PathVariable Long id, @RequestBody ModerationDtos.ReasonRequest request,
                              HttpSession session) {
        return new MessageDto(moderation.suspendPermanently(currentUser.require(session), id, request.reason()));
    }
}
