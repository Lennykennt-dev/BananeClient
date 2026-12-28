//! Installation einer Version: Client, Bibliotheken, Natives, Assets.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use crate::error::Res;
use crate::platform::Env;
use crate::{http, maven, paths, platform, rules, store};
use regex::Regex;
use serde_json::Value;
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::{Arc, OnceLock};

pub const ASSET_BASE: &str = "https://resources.download.minecraft.net/";
pub const MOJANG_LIBS: &str = "https://libraries.minecraft.net/";

pub type Progress = Arc<dyn Fn(&str, usize, usize) + Send + Sync>;

pub fn no_progress() -> Progress {
    Arc::new(|_, _, _| {})
}

#[derive(Debug, Clone, PartialEq)]
pub struct Lib {
    pub path: PathBuf,
    pub url: String,
    pub sha1: Option<String>,
    pub size: Option<u64>,
    pub exclude: Vec<String>,
}

#[derive(Debug, Default)]
pub struct Libraries {
    pub classpath: Vec<Lib>,
    pub natives: Vec<Lib>,
}

fn native_re() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"^natives-(windows|macos|osx|linux)(?:-(arm64|x86|arm32))?$").unwrap())
}

/// Passt ein "natives-<os>[-<arch>]"-Klassifikator zur Architektur? Ohne Endung ist x64 gemeint;
/// gibt es keine passende Variante, wird diese genommen.
pub fn native_arch_ok(classifier: &str, env: &Env, siblings: &HashSet<String>) -> bool {
    if !classifier.starts_with("natives-") {
        return true;
    }
    let Some(m) = native_re().captures(classifier) else { return true };
    let suffix = m.get(2).map(|x| x.as_str()).unwrap_or("x64");
    if suffix == env.arch {
        return true;
    }
    if suffix == "x64" {
        return !siblings.contains(&format!("natives-{}-{}", &m[1], env.arch));
    }
    false
}

fn base3(name: &str) -> String {
    name.split(':').take(3).collect::<Vec<_>>().join(":")
}

/// Ermittelt alle benötigten Bibliotheken.
pub fn collect_libraries(version: &Value, env: &Env) -> Res<Libraries> {
    let mut out = Libraries::default();
    let mut added = HashSet::new();
    let mut siblings: HashMap<String, HashSet<String>> = HashMap::new();
    let libs = version["libraries"].as_array().cloned().unwrap_or_default();
    for lib in &libs {
        let name = lib["name"].as_str().unwrap_or("");
        if let Some(c) = maven::classifier_of(name) {
            siblings.entry(base3(name)).or_default().insert(c);
        }
    }
    let empty = HashSet::new();
    for lib in &libs {
        if !rules::allowed(lib.get("rules"), env) {
            continue;
        }
        let name = lib["name"].as_str().unwrap_or("");
        if name.is_empty() {
            continue;
        }
        let classifier = maven::classifier_of(name);
        if let Some(c) = &classifier {
            if c.starts_with("natives-") && !native_arch_ok(c, env, siblings.get(&base3(name)).unwrap_or(&empty)) {
                continue;
            }
        }
        // Klassischer Weg (bis 1.18): natives als Klassifikator
        if let Some(nat) = lib.get("natives").and_then(Value::as_object) {
            if let Some(key) = nat.get(&env.os).and_then(Value::as_str) {
                let cls = key.replace("${arch}", if env.arch == "x86" { "32" } else { "64" });
                let art = &lib["downloads"]["classifiers"][&cls];
                if let Some(url) = art["url"].as_str() {
                    let exclude = lib["extract"]["exclude"].as_array().into_iter().flatten().filter_map(Value::as_str).map(String::from).collect();
                    out.natives.push(Lib {
                        path: paths::libraries(&[art["path"].as_str().unwrap_or("")]),
                        url: url.into(),
                        sha1: art["sha1"].as_str().map(String::from),
                        size: art["size"].as_u64(),
                        exclude,
                    });
                }
            }
            if lib["downloads"]["artifact"].is_null() {
                continue;
            }
        }
        let entry = if let Some(a) = lib["downloads"]["artifact"].as_object() {
            let rel = match a.get("path").and_then(Value::as_str) {
                Some(p) if !p.is_empty() => p.to_string(),
                _ => maven::maven_path(name)?,
            };
            let url = match a.get("url").and_then(Value::as_str) {
                Some(u) => u.to_string(),
                None => format!("{MOJANG_LIBS}{rel}"),
            };
            Lib { path: paths::libraries(&[&rel]), url, sha1: a.get("sha1").and_then(Value::as_str).map(String::from), size: a.get("size").and_then(Value::as_u64), exclude: vec![] }
        } else {
            let rel = maven::maven_path(name)?;
            let base = match lib["url"].as_str() {
                Some(u) if u.ends_with('/') => u.to_string(),
                Some(u) => format!("{u}/"),
                None => MOJANG_LIBS.to_string(),
            };
            Lib { path: paths::libraries(&[&rel]), url: format!("{base}{rel}"), sha1: lib["sha1"].as_str().map(String::from), size: lib["size"].as_u64(), exclude: vec![] }
        };
        if entry.url.is_empty() || !added.insert(entry.path.clone()) {
            continue;
        }
        if classifier.as_deref().map(|c| c.starts_with("natives-")).unwrap_or(false) {
            out.natives.push(Lib { exclude: vec!["META-INF/".into()], ..entry.clone() });
        }
        out.classpath.push(entry);
    }
    Ok(out)
}

/// Entpackt native Bibliotheken (.dll/.so/.dylib) in einen Ordner.
pub fn extract_natives(jars: &[Lib], dir: &Path) -> Res<()> {
    let _ = std::fs::remove_dir_all(dir);
    std::fs::create_dir_all(dir)?;
    for n in jars {
        let Ok(f) = std::fs::File::open(&n.path) else { continue };
        let mut zip = zip::ZipArchive::new(f)?;
        for i in 0..zip.len() {
            let mut e = zip.by_index(i)?;
            if e.is_dir() {
                continue;
            }
            let name = e.name().to_string();
            if n.exclude.iter().any(|ex| name.starts_with(ex.as_str())) {
                continue;
            }
            let lower = name.to_lowercase();
            if ![".dll", ".so", ".dylib", ".jnilib"].iter().any(|x| lower.ends_with(x)) {
                continue;
            }
            let base = name.rsplit('/').next().unwrap_or(&name);
            let dest = paths::safe_join(dir, base)?;
            let mut out = std::fs::File::create(dest)?;
            std::io::copy(&mut e, &mut out)?;
        }
    }
    Ok(())
}

pub struct Assets {
    pub assets_root: PathBuf,
    pub game_assets: PathBuf,
}

/// Lädt Assets (Sounds, Sprachen …). Unterstützt auch alte "virtual"/"resources"-Indexe.
pub async fn install_assets(version: &Value, game_dir: &Path, asset_base: &str, on: impl Fn(usize, usize)) -> Res<Assets> {
    let idx = &version["assetIndex"];
    let Some(id) = idx["id"].as_str() else {
        return Ok(Assets { assets_root: paths::assets(&[]), game_assets: paths::assets(&[]) });
    };
    let index_file = paths::assets(&["indexes", &format!("{id}.json")]);
    http::download(idx["url"].as_str().unwrap_or_default(), &index_file, http::Dl { sha1: idx["sha1"].as_str(), size: idx["size"].as_u64(), ..Default::default() }).await?;
    let index: Value = store::read_json(&index_file).unwrap_or(serde_json::json!({ "objects": {} }));
    let objects: Vec<(String, String, Option<u64>)> = index["objects"]
        .as_object()
        .into_iter()
        .flatten()
        .filter_map(|(k, o)| Some((k.clone(), o["hash"].as_str()?.to_string(), o["size"].as_u64())))
        .filter(|(_, h, _)| h.len() > 2 && h.chars().all(|c| c.is_ascii_hexdigit()))
        .collect();
    let base = asset_base.to_string();
    http::pool(objects.clone(), 16, |(_, hash, size)| {
        let base = base.clone();
        async move {
            let sub = &hash[..2];
            let dest = paths::assets(&["objects", sub, &hash]);
            http::download(&format!("{base}{sub}/{hash}"), &dest, http::Dl { sha1: Some(&hash), size, ..Default::default() }).await?;
            Ok(())
        }
    }, on).await?;

    let mut game_assets = paths::assets(&[]);
    let virt = index["virtual"] == true;
    let map = index["map_to_resources"] == true;
    if virt || map {
        let target = if map { game_dir.join("resources") } else { paths::assets(&["virtual", id]) };
        for (name, hash, _) in &objects {
            let dest = paths::safe_join(&target, name)?;
            if dest.exists() {
                continue;
            }
            if let Some(d) = dest.parent() {
                std::fs::create_dir_all(d)?;
            }
            std::fs::copy(paths::assets(&["objects", &hash[..2], hash]), &dest)?;
        }
        game_assets = target;
    }
    Ok(Assets { assets_root: paths::assets(&[]), game_assets })
}

pub struct Installed {
    pub client_jar: PathBuf,
    pub libraries: Vec<PathBuf>,
    pub natives: Vec<Lib>,
    pub assets: Assets,
}

/// Installiert alles für eine Version.
pub async fn install_version(version: &Value, game_dir: &Path, progress: Progress) -> Res<Installed> {
    let env = platform::env();
    let jar_id = version["jar"].as_str().or(version["id"].as_str()).unwrap_or("").to_string();
    let client_jar = paths::versions(&[&jar_id, &format!("{jar_id}.jar")]);
    let client = &version["downloads"]["client"];
    let Some(url) = client["url"].as_str() else { crate::bail!("Diese Version hat keinen Client-Download") };
    progress("Spiel wird geladen", 0, 1);
    http::download(url, &client_jar, http::Dl { sha1: client["sha1"].as_str(), size: client["size"].as_u64(), ..Default::default() }).await?;

    let libs = collect_libraries(version, &env)?;
    let mut all = libs.classpath.clone();
    for n in &libs.natives {
        if !libs.classpath.iter().any(|c| c.path == n.path) {
            all.push(n.clone());
        }
    }
    let p = progress.clone();
    http::pool(all, 12, |l| async move {
        http::download(&l.url, &l.path, http::Dl { sha1: l.sha1.as_deref(), size: l.size, ..Default::default() }).await?;
        Ok(())
    }, move |d, t| p("Bibliotheken", d, t)).await?;

    let p = progress.clone();
    let assets = install_assets(version, game_dir, ASSET_BASE, move |d, t| p("Assets", d, t)).await?;
    http::verified::save();
    Ok(Installed { client_jar, libraries: libs.classpath.iter().map(|l| l.path.clone()).collect(), natives: libs.natives, assets })
}
