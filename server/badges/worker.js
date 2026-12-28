/*
 * Banana Client – Badge-Server (Cloudflare Worker mit D1-Datenbank).
 * Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
 *
 * Jeder Banana Client meldet sich mit UUID und Namen (POST /hello) und wird dadurch "member".
 * Clients fragen ab, welche Spieler auf dem Server Banana-Client-Nutzer sind (POST /lookup).
 * Nur der Owner (Variable OWNER_UUID) darf Rollen vergeben. Er beweist das ueber Mojangs
 * Sitzungsserver (wie ein echter Minecraft-Server): Der Launcher meldet sich mit einer
 * Zufalls-ID an, dieser Worker fragt Mojang "hat sich <Name> mit dieser ID angemeldet?".
 * Das Zugangs-Token des Owners kommt dabei nie bei diesem Server an.
 *
 * Falls Mojang Anfragen von Cloudflare ablehnt, geht es auch mit einem Owner-Schluessel:
 * Secret OWNER_KEY im Worker, derselbe Text im Launcher unter Einstellungen -> Owner-Schluessel.
 *
 * Einrichtung: siehe ANLEITUNG.md, Abschnitt "Badges". Bindung: D1-Datenbank als "DB".
 */

const ROLES = ['owner', 'admin', 'developer', 'mod', 'member'];
const UUID_RE = /^[0-9a-f]{32}$/;
const NAME_RE = /^[A-Za-z0-9_]{1,16}$/;

const json = (data, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { 'content-type': 'application/json; charset=utf-8' } });

const clean = (u) => String(u || '').toLowerCase().replace(/-/g, '');

async function body(req) {
  try {
    const text = await req.text();
    if (text.length > 20000) return null;
    return JSON.parse(text);
  } catch {
    return null;
  }
}

async function setup(env) {
  await env.DB.exec(
    "CREATE TABLE IF NOT EXISTS users (uuid TEXT PRIMARY KEY, name TEXT, role TEXT NOT NULL DEFAULT 'member', first_seen INTEGER, last_seen INTEGER)"
  );
}

/** Prueft ueber Mojang, ob sich dieser Spieler gerade mit serverId angemeldet hat. Gibt die UUID zurueck. */
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** Fragt Mojang (mit kurzen Wiederholungen). Rueckgabe: { id } oder { status } mit Mojangs Antwort-Code. */
async function verify(name, serverId) {
  if (!NAME_RE.test(name || '') || !/^[0-9a-f]{16,40}$/.test(serverId || '')) return { status: 400 };
  const url = `https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${encodeURIComponent(name)}&serverId=${serverId}`;
  let status = 0;
  for (let i = 0; i < 4; i++) {
    if (i) await sleep(500);
    try {
      const r = await fetch(url, { headers: { 'user-agent': 'BananaClientBadges/1.0', accept: 'application/json' } });
      status = r.status;
      if (status === 200) {
        const p = await r.json();
        if (p && p.id) return { id: clean(p.id) };
      }
      // 204 = Mojang kennt die Anmeldung (noch) nicht -> kurz warten und nochmal fragen
      if (status !== 204) break;
    } catch {
      status = 0;
    }
  }
  return { status };
}

/** Vergleicht zwei Texte, ohne durch die Laufzeit etwas zu verraten. */
async function sameText(a, b) {
  const enc = new TextEncoder();
  const [x, y] = await Promise.all([crypto.subtle.digest('SHA-256', enc.encode(a)), crypto.subtle.digest('SHA-256', enc.encode(b))]);
  const u = new Uint8Array(x), v = new Uint8Array(y);
  let d = 0;
  for (let i = 0; i < u.length; i++) d |= u[i] ^ v[i];
  return d === 0;
}

async function requireOwner(env, b) {
  const owner = clean(env.OWNER_UUID);
  if (!UUID_RE.test(owner)) return { error: json({ error: 'OWNER_UUID ist im Worker nicht eingetragen' }, 500) };
  // Weg 1: Owner-Schluessel (Secret OWNER_KEY), funktioniert auch, wenn Mojang Cloudflare blockt
  if (b && typeof b.key === 'string' && b.key.length) {
    const key = String(env.OWNER_KEY || '');
    if (key.length < 12) return { error: json({ error: 'OWNER_KEY ist im Worker nicht eingetragen', code: 'nokey' }, 401) };
    if (!(await sameText(b.key, key))) return { error: json({ error: 'Owner-Schlüssel ist falsch', code: 'badkey' }, 403) };
    return { owner };
  }
  // Weg 2: Mojang-Sitzungsserver
  const who = await verify(b && b.name, b && b.serverId);
  if (!who.id) return { error: json({ error: 'Anmeldung bei Mojang fehlgeschlagen', code: 'mojang', mojangStatus: who.status }, 401) };
  if (who.id !== owner) return { error: json({ error: 'Nur der Owner darf Badges vergeben' }, 403) };
  return { owner };
}

function roleOf(env, uuid, stored) {
  if (uuid === clean(env.OWNER_UUID)) return 'owner';
  return ROLES.includes(stored) && stored !== 'owner' ? stored : 'member';
}

/** Spielername -> UUID. Rueckgabe: { uuid, name }, { missing: true } oder { status } wenn Mojang nicht antwortet. */
async function resolveName(name) {
  if (!NAME_RE.test(name)) return { missing: true };
  const urls = [
    `https://api.minecraftservices.com/minecraft/profile/lookup/name/${encodeURIComponent(name)}`,
    `https://api.mojang.com/users/profiles/minecraft/${encodeURIComponent(name)}`,
  ];
  let status = 0;
  for (const url of urls) {
    try {
      const r = await fetch(url, { headers: { 'user-agent': 'BananaClientBadges/1.0', accept: 'application/json' } });
      status = r.status;
      if (r.status === 200) {
        const p = await r.json();
        if (p && UUID_RE.test(clean(p.id))) return { uuid: clean(p.id), name: p.name };
      }
      if (r.status === 404 || r.status === 204) return { missing: true };
    } catch {
      status = 0;
    }
  }
  return { status };
}

export default {
  async fetch(req, env) {
    const path = new URL(req.url).pathname;
    if (req.method === 'GET' && path === '/') return json({ ok: true, service: 'Banana Client Badges' });
    if (req.method !== 'POST') return json({ error: 'Nicht gefunden' }, 404);
    await setup(env);
    const b = await body(req);
    if (!b) return json({ error: 'Ungueltige Anfrage' }, 400);
    const now = Date.now();

    if (path === '/hello') {
      const uuid = clean(b.uuid);
      if (!UUID_RE.test(uuid) || !NAME_RE.test(b.name || '')) return json({ error: 'Ungueltige UUID oder Name' }, 400);
      await env.DB.prepare(
        "INSERT INTO users (uuid, name, role, first_seen, last_seen) VALUES (?1, ?2, 'member', ?3, ?3) " +
          'ON CONFLICT(uuid) DO UPDATE SET name = ?2, last_seen = ?3'
      ).bind(uuid, b.name, now).run();
      const row = await env.DB.prepare('SELECT role FROM users WHERE uuid = ?1').bind(uuid).first();
      return json({ role: roleOf(env, uuid, row && row.role) });
    }

    if (path === '/lookup') {
      const list = Array.isArray(b.uuids) ? [...new Set(b.uuids.map(clean).filter((u) => UUID_RE.test(u)))].slice(0, 100) : [];
      if (!list.length) return json({ roles: {} });
      const marks = list.map((_, i) => `?${i + 1}`).join(',');
      const rows = await env.DB.prepare(`SELECT uuid, role FROM users WHERE uuid IN (${marks})`).bind(...list).all();
      const roles = {};
      for (const r of rows.results || []) roles[r.uuid] = roleOf(env, r.uuid, r.role);
      return json({ roles });
    }

    if (path === '/admin/list') {
      const auth = await requireOwner(env, b);
      if (auth.error) return auth.error;
      const rows = await env.DB.prepare(
        "SELECT uuid, name, role, last_seen FROM users ORDER BY CASE role WHEN 'admin' THEN 1 WHEN 'developer' THEN 2 WHEN 'mod' THEN 3 ELSE 4 END, last_seen DESC LIMIT 500"
      ).all();
      const users = (rows.results || []).map((r) => ({ uuid: r.uuid, name: r.name, role: roleOf(env, r.uuid, r.role), lastSeen: r.last_seen }));
      const total = await env.DB.prepare('SELECT COUNT(*) AS n FROM users').first();
      return json({ users, total: total ? total.n : users.length });
    }

    if (path === '/admin/role') {
      const auth = await requireOwner(env, b);
      if (auth.error) return auth.error;
      if (!ROLES.includes(b.role) || b.role === 'owner') return json({ error: 'Diese Rolle gibt es nicht' }, 400);
      // Der Launcher schickt normalerweise schon die UUID (und den Namen) mit
      let target = UUID_RE.test(clean(b.target))
        ? { uuid: clean(b.target), name: NAME_RE.test(b.targetName || '') ? b.targetName : null }
        : await resolveName(String(b.target || ''));
      if (target.missing) return json({ error: 'Diesen Spieler gibt es nicht' }, 404);
      if (!target.uuid) return json({ error: 'Mojang antwortet gerade nicht. Versuch es gleich nochmal.', mojangStatus: target.status }, 502);
      if (target.uuid === auth.owner) return json({ error: 'Der Owner bleibt immer Owner' }, 400);
      await env.DB.prepare(
        'INSERT INTO users (uuid, name, role, first_seen, last_seen) VALUES (?1, ?2, ?3, ?4, NULL) ' +
          'ON CONFLICT(uuid) DO UPDATE SET role = ?3, name = COALESCE(?2, name)'
      ).bind(target.uuid, target.name, b.role, now).run();
      return json({ ok: true, uuid: target.uuid, name: target.name, role: b.role });
    }

    return json({ error: 'Nicht gefunden' }, 404);
  },
};
