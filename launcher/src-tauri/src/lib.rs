//! Banana Client Launcher – Hauptprogramm (Rust + Tauri).
//! Die Oberfläche ruft alles über einen einzigen Befehl `call(channel, args)` auf.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
pub mod accounts;
pub mod auth;
pub mod content;
pub mod error;
pub mod http;
pub mod install;
pub mod java;
pub mod launch;
pub mod maven;
pub mod paths;
pub mod platform;
pub mod profiles;
pub mod rules;
pub mod skins;
pub mod store;
pub mod versions;
pub mod video;
pub mod importer;
pub mod badges;
pub mod shared_settings;
pub mod sky;
pub mod lyrics;

#[cfg(test)]
mod tests;

use error::{Error, Res};
use install::Progress;
use serde_json::{json, Map, Value};
use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::{Arc, Mutex, OnceLock};
use tauri::{AppHandle, Emitter, Manager, WebviewUrl, WebviewWindowBuilder};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_opener::OpenerExt;

static APP: OnceLock<AppHandle> = OnceLock::new();
const MAX_LOG_LINES: usize = 20_000;
const BUILD_CONFIG: &str = include_str!("../../build-config.json");

fn app() -> &'static AppHandle {
    APP.get().expect("App nicht gestartet")
}

fn emit(event: &str, payload: Value) {
    if let Some(a) = APP.get() {
        let _ = a.emit(event, payload);
    }
}

fn toast(kind: &str, text: impl Into<String>) {
    emit("toast", json!({ "type": kind, "text": text.into() }));
}

// ---------- Einstellungen ----------
fn default_settings() -> Map<String, Value> {
    json!({
        "azureClientId": "", "curseforgeApiKey": "", "badgeServer": "", "badgeKey": "", "memoryMb": 4096, "openLogsOnLaunch": true,
        "minimizeOnLaunch": false, "clientJarPath": "", "javaPath": "", "showSnapshots": false,
        "selectedProfile": null, "language": null, "gameLanguage": true, "shareGameSettings": true, "theme": "banane", "fastStart": true, "sky": "", "lyrics": true,
    })
    .as_object()
    .cloned()
    .unwrap()
}

fn build_config() -> Value {
    serde_json::from_str(BUILD_CONFIG).unwrap_or(json!({}))
}

fn settings_file() -> PathBuf {
    paths::launcher(&["settings.json"])
}

fn stored_settings() -> Map<String, Value> {
    let mut s = default_settings();
    if let Some(Value::Object(file)) = store::read_json::<Value>(&settings_file()) {
        for (k, v) in file {
            if s.contains_key(&k) {
                s.insert(k, v);
            }
        }
    }
    s
}

pub fn get_settings() -> Value {
    let mut s = stored_settings();
    let lang = s.get("language").and_then(Value::as_str).unwrap_or("");
    if lang != "de" && lang != "en" {
        // Banana Client startet immer auf Englisch; Deutsch lässt sich in den Einstellungen wählen
        s.insert("language".into(), json!("en"));
    }
    let b = build_config();
    for (key, flag) in [("azureClientId", "azureFromBuild"), ("curseforgeApiKey", "curseforgeFromBuild"), ("badgeServer", "badgeFromBuild")] {
        let empty = s.get(key).and_then(Value::as_str).map(str::is_empty).unwrap_or(true);
        if let Some(v) = b.get(key).and_then(Value::as_str).filter(|v| !v.is_empty()) {
            if empty {
                s.insert(key.into(), json!(v));
                s.insert(flag.into(), json!(true));
            }
        }
    }
    Value::Object(s)
}

fn set_settings(changes: &Value) -> Res<Value> {
    let mut next = stored_settings();
    if let Some(c) = changes.as_object() {
        for (k, v) in c {
            if next.contains_key(k) {
                next.insert(k.clone(), v.clone());
            }
        }
    }
    let mem = next.get("memoryMb").map(profiles::clamp_mem).unwrap_or(4096);
    next.insert("memoryMb".into(), json!(mem));
    for k in ["azureClientId", "curseforgeApiKey", "badgeServer", "badgeKey"] {
        let v = next.get(k).and_then(Value::as_str).unwrap_or("").trim().to_string();
        next.insert(k.into(), json!(v));
    }
    store::write_json(&settings_file(), &next)?;
    Ok(get_settings())
}

fn setting_str(key: &str) -> String {
    get_settings().get(key).and_then(Value::as_str).unwrap_or("").to_string()
}

// ---------- Client-Mod ----------
/// Sucht die Client-Mod für eine Minecraft-Version: eigene Datei aus den Einstellungen,
/// sonst `resources/bananeclient-<version>.jar` neben dem Programm.
fn client_jar_for(mc: &str) -> Option<PathBuf> {
    let custom = setting_str("clientJarPath");
    if !custom.is_empty() && PathBuf::from(&custom).exists() {
        return Some(PathBuf::from(custom));
    }
    let name = format!("bananeclient-{mc}.jar");
    let mut candidates = Vec::new();
    if let Ok(dir) = app().path().resource_dir() {
        candidates.push(dir.join("resources").join(&name));
    }
    candidates.push(PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("..").join("resources").join(&name));
    candidates.into_iter().find(|c| c.exists())
}

/// Zusatz-Mods für eine Minecraft-Version: alle .jar in `resources/extra-mods/<version>/`.
fn extra_mods_for(mc: &str) -> Vec<PathBuf> {
    let mut dirs = Vec::new();
    if let Ok(dir) = app().path().resource_dir() {
        dirs.push(dir.join("resources").join("extra-mods").join(mc));
    }
    dirs.push(PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("..").join("resources").join("extra-mods").join(mc));
    let Some(dir) = dirs.into_iter().find(|d| d.is_dir()) else { return Vec::new() };
    let mut jars: Vec<PathBuf> = std::fs::read_dir(dir)
        .map(|rd| rd.flatten().map(|e| e.path()).filter(|p| p.extension().is_some_and(|x| x == "jar")).collect())
        .unwrap_or_default();
    jars.sort();
    jars
}

fn client_jars() -> Value {
    let mut m = Map::new();
    for v in content::CLIENT_MOD_VERSIONS {
        m.insert(v.into(), json!(client_jar_for(v).map(|p| p.to_string_lossy().into_owned())));
    }
    Value::Object(m)
}

fn progress_for(task_id: String) -> Progress {
    Arc::new(move |text: &str, done: usize, total: usize| {
        emit("task:progress", json!({ "taskId": task_id, "text": text, "done": done, "total": total }));
    })
}

fn task_done(task_id: &str) {
    emit("task:progress", json!({ "taskId": task_id, "done": true }));
}

fn apply_profile_language(p: &profiles::Profile) {
    let s = get_settings();
    let code = s["language"].as_str().unwrap_or("en");
    let mc = if code == "en" { "en_us" } else { "de_de" };
    let _ = content::write_language(p, code, mc, s["gameLanguage"].as_bool().unwrap_or(true));
}

/// Bringt Client-Mod, Sprache und VulkanMod eines Profils auf den aktuellen Stand. Fehler nur als Hinweis.
async fn sync_profile(profile_id: &str, progress: &Progress) {
    let Ok(p) = profiles::get(profile_id) else { return };
    if get_settings()["shareGameSettings"].as_bool().unwrap_or(true) {
        if let Err(e) = shared_settings::pull(&p) {
            toast("warn", format!("Gemeinsame Einstellungen konnten nicht übernommen werden: {}", e.message));
        }
    }
    apply_profile_language(&p);
    match content::ensure_client_mod(&p, client_jar_for(&p.mc_version), progress).await {
        Ok(Some(w)) => toast("warn", w),
        Ok(None) => {}
        Err(e) => toast("warn", format!("Banana-Client-Mod konnte nicht eingebunden werden: {}", e.message)),
    }
    let _ = content::write_badge_server(&p, badges::clean_server(&setting_str("badgeServer")).as_deref().unwrap_or(""));
    if let Err(e) = content::sync_extra_mods(&p, &extra_mods_for(&p.mc_version)) {
        toast("warn", format!("Zusatz-Mods konnten nicht eingebunden werden: {}", e.message));
    }
    if get_settings()["fastStart"].as_bool().unwrap_or(true) {
        if let Ok(added) = content::ensure_fast_mods(&p, progress).await {
            if !added.is_empty() {
                toast("ok", format!("Schnellstart: {} hinzugefügt", added.join(", ")));
            }
        }
    }
    if let Err(e) = sync_sky(&p, progress).await {
        toast("warn", format!("Eigener Himmel konnte nicht eingerichtet werden: {}", e.message));
    }
    match content::sync_vulkan(&p, progress).await {
        Ok(Some(w)) => toast("warn", w),
        Ok(None) => {}
        Err(e) => toast("warn", format!("VulkanMod konnte nicht eingerichtet werden: {}", e.message)),
    }
}

// ---------- Eigener Himmel ----------
/// Kleinste Fabric-Loader-Version, die die Himmels-Mod braucht (aus ihrer fabric.mod.json).
fn sky_loader_min(mc: &str) -> &'static str {
    if mc.starts_with("26.") { "0.20.1" } else if sky::legacy(mc) { "0.14.0" } else { "0.17.2" }
}

fn version_lt(a: &str, b: &str) -> bool {
    let parse = |s: &str| s.split(|c: char| !c.is_ascii_digit()).filter(|x| !x.is_empty()).map(|x| x.parse::<u64>().unwrap_or(0)).collect::<Vec<_>>();
    parse(a) < parse(b)
}

/// Himmel ins Profil legen (Zusatz-Mod mit allen Himmeln) oder entfernen, die Himmels-Mod einmalig dazuholen.
async fn sync_sky(p: &profiles::Profile, progress: &Progress) -> Res<()> {
    let dir = profiles::game_dir(p);
    let selected = setting_str("sky");
    let wanted = !selected.is_empty() && p.loader == "fabric" && !p.vulkan && sky::list().iter().any(|s| s.id == selected);
    if !wanted {
        sky::sync_profile(&dir, &sky::dir(), "", &p.mc_version)?;
        return Ok(());
    }
    // Himmels-Mod: Nuit ab 1.21, FabricSkyBoxes für 1.20.1 (gleiches Modrinth-Projekt). Nur einmal je Version versuchen.
    let tried_file = paths::cache(&["sky-mods.json"]);
    let mut tried: Map<String, Value> = store::read_json::<Value>(&tried_file).and_then(|v| v.as_object().cloned()).unwrap_or_default();
    let key = format!("{}:{}", p.id, p.mc_version);
    if tried.get(&key).and_then(Value::as_bool) != Some(false) {
        let ok = content::ensure_project(p, "nuit", "YBz7DOs8", &["nuit", "fabricskyboxes"], progress).await.is_ok();
        tried.insert(key, json!(ok));
        let _ = store::write_json(&tried_file, &Value::Object(tried));
        if !ok {
            toast("warn", format!("Für Minecraft {} gibt es noch keine Himmels-Mod. Dein Himmel erscheint, sobald es eine gibt.", p.mc_version));
            return Ok(());
        }
        // Zu alter Fabric Loader würde den Start verhindern: dann auf den neuesten stellen
        let min = sky_loader_min(&p.mc_version);
        let current = p.loader_version.clone().unwrap_or_default();
        if current.is_empty() || version_lt(&current, min) {
            if let Ok(latest) = versions::latest_fabric_loader(&p.mc_version).await {
                let _ = profiles::update(&p.id, &json!({ "loaderVersion": latest }));
            }
        }
    }
    sky::sync_profile(&dir, &sky::dir(), &selected, &p.mc_version)?;
    Ok(())
}

/// Vorschaubild eines Himmels (wird einmal erzeugt und gespeichert).
fn sky_thumb(s: &sky::Sky) -> Option<String> {
    use base64::Engine;
    let base = sky::dir();
    let thumb = base.join(&s.id).join("thumb.png");
    if !thumb.exists() {
        let first = sky::frames_of(&base, s).into_iter().next()?;
        let img = sky::decode_image(&std::fs::read(first).ok()?).ok()?;
        let data = sky::preview_base64(&img, 300).ok()?;
        let raw = base64::engine::general_purpose::STANDARD.decode(data.split(',').next_back()?).ok()?;
        std::fs::write(&thumb, raw).ok()?;
    }
    let bytes = std::fs::read(&thumb).ok()?;
    Some(format!("data:image/png;base64,{}", base64::engine::general_purpose::STANDARD.encode(bytes)))
}

fn sky_state() -> Value {
    let skies: Vec<Value> = sky::list()
        .iter()
        .map(|s| json!({ "id": s.id, "name": s.name, "animated": s.animated, "frames": s.frame_ms.len(), "preset": s.preset, "preview": sky_thumb(s) }))
        .collect();
    json!({ "selected": setting_str("sky"), "skies": skies })
}

fn select_sky(id: &str) -> Res<Value> {
    set_settings(&json!({ "sky": id }))?;
    Ok(sky_state())
}

fn file_stem(path: &std::path::Path) -> String {
    path.file_stem().map(|s| s.to_string_lossy().chars().take(40).collect()).unwrap_or_else(|| "Himmel".into())
}

// ---------- Songtexte ----------
fn lyrics_tracker() -> &'static Mutex<lyrics::Tracker> {
    static T: OnceLock<Mutex<lyrics::Tracker>> = OnceLock::new();
    T.get_or_init(|| Mutex::new(lyrics::Tracker::default()))
}

/// Läuft im Hintergrund: solange ein Spiel läuft, alle 1,5 Sekunden das laufende Lied abfragen und den Songtext ins Spiel legen.
async fn lyrics_loop() {
    loop {
        tokio::time::sleep(std::time::Duration::from_millis(1500)).await;
        if !get_settings()["lyrics"].as_bool().unwrap_or(true) {
            lyrics::stop_watcher();
            continue;
        }
        // Nur Profile, in denen das Modul „Songtexte“ an ist (die Mod legt dann config/bananeclient-lyrics-on an)
        let profiles: Vec<String> = runs()
            .lock()
            .unwrap()
            .values()
            .filter(|r| r.state == "running")
            .map(|r| r.profile_id.clone())
            .filter(|id| profiles::get(id).map(|p| profiles::game_dir(&p).join("config").join("bananeclient-lyrics-on").exists()).unwrap_or(false))
            .collect();
        if profiles.is_empty() {
            lyrics::stop_watcher();
            continue;
        }
        let player = tokio::task::spawn_blocking(lyrics::query_player).await.unwrap_or(lyrics::Player::Off);
        let now = lyrics::now_ms();
        let new_song = lyrics_tracker().lock().unwrap().update(&player, now);
        if new_song {
            let (artist, title) = {
                let t = lyrics_tracker().lock().unwrap();
                (t.artist.clone(), t.title.clone())
            };
            if let Ok((lines, synced)) = lyrics::fetch(&artist, &title).await {
                let mut t = lyrics_tracker().lock().unwrap();
                if t.artist == artist && t.title == title {
                    t.lines = lines;
                    t.synced = synced;
                }
            }
        }
        let data = lyrics_tracker().lock().unwrap().to_json(lyrics::now_ms());
        for id in profiles {
            if let Ok(p) = profiles::get(&id) {
                let _ = lyrics::write_for_game(&profiles::game_dir(&p), &data);
            }
        }
    }
}

// ---------- Fenster ----------
fn create_main_window(app: &AppHandle) -> tauri::Result<()> {
    WebviewWindowBuilder::new(app, "main", WebviewUrl::App("ui/index.html".into()))
        .title("Banana Client Launcher")
        .inner_size(1200.0, 760.0)
        .min_inner_size(980.0, 640.0)
        .decorations(false)
        .background_color(tauri::window::Color(12, 12, 17, 255))
        .on_navigation(guard_navigation)
        .build()?;
    Ok(())
}

/// Externe Links im Browser öffnen, niemals im Launcher-Fenster.
fn guard_navigation(url: &url::Url) -> bool {
    let local = matches!(url.scheme(), "tauri" | "asset") || url.host_str() == Some("tauri.localhost") || url.host_str() == Some("localhost");
    if !local && url.scheme() == "https" {
        if let Some(a) = APP.get() {
            let _ = a.opener().open_url(url.as_str(), None::<&str>);
        }
    }
    local
}

// ---------- Microsoft-Anmeldung ----------
async fn microsoft_login() -> Res<auth::McAccount> {
    let client_id = setting_str("azureClientId");
    if client_id.is_empty() {
        crate::bail!("Bitte zuerst in den Einstellungen deine Azure-App-ID eintragen (siehe Anleitung).");
    }
    let pkce = Arc::new(auth::create_pkce());
    let (tx, rx) = tokio::sync::oneshot::channel::<Res<String>>();
    let tx = Arc::new(Mutex::new(Some(tx)));
    if let Some(old) = app().get_webview_window("msauth") {
        let _ = old.destroy();
    }
    let url = url::Url::parse(&auth::authorize_url(&client_id, &pkce)).map_err(|e| Error::new(e.to_string()))?;
    let (pk, tx_nav) = (pkce.clone(), tx.clone());
    let lang = get_settings()["language"].as_str().unwrap_or("de").to_string();
    let win = WebviewWindowBuilder::new(app(), "msauth", WebviewUrl::External(url))
        .title(if lang == "en" { "Sign in with Microsoft" } else { "Mit Microsoft anmelden" })
        .inner_size(520.0, 700.0)
        .incognito(true)
        .on_navigation(move |u| {
            match auth::parse_redirect(u.as_str(), &pk) {
                None => true,
                Some(r) => {
                    if let Some(t) = tx_nav.lock().unwrap().take() {
                        let _ = t.send(match r {
                            auth::Redirect::Code(c) => Ok(c),
                            auth::Redirect::Failed(e) => Err(Error::new(e)),
                        });
                    }
                    if let Some(w) = APP.get().and_then(|a| a.get_webview_window("msauth")) {
                        let _ = w.close();
                    }
                    false
                }
            }
        })
        .build()?;
    let tx_close = tx.clone();
    win.on_window_event(move |e| {
        if matches!(e, tauri::WindowEvent::Destroyed) {
            if let Some(t) = tx_close.lock().unwrap().take() {
                let _ = t.send(Err(Error::new("Anmeldung abgebrochen")));
            }
        }
    });
    let code = rx.await.map_err(|_| Error::new("Anmeldung abgebrochen"))??;
    auth::finish_login(&client_id, &code, &pkce).await
}

// ---------- Video-Fenster ----------
/// Öffnet (oder wiederverwendet) das kleine Video-Fenster oben rechts, immer im Vordergrund.
fn open_video_window(target: &str) -> Res<()> {
    let url = url::Url::parse(target).map_err(|e| Error::new(e.to_string()))?;
    if let Some(w) = app().get_webview_window("video") {
        w.navigate(url)?;
        let _ = w.unminimize();
        let _ = w.show();
        return Ok(());
    }
    let win = WebviewWindowBuilder::new(app(), "video", WebviewUrl::External(url))
        .title("Banana Video")
        .inner_size(480.0, 300.0)
        .min_inner_size(240.0, 160.0)
        .always_on_top(true)
        .resizable(true)
        .focused(false)
        .build()?;
    // oben rechts auf dem Bildschirm, auf dem das Fenster gelandet ist
    if let (Ok(Some(m)), Ok(size)) = (win.current_monitor(), win.outer_size()) {
        let (mp, ms) = (m.position(), m.size());
        let x = mp.x + ms.width as i32 - size.width as i32 - 24;
        let y = mp.y + 48;
        let _ = win.set_position(tauri::PhysicalPosition::new(x, y));
    }
    Ok(())
}

// ---------- Laufende Spiele und Log-Fenster ----------
struct Run {
    id: String,
    profile_id: String,
    profile_name: String,
    lines: Vec<Value>,
    state: String,
    code: Option<i32>,
    started: i64,
    killed: bool,
    kill: Option<tokio::sync::oneshot::Sender<()>>,
}

fn runs() -> &'static Mutex<HashMap<String, Run>> {
    static R: OnceLock<Mutex<HashMap<String, Run>>> = OnceLock::new();
    R.get_or_init(|| Mutex::new(HashMap::new()))
}

fn launching() -> &'static Mutex<HashSet<String>> {
    static L: OnceLock<Mutex<HashSet<String>>> = OnceLock::new();
    L.get_or_init(|| Mutex::new(HashSet::new()))
}

fn run_state(r: &Run) -> Value {
    json!({ "runId": r.id, "profileId": r.profile_id, "profileName": r.profile_name, "state": r.state, "code": r.code, "started": r.started })
}

fn open_log_window(run_id: &str) -> Res<()> {
    let label = format!("logs-{run_id}");
    if let Some(w) = app().get_webview_window(&label) {
        let _ = w.unminimize();
        let _ = w.show();
        let _ = w.set_focus();
        return Ok(());
    }
    let name = runs().lock().unwrap().get(run_id).map(|r| r.profile_name.clone());
    let Some(name) = name else { return Ok(()) };
    WebviewWindowBuilder::new(app(), label, WebviewUrl::App("ui/logs.html".into()))
        .title(format!("Logs – {name}"))
        .inner_size(980.0, 620.0)
        .min_inner_size(640.0, 360.0)
        .decorations(false)
        .background_color(tauri::window::Color(12, 12, 17, 255))
        .on_navigation(guard_navigation)
        .build()?;
    Ok(())
}

fn push_log(run_id: &str, line: String, stream: &str) {
    let entry = json!({ "line": line, "stream": stream, "t": profiles::now_ms() });
    {
        let mut all = runs().lock().unwrap();
        let Some(r) = all.get_mut(run_id) else { return };
        r.lines.push(entry.clone());
        if r.lines.len() > MAX_LOG_LINES {
            let extra = r.lines.len() - MAX_LOG_LINES;
            r.lines.drain(0..extra);
        }
    }
    let mut payload = entry;
    payload["runId"] = json!(run_id);
    emit("log:line", payload);
}

fn emit_run_state(run_id: &str) {
    let st = runs().lock().unwrap().get(run_id).map(run_state);
    if let Some(st) = st {
        emit("game:state", st.clone());
        emit("log:state", st);
    }
}

async fn start_game(profile_id: String) -> Res<Value> {
    if !launching().lock().unwrap().insert(profile_id.clone()) {
        crate::bail!("Dieses Profil wird bereits gestartet");
    }
    let task_id = format!("launch-{profile_id}");
    let pid = profile_id.clone();
    let tid = task_id.clone();
    let progress: Progress = Arc::new(move |text: &str, done: usize, total: usize| {
        emit("task:progress", json!({ "taskId": tid, "profileId": pid, "text": text, "done": done, "total": total }));
    });
    let result = start_game_inner(&profile_id, progress).await;
    launching().lock().unwrap().remove(&profile_id);
    emit("task:progress", json!({ "taskId": task_id, "profileId": profile_id, "done": true }));
    result
}

async fn start_game_inner(profile_id: &str, progress: Progress) -> Res<Value> {
    let s = get_settings();
    let profile = profiles::get(profile_id)?;
    progress("Anmeldung wird geprüft", 0, 1);
    let launch_auth = accounts::get_launch_auth(s["azureClientId"].as_str().unwrap_or("")).await?;
    emit("accounts:changed", accounts::list());
    sync_profile(profile_id, &progress).await;

    let run_id = format!("{:012x}", rand::random::<u64>() & 0xffff_ffff_ffff);
    runs().lock().unwrap().insert(
        run_id.clone(),
        Run {
            id: run_id.clone(),
            profile_id: profile_id.into(),
            profile_name: profile.name.clone(),
            lines: vec![],
            state: "starting".into(),
            code: None,
            started: profiles::now_ms(),
            killed: false,
            kill: None,
        },
    );
    if s["openLogsOnLaunch"].as_bool().unwrap_or(true) {
        let _ = open_log_window(&run_id);
    }
    let (rid_log, rid_exit) = (run_id.clone(), run_id.clone());
    let pid_exit = profile_id.to_string();
    let share_settings = s["shareGameSettings"].as_bool().unwrap_or(true);
    let hooks = launch::Hooks {
        progress: progress.clone(),
        log: Arc::new(move |line, stream| push_log(&rid_log, line, stream)),
        exit: Box::new(move |code| {
            let killed = {
                let mut all = runs().lock().unwrap();
                let Some(r) = all.get_mut(&rid_exit) else { return };
                r.state = "exited".into();
                r.code = code;
                r.kill = None;
                r.killed
            };
            let shown = code.map(|c| c.to_string()).unwrap_or_else(|| "–".into());
            push_log(&rid_exit, format!("[Launcher] Minecraft wurde beendet (Code {shown})"), "launcher");
            if share_settings {
                if let Ok(p) = profiles::get(&pid_exit) {
                    match shared_settings::push(&p) {
                        Ok(()) => push_log(&rid_exit, "[Launcher] Spiel-Einstellungen für alle Profile gespeichert".into(), "launcher"),
                        Err(e) => push_log(&rid_exit, format!("[Launcher] Gemeinsame Einstellungen nicht gespeichert: {}", e.message), "launcher"),
                    }
                }
            }
            emit_run_state(&rid_exit);
            if let Some(w) = APP.get().and_then(|a| a.get_webview_window("main")) {
                if w.is_minimized().unwrap_or(false) {
                    let _ = w.unminimize();
                }
            }
            if let Some(c) = code.filter(|c| *c != 0) {
                if !killed {
                    toast("error", format!("Minecraft ist mit Code {c} abgestürzt. Details im Log-Fenster."));
                    let id = rid_exit.clone();
                    let _ = app().run_on_main_thread(move || {
                        let _ = open_log_window(&id);
                    });
                }
            }
        }),
        java_override: s["javaPath"].as_str().map(String::from),
        fast_start: s["fastStart"].as_bool().unwrap_or(true),
    };
    match launch::launch(profile_id, launch_auth, hooks).await {
        Ok(kill) => {
            if let Some(r) = runs().lock().unwrap().get_mut(&run_id) {
                r.kill = Some(kill);
                if r.state == "starting" {
                    r.state = "running".into();
                }
            }
            emit_run_state(&run_id);
            if s["minimizeOnLaunch"].as_bool().unwrap_or(false) {
                if let Some(w) = app().get_webview_window("main") {
                    let _ = w.minimize();
                }
            }
            let st = runs().lock().unwrap().get(&run_id).map(run_state).unwrap_or(Value::Null);
            Ok(st)
        }
        Err(e) => {
            if let Some(r) = runs().lock().unwrap().get_mut(&run_id) {
                r.state = "exited".into();
                r.code = Some(-1);
            }
            push_log(&run_id, format!("[Launcher] Fehler: {}", e.message), "launcher");
            emit_run_state(&run_id);
            Err(e)
        }
    }
}

// ---------- Dateien und Dialoge ----------
async fn pick_file(title: &str, filter: Option<(&str, &[&str])>) -> Option<PathBuf> {
    let (tx, rx) = tokio::sync::oneshot::channel();
    let mut d = app().dialog().file().set_title(title);
    if let Some((name, ext)) = filter {
        d = d.add_filter(name, ext);
    }
    if let Some(w) = app().get_webview_window("main") {
        d = d.set_parent(&w);
    }
    d.pick_file(move |f| {
        let _ = tx.send(f.and_then(|p| p.into_path().ok()));
    });
    rx.await.ok().flatten()
}

fn open_path(p: PathBuf) -> Res<Value> {
    std::fs::create_dir_all(&p)?;
    app().opener().open_path(p.to_string_lossy(), None::<&str>).map_err(|e| Error::new(e.to_string()))?;
    Ok(json!(""))
}

fn modpack_result(p: profiles::Profile, skipped: Vec<String>) -> Value {
    json!({ "profile": p, "skipped": skipped })
}

async fn after_new_profile(id: &str, task: &str) -> Res<()> {
    set_settings(&json!({ "selectedProfile": id }))?;
    sync_profile(id, &progress_for(task.into())).await;
    // Hinweis, wenn Banana Client in dieses Profil nicht passt (z. B. Forge oder andere Minecraft-Version)
    if let Ok(p) = profiles::get(id) {
        if !content::client_mod_fits(&p) {
            let what = if p.loader == "fabric" { format!("Minecraft {}", p.mc_version) } else { format!("{} {}", p.loader, p.mc_version) };
            toast("warn", format!("Banana Client gibt es nur für Fabric 1.20.1, 1.21.11 und 26.4. Dieses Modpack ist für {what}, darum ist die Banana-Client-Mod dort nicht drin."));
        }
    }
    Ok(())
}

// ---------- Skins ----------
async fn skin_auth() -> Res<accounts::LaunchAuth> {
    let s = get_settings();
    let a = accounts::get_launch_auth(s["azureClientId"].as_str().unwrap_or("")).await?;
    emit("accounts:changed", accounts::list());
    Ok(a)
}

fn selected_account() -> Option<String> {
    accounts::list()["selected"].as_str().map(String::from)
}

// ---------- Befehle der Oberfläche ----------
fn arg(a: &[Value], i: usize) -> Value {
    a.get(i).cloned().unwrap_or(Value::Null)
}
fn arg_s(a: &[Value], i: usize) -> String {
    match a.get(i) {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

async fn dispatch(channel: &str, a: Vec<Value>) -> Res<Value> {
    Ok(match channel {
        "app:info" => {
            let jars = client_jars();
            let first = jars.as_object().and_then(|m| m.values().find(|v| !v.is_null()).cloned()).unwrap_or(Value::Null);
            json!({
                "version": env!("CARGO_PKG_VERSION"),
                "dataDir": paths::root(),
                "platform": match platform::os_name() { "windows" => "win32", "osx" => "darwin", _ => "linux" },
                "clientJar": first,
                "clientJars": jars,
                "clientModVersions": content::CLIENT_MOD_VERSIONS,
                "encryption": accounts::encryption_available(),
            })
        }
        "settings:get" => get_settings(),
        "settings:set" => set_settings(&arg(&a, 0))?,

        "accounts:list" => accounts::list(),
        "accounts:add" => {
            let acc = microsoft_login().await?;
            let r = accounts::upsert(&acc)?;
            emit("accounts:changed", r.clone());
            r
        }
        "accounts:select" => {
            let r = accounts::select(&arg_s(&a, 0))?;
            emit("accounts:changed", r.clone());
            r
        }
        "accounts:remove" => {
            let r = accounts::remove(&arg_s(&a, 0))?;
            emit("accounts:changed", r.clone());
            r
        }

        "versions:list" => versions::list_versions(arg(&a, 0)["snapshots"].as_bool().unwrap_or(false)).await?,
        "fabric:loaders" => versions::get_fabric_loaders(&arg_s(&a, 0)).await?,
        "fabric:supports" => json!(versions::supports_fabric(&arg_s(&a, 0)).await),
        "vulkan:builtin" => json!(content::vulkan_builtin(&arg_s(&a, 0))),

        "profiles:list" => serde_json::to_value(profiles::list())?,
        "profiles:create" => {
            let mut input = arg(&a, 0);
            if input["memoryMb"].is_null() {
                input["memoryMb"] = get_settings()["memoryMb"].clone();
            }
            let p = profiles::create(&input)?;
            let task = format!("create-{}", p.id);
            set_settings(&json!({ "selectedProfile": p.id }))?;
            let mut recommended = Value::Null;
            if arg(&a, 1)["recommended"].as_bool().unwrap_or(false) && p.loader == "fabric" {
                recommended = content::install_recommended(&p.id, &progress_for(task.clone())).await?;
            }
            sync_profile(&p.id, &progress_for(task.clone())).await;
            task_done(&task);
            json!({ "profile": profiles::get(&p.id)?, "recommended": recommended })
        }
        "profiles:update" => {
            let id = arg_s(&a, 0);
            profiles::update(&id, &arg(&a, 1))?;
            let task = format!("update-{id}");
            sync_profile(&id, &progress_for(task.clone())).await;
            task_done(&task);
            serde_json::to_value(profiles::get(&id)?)?
        }
        "profiles:delete" => {
            profiles::remove(&arg_s(&a, 0), arg(&a, 1).as_bool().unwrap_or(false))?;
            Value::Null
        }
        "profiles:duplicate" => serde_json::to_value(profiles::duplicate(&arg_s(&a, 0))?)?,
        "profiles:openFolder" => {
            let base = profiles::game_dir(&profiles::get(&arg_s(&a, 0))?);
            let sub = content::folder_name(&arg_s(&a, 1));
            open_path(match sub {
                Some(s) => base.join(s),
                None => base,
            })?
        }

        "content:list" => content::list_content(&arg_s(&a, 0), &arg_s(&a, 1))?,
        "content:toggle" => {
            content::toggle_content(&arg_s(&a, 0), &arg_s(&a, 1), &arg_s(&a, 2))?;
            Value::Null
        }
        "content:remove" => {
            content::remove_content(&arg_s(&a, 0), &arg_s(&a, 1), &arg_s(&a, 2))?;
            Value::Null
        }
        "content:worlds" => content::list_worlds(&arg_s(&a, 0))?,
        "content:copyDatapack" => {
            content::copy_datapack_to_world(&arg_s(&a, 0), &arg_s(&a, 1), &arg_s(&a, 2))?;
            Value::Null
        }
        "content:installed" => json!(content::installed_projects(&profiles::get(&arg_s(&a, 0))?).into_iter().collect::<Vec<_>>()),

        "browse:search" => {
            if arg_s(&a, 0) == "curseforge" {
                content::curseforge_search(&arg(&a, 1), &setting_str("curseforgeApiKey")).await?
            } else {
                content::modrinth_search(&arg(&a, 1)).await?
            }
        }
        "browse:install" => {
            let (source, id, kind, profile) = (arg_s(&a, 0), arg_s(&a, 1), arg_s(&a, 2), arg_s(&a, 3));
            let task = format!("install-{source}-{id}");
            let pr = progress_for(task.clone());
            let r = if source == "curseforge" {
                content::curseforge_install(&id, &kind, &profile, &setting_str("curseforgeApiKey"), &pr).await
            } else {
                content::modrinth_install(&id, &kind, &profile, &pr).await
            };
            task_done(&task);
            // Neue Mods könnten mit VulkanMod kollidieren
            if r.is_ok() && kind == "mod" {
                if let Ok(p) = profiles::get(&profile) {
                    let _ = content::sync_vulkan(&p, &pr).await;
                }
            }
            json!(r?)
        }
        "browse:installModpack" => {
            let (source, id) = (arg_s(&a, 0), arg_s(&a, 1));
            let task = format!("modpack-{source}-{id}");
            let pr = progress_for(task.clone());
            let r = if source == "curseforge" {
                content::install_curseforge_modpack(&id, &setting_str("curseforgeApiKey"), &pr).await
            } else {
                content::install_modrinth_modpack(&id, &pr).await.map(|p| (p, vec![]))
            };
            let out = match r {
                Ok((p, skipped)) => {
                    after_new_profile(&p.id, &task).await?;
                    Ok(modpack_result(p, skipped))
                }
                Err(e) => Err(e),
            };
            task_done(&task);
            out?
        }
        "badges:list" => {
            let server = badges::clean_server(&setting_str("badgeServer")).ok_or_else(|| Error::new("Kein Badge-Server eingetragen"))?;
            let auth = skin_auth().await?;
            badges::list(&server, &auth, &setting_str("badgeKey")).await?
        }
        "badges:set" => {
            let server = badges::clean_server(&setting_str("badgeServer")).ok_or_else(|| Error::new("Kein Badge-Server eingetragen"))?;
            let auth = skin_auth().await?;
            badges::set_role(&server, &auth, &setting_str("badgeKey"), &arg_s(&a, 0), &arg_s(&a, 1)).await?
        }
        "import:scan" => {
            let list = tokio::task::spawn_blocking(importer::scan).await.map_err(|e| Error::new(e.to_string()))?;
            serde_json::to_value(list)?
        }
        "import:run" => {
            let id = arg_s(&a, 0);
            let name = arg_s(&a, 1);
            let mc = arg_s(&a, 2);
            let task = "launcher-import".to_string();
            let pr = progress_for(task.clone());
            pr("Inhalte werden übernommen", 0, 1);
            let out = tokio::task::spawn_blocking(move || {
                let src = importer::scan().into_iter().find(|s| s.id == id)
                    .ok_or_else(|| Error::new("Dieses Profil wurde nicht mehr gefunden"))?;
                let mc = if mc.is_empty() { src.mc_version.clone().unwrap_or_default() } else { mc };
                importer::import(&src, &name, &mc)
            }).await.map_err(|e| Error::new(e.to_string()))?;
            let res = match out {
                Ok((p, summary)) => {
                    after_new_profile(&p.id, &task).await?;
                    Ok(json!({ "profile": p, "summary": summary }))
                }
                Err(e) => Err(e),
            };
            task_done(&task);
            res?
        }
        "modpack:importFile" => {
            let title = if setting_str("language") == "en" { "Import modpack" } else { "Modpack importieren" };
            let Some(file) = pick_file(title, Some(("Modpacks", &["mrpack", "zip"]))).await else { return Ok(Value::Null) };
            let task = "modpack-import".to_string();
            let pr = progress_for(task.clone());
            let is_mrpack = file.extension().map(|e| e == "mrpack").unwrap_or(false);
            let r = if is_mrpack {
                content::import_mrpack(&file, &pr, None).await.map(|p| (p, vec![]))
            } else {
                content::import_curseforge_zip(&file, &setting_str("curseforgeApiKey"), &pr, None).await
            };
            let out = match r {
                Ok((p, skipped)) => {
                    after_new_profile(&p.id, &task).await?;
                    Ok(modpack_result(p, skipped))
                }
                Err(e) => Err(e),
            };
            task_done(&task);
            out?
        }
        "skins:list" => skins::list(selected_account().as_deref()),
        "skins:pick" => {
            let title = if setting_str("language") == "en" { "Choose skin" } else { "Skin wählen" };
            match pick_file(title, Some(("PNG", &["png"][..]))).await {
                Some(f) => {
                    let mut v = skins::preview_file(&f)?;
                    v["path"] = json!(f.to_string_lossy());
                    v
                }
                None => Value::Null,
            }
        }
        "skins:add" => skins::add_file(std::path::Path::new(&arg_s(&a, 0)), &arg_s(&a, 1), &arg_s(&a, 2))?,
        "skins:update" => {
            let ch = arg(&a, 1);
            skins::update(&arg_s(&a, 0), ch["name"].as_str(), ch["variant"].as_str())?
        }
        "skins:remove" => {
            skins::remove(&arg_s(&a, 0))?;
            json!(true)
        }
        "skins:fromPlayer" => skins::from_player(&arg_s(&a, 0)).await?,
        "skins:profile" => {
            let au = skin_auth().await?;
            skins::profile(&au.uuid, &au.access_token).await?
        }
        "skins:apply" => {
            let au = skin_auth().await?;
            skins::apply(&au.uuid, &au.access_token, &arg_s(&a, 0)).await?
        }
        "skins:reset" => {
            let au = skin_auth().await?;
            skins::reset(&au.uuid, &au.access_token).await?
        }
        "skins:cape" => {
            let au = skin_auth().await?;
            let cape = arg(&a, 0);
            skins::set_cape(&au.uuid, &au.access_token, cape.as_str()).await?
        }
        "skins:saveCurrent" => {
            let au = skin_auth().await?;
            skins::save_current(&au.uuid, &au.access_token).await?
        }

        "dialog:pickFile" => {
            let jar = arg_s(&a, 0) == "jar";
            let title = if setting_str("language") == "en" { "Choose file" } else { "Datei wählen" };
            let f = pick_file(title, if jar { Some(("Java-Archiv", &["jar"][..])) } else { None }).await;
            json!(f.map(|p| p.to_string_lossy().into_owned()))
        }

        "game:launch" => {
            let id = arg_s(&a, 0);
            set_settings(&json!({ "selectedProfile": id }))?;
            start_game(id).await?
        }
        "game:kill" => {
            if let Some(r) = runs().lock().unwrap().get_mut(&arg_s(&a, 0)) {
                if let Some(k) = r.kill.take() {
                    r.killed = true;
                    let _ = k.send(());
                }
            }
            json!(true)
        }
        "game:running" => json!(runs().lock().unwrap().values().filter(|r| r.state != "exited").map(run_state).collect::<Vec<_>>()),
        "logs:history" => {
            let all = runs().lock().unwrap();
            match all.get(&arg_s(&a, 0)) {
                Some(r) => {
                    let mut v = run_state(r);
                    v["lines"] = json!(r.lines);
                    v
                }
                None => Value::Null,
            }
        }
        "logs:open" => {
            let id = arg_s(&a, 0);
            let (tx, rx) = tokio::sync::oneshot::channel();
            app().run_on_main_thread(move || {
                let _ = tx.send(open_log_window(&id));
            })?;
            rx.await.map_err(|_| Error::new("Fenster konnte nicht geöffnet werden"))??;
            Value::Null
        }
        "logs:openFolder" => {
            let pid = runs().lock().unwrap().get(&arg_s(&a, 0)).map(|r| r.profile_id.clone());
            let dir = match pid.and_then(|id| profiles::get(&id).ok()) {
                Some(p) => profiles::game_dir(&p).join("logs"),
                None => paths::logs(&[]),
            };
            open_path(dir)?
        }
        "shell:openExternal" => {
            let u = arg_s(&a, 0);
            if u.starts_with("https://") {
                app().opener().open_url(u, None::<&str>).map_err(|e| Error::new(e.to_string()))?;
                json!(true)
            } else {
                json!(false)
            }
        }
        "shell:openData" => open_path(paths::root())?,
        "video:open" => {
            let target = video::watch_url(&arg_s(&a, 0)).ok_or_else(|| Error::new("Das ist kein gültiger YouTube-Link"))?;
            let (tx, rx) = tokio::sync::oneshot::channel();
            app().run_on_main_thread(move || {
                let _ = tx.send(open_video_window(&target));
            })?;
            rx.await.map_err(|_| Error::new("Fenster konnte nicht geöffnet werden"))??;
            json!(true)
        }
        "sky:get" => sky_state(),
        "sky:presets" => {
            let mut out = Vec::new();
            for (id, name) in sky::PRESETS {
                let img = sky::preset(id, 48)?;
                out.push(json!({ "id": id, "name": name, "preview": sky::preview_base64(&img, 144)? }));
            }
            json!(out)
        }
        "sky:preset" => {
            let id = arg_s(&a, 0);
            let s = tokio::task::spawn_blocking(move || sky::add_preset(&sky::dir(), &id)).await.map_err(|e| Error::new(e.to_string()))??;
            select_sky(&s.id)?
        }
        "sky:pick" => {
            let title = if setting_str("language") == "en" { "Choose a sky picture or GIF" } else { "Himmel-Bild oder GIF wählen" };
            let Some(file) = pick_file(title, Some(("Bilder", &["png", "jpg", "jpeg", "webp", "gif", "bmp"][..]))).await else { return Ok(Value::Null) };
            let bytes = std::fs::read(&file)?;
            let name = file_stem(&file);
            let s = tokio::task::spawn_blocking(move || sky::import_bytes(&sky::dir(), &name, &bytes)).await.map_err(|e| Error::new(e.to_string()))??;
            select_sky(&s.id)?
        }
        "sky:upload" => {
            // Datei aus der Oberfläche (Ziehen und Ablegen): Base64, beliebiges Bildformat oder GIF
            use base64::Engine;
            let raw = arg_s(&a, 0);
            let name: String = arg_s(&a, 1).chars().take(40).collect();
            let data = raw.split(',').next_back().unwrap_or("").trim().to_string();
            let bytes = base64::engine::general_purpose::STANDARD.decode(data).map_err(|_| Error::new("Das Bild konnte nicht gelesen werden"))?;
            let name = if name.trim().is_empty() { "Himmel".to_string() } else { name };
            let s = tokio::task::spawn_blocking(move || sky::import_bytes(&sky::dir(), &name, &bytes)).await.map_err(|e| Error::new(e.to_string()))??;
            select_sky(&s.id)?
        }
        "sky:select" => select_sky(&arg_s(&a, 0))?,
        "sky:remove" => {
            let id = arg_s(&a, 0);
            sky::remove(&sky::dir(), &id)?;
            if setting_str("sky") == id {
                let next = sky::list().first().map(|s| s.id.clone()).unwrap_or_default();
                set_settings(&json!({ "sky": next }))?;
            }
            sky_state()
        }
        "sky:rename" => {
            sky::rename(&sky::dir(), &arg_s(&a, 0), &arg_s(&a, 1))?;
            sky_state()
        }
        "sky:off" => select_sky("")?,
        "video:close" => {
            if let Some(w) = app().get_webview_window("video") {
                let _ = w.destroy();
            }
            json!(true)
        }
        other => crate::bail!("Unbekannter Befehl: {other}"),
    })
}

/// Einziger Befehl für die Oberfläche. Fehler kommen als { error, code } zurück.
#[tauri::command]
async fn call(channel: String, args: Vec<Value>) -> Result<Value, Value> {
    dispatch(&channel, args).await.map_err(|e| {
        eprintln!("[{channel}] {}", e.message);
        json!({ "error": e.message, "code": e.code })
    })
}

pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _, _| {
            if let Some(w) = app.get_webview_window("main") {
                let _ = w.unminimize();
                let _ = w.show();
                let _ = w.set_focus();
            }
        }))
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init())
        .invoke_handler(tauri::generate_handler![call])
        .setup(|app| {
            let _ = APP.set(app.handle().clone());
            let data = app.path().data_dir().or_else(|_| app.path().home_dir())?;
            paths::init(&data);
            create_main_window(app.handle())?;
            tauri::async_runtime::spawn(lyrics_loop());
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("Launcher konnte nicht starten");
}
