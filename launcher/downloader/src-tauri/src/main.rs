//! Banane Client Downloader – lädt das aktuelle Setup von GitHub und startet es.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use serde_json::json;
use std::path::PathBuf;
use std::time::{Duration, Instant};
use tauri::{AppHandle, Emitter};
use tokio::io::AsyncWriteExt;

/// GitHub-Repository "name/repo". Wird beim Bauen über BANANE_REPO gesetzt (siehe release.yml).
const REPO: &str = match option_env!("BANANE_REPO") {
    Some(r) => r,
    None => "DEIN-GITHUB-NAME/bananeclient",
};
const ASSET: &str = "BananeClient-Setup.exe";

fn setup_url() -> String {
    // Nur in Test-Builds lässt sich die Quelle umbiegen
    #[cfg(debug_assertions)]
    if let Ok(u) = std::env::var("BANANE_SETUP_URL") {
        return u;
    }
    format!("https://github.com/{REPO}/releases/latest/download/{ASSET}")
}

fn emit(app: &AppHandle, phase: &str, done: u64, total: Option<u64>) {
    let _ = app.emit("progress", json!({ "phase": phase, "done": done, "total": total }));
}

async fn download(app: &AppHandle) -> Result<PathBuf, String> {
    let client = reqwest::Client::builder()
        .user_agent(concat!("BananeClient-Downloader/", env!("CARGO_PKG_VERSION")))
        .connect_timeout(Duration::from_secs(20))
        .build()
        .map_err(|e| e.to_string())?;
    let mut res = client
        .get(setup_url())
        .send()
        .await
        .map_err(|_| "Keine Verbindung zu GitHub. Prüfe deine Internetverbindung.".to_string())?;
    if res.status() == reqwest::StatusCode::NOT_FOUND {
        return Err("Es gibt noch kein veröffentlichtes Setup.".into());
    }
    if !res.status().is_success() {
        return Err(format!("GitHub antwortet mit Fehler {}.", res.status().as_u16()));
    }
    let total = res.content_length();
    let dir = std::env::temp_dir().join("BananeClient");
    tokio::fs::create_dir_all(&dir).await.map_err(|e| e.to_string())?;
    let path = dir.join(ASSET);
    let part = dir.join(format!("{ASSET}.part"));
    let mut file = tokio::fs::File::create(&part).await.map_err(|e| e.to_string())?;
    let mut done: u64 = 0;
    let mut head: Vec<u8> = Vec::new();
    let mut last = Instant::now();
    emit(app, "download", 0, total);
    loop {
        let chunk = match res.chunk().await {
            Ok(Some(c)) => c,
            Ok(None) => break,
            Err(_) => return Err("Der Download wurde unterbrochen. Versuch es noch einmal.".into()),
        };
        if head.len() < 2 {
            head.extend(chunk.iter().take(2 - head.len()));
        }
        file.write_all(&chunk).await.map_err(|e| e.to_string())?;
        done += chunk.len() as u64;
        if last.elapsed() > Duration::from_millis(80) {
            emit(app, "download", done, total);
            last = Instant::now();
        }
    }
    file.flush().await.map_err(|e| e.to_string())?;
    drop(file);
    if total.is_some_and(|t| t != done) {
        return Err("Der Download ist unvollständig. Versuch es noch einmal.".into());
    }
    // Ein Windows-Programm beginnt immer mit "MZ" – so wird nie eine Fehlerseite gestartet
    if head != b"MZ" {
        let _ = tokio::fs::remove_file(&part).await;
        return Err("Die heruntergeladene Datei ist kein Windows-Setup.".into());
    }
    let _ = tokio::fs::remove_file(&path).await;
    tokio::fs::rename(&part, &path).await.map_err(|e| e.to_string())?;
    emit(app, "download", done, total);
    Ok(path)
}

#[tauri::command]
async fn start(app: AppHandle) -> Result<(), String> {
    let path = download(&app).await?;
    emit(&app, "install", 0, None);
    #[cfg(windows)]
    {
        std::process::Command::new(&path)
            .spawn()
            .map_err(|_| "Das Setup konnte nicht gestartet werden.".to_string())?;
        tokio::time::sleep(Duration::from_millis(1500)).await;
        app.exit(0);
    }
    #[cfg(not(windows))]
    {
        // Das Setup ist ein Windows-Programm; auf anderen Systemen nur herunterladen
        let _ = &path;
        emit(&app, "done", 0, None);
    }
    Ok(())
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![start])
        .run(tauri::generate_context!())
        .expect("Downloader konnte nicht starten");
}
