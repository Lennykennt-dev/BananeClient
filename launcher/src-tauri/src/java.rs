//! Java-Laufzeiten von Mojang. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten.
use crate::error::Res;
use crate::{http, paths, platform, store};
use serde_json::{json, Value};
use std::path::{Path, PathBuf};

pub const RUNTIME_INDEX: &str = "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";

pub fn java_executable(dir: &Path) -> PathBuf {
    match platform::os_name() {
        "windows" => dir.join("bin").join("javaw.exe"),
        "osx" => dir.join("jre.bundle/Contents/Home/bin/java"),
        _ => dir.join("bin").join("java"),
    }
}

/// Installiert die passende Java-Laufzeit (z. B. "java-runtime-delta") und gibt die Java-Datei zurück.
pub async fn ensure_runtime(component: &str, on_progress: impl Fn(usize, usize)) -> Res<PathBuf> {
    let key = platform::java_platform_key();
    let dir = paths::runtime(&[component, key]);
    let marker = dir.join(".installed.json");
    let exe = java_executable(&dir);
    if store::read_json::<Value>(&marker).is_some() && exe.exists() {
        return Ok(exe);
    }
    let index: Value = http::get_json(RUNTIME_INDEX, &Default::default()).await?;
    let entries = index[key][component].as_array().cloned().unwrap_or_default();
    let Some(first) = entries.first() else {
        crate::bail!("Für dein System ({key}) gibt es keine Java-Laufzeit \"{component}\". Bitte in den Einstellungen einen eigenen Java-Pfad angeben.");
    };
    let manifest: Value = http::get_json(first["manifest"]["url"].as_str().unwrap_or_default(), &Default::default()).await?;
    let files: Vec<(String, Value)> = manifest["files"].as_object().cloned().unwrap_or_default().into_iter().collect();
    for (rel, info) in &files {
        if info["type"] == "directory" {
            std::fs::create_dir_all(paths::safe_join(&dir, rel)?)?;
        }
    }
    let downloads: Vec<(String, Value)> = files.iter().filter(|(_, i)| i["type"] == "file").cloned().collect();
    let dir2 = dir.clone();
    http::pool(downloads, 12, |(rel, info)| {
        let dir = dir2.clone();
        async move {
            let raw = &info["downloads"]["raw"];
            let Some(url) = raw["url"].as_str() else { return Ok(()) };
            let dest = paths::safe_join(&dir, &rel)?;
            http::download(url, &dest, http::Dl { sha1: raw["sha1"].as_str(), size: raw["size"].as_u64(), ..Default::default() }).await?;
            #[cfg(unix)]
            if info["executable"] == true {
                use std::os::unix::fs::PermissionsExt;
                std::fs::set_permissions(&dest, std::fs::Permissions::from_mode(0o755))?;
            }
            Ok(())
        }
    }, on_progress).await?;
    #[cfg(unix)]
    for (rel, info) in &files {
        if info["type"] != "link" {
            continue;
        }
        if let (Ok(link), Some(target)) = (paths::safe_join(&dir, rel), info["target"].as_str()) {
            let _ = std::fs::remove_file(&link);
            let _ = std::os::unix::fs::symlink(target, &link);
        }
    }
    if !exe.exists() {
        crate::bail!("Java-Laufzeit wurde heruntergeladen, aber die Java-Datei fehlt");
    }
    store::write_json(&marker, &json!({ "component": component, "version": first["version"]["name"] }))?;
    Ok(exe)
}
