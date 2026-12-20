//! Datenordner des Launchers (z. B. %APPDATA%\.bananeclient).
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use std::path::{Path, PathBuf};
use std::sync::RwLock;

static ROOT: RwLock<Option<PathBuf>> = RwLock::new(None);

const DIRS: [&str; 9] = ["launcher", "versions", "libraries", "assets", "runtime", "instances", "natives", "logs", "cache"];

/// Legt den Datenordner fest. Für Tests per BANANECLIENT_HOME überschreibbar.
pub fn init(app_data: &Path) -> PathBuf {
    let root = match std::env::var_os("BANANECLIENT_HOME") {
        Some(v) if !v.is_empty() => PathBuf::from(v),
        _ => app_data.join(".bananeclient"),
    };
    for d in DIRS {
        let _ = std::fs::create_dir_all(root.join(d));
    }
    *ROOT.write().unwrap() = Some(root.clone());
    root
}

pub fn root() -> PathBuf {
    ROOT.read().unwrap().clone().expect("paths::init() wurde nicht aufgerufen")
}

fn sub(dir: &str, parts: &[&str]) -> PathBuf {
    let mut p = root().join(dir);
    for x in parts {
        for seg in x.split('/') {
            if !seg.is_empty() {
                p.push(seg);
            }
        }
    }
    p
}

pub fn launcher(p: &[&str]) -> PathBuf { sub("launcher", p) }
pub fn versions(p: &[&str]) -> PathBuf { sub("versions", p) }
pub fn libraries(p: &[&str]) -> PathBuf { sub("libraries", p) }
pub fn assets(p: &[&str]) -> PathBuf { sub("assets", p) }
pub fn runtime(p: &[&str]) -> PathBuf { sub("runtime", p) }
pub fn instances(p: &[&str]) -> PathBuf { sub("instances", p) }
pub fn natives(p: &[&str]) -> PathBuf { sub("natives", p) }
pub fn logs(p: &[&str]) -> PathBuf { sub("logs", p) }
pub fn cache(p: &[&str]) -> PathBuf { sub("cache", p) }

/// Sicherer Zielpfad: verhindert "../"-Ausbrüche und absolute Pfade.
pub fn safe_join(base: &Path, rel: &str) -> crate::error::Res<PathBuf> {
    let mut out = base.to_path_buf();
    let mut depth: i32 = 0;
    for seg in rel.split(['/', '\\']) {
        match seg {
            "" | "." => {}
            ".." => {
                depth -= 1;
                if depth < 0 {
                    crate::bail!("Unsicherer Pfad: {rel}");
                }
                out.pop();
            }
            s => {
                if s.contains(':') || s.contains('\0') {
                    crate::bail!("Unsicherer Pfad: {rel}");
                }
                depth += 1;
                out.push(s);
            }
        }
    }
    if rel.starts_with('/') || rel.starts_with('\\') {
        crate::bail!("Unsicherer Pfad: {rel}");
    }
    Ok(out)
}
