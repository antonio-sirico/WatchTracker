package it.watchtracker.group;

import it.watchtracker.catalog.CatalogService;
import it.watchtracker.catalog.ContentDetail;
import it.watchtracker.common.ApiException;
import it.watchtracker.group.GroupDtos.CloseResult;
import it.watchtracker.group.GroupDtos.CommentDto;
import it.watchtracker.group.GroupDtos.DiscussionDto;
import it.watchtracker.group.GroupDtos.GroupDetail;
import it.watchtracker.group.GroupDtos.GroupSummary;
import it.watchtracker.group.GroupDtos.GroupTitleDto;
import it.watchtracker.group.GroupDtos.GroupsOverview;
import it.watchtracker.group.GroupDtos.InvitationDto;
import it.watchtracker.group.GroupDtos.MemberDto;
import it.watchtracker.group.GroupDtos.MemberProgressDto;
import it.watchtracker.group.GroupDtos.PendingInvitationDto;
import it.watchtracker.group.GroupDtos.PollDto;
import it.watchtracker.group.GroupDtos.ProposalDto;
import it.watchtracker.group.GroupDtos.TitleDetail;
import it.watchtracker.library.EpisodeProgress;
import it.watchtracker.library.EpisodeRef;
import it.watchtracker.library.LibraryRepository;
import it.watchtracker.library.LibraryService;
import it.watchtracker.library.MarkEpisodesRequest;
import it.watchtracker.library.MarkFilmRequest;
import it.watchtracker.library.WatchStatus;
import it.watchtracker.notification.NotificationService;
import it.watchtracker.user.User;
import it.watchtracker.user.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gruppi di visione (RF 6.1–RF 6.10, UC-25–UC-33): creazione, inviti, partecipanti, proposte, votazioni,
 * avanzamento comune e discussione per episodio.
 */
@Service
public class GroupService {

    public static final String NAME_LENGTH = "Il nome deve avere da 3 a 40 caratteri";
    public static final String DESCRIPTION_LENGTH = "La descrizione può avere al massimo 300 caratteri";
    public static final String NO_USER = "Nessun utente con questo nickname";
    public static final String ALREADY_MEMBER = "%s fa già parte del gruppo";
    public static final String ALREADY_INVITED = "%s ha già un invito in attesa";
    public static final String INVITATION_INVALID = "Questo invito non è più valido";
    public static final String NOT_MEMBER = "Non fai parte di questo gruppo";
    public static final String OWNER_ONLY = "Solo il proprietario del gruppo può farlo";
    public static final String OWNER_CANNOT_LEAVE = "Il proprietario non può uscire dal gruppo né rimuovere se stesso";
    public static final String ALREADY_PROPOSED = "Questo contenuto è già tra le proposte";
    public static final String POLL_ALREADY_OPEN = "C'è già una votazione aperta: chiudila prima di aprirne un'altra";
    public static final String TOO_FEW_PROPOSALS = "Servono almeno due proposte per aprire una votazione";
    public static final String NO_OPEN_POLL = "Non c'è una votazione aperta";
    public static final String NO_VOTES = "Nessun voto espresso: la votazione resta senza esito";
    public static final String NO_TIE = "Non c'è un pareggio da risolvere";
    public static final String NOT_TIED = "Scegli una delle proposte a pari merito";
    public static final String COMMENT_LENGTH = "Il commento deve avere da 1 a 1000 caratteri";

    /** UC-31: tempo a disposizione del proprietario per scegliere dopo un pareggio. */
    static final Duration CHOICE_WINDOW = Duration.ofHours(48);

    private final WatchGroupRepository groups;
    private final GroupMemberRepository members;
    private final GroupInvitationRepository invitations;
    private final GroupProposalRepository proposals;
    private final GroupPollRepository polls;
    private final GroupVoteRepository votes;
    private final GroupTitleRepository titles;
    private final GroupProgressRepository progress;
    private final EpisodeCommentRepository comments;
    private final UserRepository users;
    private final CatalogService catalog;
    private final LibraryService library;
    private final LibraryRepository libraryEntries;
    private final NotificationService notifications;

    public GroupService(WatchGroupRepository groups, GroupMemberRepository members,
                        GroupInvitationRepository invitations, GroupProposalRepository proposals,
                        GroupPollRepository polls, GroupVoteRepository votes, GroupTitleRepository titles,
                        GroupProgressRepository progress, EpisodeCommentRepository comments, UserRepository users,
                        CatalogService catalog, LibraryService library, LibraryRepository libraryEntries,
                        NotificationService notifications) {
        this.groups = groups;
        this.members = members;
        this.invitations = invitations;
        this.proposals = proposals;
        this.polls = polls;
        this.votes = votes;
        this.titles = titles;
        this.progress = progress;
        this.comments = comments;
        this.users = users;
        this.catalog = catalog;
        this.library = library;
        this.libraryEntries = libraryEntries;
        this.notifications = notifications;
    }

    /* ------------------------------------------------------------------ gruppi e inviti */

    /** Pagina Gruppi: i gruppi di cui l'utente è membro e gli inviti ricevuti in attesa. */
    @Transactional
    public GroupsOverview overview(User user) {
        List<GroupSummary> mine = members.findByUserOrderByJoinedAtDesc(user).stream()
                .map(GroupMember::getGroup)
                .map(g -> {
                    Optional<GroupPoll> poll = currentPoll(g);
                    return new GroupSummary(g.getId(), g.getName(), g.getDescription(), g.getOwner().displayName(),
                            g.isOwner(user), members.findByGroupOrderByJoinedAtAsc(g).size(),
                            poll.map(p -> p.getStatus().name()).orElse(null));
                })
                .toList();
        List<InvitationDto> received = invitations.findByInviteeOrderByCreatedAtDesc(user).stream()
                .map(i -> new InvitationDto(i.getId(), i.getGroup().getId(), i.getGroup().getName(),
                        i.getGroup().getDescription(), i.getGroup().getOwner().displayName(), i.getCreatedAt()))
                .toList();
        return new GroupsOverview(mine, received);
    }

    /** RF 6.1 / UC-25: il gruppo è privato e l'utente ne è proprietario e primo membro. */
    @Transactional
    public GroupDetail create(User user, String name, String description) {
        String n = name == null ? "" : name.trim();
        String d = description == null || description.isBlank() ? null : description.trim();
        Map<String, String> errors = new LinkedHashMap<>();
        if (n.length() < 3 || n.length() > 40) {
            errors.put("name", NAME_LENGTH);
        }
        if (d != null && d.length() > 300) {
            errors.put("description", DESCRIPTION_LENGTH);
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Dati non validi", errors);
        }
        WatchGroup group = groups.save(new WatchGroup(n, d, user));
        members.save(new GroupMember(group, user));
        return detail(group, user);
    }

    @Transactional
    public GroupDetail get(User user, Long groupId) {
        WatchGroup group = memberGroup(user, groupId);
        return detail(group, user);
    }

    /** RF 6.2 / UC-26 passi 1–3 e UC-26.1. */
    @Transactional
    public GroupDetail invite(User owner, Long groupId, String nickname) {
        WatchGroup group = ownedGroup(owner, groupId);
        String nick = nickname == null ? "" : nickname.trim();
        User invitee = users.findByNicknameIgnoreCase(nick)
                .filter(u -> !u.isPermanentlySuspended()) // UC-26 passo 2: utente attivo
                .orElseThrow(() -> ApiException.badRequest(NO_USER, "nickname", NO_USER));
        if (members.existsByGroupAndUser(group, invitee)) {
            String msg = ALREADY_MEMBER.formatted(invitee.getNickname());
            throw ApiException.badRequest(msg, "nickname", msg);
        }
        if (invitations.existsByGroupAndInvitee(group, invitee)) {
            String msg = ALREADY_INVITED.formatted(invitee.getNickname());
            throw ApiException.badRequest(msg, "nickname", msg);
        }
        invitations.save(new GroupInvitation(group, invitee));
        notifications.notify(invitee, owner.displayName() + " ti ha invitato nel gruppo «" + group.getName() + "»",
                null);
        return detail(group, owner);
    }

    /** Il proprietario ritira un invito ancora in attesa (per l'invitato diventa UC-26.2). */
    @Transactional
    public GroupDetail withdrawInvitation(User owner, Long groupId, Long invitationId) {
        WatchGroup group = ownedGroup(owner, groupId);
        invitations.findById(invitationId)
                .filter(i -> i.getGroup().getId().equals(group.getId()))
                .ifPresent(invitations::delete);
        return detail(group, owner);
    }

    /** UC-26 passi 4–5 e UC-26.2: accettato diventa membro, rifiutato viene eliminato; il proprietario è informato. */
    @Transactional
    public Optional<GroupDetail> answer(User user, Long invitationId, boolean accept) {
        GroupInvitation invitation = invitations.findById(invitationId)
                .filter(i -> i.getInvitee().getId().equals(user.getId()))
                .orElseThrow(() -> new ApiException(HttpStatus.GONE, INVITATION_INVALID));
        WatchGroup group = invitation.getGroup();
        invitations.delete(invitation);
        if (!accept) {
            notifications.notify(group.getOwner(), user.displayName() + " ha rifiutato l'invito nel gruppo «"
                    + group.getName() + "»", group.getId());
            return Optional.empty();
        }
        if (!members.existsByGroupAndUser(group, user)) {
            members.save(new GroupMember(group, user));
        }
        notifications.notify(group.getOwner(), user.displayName() + " è entrato nel gruppo «" + group.getName() + "»",
                group.getId());
        return Optional.of(detail(group, user));
    }

    /**
     * RF 6.3, RF 6.10 / UC-27: il proprietario rimuove un membro oppure un membro esce. Si eliminano i voti nella
     * votazione in corso e l'avanzamento nel gruppo; l'altra parte è informata.
     */
    @Transactional
    public Optional<GroupDetail> removeMember(User actor, Long groupId, Long userId) {
        WatchGroup group = memberGroup(actor, groupId);
        boolean leaving = actor.getId().equals(userId);
        if (leaving && group.isOwner(actor)) {
            throw ApiException.conflict(OWNER_CANNOT_LEAVE);
        }
        if (!leaving && !group.isOwner(actor)) {
            throw ApiException.forbidden(OWNER_ONLY);
        }
        if (group.getOwner().getId().equals(userId)) {
            throw ApiException.conflict(OWNER_CANNOT_LEAVE);
        }
        GroupMember member = users.findById(userId)
                .flatMap(u -> members.findByGroupAndUser(group, u))
                .orElseThrow(() -> ApiException.notFound("Il membro non fa più parte del gruppo"));
        User removed = member.getUser();
        currentPoll(group).filter(p -> p.getStatus() != GroupPoll.Status.CHIUSA
                        && p.getStatus() != GroupPoll.Status.SENZA_ESITO)
                .flatMap(p -> votes.findByPollAndUser(p, removed))
                .ifPresent(votes::delete);
        progress.deleteByGroupAndUser(group, removed);
        members.delete(member);
        if (leaving) {
            notifications.notify(group.getOwner(), removed.displayName() + " è uscito dal gruppo «"
                    + group.getName() + "»", group.getId());
            return Optional.empty();
        }
        notifications.notify(removed, "Sei stato rimosso dal gruppo «" + group.getName() + "»", null);
        return Optional.of(detail(group, actor));
    }

    /* ------------------------------------------------------------------ proposte e votazioni */

    /** RF 6.4 / UC-28 e UC-28.1: proposta valida per la votazione in corso o, se chiusa, per la prossima. */
    @Transactional
    public GroupDetail propose(User user, Long groupId, GroupDtos.ProposeRequest request) {
        WatchGroup group = memberGroup(user, groupId);
        user.ensureNotSuspended(); // UC-C1
        Optional<GroupProposal> existing =
                proposals.findByGroupAndSourceAndExternalId(group, request.source(), request.externalId());
        if (existing.isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, ALREADY_PROPOSED,
                    Map.of("proposalId", String.valueOf(existing.get().getId())));
        }
        ContentDetail content = catalog.detail(request.source(), request.externalId());
        proposals.save(new GroupProposal(group, user, content.source(), content.externalId(), content.type(),
                content.title(), content.posterUrl()));
        return detail(group, user);
    }

    /** RF 6.5 / UC-29 passo 1 e UC-29.1: una sola votazione per volta, almeno due proposte; i membri sono informati. */
    @Transactional
    public GroupDetail openPoll(User owner, Long groupId) {
        WatchGroup group = ownedGroup(owner, groupId);
        Optional<GroupPoll> current = currentPoll(group);
        if (current.isPresent() && (current.get().isOpen() || current.get().getStatus() == GroupPoll.Status.PAREGGIO)) {
            throw ApiException.conflict(POLL_ALREADY_OPEN);
        }
        if (proposals.countByGroup(group) < 2) {
            throw ApiException.conflict(TOO_FEW_PROPOSALS);
        }
        polls.save(new GroupPoll(group));
        notifications.notifyAll(otherMembers(group, owner), "Votazione aperta nel gruppo «" + group.getName()
                + "»: vota la proposta che preferisci", group.getId());
        return detail(group, owner);
    }

    /**
     * RF 6.7 / UC-29 passi 2–4: la proposta più votata entra nella libreria del gruppo e le proposte si svuotano.
     * Senza voti la votazione resta senza esito (UC-29.2); con un pareggio il proprietario sceglie entro 48 ore (UC-31).
     */
    @Transactional
    public CloseResult closePoll(User owner, Long groupId) {
        WatchGroup group = ownedGroup(owner, groupId);
        GroupPoll poll = currentPoll(group).filter(GroupPoll::isOpen)
                .orElseThrow(() -> ApiException.conflict(NO_OPEN_POLL));
        Map<Long, Integer> counts = voteCounts(poll);
        if (counts.isEmpty()) {
            poll.closeWithoutResult();
            votes.deleteAll(votes.findByPoll(poll));
            return new CloseResult("SENZA_VOTI", NO_VOTES, detail(group, owner));
        }
        List<Long> top = topProposals(counts);
        if (top.size() > 1) {
            poll.tie(Instant.now().plus(CHOICE_WINDOW));
            return new CloseResult("PAREGGIO", "Pareggio tra " + top.size()
                    + " proposte: scegli quella del gruppo entro 48 ore", detail(group, owner));
        }
        GroupProposal winner = proposals.findById(top.get(0)).orElseThrow();
        String title = selectWinner(group, poll, winner);
        return new CloseResult("VINCITORE", "Il gruppo guarderà «" + title + "»", detail(group, owner));
    }

    /** UC-31: il proprietario sceglie tra le proposte a pari merito; UC-29 riprende dal passo 3. */
    @Transactional
    public CloseResult chooseWinner(User owner, Long groupId, Long proposalId) {
        WatchGroup group = ownedGroup(owner, groupId);
        GroupPoll poll = currentPoll(group).filter(p -> p.getStatus() == GroupPoll.Status.PAREGGIO)
                .orElseThrow(() -> ApiException.conflict(NO_TIE));
        if (!topProposals(voteCounts(poll)).contains(proposalId)) {
            throw ApiException.badRequest(NOT_TIED, "proposalId", NOT_TIED);
        }
        GroupProposal winner = proposals.findById(proposalId).orElseThrow();
        String title = selectWinner(group, poll, winner);
        return new CloseResult("VINCITORE", "Il gruppo guarderà «" + title + "»", detail(group, owner));
    }

    /** RF 6.6 / UC-30: un solo voto per membro, spostato se ne esprime un altro. */
    @Transactional
    public GroupDetail vote(User user, Long groupId, Long proposalId) {
        WatchGroup group = memberGroup(user, groupId);
        user.ensureNotSuspended(); // UC-C1
        GroupPoll poll = currentPoll(group).filter(GroupPoll::isOpen)
                .orElseThrow(() -> ApiException.conflict(NO_OPEN_POLL));
        GroupProposal proposal = proposals.findById(proposalId)
                .filter(p -> p.getGroup().getId().equals(group.getId()))
                .orElseThrow(() -> ApiException.notFound("Proposta non trovata"));
        Optional<GroupVote> mine = votes.findByPollAndUser(poll, user);
        if (mine.isPresent()) {
            mine.get().moveTo(proposal);
        } else {
            votes.save(new GroupVote(poll, proposal, user));
        }
        return detail(group, user);
    }

    /** UC-30.1: ritiro del voto mentre la votazione è aperta. */
    @Transactional
    public GroupDetail withdrawVote(User user, Long groupId) {
        WatchGroup group = memberGroup(user, groupId);
        GroupPoll poll = currentPoll(group).filter(GroupPoll::isOpen)
                .orElseThrow(() -> ApiException.conflict(NO_OPEN_POLL));
        votes.findByPollAndUser(poll, user).ifPresent(votes::delete);
        return detail(group, user);
    }

    /* ------------------------------------------------------------------ avanzamento e discussione */

    /** RF 6.8 / UC-32 passo 1: stagioni ed episodi, avanzamento personale, di ogni membro e comune. */
    @Transactional
    public TitleDetail title(User user, Long groupId, Long titleId) {
        WatchGroup group = memberGroup(user, groupId);
        GroupTitle title = groupTitle(group, titleId);
        ContentDetail content = null;
        String unavailable = null;
        try {
            content = catalog.detail(title.getSource(), title.getExternalId());
        } catch (ApiException e) {
            unavailable = e.getMessage();
        }
        return titleDetail(group, title, user, content, unavailable);
    }

    /**
     * UC-32 passi 2–4 e UC-32.1: l'avanzamento nel gruppo si riflette nella libreria personale se il contenuto vi è
     * presente; se non lo è, il membro sceglie se aggiungerlo con l'avanzamento registrato.
     */
    @Transactional
    public TitleDetail updateProgress(User user, Long groupId, Long titleId, GroupDtos.ProgressRequest request) {
        WatchGroup group = memberGroup(user, groupId);
        GroupTitle title = groupTitle(group, titleId);
        for (EpisodeRef ref : request.episodes()) {
            Optional<GroupProgress> row =
                    progress.findByTitleAndUserAndSeasonAndEpisode(title, user, ref.season(), ref.episode());
            if (request.watched() && row.isEmpty()) {
                progress.save(new GroupProgress(title, user, ref.season(), ref.episode()));
            } else if (!request.watched()) {
                row.ifPresent(progress::delete);
            }
        }
        progress.flush();
        boolean inLibrary = libraryEntries.findByUserAndSourceAndExternalId(user, title.getSource(),
                title.getExternalId()).isPresent();
        if (inLibrary) {
            reflectInLibrary(user, title, request.episodes(), request.watched());
        } else if (Boolean.TRUE.equals(request.addToLibrary())) {
            // UC-32.1 passo 2: il contenuto entra in libreria con tutto l'avanzamento registrato nel gruppo
            List<EpisodeRef> all = progress.findByTitle(title).stream()
                    .filter(p -> p.getUser().getId().equals(user.getId()))
                    .map(p -> new EpisodeRef(p.getSeason(), p.getEpisode()))
                    .toList();
            if (!all.isEmpty()) {
                reflectInLibrary(user, title, all, true);
            } else {
                library.add(user, title.getSource(), title.getExternalId());
            }
        }
        ContentDetail content = null;
        String unavailable = null;
        try {
            content = catalog.detail(title.getSource(), title.getExternalId());
        } catch (ApiException e) {
            unavailable = e.getMessage();
        }
        return titleDetail(group, title, user, content, unavailable);
    }

    /** UC-33 passo 1 e UC-33.1: commenti in ordine cronologico, nascosti se il membro non ha visto l'episodio. */
    @Transactional(readOnly = true)
    public DiscussionDto discussion(User user, Long groupId, Long titleId, int season, int episode) {
        WatchGroup group = memberGroup(user, groupId);
        GroupTitle title = groupTitle(group, titleId);
        boolean seen = watchedBy(title, user).contains(new EpisodeRef(season, episode));
        List<CommentDto> list = comments.findByTitleAndSeasonAndEpisodeOrderByCreatedAtAscIdAsc(title, season, episode)
                .stream()
                .filter(EpisodeComment::isVisible)
                .map(c -> new CommentDto(c.getId(), c.getAuthor().displayName(), c.getText(), c.getCreatedAt(),
                        c.getAuthor().getId().equals(user.getId())))
                .toList();
        return new DiscussionDto(season, episode, !seen && !list.isEmpty(), list);
    }

    /** RF 6.9 / UC-33 passi 2–4: commento di 1–1000 caratteri associato a episodio, gruppo, autore e data. */
    @Transactional
    public DiscussionDto comment(User user, Long groupId, Long titleId, int season, int episode, String text) {
        WatchGroup group = memberGroup(user, groupId);
        GroupTitle title = groupTitle(group, titleId);
        user.ensureNotSuspended(); // UC-C1
        String t = text == null ? "" : text.trim();
        if (t.isEmpty() || t.length() > 1000) {
            throw ApiException.badRequest(COMMENT_LENGTH, "text", COMMENT_LENGTH);
        }
        comments.save(new EpisodeComment(title, season, episode, user, t));
        DiscussionDto d = discussion(user, groupId, titleId, season, episode);
        return new DiscussionDto(d.season(), d.episode(), false, d.comments());
    }

    /* ------------------------------------------------------------------ sospensione permanente */

    /**
     * UC-42 passo 5 e UC-42.1: l'utente sospeso esce da tutti i gruppi; dei gruppi di cui è proprietario la
     * proprietà passa al membro più anziano oppure, se non ci sono altri membri, il gruppo viene eliminato.
     * Si eliminano anche gli inviti ricevuti e si nascondono i suoi commenti agli episodi.
     */
    @Transactional
    public void removeSuspendedUser(User user) {
        for (EpisodeComment c : comments.findByAuthor(user)) {
            if (c.isVisible()) {
                c.setStatus(it.watchtracker.common.PublicationStatus.NASCOSTA);
            }
        }
        invitations.deleteAll(invitations.findByInviteeOrderByCreatedAtDesc(user));
        for (GroupMember membership : members.findByUserOrderByJoinedAtDesc(user)) {
            WatchGroup group = membership.getGroup();
            currentPoll(group).flatMap(p -> votes.findByPollAndUser(p, user)).ifPresent(votes::delete);
            progress.deleteByGroupAndUser(group, user);
            members.delete(membership);
            members.flush();
            if (!group.isOwner(user)) {
                notifications.notifyAll(allMembers(group), user.displayName() + " non fa più parte del gruppo «"
                        + group.getName() + "»", group.getId());
                continue;
            }
            List<GroupMember> others = members.findByGroupOrderByJoinedAtAsc(group);
            if (others.isEmpty()) {
                deleteGroup(group);
            } else {
                User heir = others.get(0).getUser();
                group.setOwner(heir);
                notifications.notifyAll(allMembers(group), "Il proprietario del gruppo «" + group.getName()
                        + "» è stato sospeso: ora il proprietario è " + heir.displayName(), group.getId());
            }
        }
    }

    /** Elimina un gruppo con tutto ciò che contiene (UC-42.1 passo 1). */
    private void deleteGroup(WatchGroup group) {
        for (GroupTitle t : titles.findByGroupOrderByAddedAtDesc(group)) {
            comments.deleteAll(comments.findByTitle(t));
            progress.deleteAll(progress.findByTitle(t));
        }
        for (GroupPoll p : polls.findByGroup(group)) {
            votes.deleteAll(votes.findByPoll(p));
        }
        votes.flush();
        polls.deleteAll(polls.findByGroup(group));
        proposals.deleteAll(proposals.findByGroupOrderByCreatedAtAsc(group));
        titles.deleteAll(titles.findByGroupOrderByAddedAtDesc(group));
        invitations.deleteAll(invitations.findByGroupOrderByCreatedAtAsc(group));
        members.deleteAll(members.findByGroupOrderByJoinedAtAsc(group));
        groups.delete(group);
    }

    /* ------------------------------------------------------------------ supporto */

    private WatchGroup memberGroup(User user, Long groupId) {
        WatchGroup group = groups.findById(groupId).orElseThrow(() -> ApiException.notFound("Gruppo non trovato"));
        if (!members.existsByGroupAndUser(group, user)) {
            throw ApiException.forbidden(NOT_MEMBER);
        }
        expireTie(group);
        return group;
    }

    private WatchGroup ownedGroup(User user, Long groupId) {
        WatchGroup group = memberGroup(user, groupId);
        if (!group.isOwner(user)) {
            throw ApiException.forbidden(OWNER_ONLY);
        }
        return group;
    }

    private GroupTitle groupTitle(WatchGroup group, Long titleId) {
        return titles.findById(titleId)
                .filter(t -> t.getGroup().getId().equals(group.getId()))
                .orElseThrow(() -> ApiException.notFound("Contenuto non presente nella libreria del gruppo"));
    }

    private Optional<GroupPoll> currentPoll(WatchGroup group) {
        return polls.findFirstByGroupOrderByOpenedAtDescIdDesc(group);
    }

    /** UC-31.1: trascorse 48 ore senza scelta, la votazione resta senza esito e le proposte si conservano. */
    private void expireTie(WatchGroup group) {
        currentPoll(group)
                .filter(p -> p.getStatus() == GroupPoll.Status.PAREGGIO && p.getChoiceDeadline() != null
                        && Instant.now().isAfter(p.getChoiceDeadline()))
                .ifPresent(p -> {
                    p.closeWithoutResult();
                    votes.deleteAll(votes.findByPoll(p));
                    notifications.notifyAll(allMembers(group), "La votazione del gruppo «" + group.getName()
                            + "» è rimasta senza esito: il proprietario può riaprirla", group.getId());
                });
    }

    private Map<Long, Integer> voteCounts(GroupPoll poll) {
        Map<Long, Integer> counts = new HashMap<>();
        for (GroupVote v : votes.findByPoll(poll)) {
            counts.merge(v.getProposal().getId(), 1, Integer::sum);
        }
        return counts;
    }

    private static List<Long> topProposals(Map<Long, Integer> counts) {
        int max = counts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        return counts.entrySet().stream().filter(e -> e.getValue() == max && max > 0).map(Map.Entry::getKey)
                .sorted().toList();
    }

    /** UC-29 passo 3: inserisce il vincitore nella libreria del gruppo, svuota le proposte e informa i membri. */
    private String selectWinner(WatchGroup group, GroupPoll poll, GroupProposal winner) {
        if (titles.findByGroupAndSourceAndExternalId(group, winner.getSource(), winner.getExternalId()).isEmpty()) {
            titles.save(new GroupTitle(group, winner));
        }
        String title = winner.getTitle();
        poll.close(title);
        List<GroupProposal> all = proposals.findByGroupOrderByCreatedAtAsc(group);
        for (GroupProposal p : all) {
            votes.deleteAll(votes.findByProposal(p));
        }
        votes.flush();
        proposals.deleteAll(all);
        notifications.notifyAll(allMembers(group), "La votazione del gruppo «" + group.getName()
                + "» è chiusa: guarderete «" + title + "»", group.getId());
        return title;
    }

    private List<User> allMembers(WatchGroup group) {
        return members.findByGroupOrderByJoinedAtAsc(group).stream().map(GroupMember::getUser).toList();
    }

    private List<User> otherMembers(WatchGroup group, User except) {
        return allMembers(group).stream().filter(u -> !u.getId().equals(except.getId())).toList();
    }

    private GroupDetail detail(WatchGroup group, User user) {
        boolean owner = group.isOwner(user);
        List<MemberDto> memberList = members.findByGroupOrderByJoinedAtAsc(group).stream()
                .map(m -> new MemberDto(m.getUser().getId(), m.getUser().displayName(),
                        group.isOwner(m.getUser()), m.getJoinedAt()))
                .toList();
        List<PendingInvitationDto> pending = owner
                ? invitations.findByGroupOrderByCreatedAtAsc(group).stream()
                        .map(i -> new PendingInvitationDto(i.getId(), i.getInvitee().displayName(), i.getCreatedAt()))
                        .toList()
                : List.of();
        Optional<GroupPoll> poll = currentPoll(group);
        boolean active = poll.isPresent() && (poll.get().isOpen() || poll.get().getStatus() == GroupPoll.Status.PAREGGIO);
        Map<Long, Integer> counts = active ? voteCounts(poll.get()) : Map.of();
        List<Long> tied = poll.isPresent() && poll.get().getStatus() == GroupPoll.Status.PAREGGIO
                ? topProposals(counts) : List.of();
        Long myVote = active ? votes.findByPollAndUser(poll.get(), user).map(v -> v.getProposal().getId()).orElse(null)
                : null;
        List<ProposalDto> proposalList = proposals.findByGroupOrderByCreatedAtAsc(group).stream()
                .map(p -> new ProposalDto(p.getId(), p.getSource(), p.getExternalId(), p.getType(), p.getTitle(),
                        p.getPosterUrl(), p.getProposer().displayName(), counts.getOrDefault(p.getId(), 0),
                        p.getId().equals(myVote), tied.contains(p.getId())))
                .toList();
        PollDto pollDto = poll.map(p -> new PollDto(p.getId(), p.getStatus().name(), p.getOpenedAt(), p.getClosedAt(),
                p.getChoiceDeadline(), p.getWinnerTitle(),
                counts.values().stream().mapToInt(Integer::intValue).sum())).orElse(null);
        List<User> groupUsers = allMembers(group);
        List<GroupTitleDto> titleList = titles.findByGroupOrderByAddedAtDesc(group).stream()
                .map(t -> titleDto(t, common(t, groupUsers)))
                .toList();
        return new GroupDetail(group.getId(), group.getName(), group.getDescription(), group.getOwner().displayName(),
                owner, memberList, pending, pollDto, proposalList, myVote, titleList);
    }

    private static GroupTitleDto titleDto(GroupTitle t, Optional<EpisodeRef> common) {
        return new GroupTitleDto(t.getId(), t.getSource(), t.getExternalId(), t.getType(), t.getTitle(),
                t.getPosterUrl(), commonLabel(t, common), t.getAddedAt());
    }

    private static String commonLabel(GroupTitle t, Optional<EpisodeRef> common) {
        if (!t.isSeries()) {
            return common.isPresent() ? "visto da tutti" : "non ancora visto da tutti";
        }
        return common.map(EpisodeRef::toString).orElse("nessun episodio visto da tutti");
    }

    /**
     * Episodi visti da un membro per un contenuto del gruppo: quelli segnati nel gruppo e quelli della libreria
     * personale. Un film visto vale come episodio S1 E1.
     */
    private Set<EpisodeRef> watchedBy(GroupTitle title, User user) {
        Set<EpisodeRef> set = new TreeSet<>();
        progress.findByTitle(title).stream()
                .filter(p -> p.getUser().getId().equals(user.getId()))
                .forEach(p -> set.add(new EpisodeRef(p.getSeason(), p.getEpisode())));
        libraryEntries.findByUserAndSourceAndExternalId(user, title.getSource(), title.getExternalId())
                .ifPresent(entry -> {
                    if (title.isSeries()) {
                        entry.getWatched().stream().map(EpisodeProgress::ref).forEach(set::add);
                    } else if (entry.getStatus() == WatchStatus.COMPLETATO) {
                        set.add(new EpisodeRef(1, 1));
                    }
                });
        return set;
    }

    /** RF 6.8: avanzamento comune, cioè l'ultimo episodio visto da tutti i membri. */
    private Optional<EpisodeRef> common(GroupTitle title, List<User> groupUsers) {
        Set<EpisodeRef> shared = null;
        for (User u : groupUsers) {
            Set<EpisodeRef> w = watchedBy(title, u);
            if (shared == null) {
                shared = new HashSet<>(w);
            } else {
                shared.retainAll(w);
            }
        }
        return shared == null ? Optional.empty() : shared.stream().max(Comparator.naturalOrder());
    }

    private TitleDetail titleDetail(WatchGroup group, GroupTitle title, User user, ContentDetail content,
                                    String unavailable) {
        List<User> groupUsers = allMembers(group);
        List<MemberProgressDto> memberProgress = new ArrayList<>();
        for (User u : groupUsers) {
            Set<EpisodeRef> w = watchedBy(title, u);
            String last = title.isSeries()
                    ? w.stream().max(Comparator.naturalOrder()).map(EpisodeRef::toString).orElse("nessun episodio")
                    : (w.isEmpty() ? "non visto" : "visto");
            memberProgress.add(new MemberProgressDto(u.displayName(), last, w.size()));
        }
        Optional<EpisodeRef> common = common(title, groupUsers);
        Map<String, Integer> counts = comments.findByTitle(title).stream()
                .filter(EpisodeComment::isVisible)
                .collect(Collectors.groupingBy(c -> c.getSeason() + ":" + c.getEpisode(),
                        Collectors.summingInt(c -> 1)));
        boolean inLibrary = libraryEntries.findByUserAndSourceAndExternalId(user, title.getSource(),
                title.getExternalId()).isPresent();
        return new TitleDetail(group.getId(), group.getName(), titleDto(title, common), content, unavailable,
                new ArrayList<>(watchedBy(title, user)), inLibrary, memberProgress,
                commonLabel(title, common), common.orElse(null), counts);
    }

    /** UC-32 passo 3: l'avanzamento si riflette nella libreria personale (include UC-13 / UC-15). */
    private void reflectInLibrary(User user, GroupTitle title, List<EpisodeRef> episodes, boolean watched) {
        if (title.isSeries()) {
            library.markEpisodes(user, new MarkEpisodesRequest(title.getSource(), title.getExternalId(),
                    episodes, watched));
        } else {
            library.markFilm(user, new MarkFilmRequest(title.getSource(), title.getExternalId(), watched));
        }
    }
}
