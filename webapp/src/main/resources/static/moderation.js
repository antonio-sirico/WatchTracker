/*
 * WatchTracker – moderazione e gestione degli utenti (UC-34–UC-42), regole della community (UC-09),
 * cambio nickname obbligatorio (UC-05) e avviso di sospensione (UC-02.3, UC-C1). Usa le funzioni comuni di app.js.
 */

const SANCTION_OPTIONS = [
  ['NESSUNO', 'Nessuno'],
  ['AVVISO', 'Avviso'],
  ['SOSPENSIONE_24H', 'Sospensione di 24 ore'],
  ['SOSPENSIONE_7G', 'Sospensione di 7 giorni'],
  ['SOSPENSIONE_30G', 'Sospensione di 30 giorni'],
];

const modState = {
  report: null,      // contenuto da segnalare: { type, id }
  queue: null,       // elenco delle segnalazioni in attesa
  detail: null,      // segnalazione aperta (UC-35 passo 3)
  removing: false,   // modulo di UC-36 aperto
};

const isModerator = () => state.user && state.user.role && state.user.role !== 'UTENTE';
const isUserManager = () => state.user?.role === 'GESTORE_UTENTI';
const dateTime = (iso) => formatDate(iso, { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/* --------------------------------------------- sessione: ruoli, sospensione, UC-05 */

function renderModerationSession() {
  $$('[data-needs-moderator]').forEach((b) => b.classList.toggle('hidden', !isModerator()));
  // UC-02.3 / UC-C1: avviso con la data di fine e le operazioni non consentite
  const banner = $('#suspension-banner');
  const until = state.user?.suspendedUntil;
  if (until && new Date(until) > new Date()) {
    banner.innerHTML = `<strong>Account sospeso fino al ${dateTime(until)}.</strong>
      Puoi usare libreria, avanzamento, statistiche e backup, ma non puoi pubblicare recensioni e commenti,
      votare, proporre contenuti, seguire utenti e inviare segnalazioni.`;
    banner.classList.remove('hidden');
  } else {
    banner.classList.add('hidden');
  }
  if (state.user?.nicknameChangeReason) openNicknameDialog(state.user.nicknameChangeReason);
}

/** UC-05 passo 1: motivazione del gestore utenti e campo per il nuovo nickname. */
function openNicknameDialog(reason) {
  const dialog = $('#nickname-dialog');
  $('#nickname-reason').textContent = `Motivazione: ${reason}`;
  if (!dialog.open) dialog.showModal();
}

async function submitNickname(e) {
  e.preventDefault();
  const form = e.target;
  const nickname = $('[name=nickname]', form).value.trim();
  if (!/^[A-Za-z0-9._]{3,20}$/.test(nickname)) {
    showFieldErrors(form, { fields: { nickname: 'Il nickname deve avere da 3 a 20 caratteri e può contenere solo lettere, numeri, punto e trattino basso' } });
    return;
  }
  try {
    state.user = await api('/api/auth/me/nickname', { method: 'POST', body: { nickname } });
    form.reset();
    showFieldErrors(form, { fields: {} });
    $('#nickname-dialog').close();
    renderSession();
    toast(`Nickname cambiato in ${state.user.nickname}`);
    await loadLibrary(true);
    route();
    loadNotifications();
  } catch (err) { showFieldErrors(form, err); }
}

/* ------------------------------------------------------------- UC-34 Segnala */

function openReport(type, id, what) {
  if (!state.user) { openAuth('login'); return; }
  modState.report = { type, id };
  const form = $('#report-form');
  form.reset();
  showFieldErrors(form, { fields: {} });
  $('#report-what').textContent = what;
  $('#report-dialog').showModal();
}

async function submitReport(e) {
  e.preventDefault();
  const form = e.target;
  const reason = $('[name=reason]', form).value;
  const description = $('[name=description]', form).value.trim();
  const fields = {};
  if (!reason) fields.reason = 'Seleziona il motivo della segnalazione';
  if (reason === 'ALTRO' && !description) fields.description = 'Descrivi il motivo della segnalazione';
  if (description.length > 500) fields.description = 'La descrizione può avere al massimo 500 caratteri';
  if (Object.keys(fields).length) { showFieldErrors(form, { fields }); return; }
  try {
    const res = await api('/api/reports', {
      method: 'POST',
      body: { targetType: modState.report.type, targetId: modState.report.id, reason, description: description || null },
    });
    $('#report-dialog').close();
    toast(res.message);
  } catch (err) { showFieldErrors(form, err); }
}

/* ------------------------------------------------------------- routing */

/** #/rules, #/appeal/{id}, #/moderation[/sezione[/id]] */
function routeModeration(hash) {
  if (hash === '#/rules') {
    showView('rules');
    openRules();
    return true;
  }
  const appeal = /^#\/appeal\/(\d+)$/.exec(hash);
  if (appeal) {
    if (!state.user) { showView('search'); openAuth('login'); return true; }
    showView('appeal');
    openAppeal(Number(appeal[1]));
    return true;
  }
  const m = /^#\/moderation(?:\/(reports|appeals|moderators|rules|users))?(?:\/([^/]+))?$/.exec(hash);
  if (!m) return false;
  if (!state.user) { showView('search'); openAuth('login'); return true; }
  if (!isModerator()) { location.hash = '#/search'; return true; }
  const section = m[1] || 'reports';
  if (section !== 'reports' && !isUserManager()) { location.hash = '#/moderation'; return true; }
  showView('moderation');
  openModeration(section, m[2] ? decodeURIComponent(m[2]) : null);
  return true;
}

/* ------------------------------------------------------------- UC-09 Regole */

async function openRules() {
  const root = $('#rules-root');
  root.innerHTML = '<p class="muted">Caricamento...</p>';
  try {
    const r = await api('/api/rules');
    root.innerHTML = `
      <div class="view-head"><h1>Regole della community</h1>
        ${isUserManager() ? '<a class="button small" href="#/moderation/rules">Modifica regole</a>' : ''}</div>
      <p class="muted">Versione ${r.number} · aggiornata il ${formatDate(r.createdAt)}</p>
      <div class="panel rules-text">${escapeHtml(r.text)}</div>`;
  } catch (err) {
    // UC-09.1
    root.innerHTML = `<div class="view-head"><h1>Regole della community</h1>
        ${isUserManager() ? '<a class="button small" href="#/moderation/rules">Pubblica le regole</a>' : ''}</div>
      <div class="notice">${escapeHtml(err.message)}</div>`;
  }
}

/* ------------------------------------------------------------- UC-37 Ricorso */

function sanctionBoxHtml(s) {
  return `<div class="panel">
      ${s.contentContext ? `<p class="muted">${escapeHtml(s.contentContext)}</p>
        <div class="reported-content">${escapeHtml(s.contentText)}</div>` : ''}
      <dl class="facts">
        ${s.rule ? `<dt>Regola violata</dt><dd>${escapeHtml(s.rule)}</dd>` : ''}
        <dt>Motivazione</dt><dd>${escapeHtml(s.reason)}</dd>
        <dt>Provvedimento</dt><dd>${escapeHtml(s.typeLabel)}${s.annulled ? ' <span class="pill ok">annullato</span>' : ''}</dd>
        <dt>Data</dt><dd>${dateTime(s.createdAt)} · ${escapeHtml(s.issuedBy)}</dd>
      </dl>
    </div>`;
}

async function openAppeal(sanctionId) {
  const root = $('#appeal-root');
  root.innerHTML = '<p class="muted">Caricamento...</p>';
  let v;
  try {
    v = await api(`/api/appeals/${sanctionId}`);
  } catch (err) {
    root.innerHTML = `<div class="notice">${escapeHtml(err.message)}</div>`;
    return;
  }
  let action;
  if (v.appealStatus) {
    action = `<section class="panel">
        <h2>Il tuo ricorso</h2>
        <p>Stato: <span class="pill ${v.appealStatus === 'Accolto' ? 'ok' : v.appealStatus === 'Respinto' ? 'warn' : ''}">${escapeHtml(v.appealStatus)}</span></p>
        <p class="review-text">${escapeHtml(v.observations)}</p>
        ${v.decisionReason ? `<p><strong>Motivazione del gestore utenti:</strong> ${escapeHtml(v.decisionReason)}</p>` : ''}
      </section>`;
  } else if (v.expired) {
    action = '<div class="notice">Il termine di 7 giorni per presentare ricorso è scaduto</div>';
  } else {
    action = `<form id="appeal-form" class="panel stack" novalidate>
        <h2>Presenta ricorso</h2>
        <p class="muted">Puoi presentare un solo ricorso entro il ${dateTime(v.deadline)}.</p>
        <label>Osservazioni (10–1000 caratteri)
          <textarea name="observations" maxlength="1000" placeholder="Spiega perché ritieni che la decisione vada rivista"></textarea>
        </label>
        <p class="error" data-error="observations"></p>
        <div class="row"><button type="submit" class="primary">Invia ricorso</button></div>
      </form>`;
  }
  root.innerHTML = `
    <div class="view-head"><h1>Provvedimento di moderazione</h1></div>
    ${sanctionBoxHtml(v.sanction)}
    ${action}`;
  $('#appeal-form')?.addEventListener('submit', async (e) => {
    e.preventDefault();
    const form = e.target;
    const observations = $('[name=observations]', form).value.trim();
    if (observations.length < 10 || observations.length > 1000) {
      showFieldErrors(form, { fields: { observations: 'Le osservazioni devono avere da 10 a 1000 caratteri' } });
      return;
    }
    try {
      const res = await api(`/api/appeals/${sanctionId}`, { method: 'POST', body: { observations } });
      toast(res.message);
      openAppeal(sanctionId);
    } catch (err) { showFieldErrors(form, err); }
  });
}

/* ------------------------------------------------------------- area Moderazione */

function moderationTabsHtml(section) {
  const tabs = [['reports', 'Segnalazioni']];
  if (isUserManager()) {
    tabs.push(['appeals', 'Ricorsi'], ['moderators', 'Gestione moderatori'], ['rules', 'Regole'], ['users', 'Utenti']);
  }
  return `<div class="view-head"><h1>Moderazione</h1></div>
    <nav class="subnav">${tabs.map(([k, label]) =>
      `<a href="#/moderation/${k}" class="${k === section ? 'active' : ''}">${label}</a>`).join('')}</nav>
    <div id="moderation-body"><p class="muted">Caricamento...</p></div>`;
}

async function openModeration(section, param) {
  $('#moderation-root').innerHTML = moderationTabsHtml(section);
  try {
    if (section === 'reports') await openReports(param ? Number(param) : null);
    if (section === 'appeals') await openAppeals();
    if (section === 'moderators') await openModerators();
    if (section === 'rules') await openRulesEditor();
    if (section === 'users') await openUsers(param);
  } catch (err) {
    $('#moderation-body').innerHTML = `<p class="error">${escapeHtml(err.message)}</p>`;
  }
}

/* ---------------------------------------------- UC-35 / UC-36 (mockup M8) */

async function openReports(reportId) {
  modState.queue = await api('/api/moderation/reports');
  modState.detail = null;
  modState.removing = false;
  if (reportId) {
    try {
      modState.detail = await api(`/api/moderation/reports/${reportId}`);
    } catch (err) {
      toast(err.message, true); // UC-35.1: archiviata automaticamente
      if (err.status === 410 || err.status === 404) {
        location.hash = '#/moderation/reports';
        return;
      }
    }
  }
  renderReports();
}

function renderReports() {
  const q = modState.queue;
  const d = modState.detail;
  $('#moderation-body').innerHTML = `
    ${q.autoArchived.length ? `<div class="notice">Archiviate automaticamente perché il contenuto non è più disponibile:
      ${q.autoArchived.map(escapeHtml).join(', ')}</div>` : ''}
    <div class="mod-layout">
      <section class="panel">
        <h2>Segnalazioni in attesa (${q.items.length})</h2>
        ${q.items.length ? `<ul class="report-list">${q.items.map((r) => `
          <li class="${d && d.reportId === r.reportId ? 'selected' : ''}">
            <a href="#/moderation/reports/${r.reportId}">
              <div><strong>${escapeHtml(r.typeLabel)}</strong> di ${escapeHtml(r.author)}
                <span class="pill warn">${escapeHtml(r.reason)}</span>
                ${r.examinedBy ? `<span class="pill">in esame: ${escapeHtml(r.examinedBy)}</span>` : ''}</div>
              <div class="muted ellipsis">${escapeHtml(r.preview)}</div>
              <div class="muted">segnalata da ${escapeHtml(r.reporter)} · ${formatDate(r.createdAt, { day: 'numeric', month: 'short' })}
                · ${plural(r.reports, 'segnalazione', 'segnalazioni')}</div>
            </a>
          </li>`).join('')}</ul>` : '<p class="muted">Nessuna segnalazione in attesa.</p>'}
      </section>
      <section class="panel" id="report-detail">
        ${d ? reportDetailHtml(d) : '<p class="muted">Seleziona una segnalazione dall\'elenco per esaminarla.</p>'}
      </section>
    </div>`;
  if (d) bindReportDetail(d);
}

function reportDetailHtml(d) {
  const profile = d.targetType === 'PROFILO';
  const previous = d.previous.filter((s) => !s.annulled);
  return `
    <h2>Dettaglio segnalazione #${d.reportId}</h2>
    ${d.readOnly ? `<div class="notice">La segnalazione è in esame da ${escapeHtml(d.examinedBy)}: puoi solo consultarla</div>` : ''}
    <p class="muted">${escapeHtml(d.context)}</p>
    <div class="reported-content">${escapeHtml(d.text)}</div>
    ${profile ? `<p><a href="#/u/${encodeURIComponent(d.author)}">Apri il profilo</a></p>` : ''}
    <h3>Segnalazioni su questo contenuto (${d.reports.length})</h3>
    <ul class="plain">${d.reports.map((r) => `<li><span class="pill warn">${escapeHtml(r.reason)}</span>
        ${escapeHtml(r.reporter)} · ${dateTime(r.createdAt)}
        ${r.description ? `<div class="muted">${escapeHtml(r.description)}</div>` : ''}</li>`).join('')}</ul>
    <h3>Precedenti dell'autore</h3>
    ${previous.length ? `<ul class="plain">${previous.map((s) => `<li>${escapeHtml(s.typeLabel)}
        <span class="muted">· ${formatDate(s.createdAt)}${s.rule ? ` · ${escapeHtml(s.rule)}` : ''}</span></li>`).join('')}</ul>`
      : '<p class="muted">Nessun provvedimento precedente.</p>'}
    <details><summary>Regole della community</summary>
      ${d.rules ? `<div class="rules-text">${escapeHtml(d.rules.text)}</div>` : '<p class="muted">Le regole della community non sono ancora state pubblicate</p>'}
    </details>
    ${d.readOnly ? '' : `
    <div class="row actions">
      <button id="report-dismiss">Nessuna violazione: archivia</button>
      <button class="danger" id="report-remove">${profile ? 'Applica provvedimento' : 'Rimuovi contenuto'}</button>
      ${profile && d.userManager ? `<a class="button" href="#/moderation/users/${encodeURIComponent(d.author)}">Apri in Utenti</a>` : ''}
      ${profile ? '<button id="report-forward">Inoltra al gestore utenti</button>' : ''}
    </div>
    <form id="remove-form" class="stack ${modState.removing ? '' : 'hidden'}" novalidate>
      ${profile ? '<p class="muted">Il profilo non viene rimosso: si applica soltanto il provvedimento scelto.</p>' : ''}
      <label>Regola violata
        <input type="text" name="rule" list="rule-options" maxlength="200" placeholder="Scegli o scrivi la regola violata" autocomplete="off">
        <datalist id="rule-options">${ruleOptions(d.rules).map((r) => `<option value="${escapeHtml(r)}">`).join('')}</datalist>
      </label>
      <p class="error" data-error="rule"></p>
      <label>Motivazione (10–500 caratteri)
        <textarea name="reason" maxlength="500"></textarea>
      </label>
      <p class="error" data-error="reason"></p>
      <label>Provvedimento
        <select name="sanction">${SANCTION_OPTIONS.filter(([k]) => !profile || k !== 'NESSUNO')
          .map(([k, label]) => `<option value="${k}">${label}</option>`).join('')}</select>
      </label>
      <p class="error" data-error="sanction"></p>
      <p class="error" data-error="form"></p>
      <div class="row"><button type="submit" class="primary">Conferma</button></div>
    </form>`}`;
}

/** Voci numerate o puntate del testo delle regole, proposte nel campo Regola violata. */
function ruleOptions(rules) {
  if (!rules) return [];
  return rules.text.split('\n')
    .map((l) => l.trim())
    .filter((l) => /^(\d+[.)]|[-•*])\s+/.test(l))
    .map((l) => l.slice(0, 200));
}

function bindReportDetail(d) {
  if (d.readOnly) return;
  $('#report-dismiss').addEventListener('click', async () => {
    if (!(await confirmDialog('Archiviare la segnalazione?', 'Chi l\'ha inviata riceverà l\'esito.', 'Archivia'))) return;
    try {
      const res = await api(`/api/moderation/reports/${d.reportId}/dismiss`, { method: 'POST' });
      toast(res.message);
      location.hash = '#/moderation/reports';
    } catch (err) { toast(err.message, true); }
  });
  $('#report-remove').addEventListener('click', () => {
    modState.removing = true;
    $('#remove-form').classList.remove('hidden');
    $('[name=rule]', $('#remove-form')).focus();
  });
  $('#report-forward')?.addEventListener('click', async () => {
    if (!(await confirmDialog('Inoltrare al gestore utenti?', 'Il gestore utenti potrà imporre il cambio del nickname o sospendere l\'account.', 'Inoltra'))) return;
    try {
      const res = await api(`/api/moderation/reports/${d.reportId}/forward`, { method: 'POST' });
      toast(res.message);
      location.hash = '#/moderation/reports';
    } catch (err) { toast(err.message, true); }
  });
  $('#remove-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const form = e.target;
    const body = Object.fromEntries(new FormData(form).entries());
    body.rule = body.rule.trim();
    body.reason = body.reason.trim();
    const fields = {};
    if (!body.rule) fields.rule = 'Indica la regola violata';
    if (body.reason.length < 10 || body.reason.length > 500) fields.reason = 'La motivazione deve avere da 10 a 500 caratteri';
    if (Object.keys(fields).length) { showFieldErrors(form, { fields }); return; }
    try {
      const res = await api(`/api/moderation/reports/${d.reportId}/remove`, { method: 'POST', body });
      toast(res.message);
      location.hash = '#/moderation/reports';
    } catch (err) { showFieldErrors(form, err); }
  });
}

/* ---------------------------------------------- UC-38 Ricorsi */

async function openAppeals() {
  const list = await api('/api/moderation/appeals');
  $('#moderation-body').innerHTML = list.length ? list.map((a) => `
    <article class="panel appeal" data-appeal="${a.id}">
      <h2>Ricorso di ${escapeHtml(a.author)} <span class="muted">· ${dateTime(a.createdAt)}</span></h2>
      ${sanctionBoxHtml(a.sanction)}
      <h3>Osservazioni dell'autore</h3>
      <p class="review-text">${escapeHtml(a.observations)}</p>
      <h3>Precedenti</h3>
      ${a.previous.length ? `<ul class="plain">${a.previous.map((s) => `<li>${escapeHtml(s.typeLabel)}
          <span class="muted">· ${formatDate(s.createdAt)}${s.annulled ? ' · annullato' : ''}</span></li>`).join('')}</ul>`
        : '<p class="muted">Nessun altro provvedimento.</p>'}
      <form class="stack" novalidate>
        <label>Motivazione della decisione (10–500 caratteri)
          <textarea name="reason" maxlength="500"></textarea>
        </label>
        <p class="error" data-error="reason"></p>
        <div class="row">
          <button type="button" class="primary" data-decide="true">Accogli</button>
          <button type="button" class="danger" data-decide="false">Respingi</button>
        </div>
      </form>
    </article>`).join('') : '<p class="muted">Nessun ricorso in attesa.</p>';
  $$('[data-appeal]').forEach((article) => {
    const form = $('form', article);
    $$('[data-decide]', article).forEach((b) => b.addEventListener('click', async () => {
      const accept = b.dataset.decide === 'true';
      const reason = $('[name=reason]', form).value.trim();
      if (reason.length < 10 || reason.length > 500) {
        showFieldErrors(form, { fields: { reason: 'La motivazione deve avere da 10 a 500 caratteri' } });
        return;
      }
      const body = accept ? 'Il contenuto sarà ripristinato e il provvedimento annullato, compresa la sospensione residua.'
        : 'La decisione del moderatore sarà confermata.';
      if (!(await confirmDialog(accept ? 'Accogliere il ricorso?' : 'Respingere il ricorso?', body, accept ? 'Accogli' : 'Respingi', !accept))) return;
      try {
        const res = await api(`/api/moderation/appeals/${article.dataset.appeal}/decision`, { method: 'POST', body: { accept, reason } });
        toast(res.message);
        openAppeals();
      } catch (err) { showFieldErrors(form, err); }
    }));
  });
}

/* ---------------------------------------------- UC-39 Gestione moderatori */

async function openModerators() {
  const list = await api('/api/moderation/moderators');
  $('#moderation-body').innerHTML = `
    <div class="panels">
      <section class="panel">
        <h2>Moderatori attuali</h2>
        <ul class="plain members">${list.map((m) => `<li>
            <span class="grow"><strong>${escapeHtml(m.nickname)}</strong> <span class="muted">· ${escapeHtml(m.role)}</span></span>
            ${m.role === 'Moderatore' ? `<button class="small danger" data-revoke="${m.id}" data-nick="${escapeHtml(m.nickname)}">Revoca</button>` : ''}
          </li>`).join('')}</ul>
      </section>
      <form class="panel stack" id="nominate-form" novalidate>
        <h2>Nomina un moderatore</h2>
        <label>Nickname dell'utente
          <input type="text" name="nickname" maxlength="20" autocomplete="off">
        </label>
        <p class="error" data-error="form"></p>
        <div class="row"><button type="submit" class="primary">Nomina moderatore</button></div>
      </form>
    </div>`;
  $('#nominate-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const form = e.target;
    const nickname = $('[name=nickname]', form).value.trim();
    if (!nickname) { showFieldErrors(form, { fields: { form: 'Inserisci il nickname' } }); return; }
    if (!(await confirmDialog(`Nominare ${nickname} moderatore?`, 'Potrà esaminare le segnalazioni e rimuovere i contenuti.', 'Nomina'))) return;
    try {
      const res = await api('/api/moderation/moderators', { method: 'POST', body: { nickname } });
      toast(res.message);
      openModerators();
    } catch (err) { showFieldErrors(form, err); }
  });
  $$('[data-revoke]').forEach((b) => b.addEventListener('click', async () => {
    if (!(await confirmDialog(`Revocare la nomina di ${b.dataset.nick}?`, 'Le segnalazioni che sta esaminando torneranno nell\'elenco in attesa.', 'Revoca', true))) return;
    try {
      const res = await api(`/api/moderation/moderators/${b.dataset.revoke}/revoke`, { method: 'POST' });
      toast(res.message);
      openModerators();
    } catch (err) { toast(err.message, true); }
  }));
}

/* ---------------------------------------------- UC-40 Regole */

async function openRulesEditor() {
  let current = null;
  try { current = await api('/api/rules'); } catch { /* UC-09.1: ancora nessuna versione */ }
  $('#moderation-body').innerHTML = `
    <form class="panel stack" id="rules-form" novalidate>
      <h2>Regole della community</h2>
      <p class="muted">${current ? `Versione corrente: ${current.number}, pubblicata il ${dateTime(current.createdAt)}` : 'Le regole non sono ancora state pubblicate.'}
        Le versioni precedenti restano conservate.</p>
      <label>Testo (50–10000 caratteri)
        <textarea name="text" class="tall" maxlength="10000">${escapeHtml(current?.text || '')}</textarea>
      </label>
      <p class="muted" id="rules-count"></p>
      <p class="error" data-error="text"></p>
      <p class="error" data-error="form"></p>
      <div class="row"><button type="submit" class="primary">Pubblica nuova versione</button></div>
    </form>`;
  const form = $('#rules-form');
  const area = $('[name=text]', form);
  const count = () => { $('#rules-count').textContent = `${area.value.trim().length} caratteri`; };
  area.addEventListener('input', count);
  count();
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const text = area.value.trim();
    if (text.length < 50 || text.length > 10000) {
      showFieldErrors(form, { fields: { text: 'Il testo delle regole deve avere da 50 a 10000 caratteri' } });
      return;
    }
    if (current && text === current.text) {
      // UC-40.1
      showFieldErrors(form, { fields: { form: 'Il testo è identico alla versione corrente: nessuna nuova versione creata' } });
      return;
    }
    try {
      const r = await api('/api/moderation/rules', { method: 'POST', body: { text } });
      toast(`Pubblicata la versione ${r.number} delle regole`);
      openRulesEditor();
    } catch (err) { showFieldErrors(form, err); }
  });
}

/* ---------------------------------------------- UC-41 / UC-42 Utenti */

/** Profilo pubblico visto dal gestore utenti: collegamento alle funzioni di UC-41 e UC-42. */
function renderProfileManage(nickname) {
  $('#profile-manage').innerHTML = `<div class="row manage">
      <a class="button small" href="#/moderation/users/${encodeURIComponent(nickname)}">Imponi cambio nickname</a>
      <a class="button small danger" href="#/moderation/users/${encodeURIComponent(nickname)}">Sospendi permanentemente</a>
    </div>`;
}

async function openUsers(nickname) {
  const forwarded = await api('/api/moderation/forwarded');
  let card = null;
  let error = '';
  if (nickname) {
    try { card = await api(`/api/moderation/users?nickname=${encodeURIComponent(nickname)}`); } catch (err) { error = err.message; }
  }
  $('#moderation-body').innerHTML = `
    <div class="mod-layout">
      <section class="panel">
        <form id="user-search" class="stack" novalidate>
          <label>Cerca un utente per nickname
            <input type="text" name="nickname" maxlength="20" value="${escapeHtml(nickname || '')}" autocomplete="off">
          </label>
          <div class="row"><button type="submit" class="primary">Cerca</button></div>
        </form>
        <h2>Segnalazioni di profili inoltrate</h2>
        ${forwarded.length ? `<ul class="report-list">${forwarded.map((f) => `<li>
            <a href="#/moderation/users/${encodeURIComponent(f.nickname)}"><strong>${escapeHtml(f.nickname)}</strong>
              <span class="pill warn">${escapeHtml(f.reason)}</span>
              <div class="muted">segnalato da ${escapeHtml(f.reporter)} · ${formatDate(f.createdAt, { day: 'numeric', month: 'short' })}</div></a>
          </li>`).join('')}</ul>` : '<p class="muted">Nessuna segnalazione inoltrata.</p>'}
      </section>
      <section class="panel">${card ? userCardHtml(card) : error ? `<p class="error">${escapeHtml(error)}</p>`
        : '<p class="muted">Cerca un utente o scegli una segnalazione inoltrata.</p>'}</section>
    </div>`;
  $('#user-search').addEventListener('submit', (e) => {
    e.preventDefault();
    const n = $('[name=nickname]', e.target).value.trim();
    if (n) location.hash = `#/moderation/users/${encodeURIComponent(n)}`;
  });
  if (card) bindUserCard(card);
}

function userCardHtml(c) {
  const status = c.permanentlySuspended ? '<span class="pill warn">sospeso in modo permanente</span>'
    : c.suspended ? `<span class="pill warn">sospeso fino al ${dateTime(c.suspendedUntil)}</span>` : '<span class="pill ok">attivo</span>';
  const manageable = !c.permanentlySuspended && c.role !== 'GESTORE_UTENTI';
  return `
    <h2>${escapeHtml(c.nickname)} ${status}
      ${c.nicknameChangePending ? '<span class="pill">cambio nickname in sospeso</span>' : ''}</h2>
    <p class="muted">Ruolo: ${{ UTENTE: 'utente registrato', MODERATORE: 'moderatore', GESTORE_UTENTI: 'gestore utenti' }[c.role]}</p>
    <h3>Provvedimenti precedenti</h3>
    ${c.sanctions.length ? `<ul class="plain">${c.sanctions.map((s) => `<li>${escapeHtml(s.typeLabel)}
        <span class="muted">· ${formatDate(s.createdAt)} · ${escapeHtml(s.reason)}${s.annulled ? ' · annullato' : ''}</span></li>`).join('')}</ul>`
      : '<p class="muted">Nessun provvedimento.</p>'}
    ${c.forwarded.length ? `<h3>Segnalazioni inoltrate</h3><ul class="plain">${c.forwarded.map((r) => `<li>
        <span class="pill warn">${escapeHtml(r.reason)}</span> ${escapeHtml(r.reporter)} · ${formatDate(r.createdAt)}
        ${r.description ? `<div class="muted">${escapeHtml(r.description)}</div>` : ''}</li>`).join('')}</ul>` : ''}
    ${manageable ? `
    <form id="user-action" class="stack" novalidate>
      <label>Motivazione (10–500 caratteri)
        <textarea name="reason" maxlength="500"></textarea>
      </label>
      <p class="error" data-error="reason"></p>
      <p class="error" data-error="form"></p>
      <div class="row">
        ${c.nicknameChangePending ? '' : '<button type="button" id="impose-nickname">Imponi cambio nickname</button>'}
        <button type="button" class="danger" id="suspend-user">Sospendi permanentemente</button>
      </div>
    </form>` : ''}`;
}

function bindUserCard(c) {
  const form = $('#user-action');
  if (!form) return;
  const reason = () => {
    const r = $('[name=reason]', form).value.trim();
    if (r.length < 10 || r.length > 500) {
      showFieldErrors(form, { fields: { reason: 'La motivazione deve avere da 10 a 500 caratteri' } });
      return null;
    }
    return r;
  };
  $('#impose-nickname')?.addEventListener('click', async () => {
    const r = reason();
    if (!r) return;
    if (!(await confirmDialog(`Imporre a ${c.nickname} il cambio del nickname?`,
      `Agli altri utenti comparirà come «utente${c.id}» finché non sceglierà un nuovo nickname al prossimo accesso.`, 'Conferma'))) return;
    try {
      const res = await api(`/api/moderation/users/${c.id}/nickname-change`, { method: 'POST', body: { reason: r } });
      toast(res.message);
      location.hash = `#/moderation/users/utente${c.id}`;
    } catch (err) { showFieldErrors(form, err); }
  });
  $('#suspend-user').addEventListener('click', async () => {
    const r = reason();
    if (!r) return;
    // UC-42 passi 2–3: doppia conferma
    if (!(await confirmDialog(`Sospendere ${c.nickname} in modo permanente?`, 'Recensioni e commenti dell\'utente saranno nascosti e l\'utente uscirà dai suoi gruppi.', 'Continua', true))) return;
    if (!(await confirmDialog('Confermi la sospensione permanente?', 'L\'operazione impedisce definitivamente l\'accesso all\'account.', 'Sospendi definitivamente', true))) return;
    try {
      const res = await api(`/api/moderation/users/${c.id}/suspend`, { method: 'POST', body: { reason: r } });
      toast(res.message);
      openUsers(c.nickname);
    } catch (err) { showFieldErrors(form, err); }
  });
}

/* ------------------------------------------------------------- avvio */

document.addEventListener('DOMContentLoaded', () => {
  $('#report-form').addEventListener('submit', submitReport);
  $('#nickname-form').addEventListener('submit', submitNickname);
  // UC-05: la finestra non si chiude finché il nickname non è cambiato
  $('#nickname-dialog').addEventListener('cancel', (e) => e.preventDefault());
  $('#nickname-logout').addEventListener('click', () => { $('#nickname-dialog').close(); logout(); });
});
