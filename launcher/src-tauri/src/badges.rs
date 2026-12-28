//! Banana-Badges verwalten (Owner, Admin, Developer, Mod, Member) über den eigenen Badge-Server
//! (Cloudflare Worker, siehe server/badges). Nur der Owner darf Rollen vergeben.
//! Der Owner beweist sich wie bei einem echten Minecraft-Server über Mojangs Sitzungsserver:
//! Der Launcher meldet sich dort mit einer Zufalls-ID an, der Badge-Server fragt Mojang nach.
//! Das Zugangs-Token verlässt dabei nie den Weg Launcher -> Mojang.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.

use rand::RngCore;
use serde_json::{json, Value};

use crate::accounts::LaunchAuth;
use crate::error::{Error, Res};
use crate::http;

pub const KINDS: [&str; 5] = ["owner", "admin", "developer", "mod", "member"];

/// Badge-Server-Adresse prüfen und vereinheitlichen (nur https, ohne / am Ende).
pub fn clean_server(url: &str) -> Option<String> {
    let u = url.trim().trim_end_matches('/');
    let parsed = url::Url::parse(u).ok()?;
    (parsed.scheme() == "https" && parsed.host_str().is_some()).then(|| u.to_string())
}

fn server_id() -> String {
    let mut b = [0u8; 20];
    rand::thread_rng().fill_bytes(&mut b);
    hex::encode(b)
}

/// Meldet den Account bei Mojang mit einer neuen Zufalls-ID an. Rückgabe: (Name, ID) für den Badge-Server.
async fn session(auth: &LaunchAuth) -> Res<Value> {
    let id = server_id();
    let res = http::client()
        .post("https://sessionserver.mojang.com/session/minecraft/join")
        .json(&json!({ "accessToken": auth.access_token, "selectedProfile": auth.uuid.replace('-', ""), "serverId": id }))
        .timeout(std::time::Duration::from_secs(20))
        .send()
        .await?;
    match res.status().as_u16() {
        200..=299 => Ok(json!({ "name": auth.name, "serverId": id })),
        401 | 403 => Err(Error::new("Mojang hat die Anmeldung abgelehnt. Melde dich im Launcher neu an")),
        s => Err(Error::new(format!("Die Minecraft-Server antworten mit Fehler {s}. Versuch es später nochmal."))),
    }
}

/// Nachweis für den Badge-Server: mit Owner-Schlüssel direkt, sonst über Mojangs Sitzungsserver.
async fn proof(auth: &LaunchAuth, key: &str) -> Res<Value> {
    let key = key.trim();
    if key.is_empty() {
        session(auth).await
    } else {
        Ok(json!({ "name": auth.name, "key": key }))
    }
}

async fn post(server: &str, path: &str, body: Value) -> Res<Value> {
    let res = http::client()
        .post(format!("{server}{path}"))
        .json(&body)
        .timeout(std::time::Duration::from_secs(25))
        .send()
        .await?;
    let status = res.status().as_u16();
    let v: Value = res.json().await.unwrap_or(json!({}));
    if (200..300).contains(&status) {
        return Ok(v);
    }
    Err(match (status, v["code"].as_str().unwrap_or("")) {
        (401, "nokey") => Error::new("Im Worker fehlt das Secret OWNER_KEY. Leg es in Cloudflare an (ANLEITUNG, Abschnitt Badges)."),
        (403, "badkey") => Error::new("Der Owner-Schlüssel stimmt nicht mit OWNER_KEY im Worker überein."),
        (401, _) => Error::new(format!(
            "Mojang konnte die Anmeldung nicht bestätigen (Antwort {}). Trag in den Einstellungen einen Owner-Schlüssel ein.",
            v["mojangStatus"].as_u64().unwrap_or(0)
        )),
        (403, _) => Error::new("Nur der Owner darf Badges vergeben"),
        (404, _) if v["error"].is_string() => Error::new(v["error"].as_str().unwrap_or_default()),
        _ => Error::new(v["error"].as_str().map(String::from).unwrap_or_else(|| format!("Badge-Server antwortet mit Fehler {status}"))),
    })
}

/// Alle Banana-Client-Spieler mit Rolle (nur für den Owner).
pub async fn list(server: &str, auth: &LaunchAuth, key: &str) -> Res<Value> {
    let s = proof(auth, key).await?;
    post(server, "/admin/list", s).await
}

/// Rolle setzen. `target` = Spielername oder UUID.
pub async fn set_role(server: &str, auth: &LaunchAuth, key: &str, target: &str, role: &str) -> Res<Value> {
    if !KINDS.contains(&role) || role == "owner" {
        crate::bail!("Unbekanntes Abzeichen");
    }
    let target = target.trim();
    if target.is_empty() || target.len() > 36 {
        crate::bail!("Ungültiger Spielername");
    }
    // Spielernamen hier auf dem eigenen PC in eine UUID umwandeln: Mojang blockt solche Anfragen von Cloudflare oft.
    let is_uuid = target.replace('-', "").len() == 32 && target.replace('-', "").chars().all(|c| c.is_ascii_hexdigit());
    let (target, target_name) = if is_uuid {
        (target.replace('-', "").to_lowercase(), None)
    } else {
        let (id, name) = crate::skins::lookup_player(target).await?;
        (id, Some(name))
    };
    let mut s = proof(auth, key).await?;
    s["target"] = json!(target);
    s["targetName"] = json!(target_name);
    s["role"] = json!(role);
    post(server, "/admin/role", s).await
}
