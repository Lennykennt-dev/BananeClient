'use strict';
/* Banana Client Launcher – Test der Übersetzungen. Copyright (c) 2026 Lennykennt. */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const i18n = require('../src/shared/i18n');

test('Übersetzungen: Englisch, Muster und Deutsch unverändert', () => {
  i18n.setLang('en');
  assert.equal(i18n.tr('Spielen'), 'Play');
  assert.equal(i18n.tr('  Einstellungen '), '  Settings ');
  assert.equal(i18n.tr('Mods hinzufügen'), 'Add mods');
  assert.equal(i18n.tr('Sodium installiert (+ 1 Abhängigkeit)'), 'Sodium installed (+ 1 dependency)');
  assert.equal(i18n.tr('Suche fehlgeschlagen: Profil nicht gefunden'), 'Search failed: Profile not found');
  assert.equal(i18n.tr('Steve'), 'Steve', 'Unbekanntes bleibt unverändert');
  for (const [k, v] of Object.entries(i18n.EN)) assert.ok(typeof v === 'string' && v.length > 0, k);
  i18n.setLang('de');
  assert.equal(i18n.tr('Spielen'), 'Spielen');
  i18n.setLang('xx');
  assert.equal(i18n.lang, 'en', 'Unbekannte Sprache -> Englisch (Standard)');
});

test('Alle deutschen Meldungen aus dem Rust-Kern haben eine englische Übersetzung', () => {
  i18n.setLang('en');
  const dir = path.join(__dirname, '..', 'src-tauri', 'src');
  const missing = [];
  for (const f of fs.readdirSync(dir).filter((x) => x.endsWith('.rs') && x !== 'tests.rs')) {
    const src = fs.readFileSync(path.join(dir, f), 'utf8');
    // bail!("…"), Error::new("…"), progress("…") und toast(…, "…") mit festem Text
    const re = /(?:bail!\(|Error::new\(|Error::coded\(|progress\(|toast\("\w+", )"((?:[^"\\]|\\.)*)"/g;
    let m;
    while ((m = re.exec(src))) {
      const text = m[1].replace(/\\"/g, '"');
      if (!/[a-zäöü]/i.test(text) || text === 'Text {x}') continue;
      // Platzhalter {x} durch Beispielwerte ersetzen
      const sample = text.replace(/\{[^}]*\}/g, '1.21.11');
      if (i18n.tr(sample) === sample) missing.push(`${f}: ${text}`);
    }
  }
  i18n.setLang('de');
  assert.deepEqual(missing, []);
});
