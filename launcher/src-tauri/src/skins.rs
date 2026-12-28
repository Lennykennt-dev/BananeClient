//! Skins: eigene Skin-Bibliothek, Skin und Umhang des Minecraft-Accounts ändern.
//! Nutzt die offizielle Minecraft-Services-API (api.minecraftservices.com).
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use crate::error::{Error, Res};
use crate::{paths, profiles::now_ms, store};
use base64::Engine;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use std::time::Duration;

const API: &str = "https://api.minecraftservices.com/minecraft/profile";
/// Skins sind winzig; größere Dateien sind sicher keine Skins.
pub const MAX_BYTES: usize = 512 * 1024;
static LOCK: Mutex<()> = Mutex::new(());

#[derive(Serialize, Deserialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Skin {
    pub id: String,
    pub name: String,
    /// "classic" (breite Arme, Steve) oder "slim" (schmale Arme, Alex)
    pub variant: String,
    pub added: i64,
}

#[derive(Serialize, Deserialize, Default)]
struct Library {
    #[serde(default)]
    skins: Vec<Skin>,
    /// Account-UUID -> ID des Skins, der zuletzt über den Launcher angezogen wurde
    #[serde(default)]
    active: HashMap<String, String>,
}

fn dir() -> PathBuf { paths::launcher(&["skins"]) }
fn index() -> PathBuf { dir().join("skins.json") }
fn png_path(id: &str) -> PathBuf { dir().join(format!("{id}.png")) }
fn load() -> Library { store::read_json_or(&index(), Library::default()) }
fn save(l: &Library) -> Res<()> { store::write_json(&index(), l) }

fn data_url(bytes: &[u8]) -> String {
    format!("data:image/png;base64,{}", base64::engine::general_purpose::STANDARD.encode(bytes))
}

fn clean_variant(v: &str) -> Option<&'static str> {
    match v.to_ascii_lowercase().as_str() {
        "classic" | "wide" => Some("classic"),
        "slim" => Some("slim"),
        _ => None,
    }
}

fn clean_name(name: &str, fallback: &str) -> String {
    let n: String = name.chars().filter(|c| !c.is_control()).collect::<String>().trim().chars().take(40).collect();
    if n.is_empty() { fallback.to_string() } else { n }
}

/// Prüft ein Skin-Bild. Liefert Breite, Höhe und ob es nach schmalen Armen ("slim") aussieht.
pub fn inspect(bytes: &[u8]) -> Res<(u32, u32, bool)> {
    if bytes.len() > MAX_BYTES {
        crate::bail!("Die Datei ist zu groß für einen Skin.");
    }
    if !bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
        crate::bail!("Ein Skin muss ein PNG-Bild sein.");
    }
    let mut decoder = png::Decoder::new(bytes);
    decoder.set_transformations(png::Transformations::normalize_to_color8());
    let mut reader = decoder.read_info().map_err(|_| Error::new("Das PNG-Bild ist beschädigt."))?;
    let (w, h) = (reader.info().width, reader.info().height);
    if !(w == 64 && (h == 64 || h == 32)) {
        crate::bail!("Ein Skin muss 64×64 oder 64×32 Pixel groß sein (dieses Bild: {w}×{h}).");
    }
    let mut buf = vec![0; reader.output_buffer_size()];
    let frame = reader.next_frame(&mut buf).map_err(|_| Error::new("Das PNG-Bild ist beschädigt."))?;
    let (color, _) = reader.output_color_type();
    let channels = match color {
        png::ColorType::Rgba => 4,
        png::ColorType::GrayscaleAlpha => 2,
        _ => 0,
    };
    // Schmale Arme: Der rechte Rand des Arm-Bereichs (x 54–55, y 20–31) ist durchsichtig
    let slim = h == 64
        && channels > 0
        && (20..32).all(|y| {
            (54..56).all(|x| {
                let i = y * frame.line_size + x * channels + channels - 1;
                buf.get(i).copied().unwrap_or(255) == 0
            })
        });
    Ok((w, h, slim))
}

fn entry_view(s: &Skin, active: bool) -> Value {
    let data = std::fs::read(png_path(&s.id)).map(|b| data_url(&b)).unwrap_or_default();
    json!({ "id": s.id, "name": s.name, "variant": s.variant, "added": s.added, "active": active, "data": data })
}

/// Alle Skins der Bibliothek, neueste zuerst. `account` markiert den angezogenen Skin.
pub fn list(account: Option<&str>) -> Value {
    let l = load();
    let active = account.and_then(|a| l.active.get(a)).cloned();
    let mut skins: Vec<&Skin> = l.skins.iter().collect();
    skins.sort_by(|a, b| b.added.cmp(&a.added));
    Value::Array(skins.into_iter().map(|s| entry_view(s, active.as_deref() == Some(&s.id))).collect())
}

/// Legt einen Skin aus Bilddaten an. `variant` "auto" erkennt die Armbreite selbst.
pub fn add_bytes(bytes: &[u8], name: &str, variant: &str) -> Res<Value> {
    let (_, _, slim) = inspect(bytes)?;
    let variant = clean_variant(variant).unwrap_or(if slim { "slim" } else { "classic" });
    let _g = LOCK.lock().unwrap();
    std::fs::create_dir_all(dir())?;
    let id = format!("{:x}{:04x}", now_ms(), rand::random::<u16>());
    std::fs::write(png_path(&id), bytes)?;
    let mut l = load();
    let skin = Skin { id, name: clean_name(name, "Neuer Skin"), variant: variant.into(), added: now_ms() };
    l.skins.push(skin.clone());
    save(&l)?;
    Ok(entry_view(&skin, false))
}

pub fn add_file(file: &Path, name: &str, variant: &str) -> Res<Value> {
    let meta = std::fs::metadata(file).map_err(|_| Error::new("Die Datei wurde nicht gefunden."))?;
    if meta.len() as usize > MAX_BYTES {
        crate::bail!("Die Datei ist zu groß für einen Skin.");
    }
    let bytes = std::fs::read(file)?;
    let fallback = file.file_stem().map(|s| s.to_string_lossy().into_owned()).unwrap_or_else(|| "Neuer Skin".into());
    add_bytes(&bytes, if name.trim().is_empty() { &fallback } else { name }, variant)
}

/// Nur prüfen, ohne zu speichern (für die Vorschau im Dialog).
pub fn preview_file(file: &Path) -> Res<Value> {
    let bytes = std::fs::read(file).map_err(|_| Error::new("Die Datei wurde nicht gefunden."))?;
    let (_, _, slim) = inspect(&bytes)?;
    let name = file.file_stem().map(|s| s.to_string_lossy().into_owned()).unwrap_or_default();
    Ok(json!({ "data": data_url(&bytes), "variant": if slim { "slim" } else { "classic" }, "name": clean_name(&name, "Neuer Skin") }))
}

pub fn update(id: &str, name: Option<&str>, variant: Option<&str>) -> Res<Value> {
    let _g = LOCK.lock().unwrap();
    let mut l = load();
    let Some(s) = l.skins.iter_mut().find(|s| s.id == id) else { crate::bail!("Skin nicht gefunden.") };
    if let Some(n) = name {
        s.name = clean_name(n, &s.name.clone());
    }
    if let Some(v) = variant {
        s.variant = clean_variant(v).ok_or_else(|| Error::new("Unbekannte Armbreite."))?.into();
    }
    let s = s.clone();
    save(&l)?;
    Ok(entry_view(&s, false))
}

pub fn remove(id: &str) -> Res<()> {
    let _g = LOCK.lock().unwrap();
    let mut l = load();
    l.skins.retain(|s| s.id != id);
    l.active.retain(|_, v| v != id);
    save(&l)?;
    let _ = std::fs::remove_file(png_path(id));
    Ok(())
}

fn set_active(account: &str, id: Option<&str>) -> Res<()> {
    let _g = LOCK.lock().unwrap();
    let mut l = load();
    match id {
        Some(i) => { l.active.insert(account.into(), i.into()); }
        None => { l.active.remove(account); }
    }
    save(&l)
}

// ---------- Minecraft-Services ----------

fn api_error(status: u16) -> Error {
    match status {
        401 | 403 => Error::coded("Anmeldung abgelaufen. Bitte den Account neu hinzufügen.", "reauth"),
        404 => Error::new("Dieser Account besitzt Minecraft: Java Edition nicht."),
        429 => Error::new("Mojang erlaubt nur wenige Skin-Änderungen kurz hintereinander. Warte eine Minute und versuch es dann nochmal."),
        400 => Error::new("Mojang hat den Skin abgelehnt. Prüfe, ob es ein gültiges Skin-Bild ist."),
        s => Error::new(format!("Die Minecraft-Server antworten mit Fehler {s}. Versuch es später nochmal.")),
    }
}

async fn send(rb: reqwest::RequestBuilder) -> Res<Value> {
    let res = rb.timeout(Duration::from_secs(30)).send().await?;
    let status = res.status().as_u16();
    if !res.status().is_success() {
        return Err(api_error(status));
    }
    let text = res.text().await.unwrap_or_default();
    Ok(serde_json::from_str(&text).unwrap_or(Value::Null))
}

/// Nur Texturen von Mojangs eigenem Server laden (immer über HTTPS).
pub fn texture_url(url: &str) -> Option<String> {
    let u = url::Url::parse(url).ok()?;
    if u.host_str()? != "textures.minecraft.net" || !u.path().starts_with("/texture/") {
        return None;
    }
    Some(format!("https://textures.minecraft.net{}", u.path()))
}

async fn texture(url: &str) -> Res<Vec<u8>> {
    let Some(url) = texture_url(url) else { crate::bail!("Unbekannte Textur-Adresse.") };
    let hash: String = url.rsplit('/').next().unwrap_or("").chars().filter(|c| c.is_ascii_alphanumeric()).collect();
    let cached = paths::cache(&["textures", &format!("{hash}.png")]);
    if !hash.is_empty() {
        if let Ok(b) = std::fs::read(&cached) {
            return Ok(b);
        }
    }
    let res = crate::http::client().get(&url).timeout(Duration::from_secs(30)).send().await?;
    if !res.status().is_success() {
        crate::bail!("Textur konnte nicht geladen werden (Fehler {}).", res.status().as_u16());
    }
    let bytes = res.bytes().await?.to_vec();
    if bytes.len() > MAX_BYTES || !bytes.starts_with(b"\x89PNG") {
        crate::bail!("Die Textur ist ungültig.");
    }
    if !hash.is_empty() {
        if let Some(d) = cached.parent() {
            let _ = std::fs::create_dir_all(d);
        }
        let _ = std::fs::write(&cached, &bytes);
    }
    Ok(bytes)
}

/// Wandelt die Profil-Antwort von Mojang in die Ansicht für die Oberfläche (mit Bildern).
async fn profile_view(p: &Value, account: &str) -> Value {
    let skin = p["skins"].as_array().and_then(|a| a.iter().find(|s| s["state"] == "ACTIVE")).cloned();
    let skin_view = match skin {
        Some(s) => {
            let url = s["url"].as_str().unwrap_or("");
            let data = texture(url).await.map(|b| data_url(&b)).unwrap_or_default();
            json!({ "url": url, "variant": s["variant"].as_str().unwrap_or("CLASSIC").to_ascii_lowercase(), "data": data })
        }
        None => Value::Null,
    };
    let mut capes = Vec::new();
    for c in p["capes"].as_array().cloned().unwrap_or_default() {
        let data = texture(c["url"].as_str().unwrap_or("")).await.map(|b| data_url(&b)).unwrap_or_default();
        capes.push(json!({ "id": c["id"], "alias": c["alias"], "active": c["state"] == "ACTIVE", "data": data }));
    }
    let library_active = load().active.get(account).cloned();
    json!({ "id": p["id"], "name": p["name"], "skin": skin_view, "capes": capes, "libraryActive": library_active })
}

pub async fn profile(uuid: &str, token: &str) -> Res<Value> {
    let p = send(crate::http::client().get(API).bearer_auth(token)).await?;
    Ok(profile_view(&p, uuid).await)
}

/// Zieht einen Skin aus der Bibliothek an (lädt ihn zu Mojang hoch).
pub async fn apply(uuid: &str, token: &str, id: &str) -> Res<Value> {
    let skin = load().skins.into_iter().find(|s| s.id == id).ok_or_else(|| Error::new("Skin nicht gefunden."))?;
    let bytes = std::fs::read(png_path(id)).map_err(|_| Error::new("Die Skin-Datei fehlt."))?;
    inspect(&bytes)?;
    let part = reqwest::multipart::Part::bytes(bytes)
        .file_name("skin.png")
        .mime_str("image/png")
        .map_err(|e| Error::new(e.to_string()))?;
    let form = reqwest::multipart::Form::new().text("variant", skin.variant.clone()).part("file", part);
    let p = send(crate::http::client().post(format!("{API}/skins")).bearer_auth(token).multipart(form)).await?;
    set_active(uuid, Some(id))?;
    if p.is_null() {
        return profile(uuid, token).await;
    }
    Ok(profile_view(&p, uuid).await)
}

/// Setzt den Skin auf den Standard-Skin zurück.
pub async fn reset(uuid: &str, token: &str) -> Res<Value> {
    send(crate::http::client().delete(format!("{API}/skins/active")).bearer_auth(token)).await?;
    set_active(uuid, None)?;
    profile(uuid, token).await
}

/// Wählt einen Umhang aus (oder keinen bei `None`).
pub async fn set_cape(uuid: &str, token: &str, cape: Option<&str>) -> Res<Value> {
    let c = crate::http::client();
    match cape {
        Some(id) => send(c.put(format!("{API}/capes/active")).bearer_auth(token).json(&json!({ "capeId": id }))).await?,
        None => send(c.delete(format!("{API}/capes/active")).bearer_auth(token)).await?,
    };
    profile(uuid, token).await
}

/// Legt den gerade getragenen Skin in der Bibliothek ab.
pub async fn save_current(uuid: &str, token: &str) -> Res<Value> {
    let p = send(crate::http::client().get(API).bearer_auth(token)).await?;
    let Some(s) = p["skins"].as_array().and_then(|a| a.iter().find(|s| s["state"] == "ACTIVE")).cloned() else {
        crate::bail!("Du trägst gerade den Standard-Skin.");
    };
    let bytes = texture(s["url"].as_str().unwrap_or("")).await?;
    let name = p["name"].as_str().unwrap_or("Skin");
    let entry = add_bytes(&bytes, name, s["variant"].as_str().unwrap_or("classic"))?;
    set_active(uuid, entry["id"].as_str())?;
    Ok(entry)
}

/// Liest Skin-Adresse und Armbreite aus der "textures"-Eigenschaft eines Spielerprofils.
pub fn parse_textures_property(profile: &Value) -> Option<(String, bool)> {
    let prop = profile["properties"].as_array()?.iter().find(|p| p["name"] == "textures")?;
    let raw = base64::engine::general_purpose::STANDARD.decode(prop["value"].as_str()?).ok()?;
    let tex: Value = serde_json::from_slice(&raw).ok()?;
    let skin = &tex["textures"]["SKIN"];
    let url = skin["url"].as_str()?.to_string();
    Some((url, skin["metadata"]["model"] == "slim"))
}

pub fn valid_player_name(name: &str) -> bool {
    (1..=16).contains(&name.len()) && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
}

/// Spielername -> (UUID ohne Striche, richtig geschriebener Name). Fragt Mojang direkt vom eigenen PC aus.
pub async fn lookup_player(name: &str) -> Res<(String, String)> {
    let name = name.trim();
    if !valid_player_name(name) {
        crate::bail!("Ungültiger Spielername. Erlaubt sind 1–16 Buchstaben, Zahlen und Unterstriche.");
    }
    let res = crate::http::client()
        .get(format!("https://api.mojang.com/users/profiles/minecraft/{name}"))
        .timeout(Duration::from_secs(20))
        .send()
        .await?;
    if res.status().as_u16() == 404 || res.status().as_u16() == 204 {
        crate::bail!("Den Spieler {name} gibt es nicht.");
    }
    if !res.status().is_success() {
        return Err(api_error(res.status().as_u16()));
    }
    let who: Value = res.json().await?;
    let id = who["id"].as_str().unwrap_or("").to_lowercase();
    if id.len() != 32 || !id.chars().all(|c| c.is_ascii_hexdigit()) {
        crate::bail!("Den Spieler {name} gibt es nicht.");
    }
    Ok((id, who["name"].as_str().unwrap_or(name).to_string()))
}

/// Übernimmt den Skin eines anderen Spielers (per Spielername) in die Bibliothek.
pub async fn from_player(name: &str) -> Res<Value> {
    let name = name.trim();
    if !valid_player_name(name) {
        crate::bail!("Ungültiger Spielername. Erlaubt sind 1–16 Buchstaben, Zahlen und Unterstriche.");
    }
    let c = crate::http::client();
    let res = c.get(format!("https://api.mojang.com/users/profiles/minecraft/{name}")).timeout(Duration::from_secs(20)).send().await?;
    if res.status().as_u16() == 404 || res.status().as_u16() == 204 {
        crate::bail!("Den Spieler {name} gibt es nicht.");
    }
    if !res.status().is_success() {
        return Err(api_error(res.status().as_u16()));
    }
    let who: Value = res.json().await?;
    let id = who["id"].as_str().unwrap_or("");
    if id.is_empty() || !id.chars().all(|c| c.is_ascii_hexdigit()) {
        crate::bail!("Den Spieler {name} gibt es nicht.");
    }
    let real = who["name"].as_str().unwrap_or(name).to_string();
    let res = c.get(format!("https://sessionserver.mojang.com/session/minecraft/profile/{id}")).timeout(Duration::from_secs(20)).send().await?;
    if !res.status().is_success() {
        return Err(api_error(res.status().as_u16()));
    }
    let prof: Value = res.json().await?;
    let Some((url, slim)) = parse_textures_property(&prof) else {
        crate::bail!("{real} trägt den Standard-Skin.");
    };
    let bytes = texture(&url).await?;
    add_bytes(&bytes, &real, if slim { "slim" } else { "classic" })
}
