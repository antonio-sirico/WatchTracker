/* WatchTracker – gruppi di visione (UC-25–UC-33) e notifiche. Usa le funzioni comuni di app.js. */

const POLL_LABEL = { APERTA: 'in corso', PAREGGIO: 'pareggio', CHIUSA: 'chiusa', SENZA_ESITO: 'senza esito' };

const groupsState = {
  overview: null,     // { groups, invitations }
  notifications: [],
  group: null,        // pagina del gruppo aperta
  title: null,        // contenuto del gruppo aperto (UC-32)
  askedLibrary: {},   // UC-32.1: risposta già data per un contenuto, per non chiederla a ogni episodio
  discussion: null,   // { season, episode }
  openSeasons: new Set(),
};

const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`;
const groupLink = (id) => `#/groups/${id}`;

/* ------------------------------------------------------------- notifiche */

async function loadNotifications() {
  if (!state.user) { groupsState.notifications = []; renderNotificationBadge(); return; }
  try {
    groupsState.notifications = await api('/api/notifications');
  } catch { groupsState.notifications = []; }
  renderNotificationBadge();
}

function renderNotificationBadge() {
  const unread = groupsState.notifications.filter((n) => !n.read).length;
  const el = $('#groups-badge');
  el.textContent = unread;
  el.classList.toggle('hidden', !unread);
}

async function markNotificationsRead() {
  try {
    await api('/api/notifications/read', { method: 'POST' });
    groupsState.notifications.forEach((n) => { n.read = true; });
    renderNotificationBadge();
    if (!groupsState.group && state.view === 'groups') renderGroupsHome();
    if (state.view === 'notifications') renderNotificationsPage();
  } catch (err) { toast(err.message, true); }
}

function notificationHtml(n) {
  const href = n.groupId ? groupLink(n.groupId) : n.link;
  return `<li class="${n.read ? '' : 'unread'}">
      ${href ? `<a href="${escapeHtml(href)}">${escapeHtml(n.text)}</a>` : escapeHtml(n.text)}
      ${n.link?.startsWith('#/appeal/') ? `<a class="small-link" href="${escapeHtml(n.link)}">Presenta ricorso o vedi l'esito</a>` : ''}
      <span class="muted">${formatDate(n.createdAt, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</span>
    </li>`;
}

/** Pagina Notifiche: gruppi e moderazione (UC-36 passo 5, UC-37, UC-38 passo 4). */
async function openNotificationsPage() {
  showView('notifications');
  await loadNotifications();
  renderNotificationsPage();
}

function renderNotificationsPage() {
  const notes = groupsState.notifications;
  const unread = notes.some((n) => !n.read);
  $('#notifications-root').innerHTML = `
    <div class="view-head"><h1>Notifiche</h1>
      ${unread ? '<button class="small" id="notifications-read-all">Segna come lette</button>' : ''}</div>
    ${notes.length ? `<ul class="notifications panel">${notes.map(notificationHtml).join('')}</ul>`
      : '<p class="muted">Nessuna notifica.</p>'}`;
  $('#notifications-read-all')?.addEventListener('click', markNotificationsRead);
}

/* ------------------------------------------------------------- routing */

/** #/groups, #/groups/{id}, #/groups/{id}/titles/{titleId} */
function routeGroups(hash) {
  if (hash === '#/notifications') {
    if (!state.user) { showView('search'); openAuth('login'); return true; }
    openNotificationsPage();
    return true;
  }
  const m = /^#\/groups(?:\/(\d+)(?:\/titles\/(\d+))?)?$/.exec(hash);
  if (!m) return false;
  if (!state.user) {
    showView('search');
    openAuth('login');
    return true;
  }
  showView('groups');
  if (m[2]) openGroupTitle(Number(m[1]), Number(m[2]));
  else if (m[1]) openGroup(Number(m[1]));
  else openGroupsHome();
  return true;
}

/* ------------------------------------------------------------- pagina Gruppi */

async function openGroupsHome() {
  groupsState.group = null;
  groupsState.title = null;
  $('#groups-root').innerHTML = '<p class="muted">Caricamento...</p>';
  try {
    const [overview] = await Promise.all([api('/api/groups'), loadNotifications()]);
    groupsState.overview = overview;
    renderGroupsHome();
  } catch (err) {
    $('#groups-root').innerHTML = `<p class="error">${escapeHtml(err.message)}</p>`;
  }
}

function renderGroupsHome() {
  const o = groupsState.overview;
  if (!o) return;
  // qui solo le notifiche dei gruppi; tutte le altre sono nella pagina Notifiche
  const groupNotes = groupsState.notifications.filter((n) => n.groupId);
  const notes = groupNotes.slice(0, 10);
  const unread = groupNotes.some((n) => !n.read);
  $('#groups-root').innerHTML = `
    <div class="view-head groups-head">
      <h1>Gruppi di visione</h1>
      <button class="primary big" id="group-create-open">+ Crea gruppo</button>
    </div>
    <p class="muted intro">Crea un gruppo privato, invita gli amici, proponete e votate cosa guardare insieme.</p>

    ${notes.length ? `
      <section class="panel">
        <div class="panel-head"><h2>Notifiche</h2>
          ${unread ? '<button class="small" id="notifications-read">Segna come lette</button>' : ''}</div>
        <ul class="notifications">${notes.map(notificationHtml).join('')}</ul>
      </section>` : ''}

    ${o.invitations.length ? `
      <section class="panel">
        <h2>Inviti ricevuti</h2>
        <ul class="invitations">${o.invitations.map((i) => `
          <li data-invitation="${i.id}">
            <div class="grow"><strong>${escapeHtml(i.groupName)}</strong>
              <span class="muted">· proprietario: ${escapeHtml(i.ownerNickname)}</span>
              ${i.groupDescription ? `<div class="muted">${escapeHtml(i.groupDescription)}</div>` : ''}</div>
            <button class="small" data-reject>Rifiuta</button>
            <button class="small primary" data-accept>Accetta</button>
          </li>`).join('')}</ul>
      </section>` : ''}

    <section>
      <h2>I tuoi gruppi</h2>
      ${o.groups.length ? `<div class="group-grid">${o.groups.map((g) => `
        <a class="group-card" href="${groupLink(g.id)}">
          <div class="group-card-name">${escapeHtml(g.name)}</div>
          ${g.description ? `<div class="muted">${escapeHtml(g.description)}</div>` : ''}
          <div class="card-meta">
            <span>${plural(g.members, 'membro', 'membri')}</span>
            <span>· ${g.owner ? 'sei il proprietario' : `proprietario: ${escapeHtml(g.ownerNickname)}`}</span>
            ${g.pollStatus === 'APERTA' ? '<span class="pill ok">votazione in corso</span>' : ''}
            ${g.pollStatus === 'PAREGGIO' ? '<span class="pill warn">pareggio</span>' : ''}
          </div>
        </a>`).join('')}</div>`
        : '<p class="muted">Non fai ancora parte di nessun gruppo: creane uno con «Crea gruppo» oppure accetta un invito.</p>'}
    </section>`;

  $('#group-create-open').addEventListener('click', openCreateGroup);
  $('#notifications-read')?.addEventListener('click', markNotificationsRead);
  $$('.invitations li').forEach((li) => {
    const id = Number(li.dataset.invitation);
    $('[data-accept]', li).addEventListener('click', () => answerInvitation(id, true));
    $('[data-reject]', li).addEventListener('click', () => answerInvitation(id, false));
  });
}

/** UC-26 passi 4–5 e UC-26.2. */
async function answerInvitation(id, accept) {
  try {
    if (accept) {
      const group = await api(`/api/groups/invitations/${id}/accept`, { method: 'POST' });
      toast(`Sei entrato nel gruppo «${group.name}»`);
      location.hash = groupLink(group.id);
    } else {
      await api(`/api/groups/invitations/${id}/reject`, { method: 'POST' });
      toast('Invito rifiutato');
      openGroupsHome();
    }
  } catch (err) {
    toast(err.message, true);
    openGroupsHome();
  }
}

/* ------------------------------------------------------------- UC-25 creazione */

function openCreateGroup() {
  const form = $('#group-create-form');
  form.reset();
  showFieldErrors(form, { fields: {} });
  $('#group-create').showModal();
  $('[name=name]', form).focus();
}

async function submitCreateGroup(e) {
  e.preventDefault();
  const form = e.target;
  const body = Object.fromEntries(new FormData(form).entries());
  const fields = {};
  const name = (body.name || '').trim();
  if (name.length < 3 || name.length > 40) fields.name = 'Il nome deve avere da 3 a 40 caratteri';
  if ((body.description || '').trim().length > 300) fields.description = 'La descrizione può avere al massimo 300 caratteri';
  if (Object.keys(fields).length) { showFieldErrors(form, { fields }); return; }
  try {
    const group = await api('/api/groups', { method: 'POST', body });
    $('#group-create').close();
    toast(`Gruppo «${group.name}» creato: ora invita i membri`);
    location.hash = groupLink(group.id);
  } catch (err) {
    showFieldErrors(form, err);
  }
}

/* ------------------------------------------------------------- pagina del gruppo */

async function openGroup(id) {
  groupsState.title = null;
  if (groupsState.group?.id !== id) $('#groups-root').innerHTML = '<p class="muted">Caricamento...</p>';
  try {
    groupsState.group = await api(`/api/groups/${id}`);
    renderGroup();
    loadNotifications();
  } catch (err) {
    groupsState.group = null;
    $('#groups-root').innerHTML = `<p class="error">${escapeHtml(err.message)}</p><p><a href="#/groups">‹ Torna ai gruppi</a></p>`;
  }
}

function setGroup(group) {
  groupsState.group = group;
  renderGroup();
}

function renderGroup() {
  const g = groupsState.group;
  const poll = g.poll;
  const active = poll && (poll.status === 'APERTA' || poll.status === 'PAREGGIO');
  const open = poll?.status === 'APERTA';
  const tie = poll?.status === 'PAREGGIO';
  $('#groups-root').innerHTML = `
    <p><a href="#/groups" class="back-link">‹ Gruppi</a></p>
    <div class="group-layout">
      <aside class="stack-col">
        <section class="panel">
          <h1 class="group-name">${escapeHtml(g.name)}</h1>
          <p class="muted">Gruppo privato · proprietario: ${escapeHtml(g.ownerNickname)}</p>
          ${g.description ? `<p>${escapeHtml(g.description)}</p>` : ''}
          <h3>Membri (${g.members.length})</h3>
          <ul class="members">${g.members.map((m) => `
            <li data-user="${m.userId}">
              <span class="grow">${escapeHtml(m.nickname)}${m.owner ? ' <span class="muted">(proprietario)</span>' : ''}</span>
              ${g.owner && !m.owner ? '<button class="danger small" data-remove-member>Rimuovi</button>' : ''}
            </li>`).join('')}</ul>
          ${g.owner ? `
            <h3>Inviti in attesa</h3>
            ${g.invitations.length ? `<ul class="members">${g.invitations.map((i) => `
              <li data-invitation="${i.id}"><span class="grow">${escapeHtml(i.nickname)}</span>
                <button class="small" data-withdraw>Ritira</button></li>`).join('')}</ul>`
              : '<p class="muted">Nessun invito in attesa</p>'}
            <form id="invite-form" class="invite-form" novalidate>
              <label class="muted" for="invite-nickname">Invita un utente</label>
              <div class="row">
                <input id="invite-nickname" type="text" name="nickname" placeholder="nickname" maxlength="20" autocomplete="off">
                <button type="submit" class="primary">Invita</button>
              </div>
              <p class="error" data-error="nickname"></p>
            </form>`
            : '<button class="danger small" id="leave-group">Esci dal gruppo</button>'}
        </section>
        <section class="panel">
          <h3>Libreria del gruppo</h3>
          ${g.titles.length ? `<ul class="group-titles">${g.titles.map((t) => `
            <li><a href="${groupLink(g.id)}/titles/${t.id}">
              ${posterHtml(t.posterUrl)}
              <span><strong>${escapeHtml(t.title)}</strong>
                <span class="muted">Avanzamento comune: ${escapeHtml(t.commonProgress)}</span></span>
            </a></li>`).join('')}</ul>`
            : '<p class="muted">Ancora nessun contenuto: proponete dei titoli e votate.</p>'}
        </section>
      </aside>

      <section class="panel poll-panel">
        <div class="panel-head">
          <h2>${open ? 'Votazione aperta' : tie ? 'Pareggio' : 'Proposte'}
            ${open ? '<span class="pill ok">in corso</span>' : ''}${tie ? '<span class="pill warn">scelta del proprietario</span>' : ''}</h2>
          ${g.owner && open ? '<button class="primary" id="poll-close">Chiudi votazione</button>' : ''}
          ${g.owner && !active ? '<button class="primary" id="poll-open">Apri votazione</button>' : ''}
        </div>
        ${open ? '<p class="muted">Ogni membro ha un solo voto e può spostarlo o ritirarlo finché la votazione è aperta.</p>' : ''}
        ${tie ? `<p class="warning">${g.owner
          ? `Le proposte evidenziate hanno lo stesso numero di voti: scegli quella del gruppo entro il ${formatDate(poll.choiceDeadline, { day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' })}.`
          : `Pareggio: il proprietario sceglie tra le proposte a pari merito entro il ${formatDate(poll.choiceDeadline, { day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' })}.`}</p>` : ''}
        ${!active && poll?.status === 'CHIUSA' ? `<p class="muted">Ultima votazione: scelto «${escapeHtml(poll.winnerTitle)}».</p>` : ''}
        ${!active && poll?.status === 'SENZA_ESITO' ? '<p class="muted">L\'ultima votazione è rimasta senza esito: le proposte sono state conservate.</p>' : ''}
        ${g.proposals.length ? `<ul class="proposals">${g.proposals.map((p) => `
          <li data-proposal="${p.id}" class="${p.tied ? 'tied' : ''}">
            ${posterHtml(p.posterUrl)}
            <div class="grow">
              <div><strong>${escapeHtml(p.title)}</strong> <span class="muted">proposto da ${escapeHtml(p.proposer)}</span></div>
              <div class="card-meta">${badge(p.type)}${active ? `<span>${plural(p.votes, 'voto', 'voti')}</span>` : ''}</div>
            </div>
            ${open ? (p.votedByMe
              ? '<button class="primary small" data-unvote>Votato ✓ · Ritira voto</button>'
              : '<button class="small" data-vote>Vota</button>') : ''}
            ${tie && g.owner && p.tied ? '<button class="primary small" data-choose>Scegli</button>' : ''}
          </li>`).join('')}</ul>`
          : '<p class="muted">Nessuna proposta: proponi un contenuto del catalogo.</p>'}
        <button class="outline" id="propose-open">+ Proponi un contenuto</button>
        <p class="note">Alla chiusura il contenuto più votato entra nella libreria del gruppo. In caso di pareggio il proprietario sceglie tra le proposte a pari merito entro 48 ore.</p>
      </section>
    </div>`;
  bindGroup();
}

function bindGroup() {
  const g = groupsState.group;
  $('#invite-form')?.addEventListener('submit', inviteMember);
  $('#leave-group')?.addEventListener('click', () => removeMember(state.user.id, true));
  $$('[data-remove-member]').forEach((b) => b.addEventListener('click', () => removeMember(Number(b.closest('li').dataset.user), false)));
  $$('[data-withdraw]').forEach((b) => b.addEventListener('click', () => groupAction(`/api/groups/${g.id}/invitations/${b.closest('li').dataset.invitation}`, 'DELETE', 'Invito ritirato')));
  $$('[data-vote]').forEach((b) => b.addEventListener('click', () => groupAction(`/api/groups/${g.id}/proposals/${b.closest('li').dataset.proposal}/vote`, 'POST', 'Voto registrato')));
  $$('[data-unvote]').forEach((b) => b.addEventListener('click', () => groupAction(`/api/groups/${g.id}/vote`, 'DELETE', 'Voto ritirato')));
  $$('[data-choose]').forEach((b) => b.addEventListener('click', () => chooseWinner(Number(b.closest('li').dataset.proposal))));
  $('#poll-open')?.addEventListener('click', () => groupAction(`/api/groups/${g.id}/poll`, 'POST', 'Votazione aperta: i membri sono stati informati'));
  $('#poll-close')?.addEventListener('click', closePoll);
  $('#propose-open').addEventListener('click', openPropose);
}

async function groupAction(path, method, message) {
  try {
    setGroup(await api(path, { method }));
    if (message) toast(message);
  } catch (err) {
    toast(err.message, true);
    openGroup(groupsState.group.id);
  }
}

/** UC-26 passi 1–3 e UC-26.1. */
async function inviteMember(e) {
  e.preventDefault();
  const form = e.target;
  const nickname = $('[name=nickname]', form).value.trim();
  if (!nickname) { showFieldErrors(form, { fields: { nickname: 'Inserisci il nickname da invitare' } }); return; }
  try {
    setGroup(await api(`/api/groups/${groupsState.group.id}/invitations`, { method: 'POST', body: { nickname } }));
    toast(`Invito inviato a ${nickname}`);
  } catch (err) {
    showFieldErrors(form, err);
  }
}

/** UC-27: rimozione di un membro o uscita dal gruppo, previa conferma. */
async function removeMember(userId, leaving) {
  const g = groupsState.group;
  const member = g.members.find((m) => m.userId === userId);
  const ok = await confirmDialog(
    leaving ? `Uscire dal gruppo «${g.name}»?` : `Rimuovere ${member?.nickname} dal gruppo?`,
    leaving ? 'I tuoi voti nella votazione in corso saranno eliminati e il proprietario sarà informato.'
      : 'I suoi voti nella votazione in corso saranno eliminati e verrà informato.',
    leaving ? 'Esci dal gruppo' : 'Rimuovi', true);
  if (!ok) return;
  try {
    const result = await api(`/api/groups/${g.id}/members/${userId}`, { method: 'DELETE' });
    if (leaving) {
      toast(`Sei uscito dal gruppo «${g.name}»`);
      location.hash = '#/groups';
    } else {
      setGroup(result);
      toast(`${member?.nickname} rimosso dal gruppo`);
    }
  } catch (err) { toast(err.message, true); }
}

/** UC-29 passi 2–4, UC-29.2 e UC-31: conteggio, conferma ed esito. */
async function closePoll() {
  const g = groupsState.group;
  const list = [...g.proposals].sort((a, b) => b.votes - a.votes)
    .map((p) => `<li>${escapeHtml(p.title)}: ${plural(p.votes, 'voto', 'voti')}</li>`).join('');
  const ok = await confirmDialog('Chiudere la votazione?', `<p>Conteggio dei voti:</p><ul>${list}</ul>`, 'Chiudi votazione');
  if (!ok) return;
  try {
    const r = await api(`/api/groups/${g.id}/poll/close`, { method: 'POST' });
    setGroup(r.group);
    showPollOutcome(r);
  } catch (err) { toast(err.message, true); }
}

async function chooseWinner(proposalId) {
  const g = groupsState.group;
  const p = g.proposals.find((x) => x.id === proposalId);
  const ok = await confirmDialog(`Scegliere «${p.title}»?`, 'Il contenuto entrerà nella libreria del gruppo e le proposte saranno svuotate.', 'Scegli');
  if (!ok) return;
  try {
    const r = await api(`/api/groups/${g.id}/poll/choose`, { method: 'POST', body: { proposalId } });
    setGroup(r.group);
    showPollOutcome(r);
  } catch (err) { toast(err.message, true); openGroup(g.id); }
}

function showPollOutcome(r) {
  toast(r.message, r.outcome === 'SENZA_VOTI');
  // UC-29 passo 4: il contenuto scelto con avanzamento e discussione
  if (r.outcome === 'VINCITORE' && r.group.titles.length) {
    location.hash = `${groupLink(r.group.id)}/titles/${r.group.titles[0].id}`;
  }
}

/* ------------------------------------------------------------- UC-28 proposta */

let proposeTimer = null;
let proposeController = null;

function openPropose() {
  $('#propose-input').value = '';
  $('#propose-error').textContent = '';
  $('#propose-status').textContent = 'Scrivi almeno 2 caratteri: i risultati compaiono mentre scrivi.';
  $('#propose-results').innerHTML = '';
  $('#group-propose').showModal();
  $('#propose-input').focus();
}

function scheduleProposeSearch() {
  clearTimeout(proposeTimer);
  proposeTimer = setTimeout(proposeSearch, SEARCH_DELAY_MS);
}

async function proposeSearch() {
  const q = $('#propose-input').value.trim();
  proposeController?.abort();
  $('#propose-error').textContent = '';
  if (q.length < 2) {
    $('#propose-results').innerHTML = '';
    $('#propose-status').textContent = q ? '' : 'Scrivi almeno 2 caratteri: i risultati compaiono mentre scrivi.';
    if (q) $('#propose-error').textContent = MSG.searchMin;
    return;
  }
  const controller = new AbortController();
  proposeController = controller;
  $('#propose-status').textContent = 'Ricerca in corso...';
  try {
    const data = await api(`/api/catalog/search?q=${encodeURIComponent(q)}`, { signal: controller.signal });
    if (controller.signal.aborted) return;
    $('#propose-status').textContent = data.results.length ? data.warnings.join(' ') : MSG.noResults(data.query);
    $('#propose-results').innerHTML = data.results.map((c) => `
      <li data-source="${c.source}" data-id="${escapeHtml(c.externalId)}">
        ${posterHtml(c.posterUrl)}
        <div class="grow"><strong>${escapeHtml(c.title)}</strong>
          <div class="card-meta">${badge(c.type)}${c.year ? `<span>${c.year}</span>` : ''}</div></div>
        <button class="small primary">Proponi</button>
      </li>`).join('');
  } catch (err) {
    if (controller.signal.aborted) return;
    $('#propose-status').textContent = '';
    $('#propose-error').textContent = err.fields?.q || err.message;
  }
}

async function proposeContent(li) {
  const g = groupsState.group;
  try {
    setGroup(await api(`/api/groups/${g.id}/proposals`, { method: 'POST', body: { source: li.dataset.source, externalId: li.dataset.id } }));
    $('#group-propose').close();
    toast('Proposta registrata');
  } catch (err) {
    if (err.status === 409 && err.fields?.proposalId) {
      // UC-28.1: messaggio con il collegamento alla proposta esistente
      $('#propose-error').innerHTML = `${escapeHtml(err.message)}: <a href="#" id="show-proposal">vai alla proposta</a>`;
      $('#show-proposal').addEventListener('click', (e) => {
        e.preventDefault();
        $('#group-propose').close();
        const row = $(`.proposals li[data-proposal="${err.fields.proposalId}"]`);
        row?.scrollIntoView({ behavior: 'smooth', block: 'center' });
        row?.classList.add('flash');
        setTimeout(() => row?.classList.remove('flash'), 1600);
      });
    } else {
      $('#propose-error').textContent = err.message;
    }
  }
}

/* ------------------------------------------------------------- UC-32 avanzamento di gruppo */

async function openGroupTitle(groupId, titleId) {
  $('#groups-root').innerHTML = '<p class="muted">Caricamento...</p>';
  try {
    const t = await api(`/api/groups/${groupId}/titles/${titleId}`);
    setGroupTitle(t);
  } catch (err) {
    $('#groups-root').innerHTML = `<p class="error">${escapeHtml(err.message)}</p><p><a href="${groupLink(groupId)}">‹ Torna al gruppo</a></p>`;
  }
}

function setGroupTitle(t) {
  if (t.content) t.content.seasons = visibleSeasons(t.content.seasons);
  const same = groupsState.title?.title.id === t.title.id && groupsState.title?.groupId === t.groupId;
  if (!same) {
    // all'apertura si mostra la prima stagione con episodi non visti; le altre restano chiuse
    const seen = new Set(t.myWatched.map((w) => episodeKey(w.season, w.episode)));
    const next = t.content?.seasons?.find((s) => s.episodes.some((e) => !seen.has(episodeKey(s.number, e.number))));
    groupsState.openSeasons = new Set(next ? [next.number] : []);
  }
  groupsState.title = t;
  renderGroupTitle();
}

function renderGroupTitle() {
  const t = groupsState.title;
  const c = t.content;
  const isFilm = t.title.source === 'TMDB_MOVIE';
  const seen = new Set(t.myWatched.map((w) => episodeKey(w.season, w.episode)));
  const common = t.commonEpisode ? episodeKey(t.commonEpisode.season, t.commonEpisode.episode) : null;
  const count = (s, e) => t.commentCounts[`${s}:${e}`] || 0;
  $('#groups-root').innerHTML = `
    <p><a href="${groupLink(t.groupId)}" class="back-link">‹ ${escapeHtml(t.groupName)}</a></p>
    <div class="group-title-head">
      ${posterHtml(t.title.posterUrl)}
      <div>
        <h1>${escapeHtml(t.title.title)}</h1>
        <div class="card-meta">${badge(t.title.type)}</div>
        <p class="common">Avanzamento comune: <strong>${escapeHtml(t.commonProgress)}</strong></p>
        <ul class="member-progress">${t.members.map((m) => `
          <li><span>${escapeHtml(m.nickname)}</span><span class="muted">${isFilm ? escapeHtml(m.lastEpisode) : `ultimo visto: ${escapeHtml(m.lastEpisode)}`}</span></li>`).join('')}</ul>
        ${t.inLibrary ? '<p class="muted">L\'avanzamento è registrato anche nella tua libreria personale.</p>'
          : '<p class="muted">Questo contenuto non è nella tua libreria personale.</p>'}
        ${t.unavailable ? `<div class="warning">${escapeHtml(t.unavailable)}</div>` : ''}
      </div>
    </div>
    ${isFilm ? `
      <div class="panel film-progress">
        <label class="film-check"><input type="checkbox" id="group-film" ${seen.has('1:1') ? 'checked' : ''}> Visto</label>
        <button class="small" data-discuss="1:1">💬 Discussione (${count(1, 1)})</button>
      </div>`
    : c?.seasons?.length ? `<div class="seasons">${c.seasons.map((s) => {
        const total = s.episodes.length;
        const watched = s.episodes.filter((e) => seen.has(episodeKey(s.number, e.number))).length;
        return `<details class="season" data-number="${s.number}" ${groupsState.openSeasons.has(s.number) ? 'open' : ''}>
          <summary>
            <input type="checkbox" class="season-check" data-season="${s.number}" ${watched === total ? 'checked' : ''} data-all="${watched === total}" data-partial="${watched > 0 && watched < total}" aria-label="Stagione vista: ${escapeHtml(s.name || `Stagione ${s.number}`)}">
            <span class="grow">${escapeHtml(s.name || `Stagione ${s.number}`)}</span>
            <span class="muted">${watched}/${total} episodi</span>
            <span class="chevron" aria-hidden="true"></span>
          </summary>
          <ul class="episodes">${s.episodes.map((e) => {
            const key = episodeKey(s.number, e.number);
            return `<li class="episode ${seen.has(key) ? 'seen' : ''} ${key === common ? 'common-ep' : ''}">
              <input type="checkbox" class="ep-check" data-season="${s.number}" data-episode="${e.number}" ${seen.has(key) ? 'checked' : ''} aria-label="Visto: S${s.number} E${e.number}">
              ${episodeThumbHtml(e)}
              <span class="num">E${e.number}</span>
              <span class="name">${escapeHtml(e.name || `Episodio ${e.number}`)}${key === common ? ' <span class="pill ok">comune</span>' : ''}</span>
              ${e.airDate ? `<span class="date">${e.airDate === todayIso() ? 'Oggi' : formatDate(e.airDate, { day: 'numeric', month: 'short', year: 'numeric' })}</span>` : ''}
              <button class="small" data-discuss="${key}" title="Discussione dell'episodio">💬 ${count(s.number, e.number)}</button>
            </li>`;
          }).join('')}</ul>
        </details>`;
      }).join('')}</div>`
    : '<p class="muted">Elenco degli episodi non disponibile.</p>'}`;

  $$('.season-check[data-partial="true"]').forEach((cb) => { cb.indeterminate = true; });
  $$('#groups-root .season').forEach((d) => d.addEventListener('toggle', () => {
    if (!d.isConnected) return;
    if (d.open) groupsState.openSeasons.add(Number(d.dataset.number));
    else groupsState.openSeasons.delete(Number(d.dataset.number));
  }));
  $('#group-film')?.addEventListener('change', (e) => {
    const watched = e.target.checked;
    e.target.checked = !watched;
    sendGroupProgress([{ season: 1, episode: 1 }], watched);
  });
  $$('.ep-check').forEach((cb) => cb.addEventListener('change', () => {
    const watched = cb.checked;
    cb.checked = !watched;
    sendGroupProgress([{ season: Number(cb.dataset.season), episode: Number(cb.dataset.episode) }], watched);
  }));
  $$('.season-check').forEach((cb) => cb.addEventListener('click', (e) => {
    e.preventDefault();
    e.stopPropagation();
    const number = Number(cb.dataset.season);
    const season = c.seasons.find((s) => s.number === number);
    const watched = cb.dataset.all !== 'true';
    const episodes = season.episodes
      .filter((ep) => seen.has(episodeKey(number, ep.number)) !== watched)
      .map((ep) => ({ season: number, episode: ep.number }));
    if (episodes.length) sendGroupProgress(episodes, watched);
  }));
  $$('[data-discuss]').forEach((b) => b.addEventListener('click', () => {
    const [season, episode] = b.dataset.discuss.split(':').map(Number);
    openDiscussion(season, episode);
  }));
}

/** UC-32 passi 2–4 e UC-32.1 (la domanda si pone una volta per contenuto). */
async function sendGroupProgress(episodes, watched) {
  const t = groupsState.title;
  const key = `${t.groupId}:${t.title.id}`;
  let addToLibrary = null;
  if (!t.inLibrary && watched) {
    if (!(key in groupsState.askedLibrary)) {
      const answer = await ask({
        title: 'Vuoi aggiungerlo anche alla tua libreria?',
        body: `<p>«${escapeHtml(t.title.title)}» non è nella tua libreria personale. Se lo aggiungi, l'avanzamento registrato nel gruppo sarà riportato anche lì.</p>`,
        actions: [{ label: 'No, solo nel gruppo', value: false }, { label: 'Sì, aggiungilo', value: true, primary: true }],
      });
      if (answer === null) return;
      groupsState.askedLibrary[key] = answer;
    }
    addToLibrary = groupsState.askedLibrary[key];
  }
  try {
    const updated = await api(`/api/groups/${t.groupId}/titles/${t.title.id}/progress`, {
      method: 'POST', body: { episodes, watched, addToLibrary },
    });
    setGroupTitle(updated);
    toast(watched ? (episodes.length === 1 ? 'Episodio segnato come visto' : `${episodes.length} episodi segnati come visti`)
      : (episodes.length === 1 ? 'Episodio segnato come non visto' : `${episodes.length} episodi segnati come non visti`));
    if (addToLibrary && updated.inLibrary) loadLibrary(true);
  } catch (err) { toast(err.message, true); }
}

/* ------------------------------------------------------------- UC-33 discussione */

async function openDiscussion(season, episode) {
  const t = groupsState.title;
  groupsState.discussion = { season, episode };
  const isFilm = t.title.source === 'TMDB_MOVIE';
  $('#discussion-title').textContent = isFilm ? `Discussione: ${t.title.title}` : `Discussione: ${t.title.title} · S${season} E${episode}`;
  $('#discussion-body').innerHTML = '<p class="muted">Caricamento...</p>';
  const form = $('#discussion-form');
  form.reset();
  showFieldErrors(form, { fields: {} });
  $('#group-discussion').showModal();
  try {
    renderDiscussion(await api(`/api/groups/${t.groupId}/titles/${t.title.id}/episodes/${season}/${episode}/comments`));
  } catch (err) {
    $('#discussion-body').innerHTML = `<p class="error">${escapeHtml(err.message)}</p>`;
  }
}

function renderDiscussion(d, reveal = false) {
  const body = $('#discussion-body');
  if (d.spoiler && !reveal) {
    // UC-33.1
    body.innerHTML = `<div class="spoiler">
        <p><strong>Attenzione: possibili spoiler</strong></p>
        <p class="muted">Non hai ancora visto questo episodio. ${plural(d.comments.length, 'commento nascosto', 'commenti nascosti')}.</p>
        <button class="small" id="reveal-comments">Mostra i commenti</button>
      </div>`;
    $('#reveal-comments').addEventListener('click', () => renderDiscussion(d, true));
    return;
  }
  body.innerHTML = d.comments.length ? `<ul class="comments">${d.comments.map((c) => `
      <li><div class="comment-head"><strong>${escapeHtml(c.author)}</strong>
        <span class="muted">${formatDate(c.createdAt, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</span>
        ${c.own ? '' : `<button class="link small" data-report-comment="${c.id}">Segnala</button>`}</div>
        <div class="comment-text">${escapeHtml(c.text)}</div></li>`).join('')}</ul>`
    : '<p class="muted">Ancora nessun commento: scrivi il primo.</p>';
  // UC-34: segnalazione di un commento di un altro membro
  $$('[data-report-comment]', body).forEach((b) => b.addEventListener('click', () =>
    openReport('COMMENTO_EPISODIO', Number(b.dataset.reportComment), `Commento di ${b.closest('li').querySelector('strong').textContent}`)));
}

async function submitComment(e) {
  e.preventDefault();
  const form = e.target;
  const text = $('[name=text]', form).value.trim();
  if (!text || text.length > 1000) {
    showFieldErrors(form, { fields: { text: 'Il commento deve avere da 1 a 1000 caratteri' } });
    return;
  }
  const t = groupsState.title;
  const { season, episode } = groupsState.discussion;
  try {
    const d = await api(`/api/groups/${t.groupId}/titles/${t.title.id}/episodes/${season}/${episode}/comments`, { method: 'POST', body: { text } });
    form.reset();
    showFieldErrors(form, { fields: {} });
    renderDiscussion(d, true);
    t.commentCounts[`${season}:${episode}`] = d.comments.length;
    renderGroupTitle();
  } catch (err) { showFieldErrors(form, err); }
}

/* ------------------------------------------------------------- avvio */

document.addEventListener('DOMContentLoaded', () => {
  $('#group-create-form').addEventListener('submit', submitCreateGroup);
  $('#propose-input').addEventListener('input', scheduleProposeSearch);
  $('#propose-results').addEventListener('click', (e) => {
    const button = e.target.closest('button');
    if (button) proposeContent(button.closest('li'));
  });
  $('#discussion-form').addEventListener('submit', submitComment);
});
