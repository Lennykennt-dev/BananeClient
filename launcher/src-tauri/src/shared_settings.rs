//! Spiel-Einstellungen für alle Profile gemeinsam: Was du in einem Profil im Spiel einstellst
//! (Grafik, Ton, Steuerung/Tasten, Banana-Client-Module, HUD-Positionen, Wegpunkte), gilt danach in jedem Profil.
//! Beim Beenden des Spiels werden die Einstellungen in einen gemeinsamen Ordner gesichert,
//! vor jedem Start ins gestartete Profil übernommen. Profil-eigene Dinge (Ressourcenpakete, Datenversion) bleiben im Profil.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.

use std::path::{Path, PathBuf};

use serde_json::{Map, Value};

use crate::error::Res;
use crate::paths;
use crate::profiles::{self, Profile};

/// Diese Zeilen aus options.txt gehören zum einzelnen Profil und werden nie geteilt.
const LOCAL_KEYS: [&str; 4] = ["version", "resourcePacks", "incompatibleResourcePacks", "lastServer"];
const CLIENT_CONFIG: &str = "config/bananeclient.json";

pub fn dir() -> PathBuf {
    paths::launcher(&["shared-settings"])
}

fn split(line: &str) -> Option<(&str, &str)> {
    let i = line.find(':')?;
    let key = &line[..i];
    (!key.is_empty() && !key.contains(' ')).then(|| (key, &line[i + 1..]))
}

/// options.txt als geordnete Liste (Schlüssel, Wert).
fn read_options(file: &Path) -> Vec<(String, String)> {
    std::fs::read_to_string(file)
        .unwrap_or_default()
        .lines()
        .filter_map(|l| split(l).map(|(k, v)| (k.to_string(), v.to_string())))
        .collect()
}

fn write_options(file: &Path, list: &[(String, String)]) -> Res<()> {
    if let Some(p) = file.parent() {
        std::fs::create_dir_all(p)?;
    }
    let mut out = String::new();
    for (k, v) in list {
        out.push_str(k);
        out.push(':');
        out.push_str(v);
        out.push('\n');
    }
    let tmp = file.with_extension("txt.tmp");
    std::fs::write(&tmp, out)?;
    std::fs::rename(&tmp, file)?;
    Ok(())
}

/// Werte aus `from` in `into` übernehmen (bestehende ersetzen, neue anhängen), lokale Schlüssel auslassen.
fn merge_options(into: &mut Vec<(String, String)>, from: &[(String, String)]) {
    for (k, v) in from {
        if LOCAL_KEYS.contains(&k.as_str()) {
            continue;
        }
        match into.iter_mut().find(|(ik, _)| ik == k) {
            Some(e) => e.1 = v.clone(),
            None => into.push((k.clone(), v.clone())),
        }
    }
}

fn read_obj(file: &Path) -> Option<Map<String, Value>> {
    let text = std::fs::read_to_string(file).ok()?;
    serde_json::from_str::<Value>(&text).ok()?.as_object().cloned()
}

/// Zwei Ebenen tief zusammenführen: `top` gewinnt je Modul bzw. je Wegpunkt-Welt.
/// So bleiben Module erhalten, die es nur in einer Minecraft-Version gibt.
fn merge_config(base: &mut Map<String, Value>, top: &Map<String, Value>) {
    for (k, v) in top {
        match (base.get_mut(k), v) {
            (Some(Value::Object(b)), Value::Object(t)) => {
                for (k2, v2) in t {
                    b.insert(k2.clone(), v2.clone());
                }
            }
            _ => {
                base.insert(k.clone(), v.clone());
            }
        }
    }
}

fn write_obj(file: &Path, obj: &Map<String, Value>) -> Res<()> {
    if let Some(p) = file.parent() {
        std::fs::create_dir_all(p)?;
    }
    let tmp = file.with_extension("json.tmp");
    std::fs::write(&tmp, serde_json::to_string_pretty(&Value::Object(obj.clone()))?)?;
    std::fs::rename(&tmp, file)?;
    Ok(())
}

/// Vor dem Start: gemeinsame Einstellungen ins Profil übernehmen.
pub fn pull(p: &Profile) -> Res<()> {
    pull_into(&dir(), &profiles::game_dir(p))
}

/// Nach dem Spiel: Einstellungen des Profils für alle anderen sichern.
pub fn push(p: &Profile) -> Res<()> {
    push_from(&profiles::game_dir(p), &dir())
}

pub fn pull_into(shared: &Path, game: &Path) -> Res<()> {
    let so = shared.join("options.txt");
    if so.exists() {
        let gf = game.join("options.txt");
        let mut list = read_options(&gf);
        let fresh = list.is_empty();
        let shared_list = read_options(&so);
        merge_options(&mut list, &shared_list);
        // Neues Profil: Datenversion mitnehmen, damit Minecraft die Werte richtig liest
        if fresh {
            if let Some(v) = shared_list.iter().find(|(k, _)| k == "version") {
                list.insert(0, v.clone());
            }
        }
        write_options(&gf, &list)?;
    }
    if let Some(sc) = read_obj(&shared.join("bananeclient.json")) {
        let gf = game.join(CLIENT_CONFIG);
        let mut cfg = read_obj(&gf).unwrap_or_default();
        merge_config(&mut cfg, &sc);
        write_obj(&gf, &cfg)?;
    }
    Ok(())
}

pub fn push_from(game: &Path, shared: &Path) -> Res<()> {
    let gf = game.join("options.txt");
    let list = read_options(&gf);
    if !list.is_empty() {
        let so = shared.join("options.txt");
        let mut shared_list = read_options(&so);
        merge_options(&mut shared_list, &list);
        if let Some(v) = list.iter().find(|(k, _)| k == "version") {
            // Neueste Datenversion merken (für neue Profile)
            let newer = shared_list
                .iter()
                .find(|(k, _)| k == "version")
                .map(|(_, sv)| sv.parse::<i64>().unwrap_or(0) < v.1.parse::<i64>().unwrap_or(0))
                .unwrap_or(true);
            if newer {
                shared_list.retain(|(k, _)| k != "version");
                shared_list.insert(0, v.clone());
            }
        }
        write_options(&so, &shared_list)?;
    }
    if let Some(cfg) = read_obj(&game.join(CLIENT_CONFIG)) {
        let sf = shared.join("bananeclient.json");
        let mut sc = read_obj(&sf).unwrap_or_default();
        merge_config(&mut sc, &cfg);
        write_obj(&sf, &sc)?;
    }
    Ok(())
}
