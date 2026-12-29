/* WatchTracker – frontend. I riferimenti UC-xx e RF x.y rimandano al Requirements Analysis Document. */

const TYPE_LABEL = { FILM: 'Film', SERIE_TV: 'Serie TV', ANIME: 'Anime' };
const SOURCE_LABEL = { TMDB_MOVIE: 'TMDB', TMDB_TV: 'TMDB', MAL: 'MyAnimeList' };
/** Un film di TMDB si segna come visto anche se è un anime (RF 2.3, RF 3.1); il resto va a episodi. */
const isMovie = (c) => c.source === 'TMDB_MOVIE';
const STATUS_LABEL = {
  DA_VEDERE: 'Da vedere',
  IN_CORSO: 'In corso',
  COMPLETATO: 'Completato',
  ABBANDONATO: 'Abbandonato',
};
const MSG = {
  searchMin: 'Inserisci almeno 2 caratteri per cercare',
  noResults: (q) => `Nessun risultato per “${q}”: controlla il titolo e riprova`,
  libraryEmpty: 'La tua libreria è vuota: cerca un titolo e aggiungilo.',
  noMatch: 'Nessun contenuto corrisponde ai filtri selezionati',
  dateRange: 'La data iniziale deve precedere la data finale',
  onlyCompleted: 'Puoi valutare solo i contenuti completati',
  reviewLength: 'La recensione deve avere da 10 a 2000 caratteri',
  ratingRange: 'Seleziona un valore da 1 a 5 stelle',
  profileUnavailable: 'Questo profilo non è disponibile',
  notAvailable: 'non disponibile',
  fileTooLarge: 'Il file supera la dimensione massima di 20 MB',
  fileInvalid: 'Il file selezionato non è un backup valido di WatchTracker',
};
const MAX_BACKUP_BYTES = 20 * 1024 * 1024;

const state = {
  user: null,
  results: [],
  library: [],
  view: 'search',
  libraryGroup: null,  // punto 7: null = righe, 'serie' o 'film' = vista completa
  detail: null,        // scheda aperta: { content, entry, openSeasons }
  pendingBackup: null, // testo del file di backup in attesa di conferma (UC-21)
};

const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];

/* ---------------------------------------------------------------- utilità */

/** SDD 3.7.3: connessione con il server interrotta. */
const CONNESSIONE_NON_RIUSCITA = 'Impossibile contattare il server: controlla la connessione e riprova';

async function richiesta(path, options) {
  try {
    return await fetch(path, options);
  } catch {
    throw new Error(CONNESSIONE_NON_RIUSCITA);
  }
}

/** Messaggio per le risposte di errore senza testo (per esempio una pagina di errore di un proxy). */
function messaggioErrore(status) {
  if (status === 401) return 'Devi accedere per usare questa funzione';
  if (status === 403) return 'Non hai i permessi per eseguire questa operazione';
  if (status === 404) return 'La pagina o la risorsa richiesta non esiste';
  if (status >= 500) return 'Si è verificato un errore imprevisto: riprova più tardi';
  return 'Richiesta non valida';
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  let body = options.body;
  if (body !== undefined && typeof body !== 'string') {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(body);
  } else if (typeof body === 'string') {
    headers['Content-Type'] = headers['Content-Type'] || 'application/json';
  }
  const res = await richiesta(path, { credentials: 'same-origin', ...options, headers, body });
  if (res.status === 204) return null;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const err = new Error(data.message || messaggioErrore(res.status));
    err.status = res.status;
    err.fields = data.fields || {};
    // UC-05: finché il nickname non è cambiato le funzioni riservate non sono disponibili
    if (err.fields.nicknameChange && typeof openNicknameDialog === 'function') openNicknameDialog(err.fields.nicknameChange);
    throw err;
  }
  return data;
}

function escapeHtml(s) {
  return String(s ?? '')
    .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;').replaceAll("'", '&#39;');
}

let toastTimer;
/** RNF-U4: esito delle operazioni. */
function toast(message, isError = false) {
  const el = $('#toast');
  el.textContent = message;
  el.classList.toggle('err', isError);
  el.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.add('hidden'), isError ? 5000 : 3000);
}

function formatDate(iso, opts = { day: 'numeric', month: 'long', year: 'numeric' }) {
  if (!iso) return '';
  const d = iso.length === 10 ? new Date(iso + 'T00:00:00') : new Date(iso);
  return new Intl.DateTimeFormat('it-IT', opts).format(d);
}

function formatMonth(yyyyMm) {
  const [y, m] = yyyyMm.split('-').map(Number);
  return new Intl.DateTimeFormat('it-IT', { month: 'short', year: 'numeric' }).format(new Date(y, m - 1, 1));
}

/** RF 3.7: etichetta dello stato di prosecuzione. */
function continuationLabel(c) {
  if (!c) return 'Prosecuzione non nota';
  switch (c.status) {
    case 'TERMINATA': return 'Terminata';
    case 'PROSSIMAMENTE': return 'Prossimamente';
    case 'DATA': return `Prossimo episodio: ${formatDate(c.nextDate)}`;
    default: return 'Prosecuzione non nota';
  }
}

function posterHtml(url) {
  return url
    ? `<div class="poster"><img src="${escapeHtml(url)}" alt="" loading="lazy"></div>`
    : `<div class="poster">Nessuna locandina</div>`;
}

function badge(type) {
  return `<span class="badge ${type}">${TYPE_LABEL[type] || type}</span>`;
}

function statusHtml(status) {
  return `<span class="status ${status}">${STATUS_LABEL[status]}</span>`;
}

function starsHtml(rating) {
  if (!rating) return '';
  return `<span class="stars" title="${rating} su 5">${'★'.repeat(rating)}<span class="off">${'★'.repeat(5 - rating)}</span></span>`;
}

function progressHtml(entry) {
  if (isMovie(entry) || !entry.episodeCount) return '';
  const pct = Math.min(100, Math.round((entry.watchedEpisodes / entry.episodeCount) * 100));
  return `<div class="muted" style="font-size:.8rem">${entry.watchedEpisodes}/${entry.episodeCount} episodi</div>
    <div class="progress ${pct === 100 ? 'done' : ''}"><span style="width:${pct}%"></span></div>`;
}

/** EC3: mostra il messaggio accanto al campo senza cancellare gli altri valori. */
function showFieldErrors(form, err) {
  $$('[data-error]', form).forEach((p) => { p.textContent = ''; });
  $$('.invalid', form).forEach((i) => i.classList.remove('invalid'));
  const fields = err.fields || {};
  let shown = false;
  for (const [name, message] of Object.entries(fields)) {
    const target = $(`[data-error="${name}"]`, form);
    if (target) {
      target.textContent = message;
      $(`[name="${name}"]`, form)?.classList.add('invalid');
      shown = true;
    }
  }
  if (!shown) {
    const general = $('[data-error="form"]', form) || $('[data-error]', form);
    if (general) general.textContent = Object.values(fields)[0] || err.message;
    else toast(err.message, true);
  }
}

/* ------------------------------------------------- finestra di conferma */

/**
 * Finestra modale con scelte personalizzate. Restituisce il valore del pulsante scelto,
 * oppure null se la finestra viene chiusa senza scegliere (UC-14 E2).
 */
function ask({ title, body = '', actions }) {
  const dialog = $('#confirm');
  $('#confirm-title').textContent = title;
  $('#confirm-body').innerHTML = body;
  const box = $('#confirm-actions');
  box.innerHTML = '';
  return new Promise((resolve) => {
    let result = null;
    actions.forEach((a) => {
      const b = document.createElement('button');
      b.textContent = a.label;
      if (a.primary) b.classList.add('primary');
      if (a.danger) b.classList.add('danger');
      b.addEventListener('click', () => { result = a.value; dialog.close(); });
      box.appendChild(b);
    });
    dialog.addEventListener('close', () => resolve(result), { once: true });
    dialog.showModal();
  });
}

function confirmDialog(title, body, okLabel = 'Conferma', danger = false) {
  return ask({
    title,
    body,
    actions: [{ label: 'Annulla', value: false }, { label: okLabel, value: true, primary: !danger, danger }],
  }).then((v) => v === true);
}

/* ------------------------------------------------------ sessione (UC-02) */

function renderSession() {
  const el = $('#session');
  if (state.user) {
    el.innerHTML = `
      <span class="nick">${escapeHtml(state.user.nickname)}</span>
      <button id="logout">Esci</button>`;
    $('#logout').addEventListener('click', logout);
  } else {
    el.innerHTML = `<button id="open-register">Registrati</button><button class="primary" id="open-auth">Accedi</button>`;
    $('#open-auth').addEventListener('click', () => openAuth('login'));
    $('#open-register').addEventListener('click', () => openAuth('register'));
  }
  $$('[data-needs-auth]').forEach((b) => b.classList.toggle('hidden', !state.user));
  renderModerationSession(); // moderation.js: menu Moderazione, avviso di sospensione, UC-05
}

async function loadSession() {
  try {
    state.user = await api('/api/auth/me');
  } catch {
    state.user = null;
  }
  renderSession();
}

async function logout() {
  await api('/api/auth/logout', { method: 'POST' });
  state.user = null;
  state.library = [];
  renderSession();
  loadNotifications();
  location.hash = '#/search';
  toast('Sessione terminata');
}

function openAuth(tab) {
  switchTab(tab);
  $('#auth').showModal();
}

/** tab: login, register oppure, per UC-03, recover, reset e reset-invalid (senza le linguette). */
function switchTab(tab) {
  $$('.tab').forEach((t) => t.classList.toggle('active', t.dataset.tab === tab));
  $('#auth .tabs').classList.toggle('hidden', tab !== 'login' && tab !== 'register');
  $('#login-form').classList.toggle('hidden', tab !== 'login');
  $('#register-form').classList.toggle('hidden', tab !== 'register');
  $('#recover-form').classList.toggle('hidden', tab !== 'recover');
  $('#reset-form').classList.toggle('hidden', tab !== 'reset');
  $('#reset-invalid').classList.toggle('hidden', tab !== 'reset-invalid');
}

/* ------------------------------------------------------ UC-03 recupero password */

let resetToken = null;

function openRecover() {
  const form = $('#recover-form');
  form.reset();
  showFieldErrors(form, {});
  $('[data-sent]', form).classList.add('hidden');
  switchTab('recover');
  if (!$('#auth').open) $('#auth').showModal();
}

/** Passo 4: aperto il link ricevuto via e-mail, il modulo compare solo se il link è ancora valido (UC-03.2). */
async function openReset(token) {
  resetToken = token;
  history.replaceState(null, '', '#/search');
  showView('search');
  try {
    await api(`/api/auth/password-reset/${encodeURIComponent(token)}`);
    $('#reset-form').reset();
    showFieldErrors($('#reset-form'), {});
    switchTab('reset');
  } catch (err) {
    if (err.status !== 410) { toast(err.message, true); return; }
    switchTab('reset-invalid');
  }
  if (!$('#auth').open) $('#auth').showModal();
}

function bindPasswordReset() {
  $('#forgot-password').addEventListener('click', openRecover);
  $('#reset-again').addEventListener('click', openRecover);
  $('[data-back-login]').addEventListener('click', () => switchTab('login'));

  const recover = $('#recover-form');
  recover.addEventListener('submit', async (e) => {
    e.preventDefault();
    const body = Object.fromEntries(new FormData(recover).entries());
    const sent = $('[data-sent]', recover);
    sent.classList.add('hidden');
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(body.email || '')) {
      showFieldErrors(recover, { fields: { email: 'Inserisci un indirizzo e-mail valido' } });
      return;
    }
    try {
      const res = await api('/api/auth/password-reset', { method: 'POST', body });
      showFieldErrors(recover, {});
      sent.textContent = res.message;
      sent.classList.remove('hidden');
    } catch (err) {
      showFieldErrors(recover, err);
    }
  });

  const reset = $('#reset-form');
  reset.addEventListener('submit', async (e) => {
    e.preventDefault();
    const body = Object.fromEntries(new FormData(reset).entries());
    const fields = validateRegister({ nickname: 'xxx', email: 'a@b.it', ...body });
    if (Object.keys(fields).length) {
      showFieldErrors(reset, { fields });
      return;
    }
    try {
      const res = await api(`/api/auth/password-reset/${encodeURIComponent(resetToken)}`, { method: 'POST', body });
      resetToken = null;
      switchTab('login'); // passo 7: il sistema propone l'accesso
      toast(res.message);
    } catch (err) {
      if (err.status === 410) switchTab('reset-invalid');
      else showFieldErrors(reset, err);
    }
  });
}

/** UC-01 / UC-02: i vincoli della tabella dei dati sono verificati anche lato client. */
function validateRegister(body) {
  const fields = {};
  if (!/^[A-Za-z0-9._]{3,20}$/.test(body.nickname || '')) {
    fields.nickname = 'Il nickname deve avere da 3 a 20 caratteri e può contenere solo lettere, numeri, punto e trattino basso';
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(body.email || '') || body.email.length > 254) {
    fields.email = 'Inserisci un indirizzo e-mail valido';
  }
  if (!/^(?=.*[A-Za-z])(?=.*\d).{8,}$/.test(body.password || '')) {
    fields.password = 'La password deve avere almeno 8 caratteri e contenere almeno una lettera e un numero';
  }
  if (body.password !== body.confirmPassword) {
    fields.confirmPassword = 'Le due password non coincidono';
  }
  return fields;
}

function bindAuthForm(form, path, successMessage, validate) {
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const body = Object.fromEntries(new FormData(form).entries());
    const fields = validate ? validate(body) : {};
    if (Object.keys(fields).length) {
      showFieldErrors(form, { fields });
      return;
    }
    try {
      state.user = await api(path, { method: 'POST', body });
      form.reset();
      $$('[data-error]', form).forEach((p) => { p.textContent = ''; });
      $('#auth').close();
      renderSession();
      toast(successMessage);
      await loadLibrary(true);
      route();
      if (state.detail) renderDetail();
      checkNewEpisodes(); // punto 8: a ogni accesso
      loadNotifications();
    } catch (err) {
      showFieldErrors(form, err);
    }
  });
}

/* ---------------------------------------------------------- ricerca (UC-06) */

/** Attesa dopo l'ultimo tasto prima di interrogare i cataloghi (limiti di chiamata di TMDB e Jikan). */
const SEARCH_DELAY_MS = 400;
let searchTimer = null;
let searchController = null; // ricerca in corso, annullata se il testo cambia

/** La ricerca parte da sola mentre si scrive (UC-06): ogni modifica del testo riavvia l'attesa. */
function scheduleSearch(query, delay = SEARCH_DELAY_MS) {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => search(query), delay);
}

/** Invio avvia subito la ricerca; a campo vuoto segnala la lunghezza minima (UC-C3). */
function searchNow(query) {
  clearTimeout(searchTimer);
  search(query, true);
}

async function search(query, explicit = false) {
  const status = $('#search-status');
  const warnings = $('#search-warnings');
  const error = $('#search-error');
  searchController?.abort();
  searchController = null;
  error.textContent = '';
  if (query.length < 2 || query.length > 100) {
    // testo cancellato o troppo corto: si tolgono i risultati della ricerca precedente
    status.textContent = '';
    warnings.innerHTML = '';
    state.results = [];
    renderResults();
    if (query.length > 0 || explicit) error.textContent = MSG.searchMin;
    return;
  }
  const controller = new AbortController();
  searchController = controller;
  status.textContent = 'Ricerca in corso...';
  try {
    const data = await api(`/api/catalog/search?q=${encodeURIComponent(query)}`, { signal: controller.signal });
    if (controller.signal.aborted) return;
    state.results = data.results;
    warnings.innerHTML = data.warnings.map((w) => `<div class="warning">${escapeHtml(w)}</div>`).join('');
    status.textContent = data.results.length
      ? `${data.results.length} risultati per “${data.query}”`
      : MSG.noResults(data.query);
    renderResults();
  } catch (err) {
    if (controller.signal.aborted) return; // sostituita da una ricerca più recente
    status.textContent = '';
    if (err.fields?.q) error.textContent = err.fields.q;
    else toast(err.message, true);
  } finally {
    if (searchController === controller) searchController = null;
  }
}

function renderResults() {
  $('#results').innerHTML = state.results.map((c, i) => `
    <article class="card" data-index="${i}">
      ${posterHtml(c.posterUrl)}
      <div class="card-body">
        <div class="card-title">${escapeHtml(c.title)}</div>
        <div class="card-meta">
          ${badge(c.type)}
          ${c.year ? `<span>${c.year}</span>` : ''}
          <span>${escapeHtml(c.sourceName || SOURCE_LABEL[c.source])}</span>
        </div>
        ${c.genres?.length ? `<div class="card-meta">${escapeHtml(c.genres.slice(0, 3).join(', '))}</div>` : ''}
      </div>
    </article>`).join('');
}

/* ------------------------------------------------- scheda contenuto (UC-07) */

async function openDetail(source, id) {
  const dialog = $('#detail');
  const body = $('#detail-body');
  body.innerHTML = '<p class="muted">Caricamento...</p>';
  if (!dialog.open) dialog.showModal();
  state.detail = null;
  let content = null;
  let entry = null;
  let catalogError = null;
  try {
    content = await api(`/api/catalog/${source}/${encodeURIComponent(id)}`);
  } catch (err) {
    catalogError = err.message;
  }
  if (state.user) {
    try {
      entry = await api(`/api/library/entry?source=${source}&externalId=${encodeURIComponent(id)}`);
    } catch { entry = null; }
  }
  if (!content && !entry) {
    body.innerHTML = `<p class="error">${escapeHtml(catalogError || 'Contenuto non disponibile')}</p>`;
    return;
  }
  // UC-07 E2: catalogo non raggiungibile ma contenuto in libreria: si mostrano stato e avanzamento salvati
  if (!content) {
    content = {
      source: entry.source, externalId: entry.externalId, type: entry.type, title: entry.title, year: entry.year,
      posterUrl: entry.posterUrl, genres: entry.genres || [], runtimeMinutes: entry.runtimeMinutes,
      seasonCount: entry.seasonCount, episodeCount: entry.episodeCount, seasons: [], continuation: entry.continuation,
      sourceName: SOURCE_LABEL[entry.source], unavailable: catalogError,
    };
  }
  content.seasons = visibleSeasons(content.seasons);
  state.detail = { content, entry, openSeasons: new Set() };
  renderDetail();
}

/** Data di oggi nel formato del catalogo (AAAA-MM-GG), nel fuso dell'utente. */
function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Punto 8: un episodio annunciato compare dal giorno previsto per l'uscita; le stagioni senza episodi usciti non si mostrano. */
function visibleSeasons(seasons) {
  const today = todayIso();
  return (seasons || [])
    .map((s) => ({ ...s, episodes: s.episodes.filter((e) => !e.airDate || e.airDate <= today) }))
    .filter((s) => s.episodes.length);
}

/** Punto 1: miniatura dell'episodio; senza immagine dal catalogo (anime di Jikan) un riquadro con il numero. */
function episodeThumbHtml(e) {
  return e.stillUrl
    ? `<img class="ep-thumb" src="${escapeHtml(e.stillUrl)}" alt="" loading="lazy" onerror="this.classList.add('empty');this.removeAttribute('src')">`
    : '<span class="ep-thumb empty" aria-hidden="true">&#9654;</span>';
}

function episodeKey(season, episode) {
  return `${season}:${episode}`;
}

function watchedSet(entry) {
  return new Set((entry?.watched || []).map((w) => episodeKey(w.season, w.episode)));
}

function renderDetail() {
  const { content: d, entry } = state.detail;
  const seen = watchedSet(entry);
  const isSeries = !isMovie(d);
  const meta = [];
  if (d.year) meta.push(String(d.year));
  if (isSeries) {
    meta.push(d.seasonCount ? `${d.seasonCount} stagion${d.seasonCount === 1 ? 'e' : 'i'}` : 'stagioni: non disponibile');
    meta.push(d.episodeCount ? `${d.episodeCount} episodi` : 'episodi: non disponibile');
    meta.push(d.runtimeMinutes ? `${d.runtimeMinutes} min/episodio` : 'durata: non disponibile');
  } else {
    meta.push(d.runtimeMinutes ? `${d.runtimeMinutes} min` : 'durata: non disponibile');
  }
  meta.push(`Fonte: ${d.sourceName || SOURCE_LABEL[d.source]}`);

  $('#detail-body').innerHTML = `
    ${posterHtml(d.posterUrl)}
    <div>
      <h2>${escapeHtml(d.title)}</h2>
      ${d.originalTitle && d.originalTitle !== d.title ? `<p class="orig">${escapeHtml(d.originalTitle)}</p>` : ''}
      <div class="meta">${badge(d.type)} ${meta.map((m) => `<span>${escapeHtml(m)}</span>`).join('<span>&middot;</span>')}</div>
      ${isSeries ? `<div class="meta"><span class="continuation">📅 ${escapeHtml(continuationLabel(d.continuation))}</span></div>` : ''}
      <div class="genres">${(d.genres || []).map((g) => `<span class="genre">${escapeHtml(g)}</span>`).join('') || '<span class="muted">Generi: non disponibile</span>'}</div>
      ${d.unavailable ? `<div class="warning">${escapeHtml(d.unavailable)}</div>` : ''}
      <p class="overview">${escapeHtml(d.overview || 'Trama non disponibile.')}</p>
      <div id="library-box"></div>
      <div id="seasons-box"></div>
    </div>`;

  renderLibraryBox();
  renderSeasons(seen);
}

/** UC-10, UC-12, UC-17: funzioni della libreria nella scheda. */
function renderLibraryBox() {
  const { content: d, entry } = state.detail;
  const box = $('#library-box');
  if (!state.user) {
    box.innerHTML = `<div class="actions"><button class="primary" id="login-to-add">Accedi per aggiungere alla libreria</button></div>`;
    $('#login-to-add').addEventListener('click', () => { $('#detail').close(); openAuth('login'); });
    return;
  }
  if (!entry) {
    box.innerHTML = `<div class="actions"><button class="primary" id="add-to-library">Aggiungi alla libreria</button>
      ${!isMovie(d) ? '<span class="muted">oppure segna un episodio come visto</span>' : filmCheckHtml(false)}</div>`;
    bindFilmCheck();
    $('#add-to-library').addEventListener('click', addToLibrary);
    return;
  }
  const isSeries = !isMovie(entry);
  const completed = entry.status === 'COMPLETATO';
  box.innerHTML = `
    <div class="library-box">
      <div class="row">
        <strong>In libreria</strong>
        ${statusHtml(entry.status)}
        ${isSeries ? '' : filmCheckHtml(completed)}
        <span class="muted">aggiunto il ${formatDate(entry.addedAt, { day: 'numeric', month: 'short', year: 'numeric' })}</span>
        ${canAbandon(entry) ? '<button class="abandon small" id="abandon-entry"><span class="stop-icon" aria-hidden="true"></span>Abbandona</button>' : ''}
        <button class="danger small" id="remove-entry">Rimuovi dalla libreria</button>
      </div>
      ${isSeries ? `<div>${progressHtml(entry)}</div>` : ''}
      ${entry.status === 'ABBANDONATO' ? '<p class="muted" style="margin:0">Per riprendere la visione segna un episodio come visto.</p>' : ''}
      ${completed ? ratingBoxHtml(entry) : savedRatingHtml(entry)}
    </div>`;

  $('#abandon-entry')?.addEventListener('click', () => abandonEntry(entry));
  bindFilmCheck();
  $('#remove-entry').addEventListener('click', () => removeEntry(entry, true));
  if (completed) bindRatingBox(entry);
  $('[data-appeal-review]')?.addEventListener('click', () => openRemovalAppeal(entry.id));
}

/** Film: una sola casella «Visto» che porta a Completato o a Da vedere. */
function filmCheckHtml(watched) {
  return `<label class="film-check"><input type="checkbox" id="film-watched" ${watched ? 'checked' : ''}> Visto</label>`;
}

function bindFilmCheck() {
  $('#film-watched')?.addEventListener('change', (e) => markFilm(e.target.checked));
}

/** UC-12: solo serie TV e anime con almeno un episodio visto e non completati. */
function canAbandon(entry) {
  return !isMovie(entry) && entry.status === 'IN_CORSO' && entry.watchedEpisodes > 0;
}

/** Contenuto non completato: rating e recensione già salvati restano visibili ma non modificabili. */
function savedRatingHtml(entry) {
  if (!entry.rating && !entry.review) return `<p class="muted" style="margin:0">${MSG.onlyCompleted}.</p>`;
  return `<div class="rating-box">
      <div class="row"><strong>Il tuo rating</strong> ${starsHtml(entry.rating)}
        <span class="muted">per modificarlo completa di nuovo il contenuto</span></div>
      ${entry.review ? `<div class="review-text">${escapeHtml(entry.review)}</div>` : ''}
      ${reviewRemoved(entry) ? removedReviewHtml(entry) : ''}
    </div>`;
}

/** UC-18.1: la recensione rimossa da un moderatore non si modifica né si elimina. */
const reviewRemoved = (entry) => entry.review && entry.reviewStatus === 'RIMOSSA';

function removedReviewHtml(entry) {
  return `<div class="notice">Questo contenuto è stato rimosso dalla moderazione.
      <button class="link small" data-appeal-review="${entry.id}">Presenta ricorso</button></div>`;
}

async function openRemovalAppeal(entryId) {
  try {
    const { sanctionId } = await api(`/api/appeals/removal?type=RECENSIONE&id=${entryId}`);
    $('#detail').close();
    location.hash = `#/appeal/${sanctionId}`;
  } catch (err) { toast(err.message, true); }
}

function ratingBoxHtml(entry) {
  const r = entry.rating || 0;
  return `
    <div class="rating-box">
      <div class="row">
        <strong>Il tuo rating</strong>
        <span class="star-input" id="star-input" role="radiogroup" aria-label="Rating da 1 a 5 stelle">
          ${[1, 2, 3, 4, 5].map((v) => `<span data-value="${v}" class="${v <= r ? 'on' : ''}" role="radio" aria-checked="${v === r}">★</span>`).join('')}
        </span>
        ${r ? `<button class="small" id="remove-rating">Rimuovi rating</button>` : '<span class="muted">Scegli le stelle per valutare</span>'}
      </div>
      ${reviewRemoved(entry) ? `<div class="review-text">${escapeHtml(entry.review)}</div>${removedReviewHtml(entry)}` : `
      <label class="muted">Recensione (facoltativa, 10–2000 caratteri)
        <textarea id="review-input" maxlength="2000" placeholder="Scrivi una recensione...">${escapeHtml(entry.review || '')}</textarea>
      </label>`}
      <p class="error" id="rating-error"></p>
      <div class="row">
        <button class="primary small" id="save-rating">Salva</button>
        ${entry.review && !reviewRemoved(entry) ? `<button class="small danger" id="delete-review">Elimina recensione</button>
          <span class="muted">aggiornata il ${formatDate(entry.reviewUpdatedAt, { day: 'numeric', month: 'short', year: 'numeric' })}</span>` : ''}
      </div>
    </div>`;
}

function bindRatingBox(entry) {
  let chosen = entry.rating || 0;
  const stars = $$('#star-input span');
  const paint = (v) => stars.forEach((s) => s.classList.toggle('on', Number(s.dataset.value) <= v));
  stars.forEach((s) => {
    s.addEventListener('mouseenter', () => paint(Number(s.dataset.value)));
    s.addEventListener('mouseleave', () => paint(chosen));
    s.addEventListener('click', () => { chosen = Number(s.dataset.value); paint(chosen); });
  });
  $('#save-rating').addEventListener('click', async () => {
    const error = $('#rating-error');
    error.textContent = '';
    const review = $('#review-input')?.value.trim() ?? '';
    if (chosen < 1 || chosen > 5) { error.textContent = MSG.ratingRange; return; }
    if (review && (review.length < 10 || review.length > 2000)) { error.textContent = MSG.reviewLength; return; }
    try {
      const updated = await api(`/api/library/${entry.id}/rating`, { method: 'PUT', body: { rating: chosen, review: reviewRemoved(entry) ? null : review || null } });
      replaceEntry(updated);
      toast('Rating salvato');
      renderDetail();
    } catch (err) {
      error.textContent = err.fields?.review || err.fields?.rating || err.message;
    }
  });
  $('#remove-rating')?.addEventListener('click', async () => {
    // UC-17 E4: se c'è una recensione si chiede se eliminare anche quella
    let alsoReview = false;
    if (entry.review && !reviewRemoved(entry)) {
      const choice = await ask({
        title: 'Rimuovere il rating?',
        body: 'Vuoi eliminare anche la recensione associata?',
        actions: [{ label: 'Annulla', value: null }, { label: 'Solo il rating', value: 'rating' }, { label: 'Rating e recensione', value: 'both', danger: true }],
      });
      if (!choice) return;
      alsoReview = choice === 'both';
    } else if (!(await confirmDialog('Rimuovere il rating?', '', 'Rimuovi', true))) {
      return;
    }
    try {
      replaceEntry(await api(`/api/library/${entry.id}/rating?review=${alsoReview}`, { method: 'DELETE' }));
      toast('Rating rimosso');
      renderDetail();
    } catch (err) { toast(err.message, true); }
  });
  $('#delete-review')?.addEventListener('click', async () => {
    // UC-18: eliminazione della recensione
    if (!(await confirmDialog('Eliminare la recensione?', 'La recensione sarà rimossa dal tuo profilo.', 'Elimina', true))) return;
    try {
      replaceEntry(await api(`/api/library/${entry.id}/review`, { method: 'DELETE' }));
      toast('Recensione eliminata');
      renderDetail();
    } catch (err) { toast(err.message, true); }
  });
}

/** RF 3.2: tutte le stagioni e gli episodi con l'indicazione visto/non visto. */
function renderSeasons(seen) {
  const { content: d } = state.detail;
  const box = $('#seasons-box');
  if (isMovie(d) || !d.seasons?.length) {
    box.innerHTML = isMovie(d) ? '' : '<p class="muted">Elenco degli episodi non disponibile.</p>';
    return;
  }
  const canMark = !!state.user;
  const seriesTotal = d.seasons.reduce((n, s) => n + s.episodes.length, 0);
  const seriesWatched = d.seasons.reduce((n, s) => n + s.episodes.filter((e) => seen.has(episodeKey(s.number, e.number))).length, 0);
  const seriesAll = seriesTotal > 0 && seriesWatched === seriesTotal;
  // Punto 2 dei miglioramenti: casella sull'intera serie, sopra le stagioni
  const seriesRow = canMark && seriesTotal ? `
    <label class="series-row">
      <input type="checkbox" class="series-check" ${seriesAll ? 'checked' : ''} data-all="${seriesAll}" data-partial="${seriesWatched > 0 && !seriesAll}" aria-label="Serie vista: tutte le stagioni" title="${seriesAll ? 'Vista: clicca per segnare tutta la serie come non vista' : 'Segna tutta la serie come vista'}">
      <span class="grow">Tutta la serie</span>
      <span class="muted">${seriesWatched}/${seriesTotal} episodi</span>
    </label>` : '';
  box.innerHTML = `${seriesRow}<div class="seasons">${d.seasons.map((s) => {
    const total = s.episodes.length;
    const watched = s.episodes.filter((e) => seen.has(episodeKey(s.number, e.number))).length;
    return `
      <details class="season" data-number="${s.number}" ${state.detail.openSeasons.has(s.number) ? 'open' : ''}>
        <summary>
          ${canMark ? `<input type="checkbox" class="season-check" data-season="${s.number}" ${watched === total ? 'checked' : ''} data-all="${watched === total}" data-partial="${watched > 0 && watched < total}" aria-label="Stagione vista: ${escapeHtml(s.name || `Stagione ${s.number}`)}" title="${watched === total ? 'Vista: clicca per segnare tutta la stagione come non vista' : 'Segna tutta la stagione come vista'}">` : ''}
          <span class="grow">${escapeHtml(s.name || `Stagione ${s.number}`)}</span>
          <span class="muted">${watched}/${total} episodi</span>
          <span class="chevron" aria-hidden="true"></span>
        </summary>
        <ul class="episodes">${s.episodes.map((e) => {
          const isSeen = seen.has(episodeKey(s.number, e.number));
          const label = e.name || `Episodio ${e.number}`;
          return `<li class="episode ${isSeen ? 'seen' : ''}">
            ${canMark ? `<input type="checkbox" class="ep-check" data-season="${s.number}" data-episode="${e.number}" ${isSeen ? 'checked' : ''} aria-label="Visto: S${s.number} E${e.number} ${escapeHtml(label)}" title="${isSeen ? 'Visto: clicca per segnare come non visto' : 'Segna come visto'}">` : ''}
            ${episodeThumbHtml(e)}
            <span class="num">E${e.number}</span>
            <span class="name">${escapeHtml(label)}</span>
            ${e.airDate ? `<span class="date">${e.airDate === todayIso() ? 'Oggi' : formatDate(e.airDate, { day: 'numeric', month: 'short', year: 'numeric' })}</span>` : ''}
          </li>`;
        }).join('')}</ul>
      </details>`;
  }).join('')}</div>`;

  // Stagioni chiuse all'inizio; quelle aperte restano aperte quando la scheda si aggiorna
  $$('.season', box).forEach((s) => s.addEventListener('toggle', () => {
    const open = state.detail?.openSeasons;
    if (!open || !s.isConnected) return;
    if (s.open) open.add(Number(s.dataset.number)); else open.delete(Number(s.dataset.number));
  }));

  if (!canMark) return;
  // stagione vista solo in parte: checkbox in stato indeterminato
  $$('.season-check[data-partial="true"], .series-check[data-partial="true"]', box).forEach((c) => { c.indeterminate = true; });
  // Stagione intera (UC-15; la rimozione dell'intera stagione è un'estensione non prevista dal RAD).
  // preventDefault evita sia il cambio della checkbox (che torna allo stato salvato) sia l'apertura/chiusura della stagione.
  // Serie intera: come la stagione, la casella torna allo stato salvato finché l'utente non conferma
  box.addEventListener('click', (e) => {
    const check = e.target.closest('input.series-check');
    if (!check) return;
    e.preventDefault();
    if (check.dataset.all === 'true') unmarkSeries();
    else markSeries();
  });
  box.addEventListener('click', (e) => {
    const check = e.target.closest('input.season-check');
    if (!check) return;
    e.preventDefault();
    e.stopPropagation();
    // durante il click il browser ha già invertito "checked": lo stato salvato è in data-all
    if (check.dataset.all === 'true') unmarkSeason(Number(check.dataset.season));
    else markSeason(Number(check.dataset.season));
  });
  // Singolo episodio (UC-13): la checkbox torna allo stato salvato finché il server non conferma
  box.addEventListener('change', (e) => {
    const check = e.target.closest('input.ep-check');
    if (!check) return;
    check.checked = !check.checked;
    markEpisode(Number(check.dataset.season), Number(check.dataset.episode));
  });
}

/* --------------------------------------- libreria: operazioni dalla scheda */

function replaceEntry(updated) {
  if (state.detail && state.detail.entry?.id === updated.id) state.detail.entry = updated;
  else if (state.detail && state.detail.content.source === updated.source && state.detail.content.externalId === updated.externalId) state.detail.entry = updated;
  const idx = state.library.findIndex((e) => e.id === updated.id);
  if (idx >= 0) state.library[idx] = updated;
  else state.library.unshift(updated);
  if (state.view === 'library') renderLibrary();
}

async function addToLibrary() {
  const { content: d } = state.detail;
  try {
    const entry = await api('/api/library', { method: 'POST', body: { source: d.source, externalId: d.externalId } });
    replaceEntry(entry);
    toast(`"${d.title}" aggiunto alla libreria con stato Da vedere`);
    renderDetail();
  } catch (err) {
    toast(err.message, true);
  }
}

/** UC-12: abbandono; per riprendere basta segnare un episodio. */
async function abandonEntry(entry) {
  try {
    replaceEntry(await api(`/api/library/${entry.id}/abandon`, { method: 'POST' }));
    toast('Stato aggiornato: Abbandonato');
    renderDetail();
  } catch (err) { toast(err.message, true); }
}

/** Film visto o non visto. */
async function markFilm(watched) {
  const { content: d } = state.detail;
  try {
    const result = await api('/api/library/film', { method: 'POST', body: { source: d.source, externalId: d.externalId, watched } });
    replaceEntry(result.entry);
    toast(result.added ? `"${d.title}" aggiunto alla libreria: ${STATUS_LABEL[result.entry.status]}` : `Stato aggiornato: ${STATUS_LABEL[result.entry.status]}`);
  } catch (err) { toast(err.message, true); }
  renderDetail();
}

/** UC-12 passo 2: rimozione previa conferma. */
async function removeEntry(entry, fromDetail) {
  const ok = await confirmDialog(`Rimuovere "${entry.title}"?`,
    'Saranno eliminati anche avanzamento, rating, recensione e commenti associati.', 'Rimuovi', true);
  if (!ok) return;
  try {
    await api(`/api/library/${entry.id}`, { method: 'DELETE' });
    state.library = state.library.filter((e) => e.id !== entry.id);
    if (state.detail?.entry?.id === entry.id) state.detail.entry = null;
    toast('Rimosso dalla libreria');
    if (fromDetail) renderDetail();
    else renderLibrary();
  } catch (err) {
    toast(err.message, true);
  }
}

/** Episodi che precedono (stagione, episodio) nell'ordine del catalogo. */
function previousEpisodes(seasons, season, episode) {
  const out = [];
  for (const s of seasons) {
    for (const e of s.episodes) {
      if (s.number < season || (s.number === season && e.number < episode)) out.push({ season: s.number, episode: e.number });
    }
  }
  return out;
}

/** UC-13 (con UC-14): registrazione di un episodio. */
async function markEpisode(season, episode) {
  const { content: d, entry } = state.detail;
  const seen = watchedSet(entry);
  const key = episodeKey(season, episode);

  // UC-13 E1: episodio già visto -> si propone di annullare il contrassegno
  if (seen.has(key)) {
    const ok = await confirmDialog(`S${season} E${episode} è già segnato come visto`, 'Vuoi segnarlo come non visto?', 'Segna come non visto');
    if (ok) await sendEpisodes([{ season, episode }], false);
    return;
  }
  // UC-14: episodi precedenti non visti
  let episodes = [{ season, episode }];
  const previous = previousEpisodes(d.seasons, season, episode).filter((p) => !seen.has(episodeKey(p.season, p.episode)));
  if (previous.length) {
    const first = previous[0];
    const last = previous[previous.length - 1];
    const range = previous.length === 1 ? `S${first.season} E${first.episode}` : `S${first.season} E${first.episode} – S${last.season} E${last.episode}`;
    const choice = await ask({
      title: 'Hai visto anche gli episodi precedenti?',
      body: `<p>Risultano non visti ${previous.length} episod${previous.length === 1 ? 'io' : 'i'} precedent${previous.length === 1 ? 'e' : 'i'}: <strong>${range}</strong>.</p>`,
      actions: [{ label: 'No, solo questo', value: 'one' }, { label: 'Sì, segnali tutti', value: 'all', primary: true }],
    });
    if (choice === 'all') episodes = [...previous, { season, episode }];
  }
  await sendEpisodes(episodes, true);
}

/** UC-15: intera stagione in un'unica operazione. */
async function markSeason(seasonNumber) {
  const { content: d, entry } = state.detail;
  const seen = watchedSet(entry);
  const s = d.seasons.find((x) => x.number === seasonNumber);
  const missing = s.episodes.filter((e) => !seen.has(episodeKey(seasonNumber, e.number))).map((e) => ({ season: seasonNumber, episode: e.number }));
  if (!missing.length) { toast('Hai già visto tutti gli episodi di questa stagione'); return; }
  const name = s.name || 'Stagione ' + seasonNumber;
  // Come UC-14, esteso alla stagione: se le stagioni precedenti hanno episodi non visti si propone di segnarli
  const previous = previousEpisodes(d.seasons, seasonNumber, 1).filter((p) => !seen.has(episodeKey(p.season, p.episode)));
  if (previous.length) {
    const choice = await ask({
      title: `Segnare "${name}" come vista?`,
      body: `<p>Risultano non visti anche ${previous.length} episod${previous.length === 1 ? 'io' : 'i'} delle stagioni precedenti. Vuoi segnare come visti anche quelli?</p>`,
      actions: [
        { label: 'Annulla', value: null },
        { label: `No, solo questa stagione (${missing.length})`, value: 'one' },
        { label: `Sì, anche le precedenti (${previous.length + missing.length})`, value: 'all', primary: true },
      ],
    });
    if (!choice) return;
    await sendEpisodes(choice === 'all' ? [...previous, ...missing] : missing, true);
    return;
  }
  const ok = await confirmDialog(`Segnare "${name}" come vista?`,
    `Saranno contrassegnati come visti ${missing.length} episod${missing.length === 1 ? 'io' : 'i'}.`, 'Segna come vista');
  if (!ok) return;
  await sendEpisodes(missing, true);
}

/** Estensione (non nel RAD): toglie il contrassegno a tutti gli episodi visti di una stagione. */
async function unmarkSeason(seasonNumber) {
  const { content: d, entry } = state.detail;
  const seen = watchedSet(entry);
  const s = d.seasons.find((x) => x.number === seasonNumber);
  const watched = s.episodes.filter((e) => seen.has(episodeKey(seasonNumber, e.number))).map((e) => ({ season: seasonNumber, episode: e.number }));
  if (!watched.length) return;
  const ok = await confirmDialog(`Segnare "${s.name || 'Stagione ' + seasonNumber}" come non vista?`,
    `${watched.length} episod${watched.length === 1 ? 'io sarà segnato' : 'i saranno segnati'} come non vist${watched.length === 1 ? 'o' : 'i'}.`, 'Segna come non vista', true);
  if (!ok) return;
  await sendEpisodes(watched, false);
}

/** Tutti gli episodi di tutte le stagioni, nell'ordine del catalogo. */
function allEpisodes(seasons) {
  return seasons.flatMap((s) => s.episodes.map((e) => ({ season: s.number, episode: e.number })));
}

/** Punto 2 dei miglioramenti: segna come visti tutti gli episodi non visti di tutte le stagioni. */
async function markSeries() {
  const { content: d, entry } = state.detail;
  const seen = watchedSet(entry);
  const missing = allEpisodes(d.seasons).filter((p) => !seen.has(episodeKey(p.season, p.episode)));
  if (!missing.length) { toast('Hai già visto tutti gli episodi di questa serie'); return; }
  const ok = await confirmDialog(`Segnare "${d.title}" come vista?`,
    `Saranno contrassegnati come visti ${missing.length} episod${missing.length === 1 ? 'io' : 'i'} di tutte le stagioni.`, 'Segna come vista');
  if (!ok) return;
  await sendEpisodes(missing, true);
}

/** Annullamento: segna come non visti tutti gli episodi visti della serie. */
async function unmarkSeries() {
  const { content: d, entry } = state.detail;
  const seen = watchedSet(entry);
  const watched = allEpisodes(d.seasons).filter((p) => seen.has(episodeKey(p.season, p.episode)));
  if (!watched.length) return;
  const ok = await confirmDialog(`Segnare "${d.title}" come non vista?`,
    `${watched.length} episod${watched.length === 1 ? 'io sarà segnato' : 'i saranno segnati'} come non vist${watched.length === 1 ? 'o' : 'i'}.`, 'Segna come non vista', true);
  if (!ok) return;
  await sendEpisodes(watched, false);
}

async function sendEpisodes(episodes, watched) {
  const { content: d, entry: before } = state.detail;
  try {
    const result = await api('/api/library/episodes', {
      method: 'POST',
      body: { source: d.source, externalId: d.externalId, episodes, watched },
    });
    replaceEntry(result.entry);
    if (result.added) toast(`"${d.title}" aggiunto alla libreria: ${STATUS_LABEL[result.entry.status]}`);
    else if (watched) toast(result.changed === 1 ? 'Episodio segnato come visto' : `${result.changed} episodi segnati come visti`);
    else toast(result.changed === 1 ? 'Episodio segnato come non visto' : `${result.changed} episodi segnati come non visti`);
    if (before && before.status !== result.entry.status && !result.added) toast(`Stato aggiornato: ${STATUS_LABEL[result.entry.status]}`);
    renderDetail();
    if (watched) checkNewEpisodes(); // punto 8: anche segnando un episodio
  } catch (err) {
    toast(err.message, true);
  }
}

/* -------------------------------------------------------- libreria (UC-11) */

let checkingEpisodes = false;

/**
 * Punto 8: controllo dei nuovi episodi delle serie non Terminate, eseguito in background senza avvisi.
 * Se trova nuovi episodi aggiorna libreria, dashboard e scheda aperta.
 */
async function checkNewEpisodes() {
  if (!state.user || checkingEpisodes) return;
  checkingEpisodes = true;
  try {
    const r = await api('/api/library/check-new-episodes', { method: 'POST' });
    if (!r.found) return;
    await loadLibrary(true);
    if (state.view === 'stats') loadStats();
    const d = state.detail?.content;
    // scheda aperta di un contenuto in libreria: stato e avanzamento aggiornati
    if (d && state.detail.entry) {
      state.detail.entry = await api(`/api/library/entry?source=${d.source}&externalId=${encodeURIComponent(d.externalId)}`);
      renderDetail();
    }
  } catch {
    // il controllo è silenzioso: riprova al prossimo accesso o al prossimo episodio segnato
  } finally {
    checkingEpisodes = false;
  }
}

async function loadLibrary(silent = false) {
  if (!state.user) return;
  const status = $('#library-status');
  if (!silent) status.textContent = 'Caricamento...';
  try {
    state.library = await api('/api/library');
    if (state.view === 'library') renderLibrary();
  } catch (err) {
    status.textContent = '';
    if (!silent) toast(err.message, true);
  }
}

function libraryFilters() {
  return Object.fromEntries(new FormData($('#library-filters')).entries());
}

function renderGenreOptions() {
  const select = $('#library-filters [name=genre]');
  const current = select.value;
  const genres = [...new Set(state.library.flatMap((e) => e.genres || []))].sort((a, b) => a.localeCompare(b, 'it'));
  select.innerHTML = `<option value="">Tutti</option>${genres.map((g) => `<option value="${escapeHtml(g)}" ${g === current ? 'selected' : ''}>${escapeHtml(g)}</option>`).join('')}`;
}

/** Punto 7: righe della libreria. I film d'animazione stanno con i film. */
const LIBRARY_GROUPS = {
  serie: { title: 'Serie e anime', match: (e) => !isMovie(e), statuses: ['IN_CORSO', 'DA_VEDERE', 'COMPLETATO', 'ABBANDONATO'] },
  film: { title: 'Film', match: (e) => isMovie(e), statuses: ['DA_VEDERE', 'COMPLETATO'] },
};
const ROW_PREVIEW = 12;
const STATUS_ORDER = ['IN_CORSO', 'DA_VEDERE', 'COMPLETATO', 'ABBANDONATO'];

/**
 * Ordine predefinito: per stato (In corso, Da vedere, Completato, Abbandonato); dentro lo stato prima le serie
 * con nuove puntate, poi quelle non terminate in attesa di episodi, infine le Terminate; a parità, le aggiunte più recenti.
 */
function seriesRank(e) {
  if (isMovie(e)) return 0;
  if (e.newEpisodes) return 0;
  return e.continuation?.status === 'TERMINATA' ? 2 : 1;
}

function defaultOrder(a, b) {
  return STATUS_ORDER.indexOf(a.status) - STATUS_ORDER.indexOf(b.status)
    || seriesRank(a) - seriesRank(b)
    || b.addedAt.localeCompare(a.addedAt);
}

function libraryCardHtml(e) {
  return `
    <article class="card ${e.status === 'ABBANDONATO' ? 'abandoned' : ''}" data-entry="${e.id}">
      ${posterHtml(e.posterUrl)}
      <div class="card-body">
        <div class="card-title">${escapeHtml(e.title)}</div>
        <div class="card-meta">${badge(e.type)} ${e.year ? `<span>${e.year}</span>` : ''} ${starsHtml(e.rating)}</div>
        ${statusHtml(e.status)}
        ${e.newEpisodes ? '<span class="new-episodes">Nuove puntate</span>' : ''}
        ${progressHtml(e)}
        <div class="row"><button class="danger" data-remove>Rimuovi</button></div>
      </div>
    </article>`;
}

function renderLibrary() {
  const group = LIBRARY_GROUPS[state.libraryGroup];
  $('#library-rows').classList.toggle('hidden', !!group);
  $('#library-full').classList.toggle('hidden', !group);
  if (!group) renderLibraryRows();
  else renderLibraryFull(group);
}

/** Vista iniziale: una riga per gruppo con i primi titoli nell'ordine predefinito. */
function renderLibraryRows() {
  const status = $('#library-status');
  status.textContent = state.library.length ? `${state.library.length} contenuti` : MSG.libraryEmpty;
  $('#library-rows').innerHTML = state.library.length ? Object.entries(LIBRARY_GROUPS).map(([key, g]) => {
    const entries = state.library.filter(g.match).sort(defaultOrder);
    return `
      <section class="library-row">
        <a class="library-row-head" href="#/library/${key}">
          <h2>${g.title}</h2>
          <span class="muted">${entries.length} contenut${entries.length === 1 ? 'o' : 'i'}</span>
          ${entries.length ? '<span class="see-all">Vedi tutti ›</span>' : ''}
        </a>
        ${entries.length
          ? `<div class="strip">${entries.slice(0, ROW_PREVIEW).map(libraryCardHtml).join('')}</div>`
          : '<p class="muted">Nessun contenuto.</p>'}
      </section>`;
  }).join('') : '';
}

/** Vista completa di un gruppo: filtri e ordinamento di UC-11, con l'ordine predefinito per stato. */
function renderLibraryFull(group) {
  $('#library-full-title').textContent = group.title;
  renderGenreOptions();
  const f = libraryFilters();
  const error = $('#library-error');
  error.textContent = '';
  $('#library-filters [name=from]').classList.remove('invalid');
  // UC-11 E3
  if (f.from && f.to && f.from > f.to) {
    error.textContent = MSG.dateRange;
    $('#library-filters [name=from]').classList.add('invalid');
  }
  const inGroup = state.library.filter(group.match);
  let entries = inGroup.filter((e) => {
    if (f.type && e.type !== f.type) return false;
    if (f.status && e.status !== f.status) return false;
    if (f.genre && !(e.genres || []).includes(f.genre)) return false;
    if (f.rating === 'none' && e.rating) return false;
    if (f.rating && f.rating !== 'none' && e.rating !== Number(f.rating)) return false;
    const added = e.addedAt.slice(0, 10);
    if (f.from && added < f.from) return false;
    if (f.to && added > f.to) return false;
    return true;
  });
  const sort = f.sort || 'default';
  if (sort === 'default') {
    entries = entries.sort(defaultOrder);
  } else {
    const dir = f.dir === 'asc' ? 1 : -1;
    const cmp = {
      title: (a, b) => a.title.localeCompare(b.title, 'it'),
      genre: (a, b) => ((a.genres || [])[0] || '').localeCompare((b.genres || [])[0] || '', 'it'),
      rating: (a, b) => (a.rating || 0) - (b.rating || 0),
      addedAt: (a, b) => a.addedAt.localeCompare(b.addedAt),
    }[sort];
    entries = entries.sort((a, b) => cmp(a, b) * dir);
  }
  $('#library-filters [name=dir]').disabled = sort === 'default';

  const status = $('#library-status');
  if (!inGroup.length) status.textContent = state.library.length ? 'Nessun contenuto in questa riga.' : MSG.libraryEmpty;
  else if (!entries.length) status.textContent = MSG.noMatch;
  else status.textContent = `${entries.length} di ${inGroup.length} contenuti`;

  // con l'ordine predefinito i titoli sono divisi per stato
  $('#library').innerHTML = sort === 'default'
    ? group.statuses.map((st) => {
      const list = entries.filter((e) => e.status === st);
      return list.length ? `<h3 class="status-head">${STATUS_LABEL[st]} <span class="muted">(${list.length})</span></h3>
        <div class="grid">${list.map(libraryCardHtml).join('')}</div>` : '';
    }).join('')
    : `<div class="grid">${entries.map(libraryCardHtml).join('')}</div>`;
}

/* ------------------------------------------------------- dashboard (UC-19) */

async function loadStats() {
  const status = $('#stats-status');
  status.textContent = 'Calcolo in corso...';
  try {
    const s = await api('/api/stats');
    status.textContent = `${s.libraryCount} contenuti in libreria, ${s.completedCount} completati`;
    renderStats($('#stats'), s);
  } catch (err) {
    status.textContent = '';
    toast(err.message, true);
  }
}

function renderStats(root, s) {
  const na = `<span class="muted">${MSG.notAvailable}</span>`;
  const avg = (v) => (v == null ? na : `${v.toFixed(1)} ★`);
  const maxGenre = Math.max(1, ...s.genres.map((g) => g.count));
  const maxMonth = Math.max(1, ...s.completedByMonth.map((m) => m.count));
  root.innerHTML = `
    <div class="tiles">
      <div class="tile"><div class="label">Tempo totale di visione</div>
        <div class="value">${s.totalMinutes ? escapeHtml(s.watchTimeLabel) : na}</div>
        ${s.withoutRuntime ? `<div class="sub">${s.withoutRuntime} contenut${s.withoutRuntime === 1 ? 'o escluso' : 'i esclusi'}: durata non indicata dal catalogo</div>` : ''}
      </div>
      <div class="tile"><div class="label">Genere preferito</div>
        <div class="value">${s.favoriteGenres.length ? escapeHtml(s.favoriteGenres.join(', ')) : na}</div>
        ${s.favoriteGenres.length > 1 ? '<div class="sub">a pari merito</div>' : ''}
      </div>
      <div class="tile"><div class="label">Rating medio</div>
        <div class="value">${avg(s.averageRating)}</div>
        <div class="sub">Film ${avg(s.averageRatingByType.FILM)} &middot; Serie TV ${avg(s.averageRatingByType.SERIE_TV)} &middot; Anime ${avg(s.averageRatingByType.ANIME)}</div>
      </div>
      <div class="tile"><div class="label">Titoli completati</div>
        <div class="value">${s.completedCount}</div>
        <div class="sub">su ${s.libraryCount} in libreria</div>
      </div>
    </div>
    <div class="charts">
      <div class="chart"><h3>Distribuzione per genere</h3>
        ${s.genres.length ? `<div class="bars">${s.genres.map((g) => `<div class="bar"><span>${escapeHtml(g.genre)}</span><div class="track"><span style="width:${(g.count / maxGenre) * 100}%"></span></div><span class="n">${g.count}</span></div>`).join('')}</div>` : na}
      </div>
      <div class="chart"><h3>Titoli completati mese per mese</h3>
        ${s.completedByMonth.length ? `<div class="bars">${s.completedByMonth.map((m) => `<div class="bar"><span>${formatMonth(m.month)}</span><div class="track"><span style="width:${(m.count / maxMonth) * 100}%"></span></div><span class="n">${m.count}</span></div>`).join('')}</div>` : na}
      </div>
      <div class="chart"><h3>Serie in attesa di nuovi episodi</h3>
        ${s.waiting.length ? `<ul class="waiting">${s.waiting.map((w) => `<li data-entry="${w.entryId}">
            ${w.posterUrl ? `<img class="thumb" src="${escapeHtml(w.posterUrl)}" alt="">` : '<span class="thumb"></span>'}
            <span class="t">${escapeHtml(w.title)}<small>${w.status === 'DATA' ? formatDate(w.nextDate) : 'Prossimamente'} &middot; ${w.watchedEpisodes}${w.episodeCount ? '/' + w.episodeCount : ''} episodi visti</small></span>
            ${badge(w.type)}
          </li>`).join('')}</ul>` : '<span class="muted">Nessuna serie in attesa</span>'}
      </div>
    </div>`;
}

/* ------------------------------------------ profilo e backup (UC-04, 20, 21) */

function renderVisibilityForm() {
  const u = state.user;
  if (!u) return;
  const form = $('#visibility-form');
  $(`[name=publicProfile][value=${u.publicProfile}]`, form).checked = true;
  form.showLibrary.checked = u.showLibrary;
  form.showStats.checked = u.showStats;
  form.showReviews.checked = u.showReviews;
  $('#sections').disabled = !u.publicProfile;
  $('#profile-link').classList.toggle('hidden', !u.publicProfile);
  $('#profile-url').value = `${location.origin}${u.profilePath}`;
}

async function saveVisibility(e) {
  e.preventDefault();
  const form = e.target;
  $$('[data-error]', form).forEach((p) => { p.textContent = ''; });
  const body = {
    publicProfile: form.publicProfile.value === 'true',
    showLibrary: form.showLibrary.checked,
    showStats: form.showStats.checked,
    showReviews: form.showReviews.checked,
  };
  if (body.publicProfile && !body.showLibrary && !body.showStats && !body.showReviews) {
    $('[data-error=sections]', form).textContent = 'Seleziona almeno una sezione da mostrare nel profilo pubblico';
    return;
  }
  try {
    state.user = await api('/api/auth/me/visibility', { method: 'PATCH', body });
    renderVisibilityForm();
    toast(body.publicProfile ? 'Profilo pubblico: il link è attivo' : 'Profilo privato: il link non è più raggiungibile');
  } catch (err) {
    showFieldErrors(form, err);
  }
}

/** UC-20: il file viene scaricato dal browser. */
async function exportBackup() {
  try {
    const res = await richiesta('/api/backup/export', { credentials: 'same-origin' });
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      throw new Error(data.message || 'Non è stato possibile creare il backup: riprova più tardi');
    }
    const name = /filename="([^"]+)"/.exec(res.headers.get('Content-Disposition') || '')?.[1] || 'watchtracker-backup.json';
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = Object.assign(document.createElement('a'), { href: url, download: name });
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
    toast(state.library.length ? 'Backup scaricato' : 'Il backup contiene solo le impostazioni: la libreria è vuota');
  } catch (err) {
    toast(err.message, true);
  }
}

/** UC-21 passi 1–4: scelta del file, validazione e riepilogo. */
async function previewBackup(file) {
  const form = $('#import-form');
  const error = $('[data-error=file]', form);
  error.textContent = '';
  $('#import-summary').classList.add('hidden');
  state.pendingBackup = null;
  if (!file) return;
  if (file.size > MAX_BACKUP_BYTES) { error.textContent = MSG.fileTooLarge; return; }
  const text = await file.text();
  try {
    JSON.parse(text);
  } catch {
    error.textContent = MSG.fileInvalid;
    return;
  }
  try {
    const s = await api('/api/backup/preview', { method: 'POST', body: text });
    state.pendingBackup = text;
    $('#import-summary-list').innerHTML = `
      <li>Esportato da <strong>${escapeHtml(s.exportedBy || '?')}</strong> il ${formatDate(s.exportedAt, { day: 'numeric', month: 'long', year: 'numeric', hour: '2-digit', minute: '2-digit' })}</li>
      <li>${s.entries} contenut${s.entries === 1 ? 'o' : 'i'}, di cui ${s.alreadyPresent} già present${s.alreadyPresent === 1 ? 'e' : 'i'} nella tua libreria (saranno fusi senza duplicati)</li>
      <li>${s.watchedEpisodes} episodi visti</li>
      <li>${s.ratings} rating e ${s.reviews} recensioni</li>
      ${s.settingsOnly ? '<li class="muted">Il backup contiene solo le impostazioni: la libreria era vuota</li>' : ''}`;
    $('#import-summary').classList.remove('hidden');
  } catch (err) {
    error.textContent = err.fields?.file || err.message;
  }
}

/** UC-21 passi 5–7: importazione dopo la conferma. */
async function importBackup(e) {
  e.preventDefault();
  if (!state.pendingBackup) return;
  const settings = $('#import-settings').checked;
  try {
    const r = await api(`/api/backup/import?settings=${settings}`, { method: 'POST', body: state.pendingBackup });
    toast(`Importazione completata: ${r.imported} contenuti importati, ${r.merged} fusi, ${r.watchedEpisodes} episodi aggiunti`);
    cancelImport();
    await loadLibrary(true);
    if (settings) { await loadSession(); renderVisibilityForm(); }
  } catch (err) {
    $('[data-error=file]', $('#import-form')).textContent = err.fields?.file || err.message;
  }
}

function cancelImport() {
  state.pendingBackup = null;
  $('#backup-file').value = '';
  $('#import-summary').classList.add('hidden');
  $('[data-error=file]', $('#import-form')).textContent = '';
}

/* -------------------------------------------------- profilo pubblico (UC-08) */

async function loadPublicProfile(nickname) {
  const root = $('#public-profile');
  root.innerHTML = '<p class="muted">Caricamento...</p>';
  let p;
  try {
    p = await api(`/api/profiles/${encodeURIComponent(nickname)}`);
  } catch (err) {
    root.innerHTML = `<div class="notice">${escapeHtml(err.status === 404 ? MSG.profileUnavailable : err.message)}</div>`;
    return;
  }
  const own = state.user && state.user.id === p.userId;
  const canReport = state.user && !own; // UC-08 passo 3: Segnala per un altro utente registrato
  root.innerHTML = `
    <div class="public-head">
      <h1>${escapeHtml(p.nickname)}</h1>
      <span class="muted">su WatchTracker dal ${formatDate(p.memberSince)}</span>
      ${own ? '<span class="muted">(questo è il tuo profilo pubblico, visibile a tutti in sola lettura)</span>' : ''}
      ${canReport ? '<button class="small" id="report-profile">Segnala profilo</button>' : ''}
    </div>
    <div id="profile-manage"></div>
    ${p.showLibrary ? `<section class="public-section"><h2>Libreria</h2>
      ${p.library.length ? `<div class="grid" id="public-library">${p.library.map((e, i) => `
        <article class="card" data-index="${i}">
          ${posterHtml(e.posterUrl)}
          <div class="card-body">
            <div class="card-title">${escapeHtml(e.title)}</div>
            <div class="card-meta">${badge(e.type)} ${e.year ? `<span>${e.year}</span>` : ''} ${starsHtml(e.rating)}</div>
            ${statusHtml(e.status)}
            ${progressHtml(e)}
          </div>
        </article>`).join('')}</div>` : '<p class="muted">La libreria è vuota.</p>'}
    </section>` : ''}
    ${p.showStats ? `<section class="public-section"><h2>Statistiche</h2><div id="public-stats"></div></section>` : ''}
    ${p.showReviews ? `<section class="public-section"><h2>Recensioni</h2>
      ${p.reviews.length ? `<div class="reviews">${p.reviews.map((r) => `
        <article class="review">
          ${r.posterUrl ? `<img class="thumb" src="${escapeHtml(r.posterUrl)}" alt="">` : '<span class="thumb"></span>'}
          <div class="body">
            <div class="head"><strong>${escapeHtml(r.title)}</strong> ${badge(r.type)} ${starsHtml(r.rating)}
              <span class="muted">${formatDate(r.reviewUpdatedAt)}</span>
              ${canReport ? `<button class="link small" data-report-review="${r.entryId}" data-title="${escapeHtml(r.title)}">Segnala</button>` : ''}</div>
            <p class="text">${escapeHtml(r.review)}</p>
          </div>
        </article>`).join('')}</div>` : '<p class="muted">Nessuna recensione pubblicata.</p>'}
    </section>` : ''}`;
  if (p.showStats) renderStats($('#public-stats'), p.stats);
  // UC-34 su un profilo o su una recensione
  $('#report-profile')?.addEventListener('click', () => openReport('PROFILO', p.userId, `Profilo di ${p.nickname}`));
  $$('[data-report-review]', root).forEach((b) => b.addEventListener('click', () =>
    openReport('RECENSIONE', Number(b.dataset.reportReview), `Recensione di ${p.nickname} su «${b.dataset.title}»`)));
  // UC-41, UC-42: funzioni del gestore utenti nel profilo di un utente
  if (state.user?.role === 'GESTORE_UTENTI' && !own) renderProfileManage(p.nickname);
  $('#public-library')?.addEventListener('click', (e) => {
    const card = e.target.closest('.card');
    if (!card) return;
    const entry = p.library[Number(card.dataset.index)];
    openDetail(entry.source, entry.externalId);
  });
}

/* ------------------------------------------------------------ navigazione */

function route() {
  const hash = location.hash || '#/search';
  const resetMatch = /^#\/reset\/([A-Za-z0-9_-]+)$/.exec(hash);
  if (resetMatch) {
    openReset(resetMatch[1]);
    return;
  }
  const publicMatch = /^#\/u\/([^/]+)$/.exec(hash);
  if (publicMatch) {
    showView('public');
    loadPublicProfile(decodeURIComponent(publicMatch[1]));
    return;
  }
  // link diretto a una scheda contenuto (UC-07), ad esempio da un profilo pubblico condiviso
  const contentMatch = /^#\/content\/(TMDB_MOVIE|TMDB_TV|MAL)\/([^/]+)$/.exec(hash);
  if (contentMatch) {
    if (state.view !== 'public') showView('search');
    openDetail(contentMatch[1], decodeURIComponent(contentMatch[2]));
    return;
  }
  // UC-25–UC-33: pagine dei gruppi di visione (groups.js)
  if (routeGroups(hash)) return;
  // UC-09, UC-35–UC-42: regole, ricorso e area Moderazione (moderation.js)
  if (routeModeration(hash)) return;
  const match = /^#\/(search|library|stats|profile)(?:\/(serie|film))?$/.exec(hash);
  const view = match?.[1] || 'search';
  const group = view === 'library' ? match?.[2] || null : null;
  if (group !== state.libraryGroup) {
    state.libraryGroup = group;
    $('#library-filters').reset(); // ogni riga si apre con i filtri azzerati
  }
  if (view !== 'search' && !state.user) {
    showView('search');
    openAuth('login');
    return;
  }
  showView(view);
  if (view === 'library') loadLibrary();
  if (view === 'stats') loadStats();
  if (view === 'profile') { renderVisibilityForm(); cancelImport(); }
}

function showView(view) {
  state.view = view;
  $$('.view').forEach((v) => v.classList.toggle('hidden', v.id !== `view-${view}`));
  $$('.nav-link').forEach((b) => b.classList.toggle('active', b.dataset.view === view));
}

document.addEventListener('DOMContentLoaded', async () => {
  $$('[data-close]').forEach((b) => b.addEventListener('click', () => b.closest('dialog').close()));
  $$('.tab').forEach((t) => t.addEventListener('click', () => switchTab(t.dataset.tab)));
  $('#detail').addEventListener('close', () => { state.detail = null; });

  bindAuthForm($('#login-form'), '/api/auth/login', 'Bentornato!');
  bindAuthForm($('#register-form'), '/api/auth/register', 'Account creato, benvenuto!', validateRegister);
  bindPasswordReset();

  $('#search-input').addEventListener('input', (e) => scheduleSearch(e.target.value.trim()));
  $('#search-form').addEventListener('submit', (e) => {
    e.preventDefault();
    searchNow($('#search-input').value.trim());
  });
  $('#results').addEventListener('click', (e) => {
    const card = e.target.closest('.card');
    if (!card) return;
    const c = state.results[Number(card.dataset.index)];
    openDetail(c.source, c.externalId);
  });

  const onLibraryClick = (e) => {
    const card = e.target.closest('.card');
    if (!card) return;
    const entry = state.library.find((x) => x.id === Number(card.dataset.entry));
    if (e.target.matches('[data-remove]')) removeEntry(entry, false);
    else openDetail(entry.source, entry.externalId);
  };
  $('#library').addEventListener('click', onLibraryClick);
  $('#library-rows').addEventListener('click', onLibraryClick);
  $('#library-filters').addEventListener('change', renderLibrary);
  $('#library-reset').addEventListener('click', () => { $('#library-filters').reset(); renderLibrary(); });

  $('#stats').addEventListener('click', (e) => {
    const li = e.target.closest('li[data-entry]');
    if (!li) return;
    const entry = state.library.find((x) => x.id === Number(li.dataset.entry));
    if (entry) openDetail(entry.source, entry.externalId);
  });

  $('#visibility-form').addEventListener('submit', saveVisibility);
  $('#visibility-form').addEventListener('change', (e) => {
    if (e.target.name === 'publicProfile') $('#sections').disabled = e.target.value !== 'true';
  });
  $('#copy-link').addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText($('#profile-url').value);
      toast('Link copiato');
    } catch {
      $('#profile-url').select();
      toast('Seleziona e copia il link');
    }
  });
  $('#export-backup').addEventListener('click', exportBackup);
  $('#backup-file').addEventListener('change', (e) => previewBackup(e.target.files[0]));
  $('#import-form').addEventListener('submit', importBackup);
  $('#import-cancel').addEventListener('click', cancelImport);

  window.addEventListener('hashchange', route);

  await loadSession();
  await loadLibrary(true);
  route();
  checkNewEpisodes(); // punto 8: a ogni accesso, anche con la sessione già aperta
  loadNotifications();
});
