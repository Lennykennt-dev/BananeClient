'use strict';
/* Banana Client Launcher – Oberflaeche. Copyright (c) 2026 Lennykennt, alle Rechte vorbehalten. */

// ---------- Hilfen ----------
const $ = (sel, root = document) => root.querySelector(sel);
const ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ESC[c]);
const fmtNum = (n) => new Intl.NumberFormat(window.I18N && I18N.lang === 'en' ? 'en-US' : 'de-DE', { notation: 'compact', maximumFractionDigits: 1 }).format(n || 0);
const fmtSize = (b) => (b > 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1024))} KB`);
const initials = (name) => (String(name).trim().split(/\s+/).map((w) => w[0]).join('').slice(0, 2) || '?').toUpperCase();
const headUrl = (uuid, size = 64) => `https://mc-heads.net/avatar/${encodeURIComponent(uuid)}/${size}`;

function timeAgo(ts) {
  if (!ts) return 'noch nie';
  const m = Math.round((Date.now() - ts) / 60000);
  if (m < 1) return 'gerade eben';
  if (m < 60) return `vor ${m} Min.`;
  const h = Math.round(m / 60);
  if (h < 24) return `vor ${h} Std.`;
  const d = Math.round(h / 24);
  return d === 1 ? 'gestern' : `vor ${d} Tagen`;
}

function debounce(fn, ms) {
  let t;
  return (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); };
}

// ---------- Zustand ----------
const S = {
  page: 'home',
  info: null,
  settings: null,
  accounts: { selected: null, accounts: [] },
  profiles: [],
  running: [],
  tasks: {},
  versions: null,
  view: { profileId: null, tab: 'mod', filter: '' },
  browse: { source: 'modrinth', type: 'mod', query: '', profileId: null, offset: 0, total: 0, hits: [], loading: false, error: null, installed: new Set(), busy: {} },
  menu: false,
  skins: { library: null, profile: null, profileFor: null, loading: false, error: null, back: false, busy: null },
};

const TYPES = [
  ['mod', 'Mods'],
  ['resourcepack', 'Ressourcenpakete'],
  ['shader', 'Shader'],
  ['datapack', 'Datapacks'],
  ['modpack', 'Modpacks'],
];
const TYPE_LABEL = Object.fromEntries(TYPES);
const NAV = [
  ['home', 'Start', 'home'],
  ['profiles', 'Profile', 'profiles'],
  ['discover', 'Entdecken', 'discover'],
  ['skins', 'Skins', 'shirt'],
  ['accounts', 'Accounts', 'users'],
  ['video', 'Video', 'tv'],
  ['sky', 'Himmel', 'cloudSun'],
  ['settings', 'Einstellungen', 'settings'],
];

/** API-Aufruf; Fehler werden als Meldung angezeigt. */
async function call(channel, ...args) {
  try {
    return await window.api.call(channel, ...args);
  } catch (e) {
    toast(e.message, 'error');
    throw e;
  }
}
const quiet = (channel, ...args) => window.api.call(channel, ...args).catch(() => null);

const selectedProfile = () => S.profiles.find((p) => p.id === (S.settings && S.settings.selectedProfile)) || S.profiles[0] || null;
const activeAccount = () => S.accounts.accounts.find((a) => a.uuid === S.accounts.selected) || null;
const isRunning = (profileId) => S.running.some((r) => r.profileId === profileId && r.state !== 'exited');
const clientVersions = () => (S.info && S.info.clientModVersions) || ['1.20.1', '1.21.11', '26.4'];
const usesClientMod = (p) => Boolean(p) && p.loader === 'fabric' && clientVersions().includes(p.mcVersion);
const clientJarFor = (p) => Boolean(S.info && S.info.clientJars && S.info.clientJars[p.mcVersion]);
const vulkanBuiltin = (mc) => { const m = /^(\d+)\.(\d+)/.exec(mc || ''); return Boolean(m) && (Number(m[1]) > 26 || (Number(m[1]) === 26 && Number(m[2]) >= 4)); };

// ---------- Meldungen ----------
function toast(text, type = 'info', ms = 6000) {
  const el = document.createElement('div');
  el.className = `toast ${type}`;
  const iconName = type === 'error' ? 'alert' : type === 'ok' ? 'check' : type === 'warn' ? 'alert' : 'sparkles';
  el.innerHTML = `${icon(iconName, 16)}<div>${esc(text)}</div><button class="x" aria-label="Schließen">${icon('x', 14)}</button>`;
  el.querySelector('.x').onclick = () => el.remove();
  $('#toasts').appendChild(el);
  setTimeout(() => el.remove(), type === 'error' ? Math.max(ms, 10000) : ms);
}

// ---------- Dialoge ----------
let modalResolve = null;
function openModal(html, onMount) {
  closeModal();
  const root = $('#modal-root');
  root.innerHTML = `<div class="overlay" data-action="modal-bg"><div class="modal" role="dialog" aria-modal="true">${html}</div></div>`;
  const first = root.querySelector('input, select, button.primary, button');
  if (first) first.focus();
  if (onMount) onMount(root.querySelector('.modal'));
}
function closeModal(value) {
  $('#modal-root').innerHTML = '';
  if (modalResolve) {
    const r = modalResolve;
    modalResolve = null;
    r(value);
  }
}
function confirmDialog({ title, text, ok = 'OK', danger = false, extra = '' }) {
  return new Promise((resolve) => {
    openModal(`<h2>${esc(title)}</h2><div class="body"><div class="muted">${esc(text)}</div>${extra}</div>
      <div class="foot"><button class="btn ghost" data-action="modal-cancel">Abbrechen</button>
      <button class="btn ${danger ? 'danger solid' : 'primary'}" data-action="modal-ok">${esc(ok)}</button></div>`);
    modalResolve = resolve;
  });
}

/** Badges verwalten darf nur Lennykennt (der Badge-Server prüft das zusätzlich über Mojang). */
const OWNER_NAME = 'lennykennt';
const isOwner = () => { const a = activeAccount(); return Boolean(a && a.name && a.name.toLowerCase() === OWNER_NAME); };

// ---------- Rahmen ----------
function renderNav() {
  const current = S.page === 'profile' ? 'profiles' : S.page;
  const nav = isOwner() ? [...NAV.slice(0, -1), ['badges', 'Badges', 'sparkles'], NAV[NAV.length - 1]] : NAV;
  $('#nav').innerHTML = nav.map(([id, label, ic]) =>
    `<button class="${current === id ? 'active' : ''}" data-action="nav" data-page="${id}">${icon(ic, 18)}<span>${label}</span></button>`).join('');
  $('#version-foot').textContent = S.info ? `Version ${S.info.version}` : '';
}

function renderRunning() {
  const live = S.running.filter((r) => r.state !== 'exited');
  $('#running').innerHTML = live.map((r) =>
    `<button class="running" data-action="open-logs" data-run="${esc(r.runId)}"><span class="pulse"></span><span class="grow"><b data-no-i18n>${esc(r.profileName)}</b><br><span class="muted">läuft · Logs öffnen</span></span></button>`).join('');
}

function renderTopbar() {
  const acc = activeAccount();
  const chip = acc
    ? `<button class="account-chip" data-action="toggle-menu" aria-haspopup="menu"><img class="head" src="${headUrl(acc.uuid)}" alt=""><span class="name" data-no-i18n>${esc(acc.name)}</span>${icon('chevronDown', 16)}</button>`
    : `<button class="btn primary" data-action="add-account">${icon('user', 16)}Mit Microsoft anmelden</button>`;
  $('#topbar').innerHTML = chip;
  renderMenu();
}

function renderMenu() {
  const root = $('#menu-root');
  if (!S.menu) {
    root.innerHTML = '';
    return;
  }
  const items = S.accounts.accounts.map((a) => `<button class="menu-item" data-action="select-account" data-uuid="${esc(a.uuid)}">
      <img class="head" src="${headUrl(a.uuid)}" alt=""><span class="grow"><b data-no-i18n>${esc(a.name)}</b></span>${a.uuid === S.accounts.selected ? `<span style="color:var(--emerald)">${icon('check', 16)}</span>` : ''}</button>`).join('');
  root.innerHTML = `<div class="menu" role="menu">${items}<div class="menu-sep"></div>
    <button class="menu-item" data-action="add-account">${icon('plus', 16)}<span>Account hinzufügen</span></button>
    <button class="menu-item" data-action="nav" data-page="accounts">${icon('users', 16)}<span>Accounts verwalten</span></button></div>`;
}

function render() {
  renderNav();
  renderTopbar();
  renderRunning();
  const page = $('#page');
  const scroll = page.scrollTop;
  const fn = PAGES[S.page] || PAGES.home;
  page.innerHTML = fn();
  const changed = S.page !== S._lastPage || S.view.profileId !== S._lastProfile;
  if (!changed) page.scrollTop = scroll;
  page.classList.remove('enter');
  if (changed) {
    void page.offsetWidth;
    page.classList.add('enter');
    if (window.warp) window.warp();
  }
  S._lastPage = S.page;
  S._lastProfile = S.view.profileId;
  updateTasks();
  if (PAGE_MOUNT[S.page]) PAGE_MOUNT[S.page]();
}

function go(page, extra = {}) {
  S.menu = false;
  Object.assign(S.view, extra.view || {});
  if (extra.browse) Object.assign(S.browse, extra.browse);
  S.page = page;
  render();
  $('#page').scrollTop = 0;
  if (page === 'discover') runSearch(true);
}

// ---------- Fortschritt ----------
function playButton(p, big = true) {
  const running = isRunning(p.id);
  const sub = running ? 'Läuft bereits – nochmal starten' : `${p.loader === 'fabric' ? 'Fabric' : 'Vanilla'} ${p.mcVersion}`;
  if (!big) {
    return `<button class="btn primary" data-action="launch" data-id="${esc(p.id)}" data-task="launch-${esc(p.id)}" data-small="1">${icon('play', 16)}Spielen</button>`;
  }
  return `<button class="play" data-action="launch" data-id="${esc(p.id)}" data-task="launch-${esc(p.id)}">
    <span class="fill"></span>${icon('play', 26)}<span class="label">Spielen<span class="sub">${esc(sub)}</span></span></button>`;
}

function updateTasks() {
  document.querySelectorAll('[data-task]').forEach((el) => {
    const t = S.tasks[el.dataset.task];
    if (el.classList.contains('play')) {
      el.disabled = Boolean(t);
      el.classList.toggle('busy', Boolean(t));
      const fill = el.querySelector('.fill');
      const sub = el.querySelector('.sub');
      if (t) {
        const pct = t.total ? Math.round((t.done / t.total) * 100) : 0;
        fill.style.width = `${pct}%`;
        sub.textContent = t.total > 1 ? `${t.text} ${pct}%` : t.text || 'Wird vorbereitet';
      } else {
        fill.style.width = '0';
        const p = S.profiles.find((x) => x.id === el.dataset.id);
        if (p) sub.textContent = isRunning(p.id) ? 'Läuft bereits – nochmal starten' : `${p.loader === 'fabric' ? 'Fabric' : 'Vanilla'} ${p.mcVersion}`;
      }
    } else if (el.dataset.small) {
      el.disabled = Boolean(t);
      el.innerHTML = t ? `<span class="spinner"></span>${esc(t.total > 1 ? `${Math.round((t.done / t.total) * 100)}%` : 'Startet …')}` : `${icon('play', 16)}Spielen`;
    } else if (el.dataset.taskText !== undefined) {
      el.textContent = t ? (t.total > 1 ? `${t.text} (${t.done}/${t.total})` : t.text || '') : '';
    }
  });
}

// ---------- Seiten ----------
const PAGES = {};
const PAGE_MOUNT = {};

PAGES.home = () => {
  const p = selectedProfile();
  const acc = activeAccount();
  if (!p) {
    return `<div class="page-head"><div><h1>Willkommen</h1><p class="lead">Leg dein erstes Profil an. Ein Profil ist eine Minecraft-Version mit eigenen Mods, Ressourcenpaketen und Welten.</p></div></div>
      <div class="empty"><h2>Noch kein Profil</h2><p>Für Banana Client wähle Fabric und Minecraft 1.20.1, 1.21.11 oder 26.4.</p>
      <div class="row" style="justify-content:center;margin-top:16px"><button class="btn primary" data-action="new-profile">${icon('plus', 16)}Profil erstellen</button>
      <button class="btn" data-action="import-modpack">${icon('upload', 16)}Modpack importieren</button>
      <button class="btn" data-action="import-launcher">${icon('download', 16)}Von anderem Launcher</button></div></div>`;
  }
  const notices = [];
  if (!acc) notices.push(`<div class="notice info">${icon('user', 18)}<div class="grow">Zum Spielen brauchst du einen Microsoft-Account mit Minecraft Java Edition.</div><button class="btn sm primary" data-action="add-account">Anmelden</button></div>`);
  if (usesClientMod(p) && S.info && !clientJarFor(p)) notices.push(`<div class="notice">${icon('alert', 18)}<div class="grow">Die Banana-Client-Mod wurde nicht gefunden. Das Spiel startet trotzdem, aber ohne Client-Menü.</div><button class="btn sm" data-action="nav" data-page="settings">Einstellungen</button></div>`);
  if (!usesClientMod(p)) notices.push(`<div class="notice info">${icon('sparkles', 18)}<div class="grow">Die Banana-Client-Mod läuft nur in Fabric-Profilen mit Minecraft 1.20.1, 1.21.11 oder 26.4. In diesem Profil startet Minecraft ohne Client-Menü.</div><button class="btn sm" data-action="new-profile">Passendes Profil erstellen</button></div>`);
  const others = S.profiles.slice(0, 6);
  return `${notices.length ? `<div class="settings" style="max-width:none;margin-bottom:18px">${notices.join('')}</div>` : ''}
  <div class="hero" style="--hero-color:${esc(p.color)}">
    ${heroFigure(p, acc)}
    <div>
      <div class="row"><span class="tag mono">${esc(p.mcVersion)}</span><span class="tag ${p.loader}">${p.loader === 'fabric' ? 'Fabric' : 'Vanilla'}</span>${usesClientMod(p) ? '<span class="tag client">Banana Client</span>' : ''}</div>
      <div class="hero-title" data-no-i18n>${esc(p.name)}</div>
      <div class="facts"><span>Zuletzt gespielt <b>${esc(timeAgo(p.lastPlayed))}</b></span><span>Arbeitsspeicher <b>${(p.memoryMb / 1024).toFixed(1).replace('.0', '')} GB</b></span>${p.server ? `<span>Verbindet mit <b>${esc(p.server)}</b></span>` : ''}</div>
    </div>
    <div class="hero-foot">
      <div class="profile-switch">${others.map((o) => `<button class="pill ${o.id === p.id ? 'on' : ''}" data-action="select-profile" data-id="${esc(o.id)}"><span class="dot" style="background:${esc(o.color)}"></span><span data-no-i18n>${esc(o.name)}</span></button>`).join('')}
        <button class="pill" data-action="new-profile">${icon('plus', 16)}Neu</button></div>
      ${playButton(p)}
    </div>
  </div>
  <div class="section">
    <div class="row" style="justify-content:space-between;margin-bottom:12px"><h2 style="margin:0">Profil verwalten</h2></div>
    <div class="grid">
      ${quickCard('package', 'Mods und Pakete', 'Inhalte dieses Profils ansehen', 'open-profile', p.id)}
      ${quickCard('discover', 'Neue Inhalte finden', 'Modrinth und CurseForge durchsuchen', 'discover-for', p.id)}
      ${quickCard('folder', 'Spielordner öffnen', 'Screenshots, Welten, Logs', 'open-folder', p.id)}
      ${quickCard('settings', 'Profil einstellen', 'Version, RAM, Server, Java', 'profile-settings', p.id)}
    </div>
  </div>`;
};

/** Startseite: mit eigenem Account der eigene Skin, sonst die Banane. */
function heroFigure(p, acc) {
  const K = S.skins;
  const P = acc && K.profileFor === acc.uuid ? K.profile : null;
  if (!acc || !P) return bananaSvg(p.color);
  const cape = P.capes ? ((P.capes.find((c) => c.active) || {}).data || '') : '';
  return `<div class="hero-skin" title="${esc(P.name)}"><canvas class="skin-big" data-skin="${P.skin ? esc(P.skin.data) : ''}" data-slim="${P.skin && P.skin.variant === 'slim' ? 1 : ''}" data-cape="${esc(cape)}" aria-label="Dein Skin"></canvas>
    <span class="hero-skin-name" data-no-i18n>${esc(P.name)}</span></div>`;
}

PAGE_MOUNT.home = () => {
  drawSkins();
  const acc = activeAccount();
  const K = S.skins;
  if (acc && !(K.profileFor === acc.uuid && K.profile) && !K.loading) {
    loadSkinProfile(false).then(() => { if (S.page === 'home' && K.profileFor === acc.uuid && K.profile) render(); });
  }
};

function bananaSvg(color) {
  const c = esc(color);
  return `<svg class="banana" viewBox="0 0 300 300" aria-hidden="true">
    <defs><linearGradient id="bn-peel" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#fff07a"/><stop offset=".55" stop-color="#ffd93b"/><stop offset="1" stop-color="#f5b82e"/></linearGradient></defs>
    <circle cx="160" cy="152" r="112" fill="${c}" opacity=".28"/>
    <path class="spark" d="M62 70l5 12 12 5-12 5-5 12-5-12-12-5 12-5z" fill="#ff8fab"/>
    <path class="spark b" d="M262 222l4 9 9 4-9 4-4 9-4-9-9-4 9-4z" fill="#f5b82e"/>
    <path class="spark c" d="M250 40l3 7 7 3-7 3-3 7-3-7-7-3 7-3z" fill="#4fae5c"/>
    <g class="bob">
      <ellipse cx="150" cy="278" rx="70" ry="8" fill="#5b3a1e" opacity=".1"/>
      <path d="M214 46C268 116 250 222 150 256 112 268 74 262 52 244c-2-8 6-14 14-13 52-5 92-35 106-81 12-38 8-70-4-94-2-12 36-22 46-10z" fill="url(#bn-peel)" stroke="#5b3a1e" stroke-width="5" stroke-linejoin="round"/>
      <path d="M168 56c12 24 16 56 4 94-14 46-54 76-106 81" fill="none" stroke="#e8a92a" stroke-width="6" stroke-linecap="round" opacity=".5"/>
      <path d="M182 30q6-14 22-10l6 22q-12 6-24 2z" fill="#7a5230" stroke="#5b3a1e" stroke-width="5" stroke-linejoin="round"/>
      <ellipse cx="56" cy="240" rx="9" ry="7" fill="#7a5230"/>
      <g class="eyes"><ellipse cx="192" cy="140" rx="7.5" ry="10" fill="#3b2414"/><circle cx="194.5" cy="135.5" r="3" fill="#fff"/>
        <ellipse cx="220" cy="133" rx="7.5" ry="10" fill="#3b2414"/><circle cx="222.5" cy="128.5" r="3" fill="#fff"/></g>
      <ellipse cx="181" cy="161" rx="9.5" ry="6" fill="#ff8fab" opacity=".75"/>
      <ellipse cx="231" cy="151" rx="9.5" ry="6" fill="#ff8fab" opacity=".75"/>
      <path d="M199 156q9 9 18-2" fill="none" stroke="#3b2414" stroke-width="4" stroke-linecap="round"/>
    </g>
  </svg>`;
}

function quickCard(ic, title, text, action, id) {
  return `<button class="card profile-card" style="text-align:left;color:inherit" data-action="${action}" data-id="${esc(id)}">
    <div class="top"><div class="thumb">${icon(ic, 20)}</div><div class="grow"><div class="title">${esc(title)}</div><div class="meta">${esc(text)}</div></div></div></button>`;
}

PAGES.profiles = () => {
  const cards = S.profiles.map((p) => `<div class="card profile-card" data-action="open-profile" data-id="${esc(p.id)}" tabindex="0">
      <div class="top"><div class="badge-block" style="background:${esc(p.color)}">${esc(initials(p.name))}</div>
        <div class="grow"><div class="title" data-no-i18n>${esc(p.name)}</div><div class="meta">${esc(timeAgo(p.lastPlayed))}</div></div></div>
      <div class="row"><span class="tag mono">${esc(p.mcVersion)}</span><span class="tag ${p.loader}">${p.loader === 'fabric' ? 'Fabric' : 'Vanilla'}</span>
        <span class="grow"></span>${isRunning(p.id) ? '<span class="pulse" title="Läuft"></span>' : ''}${playButton(p, false)}</div>
    </div>`).join('');
  return `<div class="page-head"><div><h1>Profile</h1><p class="lead">Jedes Profil hat eine feste Minecraft-Version und eigene Mods, Ressourcenpakete und Welten.</p></div>
    <div class="row"><button class="btn" data-action="import-launcher">${icon('download', 16)}Von anderem Launcher</button><button class="btn" data-action="import-modpack">${icon('upload', 16)}Modpack importieren</button><button class="btn primary" data-action="new-profile">${icon('plus', 16)}Neues Profil</button></div></div>
    ${S.profiles.length ? `<div class="grid">${cards}</div>` : `<div class="empty"><h2>Noch keine Profile</h2><p>Erstelle ein Profil oder importiere ein Modpack.</p></div>`}`;
};

// ---------- Profil-Detail ----------
PAGES.profile = () => {
  const p = S.profiles.find((x) => x.id === S.view.profileId);
  if (!p) return PAGES.profiles();
  const tabs = [...(p.loader === 'fabric' ? [['mod', 'Mods']] : []), ['resourcepack', 'Ressourcenpakete'], ['shader', 'Shader'], ['datapack', 'Datapacks'], ['settings', 'Einstellungen']];
  if (!tabs.some(([k]) => k === S.view.tab)) S.view.tab = tabs[0][0];
  return `<button class="btn ghost sm" data-action="nav" data-page="profiles" style="margin-left:-10px">${icon('arrowLeft', 16)}Alle Profile</button>
    <div class="page-head" style="margin-top:12px">
      <div class="row" style="gap:16px"><div class="badge-block" style="background:${esc(p.color)};width:56px;height:56px;font-size:20px">${esc(initials(p.name))}</div>
        <div><h1 data-no-i18n>${esc(p.name)}</h1><div class="row" style="margin-top:8px"><span class="tag mono">${esc(p.mcVersion)}</span><span class="tag ${p.loader}">${p.loader === 'fabric' ? `Fabric${p.loaderVersion ? ` ${esc(p.loaderVersion)}` : ''}` : 'Vanilla'}</span>${usesClientMod(p) ? '<span class="tag client">Banana Client</span>' : ''}</div></div></div>
      <div class="row"><button class="btn icon" title="Ordner öffnen" aria-label="Ordner öffnen" data-action="open-folder" data-id="${esc(p.id)}">${icon('folder', 18)}</button>
        <button class="btn icon" title="Profil kopieren" aria-label="Profil kopieren" data-action="duplicate-profile" data-id="${esc(p.id)}">${icon('duplicate', 18)}</button>
        ${playButton(p, false)}</div>
    </div>
    <div class="tabs">${tabs.map(([k, l]) => `<button class="${S.view.tab === k ? 'on' : ''}" data-action="tab" data-tab="${k}">${l}</button>`).join('')}</div>
    <div id="tab-body">${S.view.tab === 'settings' ? profileSettings(p) : '<div class="list"><div class="list-row"><div class="skeleton" style="height:40px;width:100%"></div></div></div>'}</div>`;
};

PAGE_MOUNT.profile = () => {
  if (S.view.tab !== 'settings') loadContentTab();
  else mountProfileSettings();
};

async function loadContentTab() {
  const p = S.profiles.find((x) => x.id === S.view.profileId);
  if (!p) return;
  const type = S.view.tab;
  let items;
  try {
    items = await window.api.call('content:list', p.id, type);
  } catch (e) {
    $('#tab-body').innerHTML = `<div class="notice">${esc(e.message)}</div>`;
    return;
  }
  if (S.page !== 'profile' || S.view.tab !== type) return;
  const worlds = type === 'datapack' ? (await quiet('content:worlds', p.id)) || [] : [];
  const f = S.view.filter.toLowerCase();
  const shown = items.filter((i) => !f || i.title.toLowerCase().includes(f) || i.base.toLowerCase().includes(f));
  const hint = {
    mod: 'Mods werden beim Start automatisch geladen. Mit dem Schalter deaktivierst du sie, ohne sie zu löschen.',
    resourcepack: 'Ressourcenpakete aktivierst du im Spiel unter Optionen → Ressourcenpakete.',
    shader: 'Shader brauchen die Mod Iris (in "Entdecken" unter Mods suchen). Aktivieren im Spiel unter Videoeinstellungen → Shader.',
    datapack: 'Datapacks gehören zu einer Welt. Kopiere sie hier in eine Welt oder wähle sie beim Erstellen einer neuen Welt unter "Datenpakete" aus.',
  }[type];
  const rows = shown.map((i) => `<div class="list-row ${i.enabled ? '' : 'off'}">
      ${i.icon ? `<img class="thumb" src="${esc(i.icon)}" alt="" loading="lazy">` : `<div class="thumb">${icon(type === 'mod' ? 'box' : type === 'shader' ? 'sun' : type === 'datapack' ? 'database' : 'image', 18)}</div>`}
      <div class="grow"><div class="t" data-no-i18n>${esc(i.title)}</div><div class="stats"><span data-no-i18n>${esc(i.base)}</span>${i.versionName ? `<span data-no-i18n>${esc(i.versionName)}</span>` : ''}${i.size ? `<span>${fmtSize(i.size)}</span>` : ''}${i.source ? `<span>${i.source === 'modrinth' ? 'Modrinth' : 'CurseForge'}</span>` : ''}</div></div>
      ${type === 'datapack' ? (worlds.length ? `<select class="input" style="width:180px;height:32px" data-world-for="${esc(i.file)}" data-no-i18n>${worlds.map((w) => `<option>${esc(w)}</option>`).join('')}</select><button class="btn sm" data-action="copy-datapack" data-file="${esc(i.file)}">In Welt kopieren</button>` : '<span class="hint">Noch keine Welt</span>')
        : i.locked ? '<span class="tag">Pausiert für Vulkan</span>'
        : `<label class="switch" title="${i.enabled ? 'Deaktivieren' : 'Aktivieren'}"><input type="checkbox" ${i.enabled ? 'checked' : ''} data-change="toggle-content" data-file="${esc(i.file)}" aria-label="${esc(i.title)} aktiv"><span></span></label>`}
      <button class="btn sm icon ghost" title="Löschen" aria-label="${esc(i.title)} löschen" data-action="remove-content" data-file="${esc(i.file)}" data-title="${esc(i.title)}">${icon('trash', 16)}</button>
    </div>`).join('');
  $('#tab-body').innerHTML = `<div class="toolbar">
      <div class="search">${icon('search', 16)}<input class="input" placeholder="${esc(TYPE_LABEL[type])} durchsuchen" value="${esc(S.view.filter)}" data-input="content-filter"></div>
      <button class="btn" data-action="open-folder" data-id="${esc(p.id)}" data-sub="${type}">${icon('folder', 16)}Ordner</button>
      <button class="btn primary" data-action="discover-for" data-id="${esc(p.id)}" data-type="${type}">${icon('plus', 16)}${esc(TYPE_LABEL[type])} hinzufügen</button>
    </div>
    <p class="hint" style="margin:-4px 0 14px">${esc(hint)}</p>
    ${items.length ? (shown.length ? `<div class="list">${rows}</div>` : '<div class="empty">Nichts gefunden.</div>')
      : `<div class="empty"><h2>Noch keine ${esc(TYPE_LABEL[type])}</h2><p>Füge welche über "Entdecken" hinzu oder leg Dateien in den Ordner.</p></div>`}`;
  const input = $('[data-input="content-filter"]');
  if (input && S._refocusFilter) {
    input.focus();
    input.setSelectionRange(input.value.length, input.value.length);
    S._refocusFilter = false;
  }
}

const COLORS = ['#ffd84d', '#ff9eb8', '#8fd694', '#8cc8ff', '#ffb36b', '#c9a7ff', '#ff7f7f', '#6fd8c8'];

function profileSettings(p) {
  const showClient = usesClientMod(p);
  return `<form class="settings" id="profile-form" data-id="${esc(p.id)}">
    <div class="set-row stack"><div class="two">
      <div class="field"><label for="pf-name">Name</label><input class="input" id="pf-name" name="name" maxlength="40" value="${esc(p.name)}"></div>
      <div class="field"><span class="label">Farbe</span><div class="row" id="pf-colors">${COLORS.map((c) => `<button type="button" class="dot" style="background:${c};width:26px;height:26px;cursor:pointer;border:0;${c === p.color ? 'box-shadow:0 0 0 2px #fffaf0, 0 0 0 4px #5b3a1e' : ''}" data-action="pick-color" data-color="${c}" aria-label="Farbe ${c}"></button>`).join('')}</div></div>
    </div></div>
    <div class="set-row stack"><div class="two">
      <div class="field"><label for="pf-version">Minecraft-Version</label><select class="input" id="pf-version" name="mcVersion"><option>${esc(p.mcVersion)}</option></select></div>
      <div class="field"><span class="label">Loader</span><div class="segmented" id="pf-loader">
        <button type="button" class="${p.loader === 'fabric' ? 'on' : ''}" data-action="pf-loader" data-loader="fabric">Fabric</button>
        <button type="button" class="${p.loader === 'vanilla' ? 'on' : ''}" data-action="pf-loader" data-loader="vanilla">Vanilla</button></div></div>
    </div>
    <div class="field" id="pf-loader-row" ${p.loader === 'fabric' ? '' : 'hidden'}><label for="pf-loaderVersion">Fabric-Loader-Version</label><select class="input" id="pf-loaderVersion" name="loaderVersion"><option value="">Neueste stabile</option>${p.loaderVersion ? `<option selected>${esc(p.loaderVersion)}</option>` : ''}</select></div>
    <span class="hint">Beim Versionswechsel bleiben Welten erhalten. Mods für eine andere Version musst du eventuell neu installieren.</span></div>
    <div class="set-row stack"><div class="field"><span class="label">Arbeitsspeicher</span><div class="mem"><input type="range" min="1024" max="16384" step="512" name="memoryMb" value="${p.memoryMb}" data-input="mem-out"><output>${(p.memoryMb / 1024).toFixed(1)} GB</output></div><span class="hint">4 GB reichen für die meisten Profile. Große Modpacks brauchen 6–8 GB.</span></div></div>
    <div class="set-row stack"><div class="two">
      <div class="field"><label for="pf-server">Direkt mit Server verbinden (optional)</label><input class="input" id="pf-server" name="server" placeholder="play.beispiel.de" value="${esc(p.server || '')}"></div>
      <div class="field"><span class="label">Fenstergröße (optional)</span><div class="row"><input class="input" name="width" type="number" min="320" placeholder="Breite" value="${p.width || ''}"><input class="input" name="height" type="number" min="240" placeholder="Höhe" value="${p.height || ''}"></div></div>
    </div>
    <div class="field"><label for="pf-java">Zusätzliche Java-Argumente (optional)</label><input class="input" id="pf-java" name="javaArgs" placeholder="-Dbeispiel=wert" value="${esc(p.javaArgs || '')}"></div></div>
    ${p.loader === 'fabric' ? (vulkanBuiltin(p.mcVersion)
    ? `<div class="notice info">${icon('sparkles', 18)}<div>Minecraft ${esc(p.mcVersion)} rendert schon von sich aus mit Vulkan. VulkanMod ist hier nicht nötig.</div></div>`
    : `<div class="set-row"><div class="txt"><b>Vulkan-Renderer (VulkanMod)</b><span>Ersetzt OpenGL durch Vulkan und bringt oft mehr FPS. Sodium, Iris und ImmediatelyFast werden dafür automatisch pausiert, Shader gehen dann nicht.</span></div>
      <label class="switch"><input type="checkbox" name="vulkan" ${p.vulkan ? 'checked' : ''} aria-label="Vulkan-Renderer"><span></span></label></div>`) : ''}
    ${showClient ? '<div class="notice info">' + icon('sparkles', 18) + '<div>Die Banana-Client-Mod wird in dieses Profil bei jedem Start automatisch eingebunden.</div></div>' : `<div class="notice">${icon('alert', 18)}<div class="grow">Die Banana-Client-Mod ist für Fabric mit Minecraft 1.20.1, 1.21.11 und 26.4 gebaut und läuft in diesem Profil nicht. Stell oben Loader und Version um, damit sie automatisch eingebunden wird.</div></div>`}
    <div class="row" style="justify-content:space-between">
      <button type="button" class="btn danger" data-action="delete-profile" data-id="${esc(p.id)}">${icon('trash', 16)}Profil löschen</button>
      <button type="submit" class="btn primary">${icon('check', 16)}Änderungen speichern</button>
    </div>
  </form>`;
}

async function fillVersionSelect(select, current) {
  const list = await loadVersions();
  if (!list) return;
  const ids = list.map((v) => v.id);
  if (current && !ids.includes(current)) ids.unshift(current);
  select.innerHTML = ids.map((id) => `<option ${id === current ? 'selected' : ''}>${esc(id)}</option>`).join('');
}

async function fillLoaderSelect(select, mc, current) {
  const loaders = await quiet('fabric:loaders', mc);
  if (!loaders) return;
  select.innerHTML = `<option value="">Neueste stabile</option>${loaders.slice(0, 40).map((l) => `<option ${l.version === current ? 'selected' : ''} value="${esc(l.version)}">${esc(l.version)}${l.stable ? '' : ' (Beta)'}</option>`).join('')}`;
}

async function loadVersions() {
  if (!S.versions) S.versions = await quiet('versions:list', { snapshots: S.settings && S.settings.showSnapshots });
  return S.versions;
}

function mountProfileSettings() {
  const form = $('#profile-form');
  if (!form) return;
  const p = S.profiles.find((x) => x.id === form.dataset.id);
  fillVersionSelect($('#pf-version'), p.mcVersion);
  if (p.loader === 'fabric') fillLoaderSelect($('#pf-loaderVersion'), p.mcVersion, p.loaderVersion);
  $('#pf-version').addEventListener('change', (e) => {
    if (form.dataset.loader !== 'vanilla' && p.loader === 'fabric') fillLoaderSelect($('#pf-loaderVersion'), e.target.value, null);
  });
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const fd = new FormData(form);
    const loader = form.dataset.loader || p.loader;
    const changes = {
      name: fd.get('name'),
      mcVersion: fd.get('mcVersion'),
      loader,
      loaderVersion: loader === 'fabric' ? fd.get('loaderVersion') || null : null,
      memoryMb: Number(fd.get('memoryMb')),
      server: String(fd.get('server') || '').trim(),
      width: fd.get('width') ? Number(fd.get('width')) : null,
      height: fd.get('height') ? Number(fd.get('height')) : null,
      javaArgs: String(fd.get('javaArgs') || '').trim(),
      color: form.dataset.color || p.color,
      vulkan: fd.get('vulkan') === 'on',
    };
    if (changes.mcVersion !== p.mcVersion && p.mcVersion) {
      const ok = await confirmDialog({ title: 'Version wechseln?', text: `Das Profil wechselt von ${p.mcVersion} auf ${changes.mcVersion}. Öffne Welten aus neueren Versionen nicht in älteren, sonst können sie beschädigt werden.`, ok: 'Wechseln' });
      if (!ok) return;
    }
    await call('profiles:update', p.id, changes);
    await refreshProfiles();
    toast('Profil gespeichert', 'ok', 3000);
    render();
  });
}

// ---------- Entdecken ----------
PAGES.discover = () => {
  const b = S.browse;
  if (!b.profileId || !S.profiles.some((p) => p.id === b.profileId)) b.profileId = (selectedProfile() || {}).id || null;
  const target = S.profiles.find((p) => p.id === b.profileId);
  const needsKey = b.source === 'curseforge' && !(S.settings && S.settings.curseforgeApiKey);
  const notices = [];
  if (needsKey) notices.push(`<div class="notice info">${icon('key', 18)}<div class="grow">CurseForge braucht einen kostenlosen API-Schlüssel. Trag ihn in den Einstellungen ein.</div><button class="btn sm" data-action="nav" data-page="settings">Einstellungen</button></div>`);
  if (b.type !== 'modpack' && !target) notices.push(`<div class="notice">${icon('alert', 18)}<div class="grow">Erstelle zuerst ein Profil, in das installiert werden soll.</div><button class="btn sm" data-action="new-profile">Profil erstellen</button></div>`);
  if (b.type === 'mod' && target && target.loader !== 'fabric') notices.push(`<div class="notice">${icon('alert', 18)}<div class="grow">"${esc(target.name)}" ist ein Vanilla-Profil. Mods brauchen ein Fabric-Profil.</div></div>`);
  return `<div class="page-head"><div><h1>Entdecken</h1><p class="lead">Mods, Ressourcenpakete, Shader, Datapacks und Modpacks von Modrinth und CurseForge.</p></div>
      <div class="segmented">${['modrinth', 'curseforge'].map((s) => `<button class="${b.source === s ? 'on' : ''}" data-action="browse-source" data-source="${s}">${s === 'modrinth' ? 'Modrinth' : 'CurseForge'}</button>`).join('')}</div></div>
    <div class="toolbar">
      <div class="segmented">${TYPES.map(([k, l]) => `<button class="${b.type === k ? 'on' : ''}" data-action="browse-type" data-type="${k}">${l}</button>`).join('')}</div>
      <span class="grow"></span>
      ${b.type !== 'modpack' ? `<label class="row small muted">Installieren in <select class="input" style="width:220px;height:34px" data-change="browse-profile" data-no-i18n>${S.profiles.map((p) => `<option value="${esc(p.id)}" ${p.id === b.profileId ? 'selected' : ''}>${esc(p.name)} (${esc(p.mcVersion)})</option>`).join('')}</select></label>` : `<button class="btn" data-action="import-modpack">${icon('upload', 16)}Datei importieren</button>`}
    </div>
    <div class="toolbar"><div class="search">${icon('search', 16)}<input class="input" placeholder="${esc(TYPE_LABEL[b.type])} suchen" value="${esc(b.query)}" data-input="browse-query" aria-label="Suche"></div></div>
    ${notices.length ? `<div class="settings" style="max-width:none;margin-bottom:14px">${notices.join('')}</div>` : ''}
    <div id="results">${resultsHtml()}</div>`;
};

function resultsHtml() {
  const b = S.browse;
  if (b.loading && !b.hits.length) return `<div class="list">${Array.from({ length: 6 }, () => '<div class="list-row"><div class="skeleton" style="width:56px;height:56px"></div><div class="grow"><div class="skeleton" style="height:14px;width:40%;margin-bottom:8px"></div><div class="skeleton" style="height:12px;width:80%"></div></div></div>').join('')}</div>`;
  if (b.error) return `<div class="notice">${icon('alert', 18)}<div>${esc(b.error)}</div></div>`;
  if (!b.hits.length) return '<div class="empty"><h2>Keine Treffer</h2><p>Versuch einen anderen Suchbegriff oder eine andere Kategorie.</p></div>';
  const target = S.profiles.find((p) => p.id === b.profileId);
  const rows = b.hits.map((h) => {
    const key = `${h.source}:${h.id}`;
    const busy = b.busy[key];
    const installed = b.type !== 'modpack' && b.installed.has(key);
    let btn;
    if (busy) btn = `<button class="btn" disabled><span class="spinner"></span>Installiere</button>`;
    else if (installed) btn = `<button class="btn" data-action="install" data-id="${esc(h.id)}" title="Erneut installieren / aktualisieren">${icon('check', 16)}Installiert</button>`;
    else if (b.type === 'modpack') btn = `<button class="btn primary" data-action="install" data-id="${esc(h.id)}">${icon('download', 16)}Als Profil installieren</button>`;
    else btn = `<button class="btn primary" data-action="install" data-id="${esc(h.id)}" ${target ? '' : 'disabled'}>${icon('download', 16)}Installieren</button>`;
    return `<div class="list-row">
      ${h.icon ? `<img class="thumb lg" src="${esc(h.icon)}" alt="" loading="lazy">` : `<div class="thumb lg">${icon('box', 22)}</div>`}
      <div class="grow"><div class="t"><span data-no-i18n>${esc(h.title)}</span> <span class="muted small" style="font-weight:500">von <span data-no-i18n>${esc(h.author || '?')}</span></span></div>
        <div class="d" data-no-i18n>${esc(h.description)}</div>
        <div class="stats"><span>${icon('download', 12)}</span><span style="margin-left:-8px">${fmtNum(h.downloads)}</span><span class="hint" data-task="${b.type === 'modpack' ? 'modpack' : 'install'}-${esc(h.source)}-${esc(h.id)}" data-task-text></span></div></div>
      ${h.url ? `<button class="btn icon ghost" title="Projektseite öffnen" aria-label="Projektseite öffnen" data-action="external" data-url="${esc(h.url)}">${icon('external', 16)}</button>` : ''}
      ${btn}</div>`;
  }).join('');
  const page = Math.floor(b.offset / 20) + 1;
  const pages = Math.max(1, Math.ceil(b.total / 20));
  return `<div class="list">${rows}</div>
    <div class="pager"><button class="btn sm" data-action="page" data-dir="-1" ${page <= 1 ? 'disabled' : ''}>Zurück</button><span>Seite ${page} von ${fmtNum(pages)}</span><button class="btn sm" data-action="page" data-dir="1" ${page >= pages ? 'disabled' : ''}>Weiter</button></div>`;
}

let searchSeq = 0;
async function runSearch(reset) {
  const b = S.browse;
  if (reset) b.offset = 0;
  const target = S.profiles.find((p) => p.id === b.profileId);
  if (b.source === 'curseforge' && !(S.settings && S.settings.curseforgeApiKey)) {
    b.hits = [];
    b.error = null;
    b.loading = false;
    if ($('#results')) $('#results').innerHTML = '';
    return;
  }
  const seq = ++searchSeq;
  b.loading = true;
  b.error = null;
  if (reset) b.hits = [];
  if ($('#results')) $('#results').innerHTML = resultsHtml();
  try {
    const params = {
      type: b.type,
      query: b.query.trim(),
      offset: b.offset,
      mcVersion: b.type === 'modpack' ? undefined : target ? target.mcVersion : undefined,
      loader: b.type === 'modpack' ? 'fabric' : target ? target.loader : undefined,
    };
    const [res, installed] = await Promise.all([
      window.api.call('browse:search', b.source, params),
      target ? quiet('content:installed', target.id) : Promise.resolve([]),
    ]);
    if (seq !== searchSeq) return;
    b.hits = res.hits;
    b.total = res.total;
    b.installed = new Set(installed || []);
  } catch (e) {
    if (seq !== searchSeq) return;
    b.error = e.message.includes('HTTP 403') ? 'Der CurseForge-API-Schlüssel wurde abgelehnt. Prüfe ihn in den Einstellungen.' : `Suche fehlgeschlagen: ${e.message}`;
    b.hits = [];
  } finally {
    if (seq === searchSeq) {
      b.loading = false;
      if ($('#results') && S.page === 'discover') {
        $('#results').innerHTML = resultsHtml();
        updateTasks();
      }
    }
  }
}
const searchLater = debounce(() => runSearch(true), 350);

// ---------- Accounts ----------
PAGES.accounts = () => {
  const missingId = S.settings && !S.settings.azureClientId;
  const rows = S.accounts.accounts.map((a) => `<div class="list-row">
      <img class="head lg" src="${headUrl(a.uuid, 88)}" alt="">
      <div class="grow"><div class="t" data-no-i18n>${esc(a.name)}</div><div class="stats"><span>Zuletzt verwendet ${esc(timeAgo(a.lastUsed))}</span></div></div>
      ${a.uuid === S.accounts.selected ? `<span class="tag ok">${icon('check', 14)}Aktiv</span>` : `<button class="btn" data-action="select-account" data-uuid="${esc(a.uuid)}">Verwenden</button>`}
      <button class="btn icon ghost" title="Entfernen" aria-label="${esc(a.name)} entfernen" data-action="remove-account" data-uuid="${esc(a.uuid)}" data-name="${esc(a.name)}">${icon('trash', 16)}</button>
    </div>`).join('');
  return `<div class="page-head"><div><h1>Accounts</h1><p class="lead">Melde dich mit mehreren Microsoft-Accounts an und wechsle mit einem Klick oben rechts.</p></div>
    <button class="btn primary" data-action="add-account">${icon('plus', 16)}Account hinzufügen</button></div>
    ${missingId ? `<div class="notice info" style="margin-bottom:16px">${icon('key', 18)}<div class="grow">Für die Anmeldung braucht der Launcher eine eigene Azure-App-ID. Wie du sie bekommst, steht in der ANLEITUNG.</div><button class="btn sm" data-action="nav" data-page="settings">Eintragen</button></div>` : ''}
    ${S.accounts.accounts.length ? `<div class="list">${rows}</div>` : '<div class="empty"><h2>Noch kein Account</h2><p>Du brauchst ein Microsoft-Konto, das Minecraft: Java Edition besitzt.</p></div>'}
    <p class="hint" style="margin-top:14px">${S.info && S.info.encryption ? 'Anmeldedaten werden verschlüsselt im Schlüsselbund deines Systems gesichert.' : 'Hinweis: Dein System bietet keine Verschlüsselung an, Anmeldedaten liegen unverschlüsselt im Datenordner.'}</p>`;
};


// ---------- Skins ----------
const VARIANT_LABEL = { classic: 'Breite Arme', slim: 'Schmale Arme' };

function skinStage() {
  const K = S.skins;
  const acc = activeAccount();
  if (!acc) {
    return `<div class="skin-stage card"><canvas class="skin-big" data-skin="" aria-hidden="true"></canvas>
      <div class="stage-info"><h2>Kein Account</h2><p class="muted">Melde dich an, um deinen Skin und Umhang zu ändern. Deine Skin-Sammlung kannst du schon jetzt anlegen.</p>
      <button class="btn primary" data-action="add-account">${icon('user', 16)}Mit Microsoft anmelden</button></div></div>`;
  }
  const P = K.profileFor === acc.uuid ? K.profile : null;
  let info;
  if (K.loading && !P) info = '<p class="muted">Skin wird geladen …</p>';
  else if (K.error && !P) info = `<p class="muted">${esc(K.error)}</p><button class="btn sm" data-action="skins-reload">${icon('refresh', 14)}Nochmal versuchen</button>`;
  else if (P) {
    const variant = P.skin ? (VARIANT_LABEL[P.skin.variant] || '') : 'Standard-Skin';
    info = `<div class="row" style="justify-content:center"><span class="tag">${esc(variant)}</span></div>`;
  } else info = '';
  const capes = P && P.capes && P.capes.length
    ? `<div class="capes"><div class="label">Umhang</div><div class="cape-row">
        <button class="cape ${P.capes.some((c) => c.active) ? '' : 'on'}" data-action="skins-cape" data-id="" title="Kein Umhang"><span class="none">${icon('x', 16)}</span><span>Keiner</span></button>
        ${P.capes.map((c) => `<button class="cape ${c.active ? 'on' : ''}" data-action="skins-cape" data-id="${esc(c.id)}" title="${esc(c.alias)}"><canvas data-cape="${esc(c.data)}"></canvas><span data-no-i18n>${esc(c.alias)}</span></button>`).join('')}
      </div></div>` : '';
  const busy = Boolean(K.busy);
  return `<div class="skin-stage card">
    <canvas class="skin-big" data-skin="${P && P.skin ? esc(P.skin.data) : ''}" data-slim="${P && P.skin && P.skin.variant === 'slim' ? 1 : ''}" data-back="${K.back ? 1 : ''}" data-cape="${esc(P && P.capes ? ((P.capes.find((c) => c.active) || {}).data || '') : '')}" aria-label="Vorschau deines Skins"></canvas>
    <button class="btn icon ghost turn" data-action="skins-turn" title="Drehen" aria-label="Drehen">${icon('rotate', 16)}</button>
    <div class="stage-info">
      <h2 data-no-i18n>${esc(P ? P.name : acc.name)}</h2>${info}
      <div class="row stage-actions">
        <button class="btn sm" data-action="skins-save-current" ${busy || !P || !P.skin ? 'disabled' : ''}>${icon('download', 14)}In Sammlung speichern</button>
        <button class="btn sm ghost" data-action="skins-reset" ${busy || !P || !P.skin ? 'disabled' : ''}>${icon('rotate', 14)}Standard-Skin</button>
      </div>
    </div>
    ${capes}
  </div>`;
}

PAGES.skins = () => {
  const K = S.skins;
  const acc = activeAccount();
  const lib = K.library || [];
  const cards = lib.map((k) => `<div class="card skin-card ${k.active ? 'on' : ''}">
      <canvas class="skin-mini" data-skin="${esc(k.data)}" data-slim="${k.variant === 'slim' ? 1 : ''}" aria-hidden="true"></canvas>
      <div class="title" data-no-i18n>${esc(k.name)}</div>
      <span class="tag">${esc(VARIANT_LABEL[k.variant] || k.variant)}</span>
      <div class="row skin-actions">
        ${k.active
          ? `<button class="btn sm grow worn" disabled>Angezogen</button>`
          : `<button class="btn sm primary grow" data-action="skins-apply" data-id="${esc(k.id)}" ${!acc || K.busy ? 'disabled' : ''}>${K.busy === k.id ? 'Wird angezogen …' : 'Anziehen'}</button>`}
        <button class="btn icon sm ghost" data-action="skins-edit" data-id="${esc(k.id)}" title="Bearbeiten" aria-label="Bearbeiten">${icon('edit', 14)}</button>
        <button class="btn icon sm ghost" data-action="skins-remove" data-id="${esc(k.id)}" data-name="${esc(k.name)}" title="Löschen" aria-label="Löschen">${icon('trash', 14)}</button>
      </div>
    </div>`).join('');
  const empty = K.library === null ? '<p class="muted">Sammlung wird geladen …</p>'
    : `<div class="empty"><h2>Noch keine Skins</h2><p>Füge eine PNG-Datei hinzu oder übernimm den Skin eines Spielers.</p></div>`;
  return `<div class="page-head"><div><h1>Skins</h1><p class="lead">Wähle, was dein Account trägt, und sammle neue Skins. Andere sehen den neuen Skin, sobald du einem Server neu beitrittst.</p></div>
    <div class="row"><button class="btn" data-action="skins-from-player">${icon('users', 16)}Von Spieler übernehmen</button>
    <button class="btn primary" data-action="skins-add">${icon('plus', 16)}Skin hinzufügen</button></div></div>
    <div class="skins-layout">${skinStage()}
      <div><h2 class="section-title">Meine Skins</h2>${lib.length ? `<div class="skin-grid">${cards}</div>` : empty}</div>
    </div>`;
};

/** Nur die große Figur umdrehen, ohne die Seite neu aufzubauen. */
function drawSkinsTurn() {
  const c = document.querySelector('canvas.skin-big');
  if (!c) return;
  c.dataset.back = S.skins.back ? '1' : '';
  c.classList.remove('spin');
  void c.offsetWidth;
  c.classList.add('spin');
  window.SkinView.draw(c, c.dataset.skin, { slim: Boolean(c.dataset.slim), back: S.skins.back, cape: c.dataset.cape || '' });
}

function drawSkins() {
  if (!window.SkinView) return;
  document.querySelectorAll('canvas[data-skin]').forEach((c) => {
    window.SkinView.draw(c, c.dataset.skin, { slim: Boolean(c.dataset.slim), back: Boolean(c.dataset.back), cape: c.dataset.cape || '' });
  });
  document.querySelectorAll('canvas[data-cape]:not([data-skin])').forEach((c) => window.SkinView.drawCape(c, c.dataset.cape));
}

async function loadSkinLibrary() {
  S.skins.library = (await quiet('skins:list')) || [];
}

async function loadSkinProfile(force) {
  const acc = activeAccount();
  const K = S.skins;
  if (!acc || K.loading || (!force && K.profileFor === acc.uuid && K.profile)) return;
  K.loading = true;
  K.error = null;
  if (S.page === 'skins') render();
  try {
    K.profile = await window.api.call('skins:profile');
    K.profileFor = acc.uuid;
    await loadSkinLibrary();
  } catch (e) {
    K.error = e.message;
    if (e.code === 'reauth') toast(e.message, 'warn');
  } finally {
    K.loading = false;
  }
  if (S.page === 'skins') render();
}

PAGE_MOUNT.skins = () => {
  drawSkins();
  if (S.skins.library === null) loadSkinLibrary().then(() => { if (S.page === 'skins') render(); });
  loadSkinProfile(false);
};

/** Fortschritt beim Anziehen o. Ä.: Knöpfe sperren, danach Profil und Sammlung neu zeichnen. */
async function skinTask(id, fn) {
  if (S.skins.busy) return;
  S.skins.busy = id || 'any';
  render();
  try {
    const profile = await fn();
    const acc = activeAccount();
    if (profile && profile.name !== undefined && acc) {
      S.skins.profile = profile;
      S.skins.profileFor = acc.uuid;
      S.skins.error = null;
    }
    await loadSkinLibrary();
    return true;
  } catch (e) {
    toast(e.message, e.code === 'reauth' ? 'warn' : 'error');
    return false;
  } finally {
    S.skins.busy = null;
    if (S.page === 'skins') render();
  }
}

function variantPicker(current) {
  return `<div class="seg" role="radiogroup" aria-label="Armbreite">
    ${['classic', 'slim'].map((v) => `<label class="${current === v ? 'on' : ''}"><input type="radio" name="variant" value="${v}" ${current === v ? 'checked' : ''}>${esc(VARIANT_LABEL[v])}</label>`).join('')}
  </div>`;
}

function mountVariantPicker(modal, canvas, data) {
  const redraw = () => {
    const v = modal.querySelector('input[name=variant]:checked').value;
    modal.querySelectorAll('.seg label').forEach((l) => l.classList.toggle('on', l.querySelector('input').checked));
    window.SkinView.draw(canvas, data, { slim: v === 'slim' });
  };
  modal.querySelectorAll('input[name=variant]').forEach((r) => r.addEventListener('change', redraw));
  redraw();
}

async function addSkinDialog() {
  let picked;
  try {
    picked = await window.api.call('skins:pick');
  } catch (e) {
    toast(e.message, 'error');
    return;
  }
  if (!picked) return;
  const acc = activeAccount();
  openModal(`<h2>Skin hinzufügen</h2><div class="body skin-add">
      <canvas class="skin-preview" aria-hidden="true"></canvas>
      <div class="grow">
        <label class="field"><span>Name</span><input class="input" name="skinName" maxlength="40" value="${esc(picked.name)}"></label>
        <div class="field"><span>Armbreite</span>${variantPicker(picked.variant)}</div>
        <p class="hint">Die Armbreite wurde aus dem Bild erkannt. Schmale Arme entsprechen Alex, breite Arme Steve.</p>
        ${acc ? '<label class="check"><input type="checkbox" name="wear" checked> Gleich anziehen</label>' : ''}
      </div></div>
    <div class="foot"><button class="btn ghost" data-action="modal-cancel">Abbrechen</button><button class="btn primary" data-action="skins-add-save">${icon('check', 16)}Speichern</button></div>`,
  (modal) => mountVariantPicker(modal, modal.querySelector('.skin-preview'), picked.data));
  S.skins.pending = picked;
}

async function saveNewSkin() {
  const modal = $('#modal-root .modal');
  const picked = S.skins.pending;
  if (!modal || !picked) return;
  const name = modal.querySelector('[name=skinName]').value;
  const variant = modal.querySelector('input[name=variant]:checked').value;
  const wear = modal.querySelector('[name=wear]');
  const doWear = Boolean(wear && wear.checked);
  closeModal(true);
  S.skins.pending = null;
  try {
    const entry = await call('skins:add', picked.path, name, variant);
    await loadSkinLibrary();
    if (doWear) {
      if (await skinTask(entry.id, () => window.api.call('skins:apply', entry.id))) toast('Skin angezogen', 'ok', 3000);
    } else {
      toast(`"${entry.name}" gespeichert`, 'ok', 3000);
      render();
    }
  } catch (e) {
    /* call() zeigt den Fehler schon an */
  }
}

function fromPlayerDialog() {
  openModal(`<h2>Skin von Spieler übernehmen</h2><div class="body">
      <label class="field"><span>Spielername</span><input class="input" name="player" maxlength="16" placeholder="z. B. Notch" autocomplete="off" spellcheck="false"></label>
      <p class="hint">Der Skin wird in deine Sammlung kopiert. Anziehen kannst du ihn danach mit einem Klick.</p></div>
    <div class="foot"><button class="btn ghost" data-action="modal-cancel">Abbrechen</button><button class="btn primary" data-action="skins-player-save">${icon('download', 16)}Übernehmen</button></div>`);
}

async function savePlayerSkin() {
  const input = $('#modal-root [name=player]');
  if (!input) return;
  const name = input.value.trim();
  if (!name) { input.focus(); return; }
  const btn = $('#modal-root [data-action=skins-player-save]');
  btn.disabled = true;
  btn.textContent = 'Wird geladen …';
  try {
    const entry = await window.api.call('skins:fromPlayer', name);
    closeModal(true);
    await loadSkinLibrary();
    toast(`"${entry.name}" gespeichert`, 'ok', 3000);
    render();
  } catch (e) {
    toast(e.message, 'error');
    btn.disabled = false;
    btn.innerHTML = `${icon('download', 16)}Übernehmen`;
  }
}

function editSkinDialog(id) {
  const k = (S.skins.library || []).find((x) => x.id === id);
  if (!k) return;
  openModal(`<h2>Skin bearbeiten</h2><div class="body skin-add">
      <canvas class="skin-preview" aria-hidden="true"></canvas>
      <div class="grow">
        <label class="field"><span>Name</span><input class="input" name="skinName" maxlength="40" value="${esc(k.name)}"></label>
        <div class="field"><span>Armbreite</span>${variantPicker(k.variant)}</div>
      </div></div>
    <div class="foot"><button class="btn ghost" data-action="modal-cancel">Abbrechen</button><button class="btn primary" data-action="skins-edit-save" data-id="${esc(k.id)}">${icon('check', 16)}Speichern</button></div>`,
  (modal) => mountVariantPicker(modal, modal.querySelector('.skin-preview'), k.data));
}

async function saveSkinEdit(id) {
  const modal = $('#modal-root .modal');
  if (!modal) return;
  const name = modal.querySelector('[name=skinName]').value;
  const variant = modal.querySelector('input[name=variant]:checked').value;
  closeModal(true);
  try {
    await call('skins:update', id, { name, variant });
    await loadSkinLibrary();
    render();
  } catch (e) {
    /* schon angezeigt */
  }
}

// ---------- Einstellungen ----------
PAGES.video = () => `<div class="page-head"><div><h1>Video</h1><p class="lead">Schau ein YouTube-Video in einem kleinen Fenster oben rechts, das beim Spielen im Vordergrund bleibt.</p></div></div>
  <div class="settings">
    <div class="set-row stack"><div class="field"><label for="video-link">YouTube-Link</label>
      <div class="row"><input class="input" id="video-link" placeholder="https://www.youtube.com/watch?v=…" value="${esc(S.videoLink || '')}" spellcheck="false" autocomplete="off">
      <button class="btn primary" data-action="video-play">${icon('play', 16)}Abspielen</button>
      <button class="btn ghost" data-action="video-close">${icon('x', 16)}Schließen</button></div>
      <span class="hint">Link einfügen mit Strg + V. Das Fenster kannst du verschieben und größer ziehen.</span></div></div>
    <div class="notice info">${icon('alert', 18)}<div class="grow">Damit das Video über Minecraft bleibt, spiel im Fenster oder maximiert, nicht im Vollbild mit F11. Im Vollbild liegt das Video dahinter.</div></div>
  </div>`;

async function playVideo() {
  const input = $('#video-link');
  const link = input ? input.value.trim() : '';
  if (!link) { if (input) input.focus(); return; }
  S.videoLink = link;
  try {
    await window.api.call('video:open', link);
    toast('Video geöffnet', 'ok', 2500);
  } catch (e) {
    toast(e.message, 'error');
  }
}

const LAUNCHER_HINT = {
  'Lunar Client': 'Lunars eingebaute Mods und HUD gehören zu Lunar und lassen sich nicht mitnehmen. Dafür hat Banana Client eigene Module.',
  'Minecraft Launcher': 'Wird auch von Lunar, Badlion und Feather für Einstellungen und Ressourcenpakete benutzt.',
};

/** Dialog: Profile anderer Launcher finden und mit einem Klick übernehmen. */
async function openImportDialog() {
  openModal(`<h2>Von anderem Launcher übernehmen</h2><p class="muted" style="margin:0">Suche nach Profilen …</p>`);
  let list;
  try {
    list = await window.api.call('import:scan');
  } catch (e) {
    closeModal();
    toast(e.message, 'error');
    return;
  }
  S.importSources = list;
  const versions = clientVersions();
  const rows = list.map((x) => {
    const parts = [];
    if (x.mods) parts.push(`${x.mods} Mods`);
    if (x.resourcepacks) parts.push(`${x.resourcepacks} Ressourcenpakete`);
    if (x.shaderpacks) parts.push(`${x.shaderpacks} Shader`);
    if (x.hasOptions) parts.push('Einstellungen');
    const opts = [...new Set([x.mcVersion, ...versions].filter(Boolean))];
    const pre = x.mcVersion || versions[versions.length - 2] || versions[0];
    const forge = !['fabric', 'quilt', 'vanilla'].includes(x.loader);
    const hint = forge ? 'Mit Forge gebaut: Die Mods laufen hier nicht, übernommen werden Pakete und Einstellungen.' : (LAUNCHER_HINT[x.launcher] || '');
    return `<div class="import-row card">
      <div class="grow"><div class="row"><span class="tag">${esc(x.launcher)}</span><b data-no-i18n>${esc(x.name)}</b></div>
        <div class="small muted">${parts.map(esc).join(' · ')}</div>${hint ? `<div class="small muted">${esc(hint)}</div>` : ''}</div>
      <select class="input" style="width:120px;height:34px" data-import-version="${esc(x.id)}" data-no-i18n aria-label="Minecraft-Version">${opts.map((v) => `<option ${v === pre ? 'selected' : ''}>${esc(v)}</option>`).join('')}</select>
      <button class="btn primary sm" data-action="import-launcher-run" data-id="${esc(x.id)}">Übernehmen</button>
    </div>`;
  }).join('');
  openModal(`<h2>Von anderem Launcher übernehmen</h2>
    <p class="muted" style="margin:0 0 10px">Mods, Ressourcenpakete, Shader, Einstellungen und Serverliste werden in ein neues Profil kopiert. Das Original bleibt unverändert.</p>
    ${list.length ? `<div class="import-list">${rows}</div>` : `<div class="empty"><h2>Nichts gefunden</h2><p>Gesucht wurde nach Minecraft Launcher, Lunar Client, Modrinth App, CurseForge und Prism Launcher.</p></div>`}
    <div class="row" style="justify-content:flex-end;margin-top:12px"><button class="btn" data-action="modal-cancel">Schließen</button></div>`);
}

// ---------- Banana-Badges (nur für Lennykennt) ----------
const BADGE_KINDS = [
  ['owner', 'Owner', '#FFC41E', '#5C3A1E'],
  ['admin', 'Admin', '#E53935', '#FFFFFF'],
  ['developer', 'Developer', '#7E57C2', '#FFFFFF'],
  ['mod', 'Mod', '#43A047', '#FFFFFF'],
  ['member', 'Member', '#FFE58A', '#6B3E12'],
];
const badgeChip = (id) => {
  const k = BADGE_KINDS.find((x) => x[0] === id) || BADGE_KINDS[4];
  return `<span class="badge-chip" style="background:${k[2]};color:${k[3]}" data-no-i18n><img src="assets/badges/badge_${k[0]}.png" alt="">${k[1]}</span>`;
};
const badgeSelect = (value, attrs) => `<select class="input" style="width:150px;height:34px" ${attrs} data-no-i18n>${BADGE_KINDS.slice(1).map(([id, label]) => `<option value="${id}" ${id === value ? 'selected' : ''}>${label}</option>`).join('')}</select>`;

PAGES.badges = () => {
  const B = S.badges || {};
  const acc = activeAccount();
  if (!isOwner()) return `<div class="empty"><h2>Nur für Lennykennt</h2><p>Melde dich mit dem Account Lennykennt an, um Badges zu verwalten.</p></div>`;
  const head = `<div class="page-head"><div><h1>Banana-Badges</h1><p class="lead">Abzeichen neben Spielernamen im Spiel. Jeder, der Banana Client startet, ist automatisch Member. Nur Banana-Client-Spieler sehen die Badges.</p></div>
    <div class="row"><button class="btn" data-action="badges-reload">${icon('refresh', 16)}Neu laden</button></div></div>`;
  const legend = `<div class="badge-legend">${BADGE_KINDS.map(([id]) => badgeChip(id)).join('')}</div>`;
  if (!S.settings.badgeServer) {
    return head + legend + `<div class="notice">${icon('alert', 18)}<div class="grow">Noch kein Badge-Server eingetragen. Richte den Cloudflare-Worker ein (ANLEITUNG, Abschnitt Badges) und trag seine Adresse in den Einstellungen ein. Für die Variable OWNER_UUID brauchst du diese UUID:
      <code class="mono" data-no-i18n>${esc(acc ? acc.uuid.replace(/-/g, '') : '')}</code></div><button class="btn sm" data-action="nav" data-page="settings">Einstellungen</button></div>`;
  }
  if (B.loading) return head + legend + '<p class="muted">Liste wird geladen …</p>';
  if (B.error) return head + legend + `<div class="notice">${icon('alert', 18)}<div class="grow">${esc(B.error)}${/Owner-Schlüssel|OWNER_KEY/.test(B.error) ? `<div class="small muted">Anleitung: ANLEITUNG, Abschnitt Badges, „Owner-Schlüssel“.</div>` : ''}<div class="small muted">Deine UUID für OWNER_UUID: <code class="mono" data-no-i18n>${esc(acc ? acc.uuid.replace(/-/g, '') : '')}</code></div></div><button class="btn sm" data-action="badges-reload">Nochmal laden</button></div>`;
  const list = B.users || [];
  const rows = list.map((u) => `<div class="badge-row card">
      ${badgeChip(u.role)}<b class="grow" data-no-i18n>${esc(u.name || u.uuid)}</b>
      ${u.role === 'owner' ? '<span class="muted small">bleibt immer Owner</span>' : badgeSelect(u.role, `data-change="badges-role" data-uuid="${esc(u.uuid)}" aria-label="Abzeichen" ${B.busy ? 'disabled' : ''}`)}
    </div>`).join('');
  return head + legend + `<div class="badge-add card"><input class="input" id="badge-name" placeholder="Spielername" autocomplete="off" spellcheck="false">
      ${badgeSelect('admin', 'id="badge-kind" aria-label="Abzeichen"')}
      <button class="btn primary" data-action="badges-add" ${B.busy ? 'disabled' : ''}>${icon('plus', 16)}Vergeben</button></div>
    <p class="muted small" style="margin:0 0 10px">${esc(String(B.total || list.length))} Banana-Client-Spieler. Änderungen sieht man im Spiel nach spätestens 5 Minuten.</p>
    ${list.length ? `<div class="badge-list">${rows}</div>` : '<div class="empty"><h2>Noch niemand da</h2><p>Sobald jemand Banana Client startet, erscheint er hier als Member.</p></div>'}`;
};

async function loadBadges() {
  S.badges = Object.assign(S.badges || {}, { loading: true, error: null });
  if (S.page === 'badges') render();
  try {
    const r = await window.api.call('badges:list');
    S.badges = { users: r.users || [], total: r.total };
  } catch (e) {
    S.badges = { error: e.message };
  }
  if (S.page === 'badges') render();
}

async function setBadge(target, role) {
  S.badges.busy = true;
  render();
  try {
    const r = await window.api.call('badges:set', target, role);
    toast(`${r.name || target}: ${role}`, 'ok', 2500);
    await loadBadges();
  } catch (e) {
    S.badges.busy = false;
    toast(e.message, 'error', 8000);
    render();
  }
}

// ---------- Eigener Himmel ----------
PAGES.sky = () => {
  const st = S.sky || {};
  const presets = S.skyPresets || [];
  const skies = st.skies || [];
  const sel = skies.find((x) => x.id === st.selected);
  const card = (x) => `<div class="sky-card ${x.id === st.selected ? 'on' : ''}" role="button" tabindex="0" data-action="sky-select" data-id="${esc(x.id)}">
      <span class="sky-thumb" style="${x.preview ? `background-image:url('${x.preview}')` : ''}"></span>
      <span class="sky-name">${esc(x.name)}${x.animated ? ` <span class="sky-badge">Animiert</span>` : ''}</span>
      <button class="sky-del" type="button" data-action="sky-remove" data-id="${esc(x.id)}" title="Löschen" aria-label="Himmel löschen">${icon('x', 14)}</button></div>`;
  return `<div class="page-head"><div><h1>Himmel</h1><p class="lead">Dein eigener Himmel im Spiel, auch animiert. Nur du siehst ihn, der Server merkt nichts.</p></div></div>
  <div class="sky-now">
    <div class="sky-big"${sel && sel.preview ? ` style="background-image:url('${sel.preview}')"` : ''}>${sel && sel.preview ? '' : icon('cloudSun', 42)}</div>
    <div class="grow"><div class="muted small">Gerade aktiv</div><h2 style="margin:2px 0 10px">${esc(sel ? sel.name : 'Aus (normaler Minecraft-Himmel)')}</h2>
      <div class="row" style="gap:8px;flex-wrap:wrap">
        <button class="btn primary" data-action="sky-pick">${icon('upload', 16)}Bild oder GIF hinzufügen</button>
        ${sel ? `<button class="btn ghost" data-action="sky-off">${icon('x', 16)}Ausschalten</button>` : ''}
      </div>
      <p class="hint" style="margin:10px 0 0">Am besten ein Panorama (doppelt so breit wie hoch) oder eine fertige Skybox (3 : 2). Jedes andere Bild kommt als Band rund um den Horizont. Ein animiertes GIF wird ein animierter Himmel. PNG, JPG, WebP, BMP und GIF gehen, auch per Ziehen und Ablegen.</p>
    </div>
  </div>
  ${skies.length ? `<h2 style="margin:22px 0 10px">Deine Himmel</h2><div class="sky-grid">${skies.map(card).join('')}</div>` : ''}
  <h2 style="margin:22px 0 10px">Vorlagen</h2>
  <div class="sky-grid">${presets.length ? presets.map((p) => `<button class="sky-card" data-action="sky-preset" data-id="${esc(p.id)}">
      <span class="sky-thumb" style="background-image:url('${p.preview}')"></span><span class="sky-name">${esc(p.name)}</span></button>`).join('') : '<p class="muted">Vorlagen werden geladen …</p>'}</div>
  <div class="notice info" style="margin-top:18px">${icon('alert', 18)}<div class="grow">Alle deine Himmel kommen beim nächsten Spielstart in deine Fabric-Profile. Dazu lädt der Launcher einmal die Himmels-Mod (Nuit ab 1.21, FabricSkyBoxes für 1.20.1). Im Spiel wechselst du den Himmel im Modul „Eigener Himmel“, dort kannst du auch Sonne, Mond und Sterne dazuschalten.</div></div>
  <input type="file" id="sky-file" accept="image/png,image/jpeg,image/webp,image/gif,image/bmp" hidden>`;
};

async function loadSky() {
  const [st, presets] = await Promise.all([quiet('sky:get'), S.skyPresets ? Promise.resolve(S.skyPresets) : quiet('sky:presets')]);
  S.sky = st || {};
  S.skyPresets = presets || [];
  if (S.page === 'sky') render();
}

/** Datei unverändert als Base64 einlesen (GIFs bleiben animiert). */
function fileToDataUrl(file) {
  return new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(r.result);
    r.onerror = () => reject(new Error('Das Bild konnte nicht gelesen werden'));
    r.readAsDataURL(file);
  });
}

async function uploadSkyFile(f) {
  if (!f) return;
  if (f.size > 60 * 1024 * 1024) { toast('Die Datei ist zu groß (höchstens 60 MB)', 'error'); return; }
  toast(f.type === 'image/gif' ? 'Animierter Himmel wird erstellt …' : 'Himmel wird erstellt …', 'info', 4000);
  try {
    const data = await fileToDataUrl(f);
    S.sky = await call('sky:upload', data, f.name.replace(/\.[^.]+$/, ''));
    toast('Eigener Himmel gespeichert', 'ok', 2500);
    render();
  } catch (e) {
    toast(e.message, 'error');
  }
}

PAGE_MOUNT.sky = () => {
  if (!S.sky || !S.skyPresets) loadSky();
  const input = $('#sky-file');
  if (input) input.onchange = () => {
    const f = input.files && input.files[0];
    input.value = '';
    uploadSkyFile(f);
  };
  const page = $('#page') || document.body;
  page.ondragover = (e) => { if (S.page === 'sky') e.preventDefault(); };
  page.ondrop = (e) => {
    if (S.page !== 'sky') return;
    e.preventDefault();
    const f = e.dataTransfer && e.dataTransfer.files && e.dataTransfer.files[0];
    if (f && /^image\//.test(f.type)) uploadSkyFile(f);
  };
};

PAGE_MOUNT.badges = () => {
  if (S.settings.badgeServer && (!S.badges || (!S.badges.users && !S.badges.loading && !S.badges.error))) loadBadges();
};

// ---------- Themes ----------
const THEMES = [
  { id: 'banane', name: 'Banane', color: '#ffd93b' },
  { id: 'erdbeere', name: 'Erdbeere', color: '#ff6f8f' },
  { id: 'minze', name: 'Minze', color: '#3fd8a0' },
  { id: 'nacht', name: 'Nacht', color: '#9d8cff' },
  { id: 'ozean', name: 'Ozean', color: '#3fb4ff' },
  { id: 'lava', name: 'Lava', color: '#ff7a2e' },
];

function applyTheme(id) {
  const t = THEMES.some((x) => x.id === id) ? id : 'banane';
  if (t === 'banane') delete document.documentElement.dataset.theme;
  else document.documentElement.dataset.theme = t;
  try { localStorage.setItem('bc-theme', t); } catch { /* Speicher nicht verfügbar */ }
}
// Schon beim Laden setzen, damit beim Start nichts kurz in der falschen Farbe aufblitzt
try { applyTheme(localStorage.getItem('bc-theme') || 'banane'); } catch { /* egal */ }

PAGES.settings = () => {
  const s = S.settings || {};
  const jar = S.info && S.info.clientJar;
  return `<div class="page-head"><div><h1>Einstellungen</h1><p class="lead">Änderungen werden sofort gespeichert.</p></div><span class="hint" id="saved"></span></div>
  <div class="settings">
    <h2 style="margin:8px 0 0">Sprache</h2>
    <div class="set-row"><div class="txt"><b>Sprache</b><span>Sprache des Launchers und des Banana-Client-Menüs im Spiel.</span></div>
      <div class="segmented" data-no-i18n>${I18N.LANGUAGES.map((l) => `<button class="${(s.language || 'en') === l.code ? 'on' : ''}" data-action="set-language" data-lang="${l.code}">${esc(l.name)}</button>`).join('')}</div></div>
    ${switchRow('gameLanguage', 'Minecraft-Sprache anpassen', 'Stellt beim Start auch die Sprache von Minecraft selbst um.', s.gameLanguage)}

    <h2 style="margin:18px 0 0">Aussehen</h2>
    <div class="set-row stack"><div class="txt"><b>Theme</b><span>Farben des Launchers. Im Spiel stellst du die Farben im Modul „Design“ ein.</span></div>
      <div class="theme-pick">${THEMES.map((t) => `<button type="button" class="${(s.theme || 'banane') === t.id ? 'on' : ''}" data-action="set-theme" data-theme-id="${t.id}"><span class="dot" style="background:${t.color}"></span>${esc(t.name)}</button>`).join('')}</div></div>

    <h2 style="margin:18px 0 0">Anmeldung und Dienste</h2>
    <div class="set-row stack"><div class="field"><label for="st-azure">Azure-App-ID (Client-ID)</label>
      <input class="input" id="st-azure" data-setting="azureClientId" placeholder="00000000-0000-0000-0000-000000000000" value="${esc(s.azureClientId)}" spellcheck="false">
      <span class="hint">${s.azureFromBuild ? 'Ist in diesem Launcher bereits vorgegeben. Nur ändern, wenn du eine eigene App-ID nutzt.' : 'Nötig für die Microsoft-Anmeldung. Die App muss von Mojang für Minecraft freigeschaltet sein (siehe ANLEITUNG).'}</span></div></div>
    <div class="set-row stack"><div class="field"><label for="st-badge">Badge-Server</label>
      <input class="input" id="st-badge" data-setting="badgeServer" placeholder="https://banana-badges.….workers.dev" value="${esc(s.badgeServer)}" spellcheck="false">
      <span class="hint">${s.badgeFromBuild ? 'Ist in diesem Launcher bereits vorgegeben.' : 'Adresse deines Badge-Servers (Cloudflare Worker, siehe ANLEITUNG). Leer = keine Badges.'}</span></div></div>
    ${isOwner() ? `<div class="set-row stack"><div class="field"><label for="st-badgekey">Owner-Schlüssel</label>
      <div class="row"><input class="input" id="st-badgekey" type="password" data-setting="badgeKey" placeholder="Nur für dich, wie ein Passwort" value="${esc(s.badgeKey)}" spellcheck="false" autocomplete="off">
      <button class="btn icon" type="button" data-action="reveal" data-target="st-badgekey" title="Anzeigen" aria-label="Schlüssel anzeigen">${icon('eye', 16)}</button></div>
      <span class="hint">Derselbe Text wie das Secret OWNER_KEY im Cloudflare-Worker. Damit vergibst du Badges, auch wenn Mojang die Anmeldung nicht bestätigt. Niemandem zeigen.</span></div></div>` : ''}
    <div class="set-row stack"><div class="field"><label for="st-cf">CurseForge-API-Schlüssel</label>
      <div class="row"><input class="input" id="st-cf" type="password" data-setting="curseforgeApiKey" placeholder="$2a$10$…" value="${esc(s.curseforgeApiKey)}" spellcheck="false">
      <button class="btn icon" type="button" data-action="reveal" data-target="st-cf" title="Anzeigen" aria-label="Schlüssel anzeigen">${icon('eye', 16)}</button></div>
      <span class="hint">${s.curseforgeFromBuild ? 'Ist in diesem Launcher bereits vorgegeben.' : 'Kostenlos unter console.curseforge.com. Modrinth funktioniert ohne Schlüssel.'}</span></div></div>

    <h2 style="margin:18px 0 0">Spiel</h2>
    <div class="set-row stack"><div class="field"><span class="label">Arbeitsspeicher für neue Profile</span>
      <div class="mem"><input type="range" min="1024" max="16384" step="512" value="${s.memoryMb}" data-setting="memoryMb" data-input="mem-out"><output>${(s.memoryMb / 1024).toFixed(1)} GB</output></div></div></div>
    ${switchRow('lyrics', 'Songtexte im Spiel', 'Der Launcher erkennt das Lied, das gerade läuft (Spotify, Browser, Apple Music …), und holt den Songtext von lrclib.net. Im Spiel zeigt ihn das Modul „Songtexte“.', s.lyrics !== false)}
    ${switchRow('fastStart', 'Schnellstart', 'Startet Minecraft schneller, auch mit vielen Mods: Dateien werden nicht bei jedem Start neu geprüft, Java lädt gespeicherte Klassen, und ModernFix und FerriteCore kommen einmalig in Fabric-Profile. Im Log steht danach, wie viele Sekunden der Start gedauert hat.', s.fastStart !== false)}
    ${switchRow('shareGameSettings', 'Spiel-Einstellungen in allen Profilen gleich', 'Was du im Spiel einstellst (Grafik, Ton, Tasten, Banana-Client-Module, HUD, Wegpunkte), gilt nach dem Beenden auch in allen anderen Profilen. Ressourcenpakete bleiben je Profil.', s.shareGameSettings !== false)}
    ${switchRow('openLogsOnLaunch', 'Log-Fenster beim Start öffnen', 'Zeigt die Ausgabe von Minecraft live in einem eigenen Fenster.', s.openLogsOnLaunch)}
    ${switchRow('minimizeOnLaunch', 'Launcher beim Spielstart minimieren', 'Der Launcher läuft im Hintergrund weiter.', s.minimizeOnLaunch)}
    ${switchRow('showSnapshots', 'Snapshots anzeigen', 'Entwicklungsversionen in der Versionsauswahl zeigen.', s.showSnapshots)}

    <h2 style="margin:18px 0 0">Banana Client und Java</h2>
    <div class="set-row"><div class="txt"><b>Banana-Client-Mod</b><span>${jar ? esc(jar) : 'Nicht gefunden. Lege die gebauten Dateien in den Ordner "resources" oder wähle eine eigene Datei (nur zum Testen).'}</span></div>
      <button class="btn" data-action="pick-jar">${icon('folder', 16)}Datei wählen</button>${s.clientJarPath ? `<button class="btn ghost" data-action="clear-setting" data-key="clientJarPath">Zurücksetzen</button>` : ''}</div>
    <div class="set-row"><div class="txt"><b>Eigenes Java (optional)</b><span>${s.javaPath ? esc(s.javaPath) : 'Automatisch: Der Launcher lädt das passende Java von Mojang.'}</span></div>
      <button class="btn" data-action="pick-java">${icon('folder', 16)}Datei wählen</button>${s.javaPath ? `<button class="btn ghost" data-action="clear-setting" data-key="javaPath">Zurücksetzen</button>` : ''}</div>
    <div class="set-row"><div class="txt"><b>Datenordner</b><span>${esc(S.info ? S.info.dataDir : '')}</span></div><button class="btn" data-action="open-data">${icon('folder', 16)}Öffnen</button></div>
  </div>`;
};

function switchRow(key, title, text, on) {
  return `<div class="set-row"><div class="txt"><b>${esc(title)}</b><span>${esc(text)}</span></div>
    <label class="switch"><input type="checkbox" data-setting="${key}" ${on ? 'checked' : ''} aria-label="${esc(title)}"><span></span></label></div>`;
}

const saveSettingLater = debounce((key, value) => saveSetting(key, value), 500);
async function saveSetting(key, value) {
  const prevSnapshots = S.settings.showSnapshots;
  S.settings = await call('settings:set', { [key]: value });
  if (key === 'showSnapshots' && prevSnapshots !== S.settings.showSnapshots) S.versions = null;
  const el = $('#saved');
  if (el) {
    el.textContent = 'Gespeichert';
    setTimeout(() => { if (el) el.textContent = ''; }, 1500);
  }
}

// ---------- Profil erstellen ----------
async function newProfileDialog() {
  openModal(`<h2>Neues Profil</h2><p class="muted" style="margin:0">Wähle Version und Loader. Für Banana Client: Fabric mit Minecraft 1.20.1, 1.21.11 oder 26.4.</p>
    <form id="np-form"><div class="body">
      <div class="field"><label for="np-name">Name</label><input class="input" id="np-name" name="name" maxlength="40" placeholder="z. B. PvP" required></div>
      <div class="two">
        <div class="field"><label for="np-version">Minecraft-Version</label><select class="input" id="np-version" name="mcVersion"><option>Lade …</option></select></div>
        <div class="field"><span class="label">Loader</span><div class="segmented" id="np-loader"><button type="button" class="on" data-loader="fabric">Fabric</button><button type="button" data-loader="vanilla">Vanilla</button></div></div>
      </div>
      <label class="check" id="np-rec-row"><label class="switch"><input type="checkbox" name="recommended" checked><span></span></label>
        <div><b>Empfohlene Mods installieren</b><span>Fabric API, Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling und Mod Menu für mehr FPS.</span></div></label>
      <div class="notice info" id="np-client">${icon('sparkles', 18)}<div>Die Banana-Client-Mod wird bei diesem Profil automatisch eingebunden.</div></div>
      <div class="notice" id="np-noclient" hidden>${icon('alert', 18)}<div>Die Banana-Client-Mod läuft nur mit Fabric und Minecraft 1.20.1, 1.21.11 oder 26.4. Mit dieser Auswahl startet das Profil ohne sie.</div></div>
      <div class="hint" id="np-status" data-task-text></div>
    </div>
    <div class="foot"><button type="button" class="btn ghost" data-action="modal-cancel">Abbrechen</button><button type="submit" class="btn primary" id="np-submit">${icon('plus', 16)}Profil erstellen</button></div></form>`, async (modal) => {
    let loader = 'fabric';
    const select = $('#np-version', modal);
    const update = async () => {
      const v = select.value;
      const fits = loader === 'fabric' && clientVersions().includes(v);
      $('#np-client', modal).hidden = !fits;
      $('#np-noclient', modal).hidden = fits;
      $('#np-rec-row', modal).style.display = loader === 'fabric' ? '' : 'none';
    };
    $('#np-loader', modal).addEventListener('click', (e) => {
      const btn = e.target.closest('[data-loader]');
      if (!btn) return;
      loader = btn.dataset.loader;
      modal.querySelectorAll('#np-loader button').forEach((b) => b.classList.toggle('on', b === btn));
      update();
    });
    select.addEventListener('change', update);
    const list = await loadVersions();
    if (list) {
      const pre = list.some((v) => v.id === '1.21.11') ? '1.21.11' : list[0] && list[0].id;
      select.innerHTML = list.map((v) => `<option ${v.id === pre ? 'selected' : ''}>${esc(v.id)}</option>`).join('');
    } else {
      select.innerHTML = '<option>1.21.11</option>';
      toast('Versionsliste nicht erreichbar. Bist du online?', 'warn');
    }
    update();
    $('#np-form', modal).addEventListener('submit', async (e) => {
      e.preventDefault();
      const fd = new FormData(e.target);
      const btn = $('#np-submit', modal);
      btn.disabled = true;
      btn.innerHTML = '<span class="spinner"></span>Wird erstellt';
      if (loader === 'fabric') {
        const ok = await quiet('fabric:supports', fd.get('mcVersion'));
        if (ok === false) {
          toast(`Fabric gibt es für Minecraft ${fd.get('mcVersion')} nicht. Wähle Vanilla oder eine andere Version.`, 'error');
          btn.disabled = false;
          btn.innerHTML = `${icon('plus', 16)}Profil erstellen`;
          return;
        }
      }
      const recommended = loader === 'fabric' && fd.get('recommended') === 'on';
      $('#np-status', modal).textContent = recommended ? 'Empfohlene Mods werden von Modrinth geladen …' : '';
      try {
        const res = await window.api.call('profiles:create', { name: fd.get('name'), mcVersion: fd.get('mcVersion'), loader }, { recommended });
        closeModal();
        await refreshProfiles();
        S.settings.selectedProfile = res.profile.id;
        if (res.recommended && res.recommended.failed.length) toast(`Für diese Version nicht verfügbar: ${res.recommended.failed.join(', ')}`, 'warn');
        toast(`Profil "${res.profile.name}" erstellt`, 'ok', 3000);
        go('profile', { view: { profileId: res.profile.id, tab: loader === 'fabric' ? 'mod' : 'resourcepack', filter: '' } });
      } catch (err) {
        toast(err.message, 'error');
        btn.disabled = false;
        btn.innerHTML = `${icon('plus', 16)}Profil erstellen`;
      }
    });
  });
}

// ---------- Aktionen ----------
async function refreshProfiles() { S.profiles = (await quiet('profiles:list')) || []; }
async function refreshAccounts() { S.accounts = (await quiet('accounts:list')) || S.accounts; }

async function launch(id) {
  if (!activeAccount()) {
    toast('Melde dich zuerst mit einem Microsoft-Account an.', 'warn');
    go('accounts');
    return;
  }
  S.tasks[`launch-${id}`] = { text: 'Wird vorbereitet', done: 0, total: 1 };
  updateTasks();
  try {
    await window.api.call('game:launch', id);
    await refreshProfiles();
    S.running = (await quiet('game:running')) || S.running;
    renderRunning();
  } catch (e) {
    delete S.tasks[`launch-${id}`];
    if (e.code === 'reauth') toast(`${e.message}`, 'error');
    else toast(e.message, 'error');
    updateTasks();
  }
}

const ACTIONS = {
  nav: (el) => go(el.dataset.page),
  'skins-turn': () => { S.skins.back = !S.skins.back; drawSkinsTurn(); },
  'skins-reload': () => loadSkinProfile(true),
  'skins-add': () => addSkinDialog(),
  'skins-add-save': () => saveNewSkin(),
  'skins-from-player': () => fromPlayerDialog(),
  'skins-player-save': () => savePlayerSkin(),
  'video-play': () => playVideo(),
  'sky-upload': () => { const i = $('#sky-file'); if (i) i.click(); },
  'sky-pick': async () => {
    try {
      const st = await call('sky:pick');
      if (st) { S.sky = st; toast('Eigener Himmel gespeichert', 'ok', 2500); render(); }
    } catch (e) { toast(e.message, 'error'); }
  },
  'sky-select': async (el) => {
    S.sky = await call('sky:select', el.dataset.id);
    render();
  },
  'sky-remove': async (el, e) => {
    if (e) e.stopPropagation();
    if (!(await confirmDialog({ title: 'Himmel löschen?', text: 'Der Himmel verschwindet aus allen Profilen.', ok: 'Löschen', danger: true }))) return;
    S.sky = await call('sky:remove', el.dataset.id);
    render();
  },
  'sky-preset': async (el) => {
    S.sky = await call('sky:preset', el.dataset.id);
    render();
  },
  'sky-off': async () => {
    S.sky = await call('sky:off');
    render();
  },
  'video-close': () => window.api.call('video:close').catch(() => {}),
  'skins-edit': (el) => editSkinDialog(el.dataset.id),
  'skins-edit-save': (el) => saveSkinEdit(el.dataset.id),
  'skins-apply': async (el) => {
    if (await skinTask(el.dataset.id, () => window.api.call('skins:apply', el.dataset.id))) toast('Skin angezogen', 'ok', 3000);
  },
  'skins-reset': async () => {
    const ok = await confirmDialog({ title: 'Standard-Skin anziehen?', text: 'Dein Account trägt dann wieder den Standard-Skin von Minecraft. Deine Sammlung bleibt erhalten.', ok: 'Zurücksetzen' });
    if (ok) await skinTask('reset', () => window.api.call('skins:reset'));
  },
  'skins-cape': async (el) => {
    await skinTask('cape', () => window.api.call('skins:cape', el.dataset.id || null));
  },
  'skins-save-current': async () => {
    if (await skinTask('save', () => window.api.call('skins:saveCurrent'))) toast('Skin in deiner Sammlung gespeichert', 'ok', 3000);
  },
  'skins-remove': async (el) => {
    const ok = await confirmDialog({ title: `"${el.dataset.name}" löschen?`, text: 'Der Skin wird aus deiner Sammlung entfernt. Was dein Account gerade trägt, ändert sich nicht.', ok: 'Löschen', danger: true });
    if (!ok) return;
    try {
      await call('skins:remove', el.dataset.id);
    } catch (e) {
      return;
    }
    await loadSkinLibrary();
    render();
  },
  'toggle-menu': () => { S.menu = !S.menu; renderMenu(); },
  'modal-bg': (el, e) => { if (e.target === el) closeModal(false); },
  'modal-cancel': () => closeModal(false),
  'modal-ok': () => {
    const extra = $('#modal-root [name=deleteFiles]');
    closeModal(extra ? { ok: true, deleteFiles: extra.checked } : true);
  },
  'new-profile': () => newProfileDialog(),
  'select-profile': async (el) => {
    S.settings = await call('settings:set', { selectedProfile: el.dataset.id });
    render();
  },
  'open-profile': (el) => go('profile', { view: { profileId: el.dataset.id, tab: S.profiles.find((p) => p.id === el.dataset.id)?.loader === 'fabric' ? 'mod' : 'resourcepack', filter: '' } }),
  'profile-settings': (el) => go('profile', { view: { profileId: el.dataset.id, tab: 'settings', filter: '' } }),
  'discover-for': (el) => {
    const p = S.profiles.find((x) => x.id === el.dataset.id);
    const type = el.dataset.type || (p && p.loader === 'fabric' ? 'mod' : 'resourcepack');
    go('discover', { browse: { profileId: el.dataset.id, type, query: '' } });
  },
  tab: (el) => { S.view.tab = el.dataset.tab; S.view.filter = ''; render(); },
  launch: (el) => launch(el.dataset.id),
  'open-folder': (el) => call('profiles:openFolder', el.dataset.id, el.dataset.sub),
  'duplicate-profile': async (el) => {
    const copy = await call('profiles:duplicate', el.dataset.id);
    await refreshProfiles();
    toast(`"${copy.name}" erstellt`, 'ok', 3000);
    go('profile', { view: { profileId: copy.id, tab: S.view.tab, filter: '' } });
  },
  'delete-profile': async (el) => {
    const p = S.profiles.find((x) => x.id === el.dataset.id);
    const res = await confirmDialog({
      title: `"${p.name}" löschen?`,
      text: 'Das Profil verschwindet aus dem Launcher.',
      ok: 'Löschen',
      danger: true,
      extra: '<label class="check"><input type="checkbox" name="deleteFiles" checked style="margin-top:3px"><div><b>Auch alle Dateien löschen</b><span>Mods, Einstellungen und Welten dieses Profils werden endgültig entfernt.</span></div></label>',
    });
    if (!res || !res.ok) return;
    await call('profiles:delete', p.id, res.deleteFiles);
    await refreshProfiles();
    toast('Profil gelöscht', 'ok', 3000);
    go('profiles');
  },
  'pick-color': (el) => {
    const form = $('#profile-form');
    form.dataset.color = el.dataset.color;
    form.querySelectorAll('[data-action=pick-color]').forEach((b) => { b.style.boxShadow = b === el ? '0 0 0 2px #fffaf0, 0 0 0 4px #5b3a1e' : ''; });
  },
  'pf-loader': (el) => {
    const form = $('#profile-form');
    form.dataset.loader = el.dataset.loader;
    form.querySelectorAll('[data-action=pf-loader]').forEach((b) => b.classList.toggle('on', b === el));
    $('#pf-loader-row').hidden = el.dataset.loader !== 'fabric';
    if (el.dataset.loader === 'fabric') fillLoaderSelect($('#pf-loaderVersion'), $('#pf-version').value, null);
  },
  'remove-content': async (el) => {
    const ok = await confirmDialog({ title: `"${el.dataset.title}" entfernen?`, text: 'Die Datei wird aus dem Profil gelöscht.', ok: 'Entfernen', danger: true });
    if (!ok) return;
    await call('content:remove', S.view.profileId, S.view.tab, el.dataset.file);
    loadContentTab();
  },
  'copy-datapack': async (el) => {
    const select = document.querySelector(`[data-world-for="${CSS.escape(el.dataset.file)}"]`);
    await call('content:copyDatapack', S.view.profileId, el.dataset.file, select.value);
    toast(`In Welt "${select.value}" kopiert`, 'ok', 3000);
  },
  'browse-source': (el) => { S.browse.source = el.dataset.source; render(); runSearch(true); },
  'browse-type': (el) => { S.browse.type = el.dataset.type; render(); runSearch(true); },
  page: (el) => {
    S.browse.offset = Math.max(0, S.browse.offset + Number(el.dataset.dir) * 20);
    runSearch(false);
    $('#page').scrollTop = 0;
  },
  install: async (el) => {
    const b = S.browse;
    const id = el.dataset.id;
    const key = `${b.source}:${id}`;
    const hit = b.hits.find((h) => h.id === id);
    b.busy[key] = true;
    $('#results').innerHTML = resultsHtml();
    try {
      if (b.type === 'modpack') {
        const res = await window.api.call('browse:installModpack', b.source, id);
        await refreshProfiles();
        S.settings.selectedProfile = res.profile.id;
        if (res.skipped && res.skipped.length) toast(`Nicht automatisch ladbar (bitte manuell herunterladen): ${res.skipped.join(', ')}`, 'warn', 15000);
        toast(`Modpack "${res.profile.name}" ist als Profil installiert`, 'ok');
      } else {
        const done = await window.api.call('browse:install', b.source, id, b.type, b.profileId);
        b.installed.add(key);
        const deps = done.length > 1 ? ` (+ ${done.length - 1} Abhängigkeit${done.length > 2 ? 'en' : ''})` : '';
        toast(`${hit ? hit.title : 'Inhalt'} installiert${deps}`, 'ok', 3500);
      }
    } catch (e) {
      toast(e.message, 'error');
    } finally {
      delete b.busy[key];
      if (S.page === 'discover') { $('#results').innerHTML = resultsHtml(); updateTasks(); }
    }
  },
  external: (el) => quiet('shell:openExternal', el.dataset.url),
  'import-launcher': () => openImportDialog(),
  'badges-reload': () => loadBadges(),
  'badges-add': () => {
    const input = $('#badge-name');
    const name = input ? input.value.trim() : '';
    if (!name) { if (input) input.focus(); return; }
    setBadge(name, $('#badge-kind').value);
  },
  'import-launcher-run': async (el) => {
    const src = (S.importSources || []).find((x) => x.id === el.dataset.id);
    if (!src) return;
    const sel = document.querySelector(`select[data-import-version="${CSS.escape(src.id)}"]`);
    const mc = sel ? sel.value : (src.mcVersion || '');
    if (!mc) { toast('Bitte eine Minecraft-Version wählen', 'warn'); return; }
    el.disabled = true;
    el.textContent = 'Wird übernommen …';
    try {
      const res = await window.api.call('import:run', src.id, src.name, mc);
      closeModal();
      await refreshProfiles();
      S.settings.selectedProfile = res.profile.id;
      if (res.summary && res.summary.skippedMods) toast('Forge-Mods laufen nicht mit Fabric und wurden weggelassen. Pakete und Einstellungen sind übernommen.', 'warn', 9000);
      toast(`Profil "${res.profile.name}" übernommen`, 'ok');
      go('profile', { view: { profileId: res.profile.id, tab: res.profile.loader === 'fabric' ? 'mod' : 'resourcepack', filter: '' } });
    } catch (e) {
      el.disabled = false;
      el.textContent = 'Übernehmen';
      toast(e.message, 'error');
    }
  },
  'import-modpack': async () => {
    try {
      const res = await window.api.call('modpack:importFile');
      if (!res) return;
      await refreshProfiles();
      S.settings.selectedProfile = res.profile.id;
      if (res.skipped && res.skipped.length) toast(`Nicht automatisch ladbar: ${res.skipped.join(', ')}`, 'warn', 15000);
      toast(`Modpack "${res.profile.name}" importiert`, 'ok');
      go('profile', { view: { profileId: res.profile.id, tab: res.profile.loader === 'fabric' ? 'mod' : 'resourcepack', filter: '' } });
    } catch (e) {
      toast(e.message, 'error');
    }
  },
  'add-account': async (el) => {
    S.menu = false;
    renderMenu();
    if (!S.settings.azureClientId) {
      toast('Trag zuerst deine Azure-App-ID in den Einstellungen ein.', 'warn');
      go('settings');
      return;
    }
    if (el) el.disabled = true;
    try {
      S.accounts = await window.api.call('accounts:add');
      toast(`Angemeldet als ${activeAccount() ? activeAccount().name : ''}`, 'ok', 3000);
    } catch (e) {
      if (e.message !== 'Anmeldung abgebrochen') toast(e.message, 'error');
    } finally {
      render();
    }
  },
  'select-account': async (el) => {
    S.accounts = await call('accounts:select', el.dataset.uuid);
    S.menu = false;
    render();
    toast(`Aktiver Account: ${activeAccount().name}`, 'ok', 2500);
  },
  'remove-account': async (el) => {
    const ok = await confirmDialog({ title: `${el.dataset.name} entfernen?`, text: 'Der Account wird aus dem Launcher entfernt. Du kannst ihn jederzeit neu hinzufügen.', ok: 'Entfernen', danger: true });
    if (!ok) return;
    S.accounts = await call('accounts:remove', el.dataset.uuid);
    render();
  },
  'open-logs': (el) => quiet('logs:open', el.dataset.run),
  reveal: (el) => { const i = document.getElementById(el.dataset.target); i.type = i.type === 'password' ? 'text' : 'password'; },
  'pick-jar': async () => {
    const file = await call('dialog:pickFile', 'jar');
    if (!file) return;
    await saveSetting('clientJarPath', file);
    S.info = await quiet('app:info');
    render();
  },
  'pick-java': async () => {
    const file = await call('dialog:pickFile', 'java');
    if (!file) return;
    await saveSetting('javaPath', file);
    render();
  },
  'clear-setting': async (el) => {
    await saveSetting(el.dataset.key, '');
    S.info = await quiet('app:info');
    render();
  },
  'open-data': () => quiet('shell:openData'),
  'set-theme': async (el) => {
    applyTheme(el.dataset.themeId);
    S.settings = { ...(S.settings || {}), theme: el.dataset.themeId };
    await saveSetting('theme', el.dataset.themeId);
    render();
  },
  'set-language': async (el) => {
    await saveSetting('language', el.dataset.lang);
    window.applyLanguage(el.dataset.lang);
    render();
  },
};

document.addEventListener('click', (e) => {
  const el = e.target.closest('[data-action]');
  if (S.menu && !e.target.closest('.menu') && !e.target.closest('[data-action=toggle-menu]')) {
    S.menu = false;
    renderMenu();
  }
  if (!el || el.disabled) return;
  const fn = ACTIONS[el.dataset.action];
  if (fn) {
    if (el.tagName === 'A') e.preventDefault();
    Promise.resolve(fn(el, e)).catch(() => {});
  }
});

document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    if ($('#modal-root').innerHTML) closeModal(false);
    else if (S.menu) { S.menu = false; renderMenu(); }
  }
  if (e.key === 'Enter' && e.target.matches('.profile-card[tabindex]')) e.target.click();
  if (e.key === 'Enter' && e.target.id === 'video-link') playVideo();
  if (e.key === 'Enter' && e.target.id === 'badge-name') { const b = document.querySelector('[data-action="badges-add"]'); if (b) b.click(); }
});

document.addEventListener('input', (e) => {
  const el = e.target;
  if (el.dataset.input === 'browse-query') {
    S.browse.query = el.value;
    searchLater();
  } else if (el.dataset.input === 'content-filter') {
    S.view.filter = el.value;
    S._refocusFilter = true;
    contentFilterLater();
  }
  if (el.dataset.input === 'mem-out') {
    const out = el.parentElement.querySelector('output');
    if (out) out.textContent = `${(Number(el.value) / 1024).toFixed(1)} GB`;
  }
  if (el.dataset.setting && el.type !== 'checkbox') {
    const v = el.type === 'range' ? Number(el.value) : el.value;
    saveSettingLater(el.dataset.setting, v);
  }
});
const contentFilterLater = debounce(() => loadContentTab(), 200);

document.addEventListener('change', async (e) => {
  const el = e.target;
  if (el.dataset.setting && el.type === 'checkbox') saveSetting(el.dataset.setting, el.checked);
  if (el.dataset.change === 'toggle-content') {
    try {
      await call('content:toggle', S.view.profileId, S.view.tab, el.dataset.file);
    } finally {
      loadContentTab();
    }
  }
  if (el.dataset.change === 'browse-profile') {
    S.browse.profileId = el.value;
    render();
    runSearch(true);
  }
  if (el.dataset.change === 'badges-role') {
    setBadge(el.dataset.uuid, el.value);
  }
  if (el.id === 'badge-name') return;
});

// ---------- Ereignisse aus dem Hauptprozess ----------
window.api.on('task:progress', (t) => {
  if (t.done === true) delete S.tasks[t.taskId];
  else S.tasks[t.taskId] = t;
  updateTasks();
  const status = $('#np-status');
  if (status && t.taskId.startsWith('create-') && t.done !== true) status.textContent = t.text;
});
window.api.on('game:state', async (r) => {
  S.running = (await quiet('game:running')) || [];
  if (r.state === 'running') toast(`${r.profileName} läuft`, 'ok', 3000);
  await refreshProfiles();
  if (S.page === 'home' || S.page === 'profiles') render();
  else { renderRunning(); updateTasks(); }
});
window.api.on('accounts:changed', (a) => {
  const before = S.accounts.selected;
  S.accounts = a;
  renderTopbar();
  if (S.page === 'skins' && a.selected !== before) {
    S.skins.profile = null;
    S.skins.profileFor = null;
    S.skins.error = null;
    loadSkinLibrary().then(() => { render(); });
  }
});
window.api.on('toast', (t) => toast(t.text, t.type));

// Bilder, die nicht laden (offline), unsichtbar machen statt Fehlersymbol
document.addEventListener('error', (e) => {
  if (e.target && e.target.tagName === 'IMG') e.target.classList.add('broken');
}, true);

// ---------- Start ----------
(async function init() {
  const [info, settings, accounts, profiles, running] = await Promise.all([
    quiet('app:info'), quiet('settings:get'), quiet('accounts:list'), quiet('profiles:list'), quiet('game:running'),
  ]);
  S.info = info;
  S.settings = settings || {};
  S.accounts = accounts || S.accounts;
  S.profiles = profiles || [];
  S.running = running || [];
  window.applyLanguage(S.settings.language || 'en');
  applyTheme(S.settings.theme || 'banane');
  render();
})();
