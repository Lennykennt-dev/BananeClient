//! Accounts (launcher/accounts.json). Tokens werden mit AES-256-GCM verschlüsselt; der Schlüssel
//! liegt im Schlüsselbund des Betriebssystems (Windows-Anmeldeinformationen, macOS-Schlüsselbund,
//! Secret Service unter Linux). Ohne Schlüsselbund wird unverschlüsselt gespeichert.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use crate::error::{Error, Res};
use crate::{auth, paths, profiles::now_ms, store};
use aes_gcm::aead::{Aead, KeyInit};
use aes_gcm::{Aes256Gcm, Nonce};
use base64::Engine;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::sync::{Mutex, OnceLock};

static LOCK: Mutex<()> = Mutex::new(());
static KEY: OnceLock<Option<[u8; 32]>> = OnceLock::new();
static USE_KEYRING: OnceLock<bool> = OnceLock::new();

/// Schaltet den Schlüsselbund ab (für Tests). Muss vor der ersten Verwendung aufgerufen werden.
pub fn disable_keyring() {
    let _ = USE_KEYRING.set(false);
}

fn b64() -> base64::engine::GeneralPurpose {
    base64::engine::general_purpose::STANDARD
}

fn key() -> Option<[u8; 32]> {
    *KEY.get_or_init(|| {
        if !*USE_KEYRING.get_or_init(|| true) {
            return None;
        }
        // Fester technischer Name: NICHT umbenennen, sonst sind gespeicherte Anmeldungen nicht mehr lesbar
        let entry = keyring::Entry::new("Banane Client Launcher", "token-key").ok()?;
        if let Ok(s) = entry.get_password() {
            if let Ok(bytes) = b64().decode(s.trim()) {
                if let Ok(k) = <[u8; 32]>::try_from(bytes.as_slice()) {
                    return Some(k);
                }
            }
        }
        let k: [u8; 32] = rand::random();
        entry.set_password(&b64().encode(k)).ok()?;
        // Nur verwenden, wenn der Schlüssel wirklich wieder lesbar ist
        let back = entry.get_password().ok()?;
        (back.trim() == b64().encode(k)).then_some(k)
    })
}

pub fn encryption_available() -> bool {
    key().is_some()
}

#[derive(Serialize, Deserialize, Clone, Debug)]
#[serde(untagged)]
pub enum Sealed {
    Enc { enc: String, nonce: String },
    Plain { plain: String },
    /// Aus der Electron-Version (safeStorage) – hier nicht lesbar, führt zu neuer Anmeldung.
    Other(Value),
}

fn seal(secret: &str) -> Option<Sealed> {
    if secret.is_empty() {
        return None;
    }
    if let Some(k) = key() {
        let cipher = Aes256Gcm::new_from_slice(&k).ok()?;
        let n: [u8; 12] = rand::random();
        if let Ok(ct) = cipher.encrypt(Nonce::from_slice(&n), secret.as_bytes()) {
            return Some(Sealed::Enc { enc: b64().encode(ct), nonce: b64().encode(n) });
        }
    }
    Some(Sealed::Plain { plain: secret.to_string() })
}

fn open(s: &Option<Sealed>) -> Option<String> {
    match s.as_ref()? {
        Sealed::Plain { plain } => Some(plain.clone()),
        Sealed::Enc { enc, nonce } => {
            let k = key()?;
            let cipher = Aes256Gcm::new_from_slice(&k).ok()?;
            let n = b64().decode(nonce).ok()?;
            if n.len() != 12 {
                return None;
            }
            let pt = cipher.decrypt(Nonce::from_slice(&n), b64().decode(enc).ok()?.as_slice()).ok()?;
            String::from_utf8(pt).ok()
        }
        Sealed::Other(_) => None,
    }
}

#[derive(Serialize, Deserialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
struct Account {
    uuid: String,
    name: String,
    #[serde(default)]
    added: i64,
    #[serde(default)]
    last_used: Option<i64>,
    #[serde(default)]
    ms_refresh_token: Option<Sealed>,
    #[serde(default)]
    mc_token: Option<Sealed>,
    #[serde(default)]
    mc_token_expires: Option<i64>,
    #[serde(default)]
    xuid: String,
}

#[derive(Serialize, Deserialize, Default)]
struct Data {
    #[serde(default)]
    selected: Option<String>,
    #[serde(default)]
    accounts: Vec<Account>,
}

fn file() -> std::path::PathBuf { paths::launcher(&["accounts.json"]) }
fn load() -> Data { store::read_json_or(&file(), Data::default()) }
fn save(d: &Data) -> Res<()> { store::write_json(&file(), d) }

fn view(d: &Data) -> Value {
    json!({
        "selected": d.selected,
        "accounts": d.accounts.iter().map(|a| json!({ "uuid": a.uuid, "name": a.name, "added": a.added, "lastUsed": a.last_used })).collect::<Vec<_>>()
    })
}

/// Öffentliche Sicht (ohne Tokens) für die Oberfläche.
pub fn list() -> Value {
    view(&load())
}

pub fn upsert(acc: &auth::McAccount) -> Res<Value> {
    let _g = LOCK.lock().unwrap();
    let mut d = load();
    let entry = Account {
        uuid: acc.uuid.clone(),
        name: acc.name.clone(),
        added: now_ms(),
        last_used: None,
        ms_refresh_token: seal(&acc.ms_refresh_token),
        mc_token: seal(&acc.mc_token),
        mc_token_expires: Some(acc.mc_token_expires),
        xuid: String::new(),
    };
    match d.accounts.iter_mut().find(|a| a.uuid == acc.uuid) {
        Some(a) => {
            let added = a.added;
            let last = a.last_used;
            *a = Account { added, last_used: last, ..entry };
        }
        None => d.accounts.push(entry),
    }
    d.selected = Some(acc.uuid.clone());
    save(&d)?;
    Ok(view(&d))
}

pub fn select(uuid: &str) -> Res<Value> {
    let _g = LOCK.lock().unwrap();
    let mut d = load();
    if !d.accounts.iter().any(|a| a.uuid == uuid) {
        crate::bail!("Account nicht gefunden");
    }
    d.selected = Some(uuid.into());
    save(&d)?;
    Ok(view(&d))
}

pub fn remove(uuid: &str) -> Res<Value> {
    let _g = LOCK.lock().unwrap();
    let mut d = load();
    d.accounts.retain(|a| a.uuid != uuid);
    if d.selected.as_deref() == Some(uuid) {
        d.selected = d.accounts.first().map(|a| a.uuid.clone());
    }
    save(&d)?;
    Ok(view(&d))
}

pub struct LaunchAuth {
    pub uuid: String,
    pub name: String,
    pub access_token: String,
    pub xuid: String,
}

/// Liefert gültige Startdaten für den gewählten Account (erneuert Tokens bei Bedarf).
pub async fn get_launch_auth(client_id: &str) -> Res<LaunchAuth> {
    let d = load();
    let Some(acc) = d.accounts.iter().find(|a| Some(&a.uuid) == d.selected.as_ref()).cloned() else {
        crate::bail!("Bitte zuerst einen Microsoft-Account hinzufügen.");
    };
    let mut token = open(&acc.mc_token);
    let mut fresh: Option<auth::McAccount> = None;
    if token.is_none() || acc.mc_token_expires.map(|e| now_ms() > e).unwrap_or(true) {
        let Some(rt) = open(&acc.ms_refresh_token) else {
            return Err(Error::coded("Anmeldung abgelaufen. Bitte den Account neu hinzufügen.", "reauth"));
        };
        if client_id.is_empty() {
            crate::bail!("In den Einstellungen fehlt die Azure-App-ID.");
        }
        let f = auth::refresh(client_id, &rt).await?;
        token = Some(f.mc_token.clone());
        fresh = Some(f);
    }
    // Speichern unter Sperre, mit frisch gelesenen Daten (andere Änderungen bleiben erhalten)
    let _g = LOCK.lock().unwrap();
    let mut d = load();
    let mut name = acc.name.clone();
    if let Some(a) = d.accounts.iter_mut().find(|a| a.uuid == acc.uuid) {
        if let Some(f) = &fresh {
            a.name = f.name.clone();
            a.ms_refresh_token = seal(&f.ms_refresh_token);
            a.mc_token = seal(&f.mc_token);
            a.mc_token_expires = Some(f.mc_token_expires);
        }
        a.last_used = Some(now_ms());
        name = a.name.clone();
    }
    save(&d)?;
    Ok(LaunchAuth { uuid: acc.uuid, name, access_token: token.unwrap_or_default(), xuid: acc.xuid })
}

#[cfg(test)]
pub(crate) fn test_upsert(uuid: &str, name: &str) -> Res<Value> {
    upsert(&auth::McAccount { uuid: uuid.into(), name: name.into(), mc_token: "mc".into(), mc_token_expires: now_ms() + 3_600_000, ms_refresh_token: "rt".into() })
}
