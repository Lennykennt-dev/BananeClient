'use strict';
/* Banane Client Launcher – Log-Fenster. Copyright (c) 2026 Lennykennt, alle Rechte vorbehalten. */
const runId = new URLSearchParams(location.search).get('run');
const logEl = document.getElementById('log');
const wrap = document.getElementById('wrap');
const filterEl = document.getElementById('filter');
const autoEl = document.getElementById('autoscroll');
const MAX_DOM = 20000;
let lines = [];
let level = 'all';
let state = null;

function classify(entry) {
  const l = entry.line;
  if (entry.stream === 'launcher') return 'launcher';
  if (/\/(ERROR|FATAL)\]|\bException\b|^\s+at |Caused by:|^\tat /.test(l) || (entry.stream === 'stderr' && /error|exception/i.test(l))) return 'error';
  if (/\/WARN\]/.test(l)) return 'warn';
  if (/\/DEBUG\]/.test(l)) return 'debug';
  return '';
}

function visible(entry, cls) {
  if (level === 'error' && cls !== 'error') return false;
  if (level === 'warn' && cls !== 'warn' && cls !== 'error') return false;
  const f = filterEl.value.trim().toLowerCase();
  return !f || entry.line.toLowerCase().includes(f);
}

function lineEl(entry, cls) {
  const div = document.createElement('div');
  if (cls) div.className = cls;
  div.textContent = entry.line;
  return div;
}

function rerender() {
  logEl.textContent = '';
  const frag = document.createDocumentFragment();
  let n = 0;
  for (const e of lines) {
    const cls = classify(e);
    if (visible(e, cls)) { frag.appendChild(lineEl(e, cls)); n++; }
  }
  if (!n) {
    const empty = document.createElement('div');
    empty.className = 'log-empty';
    empty.textContent = lines.length ? 'Keine Zeilen passen zum Filter.' : 'Warte auf Ausgabe von Minecraft …';
    frag.appendChild(empty);
  }
  logEl.appendChild(frag);
  updateCount();
  scroll();
}

function scroll() {
  if (autoEl.checked) wrap.scrollTop = wrap.scrollHeight;
}

function updateCount() {
  document.getElementById('count').textContent = `${lines.length.toLocaleString(I18N.lang === 'en' ? 'en-US' : 'de-DE')} Zeilen`;
}

let pending = [];
let scheduled = false;
function add(entry) {
  lines.push(entry);
  if (lines.length > MAX_DOM) lines.splice(0, lines.length - MAX_DOM);
  pending.push(entry);
  if (!scheduled) {
    scheduled = true;
    requestAnimationFrame(flush);
  }
}

function flush() {
  scheduled = false;
  const empty = logEl.querySelector('.log-empty');
  if (empty) empty.remove();
  const frag = document.createDocumentFragment();
  for (const e of pending) {
    const cls = classify(e);
    if (visible(e, cls)) frag.appendChild(lineEl(e, cls));
  }
  pending = [];
  logEl.appendChild(frag);
  while (logEl.childElementCount > MAX_DOM) logEl.firstElementChild.remove();
  updateCount();
  scroll();
}

function setState(s) {
  state = s;
  const dot = document.getElementById('status-dot');
  const status = document.getElementById('status');
  document.getElementById('title').setAttribute('data-no-i18n', '');
  document.getElementById('title').textContent = s.profileName;
  window.setDocTitle(`Logs – ${s.profileName}`);
  dot.className = 'state-dot';
  if (s.state === 'running') { dot.classList.add('st-running'); status.textContent = 'läuft'; }
  else if (s.state === 'starting') { dot.classList.add('st-starting'); status.textContent = 'startet …'; }
  else if (s.code !== 0 && s.code !== null) { dot.classList.add('st-crashed'); status.textContent = `beendet mit Code ${s.code}`; }
  else status.textContent = 'beendet';
  document.getElementById('kill').disabled = s.state === 'exited';
}

let loaded = false;
let early = [];
window.api.on('log:line', (e) => {
  if (e.runId !== runId) return;
  if (loaded) add(e);
  else early.push(e);
});
window.api.on('log:state', (s) => { if (s.runId === runId) setState(s); });

filterEl.addEventListener('input', () => rerender());
document.getElementById('levels').addEventListener('click', (e) => {
  const b = e.target.closest('[data-level]');
  if (!b) return;
  level = b.dataset.level;
  document.querySelectorAll('#levels button').forEach((x) => x.classList.toggle('on', x === b));
  rerender();
});
autoEl.addEventListener('change', scroll);
wrap.addEventListener('wheel', (e) => {
  if (e.deltaY < 0 && autoEl.checked) autoEl.checked = false;
});
document.getElementById('copy').addEventListener('click', async () => {
  const text = lines.map((l) => l.line).join('\n');
  await navigator.clipboard.writeText(text);
  const btn = document.getElementById('copy');
  btn.textContent = 'Kopiert';
  setTimeout(() => { btn.textContent = 'Kopieren'; }, 1500);
});
document.getElementById('folder').addEventListener('click', () => window.api.call('logs:openFolder', runId).catch(() => {}));
document.getElementById('kill').addEventListener('click', () => {
  if (state && state.state !== 'exited') window.api.call('game:kill', runId).catch(() => {});
});

(async () => {
  const settings = await window.api.call('settings:get').catch(() => ({}));
  window.applyLanguage(settings.language || 'de');
  const hist = await window.api.call('logs:history', runId).catch(() => null);
  if (hist) {
    lines = hist.lines || [];
    setState(hist);
  }
  const known = new Set(lines.slice(-500).map((l) => `${l.t}|${l.line}`));
  for (const e of early) if (!known.has(`${e.t}|${e.line}`)) lines.push(e);
  early = [];
  loaded = true;
  rerender();
})();
