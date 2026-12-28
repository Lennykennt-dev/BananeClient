//! Profile (eine Minecraft-Version + eigene Inhalte). Copyright (c) 2026 Lennykennt.
use crate::error::Res;
use crate::{paths, store};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::path::PathBuf;
use std::sync::Mutex;

/// Schützt Lesen-Ändern-Schreiben von profiles.json gegen gleichzeitige Zugriffe.
static LOCK: Mutex<()> = Mutex::new(());

const COLORS: [&str; 8] = ["#8b6cff", "#45d6ff", "#ff5fcf", "#3fe0c5", "#ffb35c", "#ff6b8b", "#5a7dff", "#f2d35b"];

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct Profile {
    pub id: String,
    pub name: String,
    pub mc_version: String,
    pub loader: String,
    #[serde(default)]
    pub loader_version: Option<String>,
    #[serde(default = "default_mem")]
    pub memory_mb: u32,
    #[serde(default)]
    pub java_args: String,
    #[serde(default)]
    pub server: String,
    #[serde(default)]
    pub width: Option<u32>,
    #[serde(default)]
    pub height: Option<u32>,
    #[serde(default = "yes")]
    pub client_mod: bool,
    /// Vulkan-Renderer (VulkanMod) statt OpenGL. Nur für Fabric-Profile.
    #[serde(default)]
    pub vulkan: bool,
    #[serde(default)]
    pub color: String,
    #[serde(default)]
    pub created: i64,
    #[serde(default)]
    pub last_played: Option<i64>,
    #[serde(default)]
    pub source: Value,
}

fn default_mem() -> u32 { 4096 }
fn yes() -> bool { true }

#[derive(Serialize, Deserialize, Default)]
struct Data {
    #[serde(default)]
    profiles: Vec<Profile>,
}

pub fn now_ms() -> i64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0)
}

fn file() -> PathBuf { paths::launcher(&["profiles.json"]) }
fn load() -> Data { store::read_json_or(&file(), Data::default()) }
fn save(d: &Data) -> Res<()> { store::write_json(&file(), d) }

pub fn game_dir(p: &Profile) -> PathBuf { paths::instances(&[&p.id]) }

pub fn clamp_mem(v: &Value) -> u32 {
    let n = v.as_f64().or_else(|| v.as_str().and_then(|s| s.parse().ok())).unwrap_or(4096.0);
    let n = if n.is_finite() && n > 0.0 { n } else { 4096.0 };
    n.clamp(1024.0, 32768.0) as u32
}

pub fn list() -> Vec<Profile> {
    let mut l = load().profiles;
    l.sort_by_key(|p| std::cmp::Reverse(p.last_played.unwrap_or(p.created)));
    l
}

pub fn get(id: &str) -> Res<Profile> {
    load().profiles.into_iter().find(|p| p.id == id).ok_or_else(|| "Profil nicht gefunden".into())
}

fn slug(name: &str) -> String {
    let mut s = String::new();
    let mut dash = false;
    for c in name.to_lowercase().chars() {
        if c.is_ascii_lowercase() || c.is_ascii_digit() {
            s.push(c);
            dash = false;
        } else if !dash {
            s.push('-');
            dash = true;
        }
    }
    let s: String = s.trim_matches('-').chars().take(24).collect();
    if s.is_empty() { "profil".into() } else { s }
}

fn s(v: &Value, k: &str) -> String {
    v.get(k).and_then(Value::as_str).unwrap_or("").to_string()
}

/// Neues Profil aus Eingaben der Oberfläche (JSON wie in der alten Version).
pub fn create(input: &Value) -> Res<Profile> {
    let mc = s(input, "mcVersion");
    if mc.is_empty() {
        crate::bail!("Bitte eine Minecraft-Version wählen");
    }
    let mut name = s(input, "name").trim().to_string();
    if name.is_empty() {
        name = format!("Profil {mc}");
    }
    let loader = if s(input, "loader") == "fabric" { "fabric" } else { "vanilla" };
    let _g = LOCK.lock().unwrap();
    let mut data = load();
    let color = match s(input, "color") {
        c if !c.is_empty() => c,
        _ => COLORS[data.profiles.len() % COLORS.len()].to_string(),
    };
    let lv = s(input, "loaderVersion");
    let profile = Profile {
        id: format!("{}-{:06x}", slug(&name), rand::random::<u32>() & 0xff_ffff),
        name: name.chars().take(40).collect(),
        mc_version: mc,
        loader: loader.into(),
        loader_version: if loader == "fabric" && !lv.is_empty() { Some(lv) } else { None },
        memory_mb: clamp_mem(input.get("memoryMb").unwrap_or(&Value::Null)),
        java_args: s(input, "javaArgs"),
        server: s(input, "server"),
        width: None,
        height: None,
        client_mod: true,
        vulkan: loader == "fabric" && input.get("vulkan").and_then(Value::as_bool).unwrap_or(false),
        color,
        created: now_ms(),
        last_played: None,
        source: input.get("source").cloned().unwrap_or(Value::Null),
    };
    data.profiles.push(profile.clone());
    save(&data)?;
    for d in ["mods", "resourcepacks", "shaderpacks", "saves", "datapacks", "config"] {
        std::fs::create_dir_all(game_dir(&profile).join(d))?;
    }
    Ok(profile)
}

fn opt_dim(v: &Value, min: u32) -> Option<u32> {
    let n = v.as_f64().or_else(|| v.as_str().and_then(|s| s.parse().ok()))?;
    if !n.is_finite() || n <= 0.0 { None } else { Some((n as u32).max(min)) }
}

pub fn update(id: &str, changes: &Value) -> Res<Profile> {
    let _g = LOCK.lock().unwrap();
    let mut data = load();
    let p = data.profiles.iter_mut().find(|x| x.id == id).ok_or("Profil nicht gefunden")?;
    let c = changes.as_object().cloned().unwrap_or_default();
    if let Some(v) = c.get("name") { p.name = v.as_str().unwrap_or("").to_string(); }
    if let Some(v) = c.get("mcVersion").and_then(Value::as_str) { if !v.is_empty() { p.mc_version = v.into(); } }
    if let Some(v) = c.get("loader").and_then(Value::as_str) { p.loader = if v == "fabric" { "fabric".into() } else { "vanilla".into() }; }
    if let Some(v) = c.get("loaderVersion") { p.loader_version = v.as_str().filter(|s| !s.is_empty()).map(String::from); }
    if let Some(v) = c.get("memoryMb") { p.memory_mb = clamp_mem(v); }
    if let Some(v) = c.get("javaArgs") { p.java_args = v.as_str().unwrap_or("").into(); }
    if let Some(v) = c.get("server") { p.server = v.as_str().unwrap_or("").trim().into(); }
    if let Some(v) = c.get("width") { p.width = opt_dim(v, 320); }
    if let Some(v) = c.get("height") { p.height = opt_dim(v, 240); }
    if let Some(v) = c.get("color").and_then(Value::as_str) { p.color = v.into(); }
    if let Some(v) = c.get("vulkan") { p.vulkan = v.as_bool().unwrap_or(false); }
    if p.loader != "fabric" {
        p.loader_version = None;
        p.vulkan = false;
    }
    p.name = p.name.trim().chars().take(40).collect();
    if p.name.is_empty() {
        p.name = "Profil".into();
    }
    let out = p.clone();
    save(&data)?;
    Ok(out)
}

pub fn touch(id: &str) {
    let _g = LOCK.lock().unwrap();
    let mut data = load();
    if let Some(p) = data.profiles.iter_mut().find(|x| x.id == id) {
        p.last_played = Some(now_ms());
        let _ = save(&data);
    }
}

pub fn remove(id: &str, delete_files: bool) -> Res<()> {
    let _g = LOCK.lock().unwrap();
    let mut data = load();
    let Some(p) = data.profiles.iter().find(|x| x.id == id).cloned() else { return Ok(()) };
    data.profiles.retain(|x| x.id != id);
    save(&data)?;
    if delete_files {
        let _ = std::fs::remove_dir_all(game_dir(&p));
    }
    Ok(())
}

pub fn copy_dir(src: &std::path::Path, dst: &std::path::Path) -> Res<()> {
    std::fs::create_dir_all(dst)?;
    for e in std::fs::read_dir(src)? {
        let e = e?;
        let t = dst.join(e.file_name());
        let ft = e.file_type()?;
        if ft.is_dir() {
            copy_dir(&e.path(), &t)?;
        } else if ft.is_file() {
            std::fs::copy(e.path(), &t)?;
        }
    }
    Ok(())
}

pub fn duplicate(id: &str) -> Res<Profile> {
    let src = get(id)?;
    let mut input = serde_json::to_value(&src)?;
    input["name"] = Value::String(format!("{} (Kopie)", src.name));
    let copy = create(&input)?;
    let copy = update(&copy.id, &serde_json::json!({
        "memoryMb": src.memory_mb, "javaArgs": src.java_args, "server": src.server,
        "width": src.width, "height": src.height, "vulkan": src.vulkan,
    }))?;
    let from = game_dir(&src);
    if from.exists() {
        copy_dir(&from, &game_dir(&copy))?;
    }
    Ok(copy)
}
