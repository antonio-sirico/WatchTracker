package it.watchtracker.moderation;

import java.time.Instant;
import java.util.List;

/** Richieste e risposte dell'area Moderazione (UC-34–UC-42, UC-09). */
public final class ModerationDtos {

    private ModerationDtos() {}

    public record ReportRequest(TargetType targetType, Long targetId, Report.Reason reason, String description) {}

    public record MessageDto(String message) {}

    /** Riga dell'elenco del mockup M8: una per contenuto, con il numero di segnalazioni. */
    public record QueueItem(Long reportId, TargetType targetType, String typeLabel, String author, String reason,
                            String reporter, Instant createdAt, int reports, String examinedBy, String preview) {}

    public record QueueDto(List<QueueItem> items, List<String> autoArchived) {}

    public record ReportLine(Long id, String reporter, String reason, String description, Instant createdAt) {}

    public record SanctionDto(Long id, String type, String typeLabel, String rule, String reason, Instant createdAt,
                              Instant endsAt, String issuedBy, boolean annulled, String contentContext,
                              String contentText, String appealStatus) {}

    /** UC-35 passo 3; readOnly per UC-35.2. */
    public record ReportDetail(Long reportId, TargetType targetType, String typeLabel, Long targetId, Long authorId,
                               String author, String context, String text, Long groupId, List<ReportLine> reports,
                               List<SanctionDto> previous, RulesDto rules, boolean readOnly, String examinedBy,
                               boolean userManager) {}

    public record RemoveRequest(String rule, String reason, String sanction) {}

    public record DecisionRequest(boolean accept, String reason) {}

    public record ReasonRequest(String reason) {}

    public record AppealRequest(String observations) {}

    /** UC-37 passo 1: provvedimento con contenuto rimosso, stato dell'eventuale ricorso e termine. */
    public record AppealView(SanctionDto sanction, Instant deadline, boolean expired, String appealStatus,
                             String observations, String decisionReason) {}

    /** UC-38 passo 1. */
    public record AppealItem(Long id, String author, Long authorId, SanctionDto sanction, String observations,
                             Instant createdAt, List<SanctionDto> previous) {}

    public record ModeratorDto(Long id, String nickname, String role) {}

    public record NominateRequest(String nickname) {}

    public record RulesDto(int number, String text, Instant createdAt) {}

    public record RulesRequest(String text) {}

    /** Scheda di un utente per il gestore utenti (UC-41, UC-42), con le segnalazioni inoltrate. */
    public record UserCard(Long id, String nickname, String role, boolean suspended, Instant suspendedUntil,
                           boolean permanentlySuspended, boolean nicknameChangePending, List<SanctionDto> sanctions,
                           List<ReportLine> forwarded) {}

    /** Segnalazioni di profili inoltrate dai moderatori (UC-36.2). */
    public record ForwardedItem(Long userId, String nickname, String reason, String reporter, Instant createdAt) {}
}
