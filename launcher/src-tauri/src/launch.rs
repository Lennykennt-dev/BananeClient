//! Startbefehl bauen und Minecraft starten. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten.
use crate::accounts::LaunchAuth;
use crate::error::Res;
use crate::install::{self, Progress};
use crate::platform::Env;
use crate::profiles::{self, Profile};
use crate::{bail, java, paths, platform, rules, versions};
use serde_json::{json, Map, Value};
use std::path::{Path, PathBuf};
use std::process::Stdio;
use tokio::io::{AsyncBufReadExt, AsyncRead, BufReader};
use tokio::sync::oneshot;

pub const LAUNCHER_NAME: &str = "Banana Client";
pub const LAUNCHER_VERSION: &str = env!("CARGO_PKG_VERSION");

/// Zerlegt Zusatzargumente wie eine Shell (Anführungszeichen auch mitten im Argument).
pub fn split_args(s: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut quote: Option<char> = None;
    let mut has = false;
    for ch in s.chars() {
        if let Some(q) = quote {
            if ch == q {
                quote = None;
            } else {
                cur.push(ch);
            }
        } else if ch == '"' || ch == '\'' {
            quote = Some(ch);
            has = true;
        } else if ch.is_whitespace() {
            if has || !cur.is_empty() {
                out.push(std::mem::take(&mut cur));
            }
            has = false;
        } else {
            cur.push(ch);
            has = true;
        }
    }
    if has || !cur.is_empty() {
        out.push(cur);
    }
    out
}

pub struct Ctx<'a> {
    pub version: &'a Value,
    pub profile: &'a Profile,
    pub auth: &'a LaunchAuth,
    pub game_dir: &'a Path,
    pub natives_dir: &'a Path,
    pub classpath: Vec<PathBuf>,
    pub assets_root: &'a Path,
    pub game_assets: &'a Path,
    pub env: Env,
    pub library_dir: PathBuf,
    /// Schnellstart: großer Startspeicher und (ab Java 19) gespeicherte Klassen für schnelleren Start.
    pub fast: bool,
    pub cds_archive: Option<PathBuf>,
}

fn p2s(p: &Path) -> String {
    p.to_string_lossy().into_owned()
}

/// Baut die komplette Befehlszeile (reine Funktion, gut testbar).
pub fn build_arguments(c: &Ctx) -> Vec<String> {
    let (v, p, a) = (c.version, c.profile, c.auth);
    let sep = if c.env.os == "windows" { ";" } else { ":" };
    let custom_res = p.width.is_some() && p.height.is_some();
    let mut env = c.env.clone();
    let mut features = Map::new();
    for (k, val) in [
        ("is_demo_user", false),
        ("has_custom_resolution", custom_res),
        ("has_quick_plays_support", false),
        ("is_quick_play_singleplayer", false),
        ("is_quick_play_multiplayer", !p.server.is_empty()),
        ("is_quick_play_realms", false),
    ] {
        features.insert(k.into(), json!(val));
    }
    env.features = features;
    let classpath = c.classpath.iter().map(|x| p2s(x)).collect::<Vec<_>>().join(sep);
    let asset_index = v["assetIndex"]["id"].as_str().or(v["assets"].as_str()).unwrap_or("legacy");
    let vars: Map<String, Value> = json!({
        "auth_player_name": a.name,
        "version_name": v["id"],
        "game_directory": p2s(c.game_dir),
        "assets_root": p2s(c.assets_root),
        "game_assets": p2s(c.game_assets),
        "assets_index_name": asset_index,
        "auth_uuid": a.uuid,
        "auth_access_token": a.access_token,
        "auth_session": format!("token:{}:{}", a.access_token, a.uuid),
        "auth_xuid": if a.xuid.is_empty() { "0" } else { &a.xuid },
        "clientid": "",
        "user_type": "msa",
        "user_properties": "{}",
        "version_type": v["type"].as_str().unwrap_or("release"),
        "natives_directory": p2s(c.natives_dir),
        "launcher_name": LAUNCHER_NAME,
        "launcher_version": LAUNCHER_VERSION,
        "classpath": classpath,
        "classpath_separator": sep,
        "library_directory": p2s(&c.library_dir),
        "resolution_width": p.width.unwrap_or(854).to_string(),
        "resolution_height": p.height.unwrap_or(480).to_string(),
        "quickPlayMultiplayer": p.server,
        "quickPlayPath": p2s(&c.game_dir.join("quickPlay").join("log.json")),
    })
    .as_object()
    .cloned()
    .unwrap_or_default();

    // Schnellstart: Startspeicher = Höchstspeicher, dann muss Java beim Laden vieler Mods nicht ständig vergrößern
    let xms = if c.fast { p.memory_mb } else { p.memory_mb.min(1024) };
    let mut jvm = vec![format!("-Xmx{}M", p.memory_mb), format!("-Xms{xms}M")];
    for x in ["-XX:+UseG1GC", "-XX:+UnlockExperimentalVMOptions", "-XX:G1NewSizePercent=20", "-XX:G1ReservePercent=20", "-XX:MaxGCPauseMillis=50", "-XX:G1HeapRegionSize=32M"] {
        jvm.push(x.into());
    }
    if c.fast {
        for x in ["-XX:+ParallelRefProcEnabled", "-XX:+DisableExplicitGC", "-XX:+PerfDisableSharedMem"] {
            jvm.push(x.into());
        }
        // Klassen-Archiv (Class Data Sharing): erster Start legt es an, danach lädt Java schneller
        if let Some(a) = &c.cds_archive {
            jvm.push("-XX:+AutoCreateSharedArchive".into());
            jvm.push(format!("-XX:SharedArchiveFile={}", p2s(a)));
        }
    }
    jvm.extend(split_args(&p.java_args));
    let modern = v["arguments"].is_object();
    if modern && v["arguments"]["jvm"].is_array() {
        jvm.extend(rules::process_args(v.get("arguments").and_then(|x| x.get("jvm")), &env, &vars));
    } else {
        if env.os == "osx" {
            jvm.push("-XstartOnFirstThread".into());
        }
        jvm.push(format!("-Djava.library.path={}", p2s(c.natives_dir)));
        jvm.push("-cp".into());
        jvm.push(vars["classpath"].as_str().unwrap_or("").into());
    }

    let mut game = if modern && v["arguments"]["game"].is_array() {
        rules::process_args(v.get("arguments").and_then(|x| x.get("game")), &env, &vars)
    } else {
        let mut g: Vec<String> = split_args(v["minecraftArguments"].as_str().unwrap_or("")).iter().map(|x| rules::fill(x, &vars)).collect();
        if custom_res {
            g.extend(["--width".into(), p.width.unwrap_or(854).to_string(), "--height".into(), p.height.unwrap_or(480).to_string()]);
        }
        if !p.server.is_empty() {
            let mut it = p.server.splitn(2, ':');
            let host = it.next().unwrap_or("").to_string();
            let port = it.next().filter(|x| !x.is_empty()).unwrap_or("25565").to_string();
            g.extend(["--server".into(), host, "--port".into(), port]);
        }
        g
    };
    // Neuere Versionen haben Quick Play als Feature; fehlt es, Server trotzdem übergeben
    if !p.server.is_empty() && modern && !game.iter().any(|x| x == "--quickPlayMultiplayer") {
        game.extend(["--quickPlayMultiplayer".into(), p.server.clone()]);
    }
    let mut all = jvm;
    all.push(v["mainClass"].as_str().unwrap_or("").into());
    all.extend(game);
    all
}

/// Zugangstoken für Logs unkenntlich machen.
pub fn redact(line: &str, token: &str) -> String {
    if token.is_empty() {
        line.to_string()
    } else {
        line.replace(token, "********")
    }
}

/// Callbacks für einen laufenden Start.
pub struct Hooks {
    pub progress: Progress,
    pub log: std::sync::Arc<dyn Fn(String, &'static str) + Send + Sync>,
    pub exit: Box<dyn FnOnce(Option<i32>) + Send>,
    pub java_override: Option<String>,
    pub fast_start: bool,
}

/// Installiert und startet ein Profil. Gibt einen Sender zurück, mit dem das Spiel beendet werden kann.
pub async fn launch(profile_id: &str, auth: LaunchAuth, hooks: Hooks) -> Res<oneshot::Sender<()>> {
    let progress = hooks.progress.clone();
    let profile = profiles::get(profile_id)?;
    let game_dir = profiles::game_dir(&profile);
    std::fs::create_dir_all(&game_dir)?;

    progress("Version wird vorbereitet", 0, 1);
    let version = versions::resolve(&profile).await?;
    if profile.loader == "fabric" && profile.loader_version.as_deref().unwrap_or("").is_empty() {
        let id = version["id"].as_str().unwrap_or("");
        let loader = id.strip_prefix("fabric-loader-").and_then(|x| x.strip_suffix(&format!("-{}", profile.mc_version)));
        if let Some(l) = loader {
            let _ = profiles::update(&profile.id, &json!({ "loaderVersion": l }));
        }
    }

    let inst = install::install_version(&version, &game_dir, progress.clone()).await?;

    let custom_java = hooks.java_override.as_deref().is_some_and(|x| !x.is_empty());
    let java_path = match hooks.java_override.filter(|x| !x.is_empty()) {
        Some(j) => {
            let pb = PathBuf::from(&j);
            if !pb.exists() {
                bail!("Eigener Java-Pfad existiert nicht: {j}");
            }
            pb
        }
        None => {
            let component = version["javaVersion"]["component"].as_str().unwrap_or("jre-legacy").to_string();
            let p = progress.clone();
            java::ensure_runtime(&component, move |d, t| p("Java", d, t)).await?
        }
    };

    let vid = version["id"].as_str().unwrap_or("version").to_string();
    let natives_dir = paths::natives(&[&format!("{vid}-{:08x}", rand::random::<u32>())]);
    install::extract_natives(&inst.natives, &natives_dir)?;

    let mut classpath = inst.libraries.clone();
    classpath.push(inst.client_jar.clone());
    // Klassen-Archiv nur mit Mojangs eigenem Java ab Version 19 (dort gibt es AutoCreateSharedArchive)
    let java_major = version["javaVersion"]["majorVersion"].as_u64().unwrap_or(0);
    let cds_archive = (hooks.fast_start && !custom_java && java_major >= 19).then(|| {
        let dir = paths::cache(&["cds"]);
        let _ = std::fs::create_dir_all(&dir);
        dir.join(format!("{}.jsa", vid.replace(|c: char| !c.is_ascii_alphanumeric() && c != '.' && c != '-', "_")))
    });
    let args = build_arguments(&Ctx {
        version: &version,
        profile: &profile,
        auth: &auth,
        game_dir: &game_dir,
        natives_dir: &natives_dir,
        classpath,
        assets_root: &inst.assets.assets_root,
        game_assets: &inst.assets.game_assets,
        env: platform::env(),
        library_dir: paths::libraries(&[]),
        fast: hooks.fast_start,
        cds_archive,
    });

    progress("Minecraft startet", 1, 1);
    let log = hooks.log.clone();
    let fabric = if profile.loader == "fabric" { ", Fabric" } else { "" };
    log(format!("[Launcher] Starte {} (Minecraft {}{fabric})", profile.name, profile.mc_version), "launcher");
    log(format!("[Launcher] Java: {}", java_path.display()), "launcher");
    let cmd_line: String = redact(&args.join(" "), &auth.access_token).chars().take(4000).collect();
    log(format!("[Launcher] Befehl: {cmd_line}"), "launcher");

    let mut cmd = tokio::process::Command::new(&java_path);
    cmd.args(&args)
        .current_dir(&game_dir)
        .env_remove("_JAVA_OPTIONS")
        .env_remove("JAVA_TOOL_OPTIONS")
        .env_remove("JDK_JAVA_OPTIONS")
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
    #[cfg(windows)]
    {
        cmd.creation_flags(0x0800_0000); // CREATE_NO_WINDOW
    }
    let mut child = match cmd.spawn() {
        Ok(c) => c,
        Err(e) => {
            let _ = std::fs::remove_dir_all(&natives_dir);
            bail!("Start fehlgeschlagen: {e}");
        }
    };
    profiles::touch(&profile.id);

    let token = auth.access_token.clone();
    // Startzeit messen: sobald Minecraft fertig geladen hat, steht im Log, wie lange es gedauert hat
    let started = std::time::Instant::now();
    let shown_ready = std::sync::Arc::new(std::sync::atomic::AtomicBool::new(false));
    let inner = log.clone();
    let log: std::sync::Arc<dyn Fn(String, &'static str) + Send + Sync> = std::sync::Arc::new(move |line: String, stream: &'static str| {
        let ready = line.contains("Sound engine started") || line.contains("OpenAL initialized");
        inner(line, stream);
        if ready && !shown_ready.swap(true, std::sync::atomic::Ordering::Relaxed) {
            inner(format!("[Launcher] Minecraft war nach {:.1} Sekunden bereit", started.elapsed().as_secs_f32()), "launcher");
        }
    });
    let mut readers = Vec::new();
    if let Some(out) = child.stdout.take() {
        readers.push(tokio::spawn(pipe(out, "stdout", log.clone(), token.clone())));
    }
    if let Some(err) = child.stderr.take() {
        readers.push(tokio::spawn(pipe(err, "stderr", log.clone(), token.clone())));
    }

    let (kill_tx, kill_rx) = oneshot::channel::<()>();
    let exit = hooks.exit;
    tokio::spawn(async move {
        let status = tokio::select! {
            s = child.wait() => s,
            _ = kill_rx => {
                let _ = child.start_kill();
                child.wait().await
            }
        };
        for r in readers {
            let _ = r.await;
        }
        let _ = std::fs::remove_dir_all(&natives_dir);
        exit(status.ok().and_then(|s| s.code()));
    });
    Ok(kill_tx)
}

async fn pipe<R: AsyncRead + Unpin>(r: R, name: &'static str, log: std::sync::Arc<dyn Fn(String, &'static str) + Send + Sync>, token: String) {
    let mut reader = BufReader::new(r);
    let mut buf = Vec::new();
    loop {
        buf.clear();
        match reader.read_until(b'\n', &mut buf).await {
            Ok(0) | Err(_) => break,
            Ok(_) => {
                let line = String::from_utf8_lossy(&buf);
                let line = line.trim_end_matches(['\n', '\r']);
                log(redact(line, &token), name);
            }
        }
    }
}
