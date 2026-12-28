//! Inhalte eines Profils: Mods, Ressourcenpakete, Shader, Datapacks, Modpacks,
//! Modrinth und CurseForge, Client-Mod und VulkanMod.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use crate::error::{Error, Res};
use crate::install::Progress;
use crate::profiles::{self, Profile};
use crate::{bail, http, paths, store};
use serde_json::{json, Map, Value};
use std::collections::{HashSet, VecDeque};
use std::io::Read;
use std::path::{Path, PathBuf};

pub const MODRINTH: &str = "https://api.modrinth.com/v2";
pub const CURSEFORGE: &str = "https://api.curseforge.com/v1";
const CF_GAME: u32 = 432;
const CF_FABRIC: u32 = 4;
const MRPACK_HOSTS: [&str; 4] = ["cdn.modrinth.com", "github.com", "raw.githubusercontent.com", "gitlab.com"];
pub const FABRIC_API: &str = "P7dR8mSH";
pub const VULKANMOD: &str = "JYQhtZtO";
const RECOMMENDED: [&str; 8] = ["fabric-api", "sodium", "lithium", "ferrite-core", "modernfix", "immediatelyfast", "entityculling", "modmenu"];
/// Schnellstart-Mods: ModernFix (lädt Modelle und Ressourcen erst bei Bedarf, deutlich schnellerer Start)
/// und FerriteCore (weniger Arbeitsspeicher). Beide laufen mit fast allen anderen Mods zusammen.
/// (Modrinth-Slug, Modrinth-ID, Anfang des Dateinamens)
const FAST_START_MODS: [(&str, &str, &str); 2] = [("modernfix", "nmDcB62a", "modernfix"), ("ferrite-core", "uXXizFIs", "ferritecore")];
/// Mods, die mit VulkanMod nicht laufen (eigener OpenGL-Renderer).
const VULKAN_CONFLICTS: [&str; 3] = ["sodium", "iris", "immediatelyfast"];
const VULKAN_CONFLICT_IDS: [&str; 3] = ["AANobbMI", "YL57xq9U", "5ZwdcRci"];
/// Minecraft-Versionen, für die es die Client-Mod gibt.
pub const CLIENT_MOD_VERSIONS: [&str; 3] = ["1.20.1", "1.21.11", "26.4"];
pub const CLIENT_JAR_NAME: &str = "bananeclient.jar";

pub fn folder_name(kind: &str) -> Option<&'static str> {
    match kind {
        "mod" => Some("mods"),
        "resourcepack" => Some("resourcepacks"),
        "shader" => Some("shaderpacks"),
        "datapack" => Some("datapacks"),
        _ => None,
    }
}

fn cf_class(kind: &str) -> u32 {
    match kind {
        "mod" => 6,
        "resourcepack" => 12,
        "modpack" => 4471,
        "shader" => 6552,
        "datapack" => 6945,
        _ => 6,
    }
}

// ---------- Metadaten pro Profil ----------
fn meta_file(p: &Profile) -> PathBuf {
    profiles::game_dir(p).join(".bananeclient-content.json")
}
fn load_meta(p: &Profile) -> Map<String, Value> {
    let v: Value = store::read_json_or(&meta_file(p), json!({ "files": {} }));
    v.get("files").and_then(Value::as_object).cloned().unwrap_or_default()
}
fn load_meta_full(p: &Profile) -> Value {
    let mut v: Value = store::read_json_or(&meta_file(p), json!({ "files": {} }));
    if !v["files"].is_object() {
        v["files"] = json!({});
    }
    v
}
fn save_meta_full(p: &Profile, v: &Value) -> Res<()> {
    store::write_json(&meta_file(p), v)
}
fn set_meta(p: &Profile, kind: &str, file: &str, mut info: Value) -> Res<()> {
    let mut m = load_meta_full(p);
    info["installed"] = json!(profiles::now_ms());
    m["files"][format!("{kind}/{file}")] = info;
    save_meta_full(p, &m)
}

fn folder(p: &Profile, kind: &str) -> Res<PathBuf> {
    let Some(dir) = folder_name(kind) else { bail!("Unbekannter Inhaltstyp: {kind}") };
    let full = profiles::game_dir(p).join(dir);
    std::fs::create_dir_all(&full)?;
    Ok(full)
}

pub fn clean_file_name(name: &str) -> Res<String> {
    let base = name.rsplit(['/', '\\']).next().unwrap_or("");
    let cleaned: String = base.chars().map(|c| if "<>:\"/\\|?*".contains(c) || (c as u32) < 0x20 { '_' } else { c }).collect();
    if cleaned.is_empty() || cleaned == "." || cleaned == ".." {
        bail!("Ungültiger Dateiname");
    }
    Ok(cleaned)
}

fn s(v: &Value, k: &str) -> String {
    match v.get(k) {
        Some(Value::String(x)) => x.clone(),
        Some(Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

// ---------- Inhalte eines Profils ----------
pub fn list_content(profile_id: &str, kind: &str) -> Res<Value> {
    let p = profiles::get(profile_id)?;
    let dir = folder(&p, kind)?;
    let meta = load_meta(&p);
    let mut out = Vec::new();
    for e in std::fs::read_dir(&dir)? {
        let e = e?;
        let name = e.file_name().to_string_lossy().into_owned();
        if name.starts_with('.') || name.ends_with(".part") {
            continue;
        }
        let is_dir = e.file_type().map(|t| t.is_dir()).unwrap_or(false);
        let enabled = !name.ends_with(".disabled");
        let vulkan_off = name.ends_with(".vulkan.disabled");
        let base = name.strip_suffix(".vulkan.disabled").or(name.strip_suffix(".disabled")).unwrap_or(&name).to_string();
        if kind == "mod" && !base.ends_with(".jar") {
            continue;
        }
        if kind != "mod" && !is_dir && !base.ends_with(".zip") {
            continue;
        }
        let m = meta.get(&format!("{kind}/{base}")).cloned().unwrap_or(json!({}));
        let size = if is_dir { 0 } else { e.metadata().map(|m| m.len()).unwrap_or(0) };
        let title = m["title"].as_str().map(String::from).unwrap_or_else(|| base.trim_end_matches(".jar").trim_end_matches(".zip").to_string());
        out.push(json!({
            "file": name, "base": base, "enabled": enabled, "folder": is_dir, "size": size, "title": title,
            "icon": m["icon"], "source": m["source"], "projectId": m["projectId"], "versionName": m["versionName"],
            "locked": vulkan_off,
        }));
    }
    out.sort_by_key(|v| v["title"].as_str().unwrap_or("").to_lowercase());
    Ok(Value::Array(out))
}

pub fn toggle_content(profile_id: &str, kind: &str, file: &str) -> Res<()> {
    let p = profiles::get(profile_id)?;
    let dir = folder(&p, kind)?;
    if file.ends_with(".vulkan.disabled") {
        bail!("Diese Mod läuft nicht zusammen mit VulkanMod. Schalte Vulkan im Profil aus, um sie zu nutzen.");
    }
    let src = paths::safe_join(&dir, &clean_file_name(file)?)?;
    let dest = match file.strip_suffix(".disabled") {
        Some(b) => dir.join(clean_file_name(b)?),
        None => dir.join(format!("{}.disabled", clean_file_name(file)?)),
    };
    std::fs::rename(src, dest)?;
    Ok(())
}

pub fn remove_content(profile_id: &str, kind: &str, file: &str) -> Res<()> {
    let p = profiles::get(profile_id)?;
    let dir = folder(&p, kind)?;
    let target = paths::safe_join(&dir, &clean_file_name(file)?)?;
    if target.is_dir() {
        std::fs::remove_dir_all(&target)?;
    } else if target.exists() {
        std::fs::remove_file(&target)?;
    }
    let mut m = load_meta_full(&p);
    if let Some(files) = m["files"].as_object_mut() {
        files.remove(&format!("{kind}/{}", file.strip_suffix(".vulkan.disabled").or(file.strip_suffix(".disabled")).unwrap_or(file)));
    }
    save_meta_full(&p, &m)
}

pub fn installed_projects(p: &Profile) -> HashSet<String> {
    load_meta(p)
        .values()
        .filter_map(|v| v["projectId"].as_str().map(|id| format!("{}:{id}", v["source"].as_str().unwrap_or(""))))
        .collect()
}

// ---------- Welten und Datapacks ----------
pub fn list_worlds(profile_id: &str) -> Res<Value> {
    let dir = profiles::game_dir(&profiles::get(profile_id)?).join("saves");
    let mut out = Vec::new();
    if let Ok(rd) = std::fs::read_dir(&dir) {
        for e in rd.flatten() {
            if e.path().join("level.dat").exists() {
                out.push(Value::String(e.file_name().to_string_lossy().into_owned()));
            }
        }
    }
    Ok(Value::Array(out))
}

fn copy_any(src: &Path, dst: &Path) -> Res<()> {
    if src.is_dir() {
        std::fs::create_dir_all(dst)?;
        for e in std::fs::read_dir(src)? {
            let e = e?;
            copy_any(&e.path(), &dst.join(e.file_name()))?;
        }
    } else {
        if let Some(d) = dst.parent() {
            std::fs::create_dir_all(d)?;
        }
        std::fs::copy(src, dst)?;
    }
    Ok(())
}

pub fn copy_datapack_to_world(profile_id: &str, file: &str, world: &str) -> Res<()> {
    let p = profiles::get(profile_id)?;
    let src = paths::safe_join(&folder(&p, "datapack")?, &clean_file_name(file)?)?;
    let world_dir = paths::safe_join(&profiles::game_dir(&p).join("saves"), &clean_file_name(world)?)?;
    if !world_dir.join("level.dat").exists() {
        bail!("Welt nicht gefunden");
    }
    let name = src.file_name().ok_or("Ungültiger Dateiname")?;
    copy_any(&src, &world_dir.join("datapacks").join(name))
}

// ---------- Modrinth ----------
fn enc(s: &str) -> String {
    url::form_urlencoded::byte_serialize(s.as_bytes()).collect()
}

fn query(pairs: &[(&str, String)]) -> String {
    let mut q = url::form_urlencoded::Serializer::new(String::new());
    for (k, v) in pairs {
        q.append_pair(k, v);
    }
    q.finish()
}

fn modrinth_loaders(kind: &str, p: &Profile) -> Option<Vec<&'static str>> {
    match kind {
        "mod" | "modpack" => (p.loader == "fabric").then(|| vec!["fabric"]),
        "resourcepack" => Some(vec!["minecraft"]),
        "shader" => Some(vec!["iris", "optifine"]),
        "datapack" => Some(vec!["datapack"]),
        _ => None,
    }
}

pub async fn modrinth_search(params: &Value) -> Res<Value> {
    let kind = s(params, "type");
    let q = s(params, "query");
    let mc = s(params, "mcVersion");
    let mut facets = vec![vec![format!("project_type:{kind}")]];
    if !mc.is_empty() {
        facets.push(vec![format!("versions:{mc}")]);
    }
    if (kind == "mod" || kind == "modpack") && s(params, "loader") == "fabric" {
        facets.push(vec!["categories:fabric".into()]);
    }
    let offset = params["offset"].as_u64().unwrap_or(0);
    let url = format!(
        "{MODRINTH}/search?{}",
        query(&[
            ("query", q.clone()),
            ("facets", serde_json::to_string(&facets)?),
            ("index", if q.is_empty() { "downloads".into() } else { "relevance".into() }),
            ("limit", "20".into()),
            ("offset", offset.to_string()),
        ])
    );
    let res: Value = http::get_json(&url, &http::Opts::default()).await?;
    let hits: Vec<Value> = res["hits"]
        .as_array()
        .into_iter()
        .flatten()
        .map(|h| {
            json!({
                "id": h["project_id"], "slug": h["slug"], "title": h["title"], "description": h["description"],
                "author": h["author"], "downloads": h["downloads"], "icon": h["icon_url"],
                "url": format!("https://modrinth.com/{}/{}", h["project_type"].as_str().unwrap_or("mod"), h["slug"].as_str().unwrap_or("")),
                "source": "modrinth",
            })
        })
        .collect();
    Ok(json!({ "total": res["total_hits"], "hits": hits }))
}

async fn modrinth_best_version(project: &str, kind: &str, p: &Profile) -> Res<Option<Value>> {
    let mut pairs = vec![("game_versions", serde_json::to_string(&[&p.mc_version])?)];
    if let Some(l) = modrinth_loaders(kind, p) {
        pairs.push(("loaders", serde_json::to_string(&l)?));
    }
    let url = format!("{MODRINTH}/project/{}/version?{}", enc(project), query(&pairs));
    let list: Vec<Value> = http::get_json(&url, &http::Opts::default()).await?;
    Ok(list.iter().find(|v| v["version_type"] == "release").or(list.first()).cloned())
}

fn primary_file(version: &Value) -> Res<Value> {
    let files = version["files"].as_array().ok_or("Keine Datei in dieser Version")?;
    files.iter().find(|f| f["primary"] == true).or(files.first()).cloned().ok_or_else(|| "Keine Datei in dieser Version".into())
}

/// Installiert ein Modrinth-Projekt samt benötigter Abhängigkeiten (ohne Rekursion, mit Warteschlange).
pub async fn modrinth_install(project_id: &str, kind: &str, profile_id: &str, progress: &Progress) -> Res<Vec<String>> {
    let first = profiles::get(profile_id)?;
    if kind == "mod" && first.loader != "fabric" {
        bail!("Mods brauchen ein Fabric-Profil. Erstelle ein Profil mit \"Fabric\".");
    }
    let mut installed = Vec::new();
    let mut visited = HashSet::new();
    let mut queue = VecDeque::from([(project_id.to_string(), true)]);
    while let Some((id, is_root)) = queue.pop_front() {
        if !visited.insert(id.clone()) {
            continue;
        }
        match modrinth_install_one(&id, if is_root { kind } else { "mod" }, profile_id, progress).await {
            Ok((title, deps)) => {
                installed.push(title);
                let have = installed_projects(&profiles::get(profile_id)?);
                for d in deps {
                    if !have.contains(&format!("modrinth:{d}")) {
                        queue.push_back((d, false));
                    }
                }
            }
            Err(e) if is_root => return Err(e),
            Err(e) => installed.push(format!("(Abhängigkeit {id} fehlgeschlagen: {})", e.message)),
        }
    }
    Ok(installed)
}

async fn modrinth_install_one(project_id: &str, kind: &str, profile_id: &str, progress: &Progress) -> Res<(String, Vec<String>)> {
    let p = profiles::get(profile_id)?;
    let Some(version) = modrinth_best_version(project_id, kind, &p).await? else {
        bail!("Keine passende Version für Minecraft {}{} gefunden", p.mc_version, if kind == "mod" { " (Fabric)" } else { "" });
    };
    let file = primary_file(&version)?;
    let project: Value = http::get_json(&format!("{MODRINTH}/project/{}", enc(project_id)), &http::Opts::default()).await.unwrap_or(json!({}));
    let file_name = clean_file_name(file["filename"].as_str().unwrap_or(""))?;
    let title = project["title"].as_str().unwrap_or(&file_name).to_string();
    progress(&format!("Lade {title}"), 0, 1);
    let dir = folder(&p, kind)?;
    let real_id = version["project_id"].as_str().unwrap_or(project_id).to_string();

    // alte Versionen desselben Projekts entfernen
    let mut m = load_meta_full(&p);
    if let Some(files) = m["files"].as_object_mut() {
        let old: Vec<String> = files
            .iter()
            .filter(|(k, v)| v["source"] == "modrinth" && v["projectId"] == real_id.as_str() && k.starts_with(&format!("{kind}/")))
            .map(|(k, _)| k.clone())
            .collect();
        for key in old {
            let name = &key[kind.len() + 1..];
            if name != file_name {
                let _ = std::fs::remove_file(dir.join(name));
                let _ = std::fs::remove_file(dir.join(format!("{name}.disabled")));
                files.remove(&key);
            }
        }
    }
    save_meta_full(&p, &m)?;

    http::download(
        file["url"].as_str().unwrap_or(""),
        &dir.join(&file_name),
        http::Dl { sha1: file["hashes"]["sha1"].as_str(), size: file["size"].as_u64(), ..Default::default() },
    )
    .await?;
    set_meta(&p, kind, &file_name, json!({
        "source": "modrinth", "projectId": real_id, "versionId": version["id"], "versionName": version["version_number"],
        "title": title, "icon": project["icon_url"],
    }))?;
    let deps = if kind == "mod" {
        version["dependencies"]
            .as_array()
            .into_iter()
            .flatten()
            .filter(|d| d["dependency_type"] == "required")
            .filter_map(|d| d["project_id"].as_str().map(String::from))
            .collect()
    } else {
        vec![]
    };
    Ok((title, deps))
}

// ---------- CurseForge ----------
fn cf_opts(api_key: &str) -> Res<http::Opts> {
    if api_key.is_empty() {
        bail!("Für CurseForge wird ein API-Schlüssel benötigt (Einstellungen → CurseForge).");
    }
    Ok(http::Opts::default().header("x-api-key", api_key).header("Accept", "application/json"))
}

pub async fn curseforge_search(params: &Value, api_key: &str) -> Res<Value> {
    let kind = s(params, "type");
    let mut pairs = vec![
        ("gameId", CF_GAME.to_string()),
        ("classId", cf_class(&kind).to_string()),
        ("searchFilter", s(params, "query")),
        ("sortField", "2".into()),
        ("sortOrder", "desc".into()),
        ("pageSize", "20".into()),
        ("index", params["offset"].as_u64().unwrap_or(0).to_string()),
    ];
    let mc = s(params, "mcVersion");
    if !mc.is_empty() {
        pairs.push(("gameVersion", mc));
    }
    if (kind == "mod" || kind == "modpack") && s(params, "loader") == "fabric" {
        pairs.push(("modLoaderType", CF_FABRIC.to_string()));
    }
    let res: Value = http::get_json(&format!("{CURSEFORGE}/mods/search?{}", query(&pairs)), &cf_opts(api_key)?).await?;
    let hits: Vec<Value> = res["data"]
        .as_array()
        .into_iter()
        .flatten()
        .map(|m| {
            json!({
                "id": m["id"].to_string(), "slug": m["slug"], "title": m["name"], "description": m["summary"],
                "author": m["authors"][0]["name"].as_str().unwrap_or(""), "downloads": m["downloadCount"],
                "icon": m["logo"]["thumbnailUrl"], "url": m["links"]["websiteUrl"], "source": "curseforge",
            })
        })
        .collect();
    let total = res["pagination"]["totalCount"].as_u64().unwrap_or(0).min(10_000);
    Ok(json!({ "total": total, "hits": hits }))
}

fn newest_first(mut files: Vec<Value>) -> Vec<Value> {
    files.sort_by(|a, b| b["fileDate"].as_str().unwrap_or("").cmp(a["fileDate"].as_str().unwrap_or("")));
    files
}

async fn curseforge_best_file(mod_id: &str, kind: &str, p: &Profile, api_key: &str) -> Res<Option<Value>> {
    let mut pairs = vec![("gameVersion", p.mc_version.clone()), ("pageSize", "50".into())];
    if kind == "mod" || kind == "modpack" {
        pairs.push(("modLoaderType", CF_FABRIC.to_string()));
    }
    let res: Value = http::get_json(&format!("{CURSEFORGE}/mods/{}/files?{}", enc(mod_id), query(&pairs)), &cf_opts(api_key)?).await?;
    let files = newest_first(res["data"].as_array().cloned().unwrap_or_default());
    Ok(files.iter().find(|f| f["releaseType"] == 1).or(files.first()).cloned())
}

fn cf_sha1(file: &Value) -> Option<String> {
    file["hashes"].as_array()?.iter().find(|h| h["algo"] == 1).and_then(|h| h["value"].as_str().map(String::from))
}

pub async fn curseforge_install(mod_id: &str, kind: &str, profile_id: &str, api_key: &str, progress: &Progress) -> Res<Vec<String>> {
    if kind == "mod" && profiles::get(profile_id)?.loader != "fabric" {
        bail!("Mods brauchen ein Fabric-Profil.");
    }
    let mut installed = Vec::new();
    let mut visited = HashSet::new();
    let mut queue = VecDeque::from([(mod_id.to_string(), true)]);
    while let Some((id, is_root)) = queue.pop_front() {
        if !visited.insert(id.clone()) {
            continue;
        }
        match curseforge_install_one(&id, if is_root { kind } else { "mod" }, profile_id, api_key, progress).await {
            Ok((title, deps)) => {
                installed.push(title);
                let have = installed_projects(&profiles::get(profile_id)?);
                for d in deps {
                    if !have.contains(&format!("curseforge:{d}")) {
                        queue.push_back((d, false));
                    }
                }
            }
            Err(e) if is_root => return Err(e),
            Err(e) => installed.push(format!("(Abhängigkeit {id} fehlgeschlagen: {})", e.message)),
        }
    }
    Ok(installed)
}

async fn curseforge_install_one(mod_id: &str, kind: &str, profile_id: &str, api_key: &str, progress: &Progress) -> Res<(String, Vec<String>)> {
    let p = profiles::get(profile_id)?;
    let opts = cf_opts(api_key)?;
    let m: Value = http::get_json::<Value>(&format!("{CURSEFORGE}/mods/{}", enc(mod_id)), &opts).await?["data"].clone();
    let Some(file) = curseforge_best_file(mod_id, kind, &p, api_key).await? else {
        bail!("Keine passende Datei für Minecraft {} gefunden", p.mc_version);
    };
    let name = m["name"].as_str().unwrap_or(mod_id).to_string();
    let Some(url) = file["downloadUrl"].as_str() else {
        bail!("\"{name}\" erlaubt keine Downloads über andere Launcher. Bitte auf der CurseForge-Seite herunterladen.");
    };
    let file_name = clean_file_name(file["fileName"].as_str().unwrap_or(""))?;
    progress(&format!("Lade {name}"), 0, 1);
    let dir = folder(&p, kind)?;
    let sha = cf_sha1(&file);
    http::download(url, &dir.join(&file_name), http::Dl { sha1: sha.as_deref(), size: file["fileLength"].as_u64(), ..Default::default() }).await?;
    set_meta(&p, kind, &file_name, json!({
        "source": "curseforge", "projectId": mod_id, "versionId": file["id"].to_string(), "versionName": file["displayName"],
        "title": name, "icon": m["logo"]["thumbnailUrl"],
    }))?;
    let deps = if kind == "mod" {
        file["dependencies"]
            .as_array()
            .into_iter()
            .flatten()
            .filter(|d| d["relationType"] == 3)
            .map(|d| d["modId"].to_string())
            .collect()
    } else {
        vec![]
    };
    Ok((name, deps))
}

// ---------- Modpacks ----------
fn read_zip_json(zip: &mut zip::ZipArchive<std::fs::File>, name: &str) -> Option<Value> {
    let mut f = zip.by_name(name).ok()?;
    let mut s = String::new();
    f.read_to_string(&mut s).ok()?;
    serde_json::from_str(s.trim_start_matches('\u{feff}')).ok()
}

fn extract_overrides(zip_file: &Path, prefix: &str, game_dir: &Path) -> Res<()> {
    let mut zip = zip::ZipArchive::new(std::fs::File::open(zip_file)?)?;
    for i in 0..zip.len() {
        let mut e = zip.by_index(i)?;
        let name = e.name().to_string();
        if e.is_dir() || !name.starts_with(prefix) {
            continue;
        }
        let rel = &name[prefix.len()..];
        if rel.is_empty() {
            continue;
        }
        let dest = paths::safe_join(game_dir, rel)?;
        if let Some(d) = dest.parent() {
            std::fs::create_dir_all(d)?;
        }
        let mut out = std::fs::File::create(&dest)?;
        std::io::copy(&mut e, &mut out)?;
    }
    Ok(())
}

fn host_allowed(u: &str) -> bool {
    url::Url::parse(u).ok().and_then(|x| x.host_str().map(|h| MRPACK_HOSTS.contains(&h))).unwrap_or(false) && u.starts_with("https://")
}

/// Importiert ein Modrinth-Modpack (.mrpack) als neues Profil.
pub async fn import_mrpack(file: &Path, progress: &Progress, name: Option<String>) -> Res<Profile> {
    let mut zip = zip::ZipArchive::new(std::fs::File::open(file)?)?;
    let Some(index) = read_zip_json(&mut zip, "modrinth.index.json") else {
        bail!("Keine gültige .mrpack-Datei (modrinth.index.json fehlt)");
    };
    drop(zip);
    let deps = index["dependencies"].as_object().cloned().unwrap_or_default();
    let Some(mc) = deps.get("minecraft").and_then(Value::as_str) else { bail!("Das Modpack gibt keine Minecraft-Version an") };
    let unsupported: Vec<&str> = deps.keys().map(String::as_str).filter(|k| *k != "minecraft" && *k != "fabric-loader").collect();
    if !unsupported.is_empty() {
        bail!("Dieses Modpack braucht {}. Unterstützt werden nur Fabric- und Vanilla-Modpacks.", unsupported.join(", "));
    }
    let fabric = deps.get("fabric-loader").and_then(Value::as_str);
    let profile = profiles::create(&json!({
        "name": name.unwrap_or_else(|| index["name"].as_str().unwrap_or("Modpack").to_string()),
        "mcVersion": mc,
        "loader": if fabric.is_some() { "fabric" } else { "vanilla" },
        "loaderVersion": fabric,
        "source": { "type": "mrpack", "name": index["name"], "version": index["versionId"] },
    }))?;
    let game_dir = profiles::game_dir(&profile);
    let result = async {
        let files: Vec<Value> = index["files"].as_array().cloned().unwrap_or_default().into_iter().filter(|f| f["env"]["client"] != "unsupported").collect();
        let gd = game_dir.clone();
        let p2 = progress.clone();
        http::pool(
            files,
            8,
            |f| {
                let gd = gd.clone();
                async move {
                    let path = f["path"].as_str().unwrap_or("");
                    let Some(url) = f["downloads"].as_array().into_iter().flatten().filter_map(Value::as_str).find(|u| host_allowed(u)) else {
                        bail!("Download-Adresse für {path} ist nicht erlaubt");
                    };
                    let dest = paths::safe_join(&gd, path)?;
                    http::download(url, &dest, http::Dl { sha1: f["hashes"]["sha1"].as_str(), size: f["fileSize"].as_u64(), ..Default::default() }).await?;
                    Ok(())
                }
            },
            move |d, t| p2("Modpack-Dateien", d, t),
        )
        .await?;
        extract_overrides(file, "overrides/", &game_dir)?;
        extract_overrides(file, "client-overrides/", &game_dir)?;
        Ok::<_, Error>(())
    }
    .await;
    if let Err(e) = result {
        let _ = profiles::remove(&profile.id, true);
        return Err(e);
    }
    Ok(profile)
}

/// Passt eine Modpack-Version zu Banana Client (Fabric und eine Minecraft-Version, für die es die Mod gibt)?
pub fn modpack_fits_banana(game_versions: &[&str], fabric: bool) -> bool {
    fabric && game_versions.iter().any(|v| CLIENT_MOD_VERSIONS.contains(v))
}

/// Wählt die Modpack-Version: zuerst die neueste, in die Banana Client passt (Release vor Beta), sonst wie bisher die neueste.
pub fn pick_modrinth_pack_version(list: &[Value]) -> Option<&Value> {
    let usable: Vec<&Value> = list
        .iter()
        .filter(|v| v["loaders"].as_array().map(|l| l.iter().any(|x| x == "fabric" || x == "minecraft")).unwrap_or(false))
        .collect();
    let fits = |v: &&Value| {
        let gv: Vec<&str> = v["game_versions"].as_array().into_iter().flatten().filter_map(Value::as_str).collect();
        let fabric = v["loaders"].as_array().map(|l| l.iter().any(|x| x == "fabric")).unwrap_or(false);
        modpack_fits_banana(&gv, fabric)
    };
    usable
        .iter()
        .find(|v| fits(v) && v["version_type"] == "release")
        .or_else(|| usable.iter().find(|v| fits(v)))
        .or_else(|| usable.iter().find(|v| v["version_type"] == "release"))
        .or(usable.first())
        .copied()
}

/// Dasselbe für CurseForge-Dateien (gameVersions enthält Minecraft-Versionen und Loader-Namen).
pub fn pick_curseforge_pack_file(files: &[Value]) -> Option<&Value> {
    let fits = |f: &&Value| {
        let gv: Vec<&str> = f["gameVersions"].as_array().into_iter().flatten().filter_map(Value::as_str).collect();
        modpack_fits_banana(&gv, gv.iter().any(|x| x.eq_ignore_ascii_case("fabric")))
    };
    files
        .iter()
        .find(|f| fits(f) && f["releaseType"] == 1)
        .or_else(|| files.iter().find(|f| fits(f)))
        .or_else(|| files.iter().find(|f| f["releaseType"] == 1))
        .or(files.first())
}

pub async fn install_modrinth_modpack(project_id: &str, progress: &Progress) -> Res<Profile> {
    let list: Vec<Value> = http::get_json(&format!("{MODRINTH}/project/{}/version", enc(project_id)), &http::Opts::default()).await?;
    let Some(version) = pick_modrinth_pack_version(&list) else {
        bail!("Dieses Modpack hat keine Fabric- oder Vanilla-Version");
    };
    let file = primary_file(version)?;
    let tmp = paths::cache(&[&format!("modpack-{}.mrpack", s(version, "id"))]);
    progress("Modpack wird geladen", 0, 1);
    http::download(file["url"].as_str().unwrap_or(""), &tmp, http::Dl { sha1: file["hashes"]["sha1"].as_str(), ..Default::default() }).await?;
    let project: Value = http::get_json(&format!("{MODRINTH}/project/{}", enc(project_id)), &http::Opts::default()).await.unwrap_or(json!({}));
    let res = import_mrpack(&tmp, progress, project["title"].as_str().map(String::from)).await;
    let _ = std::fs::remove_file(&tmp);
    res
}

/// Importiert ein CurseForge-Modpack (ZIP mit manifest.json). Rückgabe: Profil und übersprungene Dateien.
pub async fn import_curseforge_zip(file: &Path, api_key: &str, progress: &Progress, name: Option<String>) -> Res<(Profile, Vec<String>)> {
    let mut zip = zip::ZipArchive::new(std::fs::File::open(file)?)?;
    let Some(manifest) = read_zip_json(&mut zip, "manifest.json") else {
        bail!("Keine gültige CurseForge-Modpack-Datei (manifest.json fehlt)");
    };
    drop(zip);
    let loaders = manifest["minecraft"]["modLoaders"].as_array().cloned().unwrap_or_default();
    let primary = loaders.iter().find(|l| l["primary"] == true).or(loaders.first());
    let (mut loader, mut loader_version) = ("vanilla", None::<String>);
    if let Some(pl) = primary {
        let id = pl["id"].as_str().unwrap_or("");
        let Some(v) = id.strip_prefix("fabric-") else {
            bail!("Dieses Modpack braucht {}. Unterstützt werden nur Fabric- und Vanilla-Modpacks.", id.split('-').next().unwrap_or(id));
        };
        loader = "fabric";
        loader_version = Some(v.to_string());
    }
    let opts = cf_opts(api_key)?;
    let profile = profiles::create(&json!({
        "name": name.unwrap_or_else(|| manifest["name"].as_str().unwrap_or("Modpack").to_string()),
        "mcVersion": manifest["minecraft"]["version"], "loader": loader, "loaderVersion": loader_version,
        "source": { "type": "curseforge", "name": manifest["name"], "version": manifest["version"] },
    }))?;
    let game_dir = profiles::game_dir(&profile);
    let skipped = std::sync::Arc::new(std::sync::Mutex::new(Vec::<String>::new()));
    let result = async {
        let ids: Vec<Value> = manifest["files"].as_array().into_iter().flatten().filter(|f| f["required"] != false).map(|f| f["fileID"].clone()).collect();
        let mut infos: Vec<Value> = Vec::new();
        for chunk in ids.chunks(50) {
            let r: Value = http::post_json(&format!("{CURSEFORGE}/mods/files"), &json!({ "fileIds": chunk }), &opts).await?;
            infos.extend(r["data"].as_array().cloned().unwrap_or_default());
        }
        let mut mod_ids: Vec<Value> = infos.iter().map(|f| f["modId"].clone()).collect();
        mod_ids.dedup();
        let mut class_of = Map::new();
        for chunk in mod_ids.chunks(50) {
            let r: Value = http::post_json(&format!("{CURSEFORGE}/mods"), &json!({ "modIds": chunk }), &opts).await?;
            for m in r["data"].as_array().into_iter().flatten() {
                class_of.insert(m["id"].to_string(), m["classId"].clone());
            }
        }
        let gd = game_dir.clone();
        let sk = skipped.clone();
        let p2 = progress.clone();
        http::pool(
            infos,
            8,
            |f| {
                let gd = gd.clone();
                let sk = sk.clone();
                let class = class_of.get(&f["modId"].to_string()).and_then(Value::as_u64).unwrap_or(6);
                async move {
                    let Some(url) = f["downloadUrl"].as_str() else {
                        sk.lock().unwrap().push(f["displayName"].as_str().or(f["fileName"].as_str()).unwrap_or("?").to_string());
                        return Ok(());
                    };
                    let dir = match class {
                        12 => "resourcepacks",
                        6552 => "shaderpacks",
                        _ => "mods",
                    };
                    let dest = paths::safe_join(&gd.join(dir), &clean_file_name(f["fileName"].as_str().unwrap_or(""))?)?;
                    let sha = cf_sha1(&f);
                    http::download(url, &dest, http::Dl { sha1: sha.as_deref(), size: f["fileLength"].as_u64(), ..Default::default() }).await?;
                    Ok(())
                }
            },
            move |d, t| p2("Modpack-Dateien", d, t),
        )
        .await?;
        let ov = manifest["overrides"].as_str().unwrap_or("overrides");
        extract_overrides(file, &format!("{ov}/"), &game_dir)?;
        Ok::<_, Error>(())
    }
    .await;
    if let Err(e) = result {
        let _ = profiles::remove(&profile.id, true);
        return Err(e);
    }
    let sk = skipped.lock().unwrap().clone();
    Ok((profile, sk))
}

pub async fn install_curseforge_modpack(mod_id: &str, api_key: &str, progress: &Progress) -> Res<(Profile, Vec<String>)> {
    let opts = cf_opts(api_key)?;
    let m: Value = http::get_json::<Value>(&format!("{CURSEFORGE}/mods/{}", enc(mod_id)), &opts).await?["data"].clone();
    let res: Value = http::get_json(&format!("{CURSEFORGE}/mods/{}/files?pageSize=50", enc(mod_id)), &opts).await?;
    let files = newest_first(res["data"].as_array().cloned().unwrap_or_default());
    let Some(file) = pick_curseforge_pack_file(&files) else { bail!("Keine Modpack-Datei gefunden") };
    let Some(url) = file["downloadUrl"].as_str() else { bail!("Dieses Modpack erlaubt keine Downloads über andere Launcher.") };
    let tmp = paths::cache(&[&format!("cf-modpack-{}.zip", file["id"])]);
    progress("Modpack wird geladen", 0, 1);
    let sha = cf_sha1(file);
    http::download(url, &tmp, http::Dl { sha1: sha.as_deref(), ..Default::default() }).await?;
    let r = import_curseforge_zip(&tmp, api_key, progress, m["name"].as_str().map(String::from)).await;
    let _ = std::fs::remove_file(&tmp);
    r
}

// ---------- Empfohlene Mods ----------
pub async fn install_recommended(profile_id: &str, progress: &Progress) -> Res<Value> {
    let vulkan = profiles::get(profile_id)?.vulkan;
    let (mut done, mut failed) = (Vec::new(), Vec::new());
    for slug in RECOMMENDED {
        if vulkan && VULKAN_CONFLICTS.contains(&slug) {
            continue;
        }
        match modrinth_install(slug, "mod", profile_id, progress).await {
            Ok(list) => done.extend(list),
            Err(_) => failed.push(slug.to_string()),
        }
    }
    Ok(json!({ "done": done, "failed": failed }))
}

// ---------- Client-Mod ----------
/// Läuft die Client-Mod in diesem Profil? Sie gibt es für Fabric mit Minecraft 1.20.1, 1.21.11 und 26.4.
pub fn client_mod_fits(p: &Profile) -> bool {
    p.loader == "fabric" && CLIENT_MOD_VERSIONS.contains(&p.mc_version.as_str())
}

fn has_fabric_api(p: &Profile, mods: &Path) -> bool {
    let by_file = std::fs::read_dir(mods)
        .map(|rd| rd.flatten().any(|e| {
            let n = e.file_name().to_string_lossy().to_lowercase();
            n.starts_with("fabric-api") && n.ends_with(".jar")
        }))
        .unwrap_or(false);
    by_file || installed_projects(p).contains(&format!("modrinth:{FABRIC_API}"))
}

/// Legt die Client-Mod (und Fabric API) in jedes passende Profil und entfernt sie aus anderen.
/// `jar` ist die passende Mod-Datei für die Version des Profils. Rückgabe: Hinweis für die Oberfläche.
pub async fn ensure_client_mod(p: &Profile, jar: Option<PathBuf>, progress: &Progress) -> Res<Option<String>> {
    let mods = folder(p, "mod")?;
    let target = mods.join(CLIENT_JAR_NAME);
    if !client_mod_fits(p) {
        let _ = std::fs::remove_file(&target);
        return Ok(None);
    }
    let Some(jar) = jar.filter(|j| j.exists()) else {
        return Ok(Some(format!(
            "Banana-Client-Mod für Minecraft {} nicht gefunden: Lege die gebaute Datei in den Ordner \"resources\" des Launchers.",
            p.mc_version
        )));
    };
    let src = http::sha1_file(&jar).await?;
    let same = target.exists() && http::sha1_file(&target).await.map(|h| h == src).unwrap_or(false);
    if !same {
        std::fs::copy(&jar, &target)?;
    }
    if !has_fabric_api(p, &mods) {
        progress("Fabric API wird installiert", 0, 1);
        modrinth_install(FABRIC_API, "mod", &p.id, progress).await?;
    }
    Ok(None)
}

/// Schnellstart: fehlende Schnellstart-Mods in Fabric-Profile legen. Mods, die schon da sind
/// (auch aus einem Modpack), werden nicht doppelt geladen. Rückgabe: Namen der neu geladenen Mods.
pub async fn ensure_fast_mods(p: &Profile, progress: &Progress) -> Res<Vec<String>> {
    if p.loader != "fabric" || p.vulkan {
        return Ok(Vec::new());
    }
    let mods = folder(p, "mod")?;
    let files: Vec<String> = std::fs::read_dir(&mods)
        .map(|rd| rd.flatten().map(|e| e.file_name().to_string_lossy().to_lowercase()).collect())
        .unwrap_or_default();
    let known = installed_projects(p);
    // Jede Mod nur einmal pro Profil und Minecraft-Version versuchen: Wer sie löscht, bekommt sie nicht
    // ungefragt zurück, und fehlt sie für eine Version, kostet das nicht bei jedem Start Zeit.
    let tried_file = paths::cache(&["fast-start-mods.json"]);
    let mut tried: Map<String, Value> = store::read_json::<Value>(&tried_file).and_then(|v| v.as_object().cloned()).unwrap_or_default();
    let mut added = Vec::new();
    for (slug, id, file) in FAST_START_MODS {
        let key = format!("{}:{}:{slug}", p.id, p.mc_version);
        if tried.contains_key(&key) {
            continue;
        }
        let present = files.iter().any(|f| f.starts_with(file) && (f.ends_with(".jar") || f.ends_with(".jar.disabled")))
            || known.contains(&format!("modrinth:{id}"));
        if !present {
            progress("Schnellstart wird eingerichtet", 0, 1);
            // Gibt es die Mod für diese Version nicht, einfach weitermachen
            if modrinth_install(slug, "mod", &p.id, progress).await.is_ok() {
                added.push(slug.to_string());
            }
        }
        tried.insert(key, json!(true));
    }
    let _ = store::write_json(&tried_file, &Value::Object(tried));
    Ok(added)
}

/// Eine Mod von Modrinth sicherstellen (z. B. Nuit für den eigenen Himmel). Liegt schon eine Datei mit einem der
/// Namensanfänge im Mods-Ordner oder ist das Projekt installiert, passiert nichts.
pub async fn ensure_project(p: &Profile, slug: &str, id: &str, file_prefixes: &[&str], progress: &Progress) -> Res<()> {
    let mods = folder(p, "mod")?;
    let present = std::fs::read_dir(&mods)
        .map(|rd| rd.flatten().any(|e| {
            let n = e.file_name().to_string_lossy().to_lowercase();
            n.ends_with(".jar") && file_prefixes.iter().any(|f| n.starts_with(f))
        }))
        .unwrap_or(false);
    if present || installed_projects(p).contains(&format!("modrinth:{id}")) {
        return Ok(());
    }
    modrinth_install(slug, "mod", &p.id, progress).await.map(|_| ())
}

/// Adresse des Badge-Servers für die Mod (config/bananeclient-server.txt). Leer = Badges aus.
pub fn write_badge_server(p: &Profile, url: &str) -> Res<()> {
    let dir = profiles::game_dir(p).join("config");
    std::fs::create_dir_all(&dir)?;
    std::fs::write(dir.join("bananeclient-server.txt"), format!("{url}\n"))?;
    Ok(())
}

/// Dateiname-Vorsilbe für Zusatz-Mods, die der Launcher verwaltet (z. B. 8in1).
pub const EXTRA_PREFIX: &str = "bananeclient-extra-";

/// Legt die mitgelieferten Zusatz-Mods in passende Profile und räumt sie aus anderen wieder weg.
/// Eigene Mods des Spielers werden nie angefasst, nur Dateien mit der Vorsilbe `bananeclient-extra-`.
pub fn sync_extra_mods(p: &Profile, jars: &[PathBuf]) -> Res<()> {
    let mods = folder(p, "mod")?;
    let fits = client_mod_fits(p);
    let wanted: Vec<(String, &PathBuf)> = if fits {
        jars.iter()
            .filter_map(|j| j.file_name().map(|n| (format!("{EXTRA_PREFIX}{}", n.to_string_lossy()), j)))
            .collect()
    } else {
        Vec::new()
    };
    if let Ok(rd) = std::fs::read_dir(&mods) {
        for e in rd.flatten() {
            let name = e.file_name().to_string_lossy().into_owned();
            if name.starts_with(EXTRA_PREFIX) && !wanted.iter().any(|(w, _)| *w == name) {
                let _ = std::fs::remove_file(e.path());
            }
        }
    }
    for (name, src) in wanted {
        let target = mods.join(&name);
        let same = std::fs::metadata(&target).ok().map(|m| m.len()) == std::fs::metadata(src).ok().map(|m| m.len())
            && std::fs::read(&target).ok() == std::fs::read(src).ok();
        if !same {
            std::fs::copy(src, &target)?;
        }
    }
    Ok(())
}

// ---------- VulkanMod ----------
/// Ab Minecraft 26.4 rendert das Spiel selbst mit Vulkan; VulkanMod ist dann unnötig.
pub fn vulkan_builtin(mc: &str) -> bool {
    let mut it = mc.split(['.', '-', ' ']).map(|x| x.parse::<u32>().ok());
    match (it.next().flatten(), it.next().flatten()) {
        (Some(major), Some(minor)) if major >= 26 => major > 26 || minor >= 4,
        _ => false,
    }
}

fn is_vulkan_conflict(file: &str, meta: &Value) -> bool {
    let lower = file.to_lowercase();
    VULKAN_CONFLICTS.iter().any(|c| lower.starts_with(c))
        || meta["projectId"].as_str().map(|id| VULKAN_CONFLICT_IDS.contains(&id)).unwrap_or(false)
}

fn is_vulkanmod(file: &str, meta: &Value) -> bool {
    file.to_lowercase().starts_with("vulkanmod") || meta["projectId"] == VULKANMOD
}

/// Schaltet VulkanMod für ein Profil ein oder aus. Beim Einschalten werden Sodium, Iris und
/// ImmediatelyFast deaktiviert (sie laufen nicht zusammen mit VulkanMod), beim Ausschalten wieder aktiviert.
pub async fn sync_vulkan(p: &Profile, progress: &Progress) -> Res<Option<String>> {
    if p.loader != "fabric" {
        return Ok(None);
    }
    let mods = folder(p, "mod")?;
    let meta = load_meta(p);
    let meta_of = |name: &str| meta.get(&format!("mod/{}", name.strip_suffix(".vulkan.disabled").or(name.strip_suffix(".disabled")).unwrap_or(name))).cloned().unwrap_or(json!({}));
    let names: Vec<String> = std::fs::read_dir(&mods)?.flatten().map(|e| e.file_name().to_string_lossy().into_owned()).collect();
    let want = p.vulkan && !vulkan_builtin(&p.mc_version);
    if want {
        let has = names.iter().any(|n| n.ends_with(".jar") && is_vulkanmod(n, &meta_of(n)));
        if !has {
            progress("VulkanMod wird installiert", 0, 1);
            if let Err(e) = modrinth_install(VULKANMOD, "mod", &p.id, progress).await {
                if e.message.starts_with("Keine passende Version") {
                    profiles::update(&p.id, &json!({ "vulkan": false }))?;
                    return Ok(Some(format!("VulkanMod gibt es für Minecraft {} noch nicht. Vulkan wurde ausgeschaltet.", p.mc_version)));
                }
                return Err(e);
            }
        }
        for n in &names {
            if n.ends_with(".jar") && is_vulkan_conflict(n, &meta_of(n)) {
                std::fs::rename(mods.join(n), mods.join(format!("{n}.vulkan.disabled")))?;
            }
        }
    } else {
        for n in &names {
            if let Some(orig) = n.strip_suffix(".vulkan.disabled") {
                std::fs::rename(mods.join(n), mods.join(orig))?;
            } else if is_vulkanmod(n, &meta_of(n)) {
                remove_content(&p.id, "mod", n)?;
            }
        }
    }
    Ok(None)
}

// ---------- Sprache ----------
/// Schreibt die Sprache für die Client-Mod und auf Wunsch für Minecraft (options.txt "lang:").
pub fn write_language(p: &Profile, code: &str, minecraft_code: &str, set_game_language: bool) -> Res<()> {
    let dir = profiles::game_dir(p);
    std::fs::create_dir_all(dir.join("config"))?;
    std::fs::write(dir.join("config").join("bananeclient-language.txt"), format!("{code}\n"))?;
    if !set_game_language || minecraft_code.is_empty() {
        return Ok(());
    }
    let file = dir.join("options.txt");
    let text = std::fs::read_to_string(&file).unwrap_or_default();
    let mut lines: Vec<String> = text.lines().map(String::from).collect();
    match lines.iter().position(|l| l.starts_with("lang:")) {
        Some(i) => lines[i] = format!("lang:{minecraft_code}"),
        None => lines.insert(0, format!("lang:{minecraft_code}")),
    }
    while lines.last().map(|l| l.is_empty()).unwrap_or(false) {
        lines.pop();
    }
    std::fs::write(&file, format!("{}\n", lines.join("\n")))?;
    Ok(())
}
