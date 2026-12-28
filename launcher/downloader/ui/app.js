'use strict';
/* Banana Client Downloader – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. */
(function () {
  const T = window.__TAURI__;
  // Banana Client startet immer auf Englisch
  const en = true;
  const L = en
    ? { connect: 'Connecting to GitHub …', loading: 'Loading Banana Client', of: 'of', install: 'Starting the installer …', done: 'Download finished.', fail: 'That did not work', retry: 'Try again' }
    : { connect: 'Verbinde mit GitHub …', loading: 'Banana Client wird geladen', of: 'von', install: 'Das Setup startet …', done: 'Download fertig.', fail: 'Das hat nicht geklappt', retry: 'Nochmal versuchen' };
  const title = document.getElementById('title');
  const status = document.getElementById('status');
  const bar = document.querySelector('.bar');
  const fill = document.getElementById('fill');
  const retry = document.getElementById('retry');
  const mb = (n) => (n / 1048576).toFixed(1).replace('.', en ? '.' : ',') + ' MB';
  document.documentElement.lang = en ? 'en' : 'de';
  retry.textContent = L.retry;

  T.event.listen('progress', (e) => {
    const p = e.payload;
    if (p.phase === 'download') {
      title.textContent = L.loading;
      if (p.total) {
        const pct = Math.min(100, Math.round((p.done / p.total) * 100));
        bar.classList.remove('wait');
        fill.style.width = pct + '%';
        bar.setAttribute('aria-valuenow', String(pct));
        status.textContent = `${mb(p.done)} ${L.of} ${mb(p.total)}`;
      } else {
        bar.classList.add('wait');
        status.textContent = mb(p.done);
      }
    } else if (p.phase === 'install') {
      bar.classList.remove('wait');
      fill.style.width = '100%';
      status.textContent = L.install;
    } else if (p.phase === 'done') {
      status.textContent = L.done;
    }
  });

  async function run() {
    retry.hidden = true;
    bar.classList.remove('error');
    bar.classList.add('wait');
    fill.style.width = '0';
    title.textContent = L.loading;
    status.textContent = L.connect;
    try {
      await T.core.invoke('start');
    } catch (err) {
      bar.classList.remove('wait');
      bar.classList.add('error');
      fill.style.width = '100%';
      title.textContent = L.fail;
      status.textContent = en ? 'The download did not work. Check your connection and try again.' : String(err);
      retry.hidden = false;
      retry.focus();
    }
  }
  retry.addEventListener('click', run);
  run();
}());
