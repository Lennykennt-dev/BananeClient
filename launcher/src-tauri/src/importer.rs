//! Profile aus anderen Launchern übernehmen (Minecraft Launcher, Lunar Client, Modrinth App,
//! CurseForge, Prism Launcher): Mods, Ressourcenpakete, Shader, Einstellungen und Serverliste.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.

use std::path::{Path, PathBuf};

use serde::Serialize;
use serde_json::{json, Value};

use crate::error::Res;
use crate::profiles;

#[derive(Serialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Source {
    /// Eindeutig: Pfad des Spielordners (plus Mod-Ordner bei Lunar).
    pub id: String,
    pub launcher: String,
    pub name: String,
    /// Minecraft-Version, falls der andere Launcher sie verrät.
    pub mc_version: Option<String>,
    /// "fabric", "vanilla", "forge", "neoforge", "quilt" …
    pub loader: String,
    pub game_dir: PathBuf,
    pub mods_dir: Option<PathBuf>,
    pub mods: usize,
    pub resourcepacks: usize,
    pub shaderpacks: usize,
    pub has_options: bool,
}

fn count(dir: &Path, only_jars: bool) -> usize {
    std::fs::read_dir(dir)
        .map(|rd| {
            rd.flatten()
                .filter(|e| {
                    let n = e.file_name().to_string_lossy().to_lowercase();
                    !n.starts_with('.') && (!only_jars || n.ends_with(".jar"))
                })
                .count()
        })
        .unwrap_or(0)
}

/// Erste Minecraft-Version im Text, z. B. "Fabulously Optimized 1.21.4" -> "1.21.4".
pub fn version_in(text: &str) -> Option<String> {
    let re = regex::Regex::new(r"(?:^|[^0-9.])(1\.\d{1,2}(?:\.\d{1,2})?|2\d\.\d{1,2}(?:\.\d{1,2})?)(?:$|[^0-9.])").ok()?;
    re.captures(text).map(|c| c[1].to_string())
}

fn source(launcher: &str, name: &str, game_dir: PathBuf, mods_dir: Option<PathBuf>, mc: Option<String>, loader: &str) -> Option<Source> {
    if !game_dir.is_dir() {
        return None;
    }
    let mods_dir = mods_dir.or_else(|| Some(game_dir.join("mods"))).filter(|d| d.is_dir());
    let mods = mods_dir.as_deref().map(|d| count(d, true)).unwrap_or(0);
    let loader = if loader.is_empty() { if mods > 0 { "fabric" } else { "vanilla" } } else { loader };
    let s = Source {
        id: format!("{}|{}", game_dir.display(), mods_dir.as_deref().map(|d| d.display().to_string()).unwrap_or_default()),
        launcher: launcher.into(),
        name: name.into(),
        mc_version: mc,
        loader: loader.into(),
        resourcepacks: count(&game_dir.join("resourcepacks"), false),
        shaderpacks: count(&game_dir.join("shaderpacks"), false),
        has_options: game_dir.join("options.txt").is_file(),
        game_dir,
        mods_dir,
        mods,
    };
    (s.mods + s.resourcepacks + s.shaderpacks > 0 || s.has_options).then_some(s)
}

fn subdirs(dir: &Path) -> Vec<PathBuf> {
    let mut v: Vec<PathBuf> = std::fs::read_dir(dir)
        .map(|rd| rd.flatten().map(|e| e.path()).filter(|p| p.is_dir()).collect())
        .unwrap_or_default();
    v.sort();
    v
}

fn read_json(p: &Path) -> Option<Value> {
    serde_json::from_str(&std::fs::read_to_string(p).ok()?).ok()
}

fn file_name(p: &Path) -> String {
    p.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default()
}

/// Sucht Lunar-Ordner wie `.../mods/fabric-1.21.4` mit .jar-Dateien (höchstens 6 Ebenen tief).
fn lunar_mod_dirs(dir: &Path, depth: usize, out: &mut Vec<PathBuf>) {
    if depth == 0 || out.len() > 40 {
        return;
    }
    for d in subdirs(dir) {
        let n = file_name(&d).to_lowercase();
        if n.starts_with("fabric") && count(&d, true) > 0 {
            out.push(d);
        } else {
            lunar_mod_dirs(&d, depth - 1, out);
        }
    }
}

/// Findet Profile anderer Launcher unter den angegebenen Grundordnern.
/// `appdata` = %APPDATA% (Roaming), `home` = Benutzerordner.
pub fn scan_in(appdata: &Path, home: &Path) -> Vec<Source> {
    let mut out = Vec::new();
    let dot_mc = appdata.join(".minecraft");

    // Offizieller Minecraft Launcher (.minecraft wird auch von Lunar, Badlion und Feather mitbenutzt)
    out.extend(source("Minecraft Launcher", ".minecraft", dot_mc.clone(), None, None, ""));

    // Lunar Client: eigene Fabric-Mod-Ordner, Ressourcenpakete und Einstellungen aus .minecraft
    let lunar = home.join(".lunarclient");
    if lunar.is_dir() {
        let mut dirs = Vec::new();
        lunar_mod_dirs(&lunar.join("profiles"), 6, &mut dirs);
        for d in dirs {
            let mc = version_in(&file_name(&d));
            let name = match &mc { Some(v) => format!("Lunar Fabric {v}"), None => "Lunar Fabric".into() };
            out.extend(source("Lunar Client", &name, dot_mc.clone(), Some(d), mc, "fabric"));
        }
        if !out.iter().any(|s| s.launcher == "Lunar Client") {
            out.extend(source("Lunar Client", "Einstellungen und Ressourcenpakete", dot_mc.clone(), None, None, "vanilla"));
        }
    }

    // Modrinth App (neu: ModrinthApp, alt: com.modrinth.theseus)
    for base in [appdata.join("ModrinthApp").join("profiles"), appdata.join("com.modrinth.theseus").join("profiles")] {
        for d in subdirs(&base) {
            let meta = read_json(&d.join("profile.json"));
            let mc = meta.as_ref()
                .and_then(|m| m["metadata"]["game_version"].as_str().map(String::from))
                .or_else(|| version_in(&file_name(&d)));
            let loader = meta.as_ref().and_then(|m| m["metadata"]["loader"].as_str()).unwrap_or("").to_lowercase();
            out.extend(source("Modrinth App", &file_name(&d), d.clone(), None, mc, &loader));
        }
    }

    // CurseForge
    for d in subdirs(&home.join("curseforge").join("minecraft").join("Instances")) {
        let meta = read_json(&d.join("minecraftinstance.json"));
        let mc = meta.as_ref().and_then(|m| m["gameVersion"].as_str().map(String::from));
        let loader = meta.as_ref()
            .and_then(|m| m["baseModLoader"]["name"].as_str())
            .and_then(|n| n.split('-').next())
            .unwrap_or("")
            .to_lowercase();
        let name = meta.as_ref().and_then(|m| m["name"].as_str().map(String::from)).unwrap_or_else(|| file_name(&d));
        out.extend(source("CurseForge", &name, d.clone(), None, mc, &loader));
    }

    // Prism Launcher
    for d in subdirs(&appdata.join("PrismLauncher").join("instances")) {
        let pack = read_json(&d.join("mmc-pack.json"));
        let comps = pack.as_ref().and_then(|p| p["components"].as_array().cloned()).unwrap_or_default();
        let mc = comps.iter().find(|c| c["uid"] == "net.minecraft").and_then(|c| c["version"].as_str().map(String::from));
        let loader = if comps.iter().any(|c| c["uid"] == "net.fabricmc.fabric-loader") {
            "fabric"
        } else if comps.iter().any(|c| c["uid"] == "org.quiltmc.quilt-loader") {
            "quilt"
        } else if comps.iter().any(|c| c["uid"].as_str().is_some_and(|u| u.contains("forge"))) {
            "forge"
        } else {
            "vanilla"
        };
        let game = [d.join(".minecraft"), d.join("minecraft")].into_iter().find(|g| g.is_dir()).unwrap_or(d.join(".minecraft"));
        let cfg = std::fs::read_to_string(d.join("instance.cfg")).unwrap_or_default();
        let name = cfg.lines().find_map(|l| l.strip_prefix("name=")).map(String::from).unwrap_or_else(|| file_name(&d));
        out.extend(source("Prism Launcher", &name, game, None, mc, loader));
    }
    out
}

pub fn scan() -> Vec<Source> {
    let (Some(appdata), Some(home)) = (dirs::data_dir(), dirs::home_dir()) else { return Vec::new() };
    scan_in(&appdata, &home)
}

/// Kopiert die Inhalte einer Quelle in ein neues Profil. Gibt das Profil und eine kurze Zusammenfassung zurück.
pub fn import(src: &Source, name: &str, mc_version: &str) -> Res<(profiles::Profile, Value)> {
    // Unser Profil kann Fabric oder Vanilla; Forge-/NeoForge-Mods laufen darin nicht
    let fabric = matches!(src.loader.as_str(), "fabric" | "quilt");
    let p = profiles::create(&json!({
        "name": if name.trim().is_empty() { src.name.as_str() } else { name },
        "mcVersion": mc_version,
        "loader": if fabric { "fabric" } else { "vanilla" },
    }))?;
    let dst = profiles::game_dir(&p);
    std::fs::create_dir_all(&dst)?;
    let mut mods = 0;
    if fabric {
        if let Some(md) = &src.mods_dir {
            let target = dst.join("mods");
            std::fs::create_dir_all(&target)?;
            for e in std::fs::read_dir(md)?.flatten() {
                let n = e.file_name().to_string_lossy().into_owned();
                let lower = n.to_lowercase();
                // eigene Client-Mod und Zusatz-Mods verwaltet der Launcher selbst
                if lower.ends_with(".jar") && !lower.starts_with("bananeclient") && e.path().is_file() {
                    std::fs::copy(e.path(), target.join(&n))?;
                    mods += 1;
                }
            }
        }
        if src.game_dir.join("config").is_dir() {
            profiles::copy_dir(&src.game_dir.join("config"), &dst.join("config"))?;
        }
    }
    for dir in ["resourcepacks", "shaderpacks"] {
        if src.game_dir.join(dir).is_dir() {
            profiles::copy_dir(&src.game_dir.join(dir), &dst.join(dir))?;
        }
    }
    for file in ["options.txt", "servers.dat"] {
        if src.game_dir.join(file).is_file() {
            std::fs::copy(src.game_dir.join(file), dst.join(file))?;
        }
    }
    let skipped_mods = if fabric { 0 } else { src.mods };
    Ok((p, json!({ "mods": mods, "resourcepacks": src.resourcepacks, "shaderpacks": src.shaderpacks, "skippedMods": skipped_mods })))
}
