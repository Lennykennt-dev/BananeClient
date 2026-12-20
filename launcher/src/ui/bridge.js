'use strict';
/*
 * Banane Client Launcher – Verbindung zwischen Oberfläche und Rust-Kern (Tauri).
 * Stellt window.api.call/on bereit und zeichnet die Fensterknöpfe.
 * Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
 */
(function () {
  const T = window.__TAURI__;
  const EVENTS = ['task:progress', 'game:state', 'accounts:changed', 'toast', 'log:line', 'log:state'];
  const tr = (s) => (window.I18N ? window.I18N.tr(s) : s);

  async function call(channel, ...args) {
    try {
      return await T.core.invoke('call', { channel, args });
    } catch (e) {
      const err = new Error(tr(e && e.error ? e.error : String(e && e.message ? e.message : e)));
      err.code = e && e.code;
      throw err;
    }
  }

  function on(channel, fn) {
    if (!EVENTS.includes(channel)) throw new Error(`Unbekanntes Ereignis ${channel}`);
    let stop = null;
    let cancelled = false;
    T.event.listen(channel, (e) => fn(e.payload)).then((u) => {
      if (cancelled) u();
      else stop = u;
    });
    return () => {
      cancelled = true;
      if (stop) stop();
    };
  }

  window.api = { call, on };

  // Log-Fenster: die Lauf-ID steckt im Fensternamen ("logs-<id>")
  const win = T.window.getCurrentWindow();
  if (win.label.startsWith('logs-') && !new URLSearchParams(location.search).get('run')) {
    history.replaceState(null, '', `?run=${encodeURIComponent(win.label.slice(5))}`);
  }

  // Eigene Fensterknöpfe (das Fenster hat keinen System-Rahmen)
  const ICONS = {
    min: '<svg width="12" height="12" viewBox="0 0 12 12"><path d="M2 6h8" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>',
    max: '<svg width="12" height="12" viewBox="0 0 12 12"><rect x="2.2" y="2.2" width="7.6" height="7.6" rx="2" fill="none" stroke="currentColor" stroke-width="1.3"/></svg>',
    close: '<svg width="12" height="12" viewBox="0 0 12 12"><path d="M3 3l6 6M9 3l-6 6" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"/></svg>',
  };
  function addControls() {
    for (const el of document.querySelectorAll('.titlebar, .log-head')) el.setAttribute('data-tauri-drag-region', '');
    const box = document.createElement('div');
    box.className = 'win-controls';
    box.innerHTML = `<button data-w="min" aria-label="Minimieren" title="Minimieren">${ICONS.min}</button>`
      + `<button data-w="max" aria-label="Maximieren" title="Maximieren">${ICONS.max}</button>`
      + `<button data-w="close" class="close" aria-label="Schließen" title="Schließen">${ICONS.close}</button>`;
    box.addEventListener('click', (e) => {
      const b = e.target.closest('button');
      if (!b) return;
      if (b.dataset.w === 'min') win.minimize();
      else if (b.dataset.w === 'max') win.toggleMaximize();
      else win.close();
    });
    document.body.appendChild(box);
    document.documentElement.classList.add('tauri');
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', addControls);
  else addControls();
}());
