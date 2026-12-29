package it.watchtracker.moderation;

import it.watchtracker.common.ApiException;
import it.watchtracker.group.GroupService;
import it.watchtracker.mail.EmailService;
import it.watchtracker.moderation.ModerationDtos.AppealItem;
import it.watchtracker.moderation.ModerationDtos.AppealView;
import it.watchtracker.moderation.ModerationDtos.ForwardedItem;
import it.watchtracker.moderation.ModerationDtos.ModeratorDto;
import it.watchtracker.moderation.ModerationDtos.QueueDto;
import it.watchtracker.moderation.ModerationDtos.QueueItem;
import it.watchtracker.moderation.ModerationDtos.ReportDetail;
import it.watchtracker.moderation.ModerationDtos.ReportLine;
import it.watchtracker.moderation.ModerationDtos.RulesDto;
import it.watchtracker.moderation.ModerationDtos.SanctionDto;
import it.watchtracker.moderation.ModerationDtos.UserCard;
import it.watchtracker.notification.NotificationService;
import it.watchtracker.user.User;
import it.watchtracker.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Area Moderazione e gestione degli utenti (RF 7.1–RF 7.13, UC-34–UC-42, UC-09). */
@Service
public class ModerationService {

    public static final String REPORT_SENT = "Grazie, la segnalazione sarà esaminata da un moderatore";
    public static final String ALREADY_REPORTED = "Hai già segnalato questo contenuto";
    public static final String OWN_CONTENT = "Non puoi segnalare un tuo contenuto";
    public static final String CONTENT_GONE = "Il contenuto non è più disponibile";
    public static final String REASON_REQUIRED = "Seleziona il motivo della segnalazione";
    public static final String DESCRIPTION_REQUIRED = "Descrivi il motivo della segnalazione";
    public static final String DESCRIPTION_LENGTH = "La descrizione può avere al massimo 500 caratteri";
    public static final String AUTO_ARCHIVED = "Il contenuto segnalato non è più disponibile: la segnalazione è stata archiviata";
    public static final String IN_EXAM_BY_OTHER = "La segnalazione è in esame da %s: puoi solo consultarla";
    public static final String MOTIVATION_LENGTH = "La motivazione deve avere da 10 a 500 caratteri";
    public static final String RULE_REQUIRED = "Indica la regola violata";
    public static final String SANCTION_REQUIRED = "Seleziona il provvedimento";
    public static final String PROFILE_NOT_REMOVED = "Il profilo non viene rimosso: puoi applicare un provvedimento o inoltrarlo al gestore utenti";
    public static final String APPEAL_SENT = "Il ricorso è stato inviato: riceverai l'esito al più presto";
    public static final String APPEAL_EXPIRED = "Il termine di 7 giorni per presentare ricorso è scaduto";
    public static final String APPEAL_EXISTS = "Hai già presentato ricorso per questo contenuto";
    public static final String OBSERVATIONS_LENGTH = "Le osservazioni devono avere da 10 a 1000 caratteri";
    public static final String APPEAL_DECIDED = "Il ricorso è già stato deciso";
    public static final String NO_ACTIVE_USER = "Nessun utente attivo con questo nickname";
    public static final String ALREADY_MODERATOR = "%s è già moderatore";
    public static final String RULES_NOT_PUBLISHED = "Le regole della community non sono ancora state pubblicate";
    public static final String RULES_LENGTH = "Il testo delle regole deve avere da 50 a 10000 caratteri";
    public static final String RULES_UNCHANGED = "Il testo è identico alla versione corrente: nessuna nuova versione creata";
    public static final String NICKNAME_PENDING = "L'utente ha già un cambio di nickname da completare";
    public static final String MODERATORS_ONLY = "Funzione riservata ai moderatori";
    public static final String MANAGERS_ONLY = "Funzione riservata al gestore utenti";
    public static final String NOT_ON_MANAGER = "Il provvedimento non si applica a un gestore utenti";

    /** RF 7.6: termine per il ricorso. */
    static final Duration APPEAL_WINDOW = Duration.ofDays(7);
    /** UC-35.2: dopo questo tempo senza decisione l'esame si considera abbandonato. */
    static final Duration EXAM_LOCK = Duration.ofMinutes(30);

    private static final EnumSet<Report.Status> OPEN = EnumSet.of(Report.Status.IN_ATTESA, Report.Status.IN_ESAME);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d/M/yyyy HH:mm")
            .withZone(ZoneId.systemDefault());

    private final ReportRepository reports;
    private final SanctionRepository sanctions;
    private final AppealRepository appeals;
    private final RulesRepository rules;
    private final UserRepository users;
    private final ContentResolver contents;
    private final NotificationService notifications;
    private final GroupService groups;
    private final EmailService email;

    public ModerationService(ReportRepository reports, SanctionRepository sanctions, AppealRepository appeals,
                             RulesRepository rules, UserRepository users, ContentResolver contents,
                             NotificationService notifications, GroupService groups, EmailService email) {
        this.reports = reports;
        this.sanctions = sanctions;
        this.appeals = appeals;
        this.rules = rules;
        this.users = users;
        this.contents = contents;
        this.notifications = notifications;
        this.groups = groups;
        this.email = email;
    }

    /* ------------------------------------------------------------------ UC-34 */

    @Transactional
    public String report(User reporter, ModerationDtos.ReportRequest request) {
        if (request.targetType() == null || request.targetId() == null) {
            throw ApiException.notFound(CONTENT_GONE);
        }
        if (request.reason() == null) {
            throw ApiException.badRequest("Dati non validi", "reason", REASON_REQUIRED);
        }
        String description = request.description() == null ? "" : request.description().trim();
        if (description.length() > 500) {
            throw ApiException.badRequest("Dati non validi", "description", DESCRIPTION_LENGTH);
        }
        if (request.reason() == Report.Reason.ALTRO && description.isEmpty()) {
            throw ApiException.badRequest("Dati non validi", "description", DESCRIPTION_REQUIRED);
        }
        reporter.ensureNotSuspended(); // UC-C1
        ContentResolver.Target target = contents.find(request.targetType(), request.targetId())
                .filter(ContentResolver.Target::available)
                .orElseThrow(() -> ApiException.notFound(CONTENT_GONE));
        if (target.author().getId().equals(reporter.getId())) {
            throw ApiException.conflict(OWN_CONTENT);
        }
        if (reports.existsByReporterAndTargetTypeAndTargetId(reporter, target.type(), target.id())) {
            throw ApiException.conflict(ALREADY_REPORTED); // UC-34.1
        }
        reports.save(new Report(reporter, target.type(), target.id(), target.author(), request.reason(),
                description.isEmpty() ? null : description));
        return REPORT_SENT;
    }

    /* ------------------------------------------------------------------ UC-35 */

    /** UC-35 passo 1: una riga per contenuto, dalla segnalazione più vecchia; UC-35.1 per i contenuti spariti. */
    @Transactional
    public QueueDto queue(User moderator) {
        requireModerator(moderator);
        Map<String, List<Report>> byTarget = new LinkedHashMap<>();
        for (Report r : reports.findByStatusInOrderByCreatedAtAscIdAsc(OPEN)) {
            byTarget.computeIfAbsent(r.getTargetType() + ":" + r.getTargetId(), k -> new ArrayList<>()).add(r);
        }
        List<QueueItem> items = new ArrayList<>();
        List<String> archived = new ArrayList<>();
        for (List<Report> group : byTarget.values()) {
            Report first = group.get(0);
            Optional<ContentResolver.Target> target = contents.find(first.getTargetType(), first.getTargetId())
                    .filter(ContentResolver.Target::available);
            if (target.isEmpty()) {
                archiveGone(group, moderator);
                archived.add(first.getTargetType().label() + " di " + first.getAuthor().displayName());
                continue;
            }
            Report lock = activeLock(group);
            items.add(new QueueItem(first.getId(), first.getTargetType(), first.getTargetType().label(),
                    first.getAuthor().displayName(), first.getReason().label(), first.getReporter().displayName(),
                    first.getCreatedAt(), group.size(),
                    lock == null ? null : lock.getExaminedBy().displayName(), preview(target.get().text())));
        }
        return new QueueDto(items, archived);
    }

    /** UC-35 passi 2–3; UC-35.1 e UC-35.2. */
    @Transactional
    public ReportDetail open(User moderator, Long reportId) {
        requireModerator(moderator);
        Report report = openReport(reportId);
        List<Report> group = sameTarget(report);
        ContentResolver.Target target = contents.find(report.getTargetType(), report.getTargetId())
                .filter(ContentResolver.Target::available)
                .orElse(null);
        if (target == null) {
            archiveGone(group, moderator);
            throw new ApiException(HttpStatus.GONE, AUTO_ARCHIVED);
        }
        Report lock = activeLock(group);
        boolean readOnly = lock != null && !lock.getExaminedBy().getId().equals(moderator.getId());
        if (!readOnly) {
            group.forEach(r -> r.examine(moderator));
        }
        List<ReportLine> lines = group.stream().map(ModerationService::line).toList();
        return new ReportDetail(report.getId(), report.getTargetType(), report.getTargetType().label(),
                report.getTargetId(), target.author().getId(), target.author().displayName(), target.context(),
                target.text(), target.groupId(), lines, history(target.author()), currentRules().orElse(null),
                readOnly, readOnly ? lock.getExaminedBy().displayName() : null, moderator.isUserManager());
    }

    /** UC-35 passi 4–5: nessuna violazione. */
    @Transactional
    public String dismiss(User moderator, Long reportId) {
        List<Report> group = decidable(moderator, reportId);
        for (Report r : group) {
            r.archive(Report.Outcome.NESSUNA_VIOLAZIONE, moderator);
            notifications.notify(r.getReporter(), "La tua segnalazione su: " + targetLabel(r)
                    + " è stata esaminata: il moderatore non ha rilevato violazioni", null);
        }
        return "Segnalazione archiviata";
    }

    /** UC-36 (e UC-36.1, UC-36.2). */
    @Transactional
    public String remove(User moderator, Long reportId, ModerationDtos.RemoveRequest request) {
        List<Report> group = decidable(moderator, reportId);
        Report report = group.get(0);
        String rule = request.rule() == null ? "" : request.rule().trim();
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (rule.isEmpty() || rule.length() > 200) {
            throw ApiException.badRequest("Dati non validi", "rule", RULE_REQUIRED);
        }
        if (reason.length() < 10 || reason.length() > 500) {
            throw ApiException.badRequest("Dati non validi", "reason", MOTIVATION_LENGTH);
        }
        Duration suspension;
        Sanction.Type type;
        switch (request.sanction() == null ? "" : request.sanction()) {
            case "NESSUNO" -> { type = Sanction.Type.NESSUNO; suspension = null; }
            case "AVVISO" -> { type = Sanction.Type.AVVISO; suspension = null; }
            case "SOSPENSIONE_24H" -> { type = Sanction.Type.SOSPENSIONE; suspension = Duration.ofHours(24); }
            case "SOSPENSIONE_7G" -> { type = Sanction.Type.SOSPENSIONE; suspension = Duration.ofDays(7); }
            case "SOSPENSIONE_30G" -> { type = Sanction.Type.SOSPENSIONE; suspension = Duration.ofDays(30); }
            default -> throw ApiException.badRequest("Dati non validi", "sanction", SANCTION_REQUIRED);
        }
        ContentResolver.Target target = contents.find(report.getTargetType(), report.getTargetId())
                .filter(ContentResolver.Target::available)
                .orElseThrow(() -> new ApiException(HttpStatus.GONE, AUTO_ARCHIVED));
        User author = target.author();
        if (author.isUserManager()) {
            throw ApiException.conflict(NOT_ON_MANAGER);
        }
        boolean profile = target.type() == TargetType.PROFILO;
        if (profile && type == Sanction.Type.NESSUNO) {
            throw ApiException.conflict(PROFILE_NOT_REMOVED);
        }
        Instant endsAt = suspension == null ? null : Instant.now().plus(suspension);
        Sanction sanction = new Sanction(author, type, rule, reason, endsAt, moderator);
        if (!profile) {
            sanction.setRemovedContent(target.type(), target.id(), target.text(), target.context());
            contents.remove(target.type(), target.id());
        }
        sanctions.save(sanction);
        String extended = "";
        if (endsAt != null) {
            // UC-36.1: resta la data di fine più lontana
            if (author.isSuspended() && author.getSuspendedUntil().isAfter(endsAt)) {
                extended = "; l'utente era già sospeso fino al " + DATE.format(author.getSuspendedUntil())
                        + ", data che resta invariata";
            } else {
                if (author.isSuspended()) {
                    extended = "; la sospensione in corso è stata prolungata";
                }
                author.setSuspendedUntil(endsAt);
            }
        }
        for (Report r : group) {
            r.archive(Report.Outcome.PROVVEDIMENTO, moderator);
            notifications.notify(r.getReporter(), "La tua segnalazione su: " + targetLabel(r)
                    + " è stata accolta: il moderatore è intervenuto", null);
        }
        String what = profile ? "Il tuo profilo è stato segnalato e il moderatore ha applicato un provvedimento"
                : "Il tuo contenuto («" + preview(target.text()) + "») è stato rimosso dalla moderazione";
        String text = what + ". Regola violata: " + rule + ". Motivazione: " + reason
                + ". Provvedimento: " + sanctionText(type, endsAt) + ". Puoi presentare ricorso entro 7 giorni.";
        notifications.notifyWithLink(author, text, "#/appeal/" + sanction.getId());
        boolean sent = mail(author, "WatchTracker: provvedimento della moderazione", text
                + "\n\nPer presentare ricorso: " + EmailService.appUrl() + "/#/appeal/" + sanction.getId()); // UC-36 passo 5
        return (profile ? "Provvedimento registrato" : "Contenuto rimosso e provvedimento registrato") + extended
                + (sent ? "" : "; " + EmailService.NOT_SENT);
    }

    /** UC-36.2: la segnalazione del profilo passa al gestore utenti per UC-41 o UC-42. */
    @Transactional
    public String forward(User moderator, Long reportId) {
        List<Report> group = decidable(moderator, reportId);
        if (group.get(0).getTargetType() != TargetType.PROFILO) {
            throw ApiException.conflict("Si possono inoltrare solo le segnalazioni di un profilo");
        }
        for (Report r : group) {
            r.forward();
            r.archive(Report.Outcome.INOLTRATA, moderator);
        }
        User author = group.get(0).getAuthor();
        notifications.notifyAll(users.findByRoleInOrderByNicknameAsc(EnumSet.of(User.Role.GESTORE_UTENTI)),
                moderator.displayName() + " ha inoltrato la segnalazione del profilo di " + author.getNickname(), null);
        return "Segnalazione inoltrata al gestore utenti";
    }

    /* ------------------------------------------------------------------ UC-37 */

    @Transactional(readOnly = true)
    public AppealView appealView(User user, Long sanctionId) {
        Sanction s = ownSanction(user, sanctionId);
        Optional<Appeal> appeal = appeals.findBySanction(s);
        Instant deadline = s.getCreatedAt().plus(APPEAL_WINDOW);
        return new AppealView(sanctionDto(s), deadline, Instant.now().isAfter(deadline),
                appeal.map(a -> statusLabel(a.getStatus())).orElse(null),
                appeal.map(Appeal::getObservations).orElse(null),
                appeal.map(Appeal::getDecisionReason).orElse(null));
    }

    @Transactional
    public String appeal(User user, Long sanctionId, String observations) {
        Sanction s = ownSanction(user, sanctionId);
        String obs = observations == null ? "" : observations.trim();
        if (obs.length() < 10 || obs.length() > 1000) {
            throw ApiException.badRequest("Dati non validi", "observations", OBSERVATIONS_LENGTH);
        }
        Optional<Appeal> existing = appeals.findBySanction(s);
        if (existing.isPresent()) { // UC-37.1
            throw ApiException.conflict(APPEAL_EXISTS + " (stato: " + statusLabel(existing.get().getStatus()) + ")");
        }
        if (Instant.now().isAfter(s.getCreatedAt().plus(APPEAL_WINDOW))) {
            throw ApiException.conflict(APPEAL_EXPIRED);
        }
        appeals.save(new Appeal(s, obs));
        notifications.notifyAll(users.findByRoleInOrderByNicknameAsc(EnumSet.of(User.Role.GESTORE_UTENTI)),
                user.displayName() + " ha presentato un ricorso", null);
        return APPEAL_SENT;
    }

    /** UC-18.1: provvedimento con cui è stato rimosso un proprio contenuto, per il collegamento al ricorso. */
    @Transactional(readOnly = true)
    public Optional<Long> removalOf(User user, TargetType type, Long targetId) {
        return sanctions.findByUserOrderByCreatedAtDescIdDesc(user).stream()
                .filter(s -> s.getTargetType() == type && targetId.equals(s.getTargetId()) && !s.isAnnulled())
                .map(Sanction::getId)
                .findFirst();
    }

    /* ------------------------------------------------------------------ UC-38 */

    @Transactional(readOnly = true)
    public List<AppealItem> pendingAppeals(User manager) {
        requireManager(manager);
        return appeals.findByStatusOrderByCreatedAtAscIdAsc(Appeal.Status.IN_ATTESA).stream()
                .map(a -> {
                    User author = a.getSanction().getUser();
                    return new AppealItem(a.getId(), author.getNickname(), author.getId(), sanctionDto(a.getSanction()),
                            a.getObservations(), a.getCreatedAt(), history(author).stream()
                                    .filter(h -> !h.id().equals(a.getSanction().getId())).toList());
                })
                .toList();
    }

    @Transactional
    public String decide(User manager, Long appealId, ModerationDtos.DecisionRequest request) {
        requireManager(manager);
        Appeal appeal = appeals.findById(appealId).orElseThrow(() -> ApiException.notFound("Ricorso non trovato"));
        if (appeal.getStatus() != Appeal.Status.IN_ATTESA) {
            throw ApiException.conflict(APPEAL_DECIDED);
        }
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.length() < 10 || reason.length() > 500) {
            throw ApiException.badRequest("Dati non validi", "reason", MOTIVATION_LENGTH);
        }
        Sanction s = appeal.getSanction();
        User author = s.getUser();
        appeal.decide(request.accept(), reason, manager);
        String outcome;
        if (request.accept()) {
            boolean restored = s.getTargetType() == null || contents.restore(s.getTargetType(), s.getTargetId());
            s.annul();
            recomputeSuspension(author);
            outcome = "Il tuo ricorso è stato accolto: "
                    + (restored ? "il contenuto è stato ripristinato" : "il contenuto non può essere ripristinato perché "
                    + "non è più nella tua libreria") // UC-38.1
                    + " e il provvedimento è stato annullato. Motivazione: " + reason;
        } else {
            outcome = "Il tuo ricorso è stato respinto: la decisione del moderatore è confermata. Motivazione: " + reason;
        }
        notifications.notifyWithLink(author, outcome, "#/appeal/" + s.getId());
        notifications.notify(s.getIssuedBy(), "Il ricorso di " + author.displayName() + " contro il tuo provvedimento è stato "
                + (request.accept() ? "accolto" : "respinto") + " dal gestore utenti", null);
        boolean sent = mail(author, "WatchTracker: esito del ricorso", outcome); // UC-38 passo 4
        return (request.accept() ? "Ricorso accolto" : "Ricorso respinto") + (sent ? "" : "; " + EmailService.NOT_SENT);
    }

    /** UC-38 passo 3: la sospensione residua è quella più lontana tra i provvedimenti non annullati. */
    private void recomputeSuspension(User user) {
        Instant now = Instant.now();
        user.setSuspendedUntil(sanctions.findByUserOrderByCreatedAtDescIdDesc(user).stream()
                .filter(x -> !x.isAnnulled() && x.getType() == Sanction.Type.SOSPENSIONE && x.getEndsAt() != null)
                .map(Sanction::getEndsAt)
                .filter(e -> e.isAfter(now))
                .max(Comparator.naturalOrder())
                .orElse(null));
    }

    /* ------------------------------------------------------------------ UC-39 */

    @Transactional(readOnly = true)
    public List<ModeratorDto> moderators(User manager) {
        requireManager(manager);
        return users.findByRoleInOrderByNicknameAsc(EnumSet.of(User.Role.MODERATORE, User.Role.GESTORE_UTENTI))
                .stream()
                .map(u -> new ModeratorDto(u.getId(), u.getNickname(),
                        u.isUserManager() ? "Gestore utenti" : "Moderatore"))
                .toList();
    }

    @Transactional
    public String nominate(User manager, String nickname) {
        requireManager(manager);
        String n = nickname == null ? "" : nickname.trim();
        User user = users.findByNicknameIgnoreCase(n)
                .filter(u -> !u.isPermanentlySuspended())
                .orElseThrow(() -> ApiException.notFound(NO_ACTIVE_USER)); // UC-39.1
        if (user.isModerator()) {
            throw ApiException.conflict(ALREADY_MODERATOR.formatted(user.getNickname()));
        }
        user.setRole(User.Role.MODERATORE);
        notifications.notify(user, "Sei stato nominato moderatore: ora puoi accedere all'area Moderazione", null);
        return user.getNickname() + " è ora moderatore";
    }

    @Transactional
    public String revoke(User manager, Long userId) {
        requireManager(manager);
        User user = users.findById(userId)
                .filter(u -> u.getRole() == User.Role.MODERATORE)
                .orElseThrow(() -> ApiException.notFound("Questo utente non è moderatore"));
        user.setRole(User.Role.UTENTE);
        releaseExams(user);
        notifications.notify(user, "La tua nomina a moderatore è stata revocata", null);
        return "Nomina di " + user.getNickname() + " revocata";
    }

    private void releaseExams(User moderator) {
        reports.findByExaminedByAndStatus(moderator, Report.Status.IN_ESAME).forEach(Report::release);
    }

    /* ------------------------------------------------------------------ UC-09, UC-40 */

    @Transactional(readOnly = true)
    public Optional<RulesDto> currentRules() {
        return rules.findFirstByOrderByNumberDesc().map(r -> new RulesDto(r.getNumber(), r.getText(), r.getCreatedAt()));
    }

    @Transactional
    public RulesDto publishRules(User manager, String text) {
        requireManager(manager);
        String t = text == null ? "" : text.strip();
        if (t.length() < 50 || t.length() > 10000) {
            throw ApiException.badRequest("Dati non validi", "text", RULES_LENGTH);
        }
        Optional<RulesVersion> current = rules.findFirstByOrderByNumberDesc();
        if (current.isPresent() && current.get().getText().equals(t)) {
            throw ApiException.conflict(RULES_UNCHANGED); // UC-40.1
        }
        RulesVersion v = rules.save(new RulesVersion(current.map(RulesVersion::getNumber).orElse(0) + 1, t, manager));
        return new RulesDto(v.getNumber(), v.getText(), v.getCreatedAt());
    }

    /* ------------------------------------------------------------------ UC-41, UC-42 */

    @Transactional(readOnly = true)
    public UserCard userCard(User manager, String nickname) {
        requireManager(manager);
        User user = users.findByNicknameIgnoreCase(nickname == null ? "" : nickname.trim())
                .or(() -> parseHidden(nickname).flatMap(users::findById))
                .orElseThrow(() -> ApiException.notFound("Nessun utente con questo nickname"));
        return card(user);
    }

    @Transactional(readOnly = true)
    public List<ForwardedItem> forwarded(User manager) {
        requireManager(manager);
        return reports.findByForwardedTrueOrderByCreatedAtDesc().stream()
                .filter(r -> !r.getAuthor().isPermanentlySuspended())
                .map(r -> new ForwardedItem(r.getAuthor().getId(), r.getAuthor().getNickname(), r.getReason().label(),
                        r.getReporter().displayName(), r.getCreatedAt()))
                .toList();
    }

    @Transactional
    public String requireNicknameChange(User manager, Long userId, String reason) {
        requireManager(manager);
        User user = target(manager, userId);
        String r = motivation(reason);
        if (user.mustChangeNickname()) {
            throw ApiException.conflict(NICKNAME_PENDING);
        }
        sanctions.save(new Sanction(user, Sanction.Type.CAMBIO_NICKNAME, null, r, null, manager));
        user.requireNicknameChange(r);
        notifications.notify(user, "Il gestore utenti ti ha chiesto di cambiare nickname. Motivazione: " + r
                + ". Al prossimo accesso dovrai sceglierne uno nuovo.", null);
        return "Obbligo di cambio nickname registrato: agli altri utenti ora compare come «" + user.displayName() + "»";
    }

    /** UC-42 (la seconda conferma è chiesta dall'interfaccia, passo 2). */
    @Transactional
    public String suspendPermanently(User manager, Long userId, String reason) {
        requireManager(manager);
        User user = target(manager, userId);
        String r = motivation(reason);
        if (user.isPermanentlySuspended()) {
            throw ApiException.conflict("L'account è già sospeso in modo permanente");
        }
        sanctions.save(new Sanction(user, Sanction.Type.SOSPENSIONE_PERMANENTE, null, r, null, manager));
        if (user.getRole() == User.Role.MODERATORE) {
            user.setRole(User.Role.UTENTE);
            releaseExams(user);
        }
        user.suspendPermanently(); // le sessioni attive non sono più valide (CurrentUser)
        contents.hideReviews(user);
        groups.removeSuspendedUser(user); // anche UC-42.1 e i commenti
        for (Report rep : reports.findByStatusInOrderByCreatedAtAscIdAsc(OPEN)) {
            if (rep.getAuthor().getId().equals(user.getId())) {
                rep.archive(Report.Outcome.GIA_RIMOSSO, manager);
            }
        }
        String text = "Il tuo account è stato sospeso in modo permanente. Motivazione: " + r;
        notifications.notify(user, text, null);
        boolean sent = mail(user, "WatchTracker: sospensione dell'account", text); // UC-42 passo 5
        return "Account di " + user.getNickname() + " sospeso in modo permanente" + (sent ? "" : "; " + EmailService.NOT_SENT);
    }

    private User target(User manager, Long userId) {
        User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("Utente non trovato"));
        if (user.getId().equals(manager.getId()) || user.isUserManager()) {
            throw ApiException.conflict(NOT_ON_MANAGER);
        }
        return user;
    }

    private static String motivation(String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.length() < 10 || r.length() > 500) {
            throw ApiException.badRequest("Dati non validi", "reason", MOTIVATION_LENGTH);
        }
        return r;
    }

    private static Optional<Long> parseHidden(String nickname) {
        if (nickname != null && nickname.trim().matches("utente\\d+")) {
            return Optional.of(Long.parseLong(nickname.trim().substring(6)));
        }
        return Optional.empty();
    }

    private UserCard card(User u) {
        return new UserCard(u.getId(), u.getNickname(), u.getRole().name(), u.isSuspended(),
                u.isSuspended() ? u.getSuspendedUntil() : null, u.isPermanentlySuspended(), u.mustChangeNickname(),
                history(u), reports.findByForwardedTrueAndAuthorOrderByCreatedAtDesc(u).stream()
                        .map(ModerationService::line).toList());
    }

    /* ------------------------------------------------------------------ supporto */

    private void requireModerator(User user) {
        if (!user.isModerator()) {
            throw ApiException.forbidden(MODERATORS_ONLY);
        }
    }

    private void requireManager(User user) {
        if (!user.isUserManager()) {
            throw ApiException.forbidden(MANAGERS_ONLY);
        }
    }

    private Report openReport(Long id) {
        return reports.findById(id)
                .filter(r -> OPEN.contains(r.getStatus()))
                .orElseThrow(() -> ApiException.notFound("La segnalazione è già stata archiviata"));
    }

    private List<Report> sameTarget(Report report) {
        return reports.findByTargetTypeAndTargetIdAndStatusIn(report.getTargetType(), report.getTargetId(), OPEN)
                .stream().sorted(Comparator.comparing(Report::getCreatedAt).thenComparing(Report::getId)).toList();
    }

    /** Segnalazioni su cui il moderatore può decidere: non in esame da un altro (UC-35.2). */
    private List<Report> decidable(User moderator, Long reportId) {
        requireModerator(moderator);
        List<Report> group = sameTarget(openReport(reportId));
        Report lock = activeLock(group);
        if (lock != null && !lock.getExaminedBy().getId().equals(moderator.getId())) {
            throw ApiException.conflict(IN_EXAM_BY_OTHER.formatted(lock.getExaminedBy().displayName()));
        }
        return group;
    }

    private static Report activeLock(List<Report> group) {
        Instant limit = Instant.now().minus(EXAM_LOCK);
        return group.stream()
                .filter(r -> r.getStatus() == Report.Status.IN_ESAME && r.getExaminedBy() != null
                        && r.getExaminedBy().isModerator() && r.getExaminedAt().isAfter(limit))
                .findFirst().orElse(null);
    }

    private void archiveGone(List<Report> group, User moderator) {
        group.forEach(r -> r.archive(Report.Outcome.GIA_RIMOSSO, moderator));
    }

    private List<SanctionDto> history(User user) {
        return sanctions.findByUserOrderByCreatedAtDescIdDesc(user).stream().map(this::sanctionDto).toList();
    }

    private SanctionDto sanctionDto(Sanction s) {
        return new SanctionDto(s.getId(), s.getType().name(), sanctionText(s.getType(), s.getEndsAt()), s.getRule(),
                s.getReason(), s.getCreatedAt(), s.getEndsAt(), s.getIssuedBy().displayName(), s.isAnnulled(),
                s.getContentContext(), s.getContentText(),
                appeals.findBySanction(s).map(a -> statusLabel(a.getStatus())).orElse(null));
    }

    private static ReportLine line(Report r) {
        return new ReportLine(r.getId(), r.getReporter().displayName(), r.getReason().label(), r.getDescription(),
                r.getCreatedAt());
    }

    private static String sanctionText(Sanction.Type type, Instant endsAt) {
        if (type == Sanction.Type.SOSPENSIONE && endsAt != null) {
            return "sospensione fino al " + DATE.format(endsAt);
        }
        return type.label().toLowerCase();
    }

    private static String statusLabel(Appeal.Status status) {
        return switch (status) {
            case IN_ATTESA -> "In attesa";
            case ACCOLTO -> "Accolto";
            case RESPINTO -> "Respinto";
        };
    }

    private String targetLabel(Report r) {
        return r.getTargetType().label().toLowerCase() + " di " + r.getAuthor().displayName();
    }

    private Sanction ownSanction(User user, Long id) {
        return sanctions.findById(id)
                .filter(s -> s.getUser().getId().equals(user.getId()))
                .filter(s -> s.getType() != Sanction.Type.SOSPENSIONE_PERMANENTE)
                .orElseThrow(() -> ApiException.notFound("Provvedimento non trovato"));
    }

    private boolean mail(User to, String subject, String text) {
        return email.send(to.getEmail(), subject, "Ciao " + to.getNickname() + ",\n\n" + text + "\n");
    }

    private static String preview(String text) {
        return text.length() > 120 ? text.substring(0, 117) + "..." : text;
    }
}
