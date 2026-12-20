//! Minecraft- und Fabric-Versionen. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten.
use crate::error::Res;
use crate::{http, maven, paths, profiles::Profile, store};
use serde_json::{json, Map, Value};
use std::collections::HashSet;
use std::sync::Mutex;
use std::time::{Duration, Instant};

pub const MANIFEST_URL: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
pub const FABRIC_META: &str = "https://meta.fabricmc.net/v2";

static CACHE: Mutex<Option<(Instant, Value)>> = Mutex::new(None);

fn enc(s: &str) -> String {
    url::form_urlencoded::byte_serialize(s.as_bytes()).collect()
}

/// Versionsliste von Mojang (10 Minuten zwischengespeichert, offline aus dem Cache).
pub async fn get_manifest() -> Res<Value> {
    if let Some((t, v)) = CACHE.lock().unwrap().as_ref() {
        if t.elapsed() < Duration::from_secs(600) {
            return Ok(v.clone());
        }
    }
    let cache_file = paths::cache(&["version_manifest_v2.json"]);
    let m = match http::get_json::<Value>(MANIFEST_URL, &Default::default()).await {
        Ok(v) => {
            let _ = store::write_json(&cache_file, &v);
            *CACHE.lock().unwrap() = Some((Instant::now(), v.clone()));
            v
        }
        Err(e) => match store::read_json::<Value>(&cache_file) {
            Some(v) => v,
            None => crate::bail!("Versionsliste konnte nicht geladen werden ({})", e.message),
        },
    };
    Ok(m)
}

pub async fn list_versions(snapshots: bool) -> Res<Value> {
    let m = get_manifest().await?;
    let list: Vec<Value> = m["versions"]
        .as_array()
        .into_iter()
        .flatten()
        .filter(|v| v["type"] == "release" || (snapshots && v["type"] == "snapshot"))
        .map(|v| json!({ "id": v["id"], "type": v["type"], "releaseTime": v["releaseTime"] }))
        .collect();
    Ok(Value::Array(list))
}

pub async fn get_vanilla_json(id: &str) -> Res<Value> {
    let file = paths::versions(&[id, &format!("{id}.json")]);
    let m = get_manifest().await.ok();
    let entry = m.as_ref().and_then(|m| m["versions"].as_array()?.iter().find(|v| v["id"] == id).cloned());
    if let Some(e) = entry {
        let url = e["url"].as_str().unwrap_or_default();
        http::download(url, &file, http::Dl { sha1: e["sha1"].as_str(), ..Default::default() }).await?;
    } else if !file.exists() {
        crate::bail!("Minecraft-Version {id} nicht gefunden");
    }
    store::read_json(&file).ok_or_else(|| format!("Versionsdatei {id} ist beschädigt").into())
}

pub async fn get_fabric_loaders(mc: &str) -> Res<Value> {
    let list: Value = http::get_json(&format!("{FABRIC_META}/versions/loader/{}", enc(mc)), &Default::default()).await?;
    let out: Vec<Value> = list
        .as_array()
        .into_iter()
        .flatten()
        .map(|e| json!({ "version": e["loader"]["version"], "stable": e["loader"]["stable"] }))
        .collect();
    Ok(Value::Array(out))
}

pub async fn supports_fabric(mc: &str) -> bool {
    get_fabric_loaders(mc).await.map(|v| v.as_array().map(|a| !a.is_empty()).unwrap_or(false)).unwrap_or(false)
}

pub async fn latest_fabric_loader(mc: &str) -> Res<String> {
    let loaders = get_fabric_loaders(mc).await?;
    let arr = loaders.as_array().cloned().unwrap_or_default();
    let pick = arr.iter().find(|l| l["stable"] == true).or_else(|| arr.first());
    match pick.and_then(|l| l["version"].as_str()) {
        Some(v) => Ok(v.to_string()),
        None => crate::bail!("Fabric unterstützt Minecraft {mc} (noch) nicht"),
    }
}

pub async fn get_fabric_json(mc: &str, loader: &str) -> Res<Value> {
    let id = format!("fabric-loader-{loader}-{mc}");
    let file = paths::versions(&[&id, &format!("{id}.json")]);
    if !file.exists() {
        let url = format!("{FABRIC_META}/versions/loader/{}/{}/profile/json", enc(mc), enc(loader));
        let json: Value = http::get_json(&url, &Default::default()).await?;
        store::write_json(&file, &json)?;
    }
    store::read_json(&file).ok_or_else(|| "Fabric-Versionsdatei ist beschädigt".into())
}

fn arr(v: &Value, a: &str, b: &str) -> Vec<Value> {
    v.get(a).and_then(|x| x.get(b)).and_then(Value::as_array).cloned().unwrap_or_default()
}

/// Fügt ein Loader-Profil (inheritsFrom) mit der Vanilla-Version zusammen.
pub fn merge(child: &Value, parent: &Value) -> Value {
    let mut seen = HashSet::new();
    let mut libraries = Vec::new();
    let empty = vec![];
    let cl = child["libraries"].as_array().unwrap_or(&empty);
    let pl = parent["libraries"].as_array().unwrap_or(&empty);
    for lib in cl.iter().chain(pl.iter()) {
        let key = maven::library_key(lib["name"].as_str().unwrap_or(""));
        if seen.insert(key) {
            libraries.push(lib.clone());
        }
    }
    let mut merged: Map<String, Value> = parent.as_object().cloned().unwrap_or_default();
    for (k, v) in child.as_object().cloned().unwrap_or_default() {
        merged.insert(k, v);
    }
    merged.insert("libraries".into(), Value::Array(libraries));
    merged.insert("id".into(), child["id"].clone());
    merged.insert("jar".into(), parent["id"].clone());
    merged.remove("inheritsFrom");
    for k in ["downloads", "assetIndex", "assets", "type"] {
        match parent.get(k) {
            Some(v) => merged.insert(k.into(), v.clone()),
            None => merged.remove(k),
        };
    }
    let jv = if child.get("javaVersion").map(|v| !v.is_null()).unwrap_or(false) { child["javaVersion"].clone() } else { parent["javaVersion"].clone() };
    merged.insert("javaVersion".into(), jv);
    if parent.get("arguments").is_some() || child.get("arguments").is_some() {
        let mut game = arr(parent, "arguments", "game");
        game.extend(arr(child, "arguments", "game"));
        let mut jvm = arr(parent, "arguments", "jvm");
        jvm.extend(arr(child, "arguments", "jvm"));
        merged.insert("arguments".into(), json!({ "game": game, "jvm": jvm }));
    }
    match child.get("minecraftArguments") {
        Some(v) => merged.insert("minecraftArguments".into(), v.clone()),
        None => None,
    };
    Value::Object(merged)
}

/// Liefert die fertige, startbare Versionsbeschreibung für ein Profil.
pub async fn resolve(profile: &Profile) -> Res<Value> {
    let mut vanilla = get_vanilla_json(&profile.mc_version).await?;
    if profile.loader != "fabric" {
        let id = vanilla["id"].clone();
        vanilla["jar"] = id;
        return Ok(vanilla);
    }
    let loader = match &profile.loader_version {
        Some(l) if !l.is_empty() => l.clone(),
        _ => latest_fabric_loader(&profile.mc_version).await?,
    };
    let fabric = get_fabric_json(&profile.mc_version, &loader).await?;
    Ok(merge(&fabric, &vanilla))
}
