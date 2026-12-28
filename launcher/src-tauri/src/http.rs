//! HTTP mit Wiederholungen, Downloads mit Prüfsumme, begrenzte Parallelität.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use crate::error::{Error, Res};
use futures_util::{stream, StreamExt};
use serde::{de::DeserializeOwned, Serialize};
use sha1::{Digest, Sha1};
use std::path::Path;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::Duration;
use tokio::io::AsyncWriteExt;

pub const USER_AGENT: &str = "BananeClient-Launcher/1.0.0 (github.com/bananeclient)";

pub(crate) fn client() -> &'static reqwest::Client {
    static C: OnceLock<reqwest::Client> = OnceLock::new();
    C.get_or_init(|| {
        reqwest::Client::builder()
            .user_agent(USER_AGENT)
            .connect_timeout(Duration::from_secs(20))
            .build()
            .expect("HTTP-Client")
    })
}

fn short_url(url: &str) -> String {
    match url::Url::parse(url) {
        Ok(u) => format!("{}{}", u.host_str().unwrap_or(""), u.path()),
        Err(_) => url.to_string(),
    }
}

fn http_error(status: u16, url: &str, body: String) -> Error {
    Error { message: format!("HTTP {status} bei {}", short_url(url)), code: None, status: Some(status), body: Some(body) }
}

fn retryable(e: &Error) -> bool {
    match e.status {
        Some(s) => !(400..500).contains(&s) || s == 429,
        None => true,
    }
}

#[derive(Default, Clone)]
pub struct Opts {
    pub headers: Vec<(String, String)>,
    pub timeout: Option<Duration>,
}

impl Opts {
    pub fn header(mut self, k: &str, v: &str) -> Self {
        self.headers.push((k.into(), v.into()));
        self
    }
}

enum Body {
    None,
    Json(serde_json::Value),
    Form(Vec<(String, String)>),
}

async fn request(method: reqwest::Method, url: &str, body: &Body, opts: &Opts, attempts: u32) -> Res<reqwest::Response> {
    let mut last = Error::new("Unbekannter Fehler");
    for i in 0..attempts.max(1) {
        let mut rb = client()
            .request(method.clone(), url)
            .timeout(opts.timeout.unwrap_or(Duration::from_secs(30)));
        for (k, v) in &opts.headers {
            rb = rb.header(k, v);
        }
        rb = match body {
            Body::None => rb,
            Body::Json(v) => rb.header("Accept", "application/json").json(v),
            Body::Form(f) => rb.header("Accept", "application/json").form(f),
        };
        match rb.send().await {
            Ok(res) if res.status().is_success() => return Ok(res),
            Ok(res) => {
                let status = res.status().as_u16();
                let text = res.text().await.unwrap_or_default();
                last = http_error(status, url, text);
                if !retryable(&last) {
                    return Err(last);
                }
            }
            Err(e) => last = e.into(),
        }
        if i + 1 < attempts {
            tokio::time::sleep(Duration::from_millis(500 * 2u64.pow(i))).await;
        }
    }
    Err(last)
}

pub async fn get_json<T: DeserializeOwned>(url: &str, opts: &Opts) -> Res<T> {
    let res = request(reqwest::Method::GET, url, &Body::None, opts, 3).await?;
    Ok(res.json::<T>().await?)
}

pub async fn post_json<B: Serialize, T: DeserializeOwned>(url: &str, body: &B, opts: &Opts) -> Res<T> {
    let v = serde_json::to_value(body)?;
    let res = request(reqwest::Method::POST, url, &Body::Json(v), opts, 1).await?;
    Ok(res.json::<T>().await?)
}

pub async fn post_form<T: DeserializeOwned>(url: &str, form: &[(&str, &str)], opts: &Opts) -> Res<T> {
    let f = form.iter().map(|(k, v)| (k.to_string(), v.to_string())).collect();
    let res = request(reqwest::Method::POST, url, &Body::Form(f), opts, 1).await?;
    Ok(res.json::<T>().await?)
}

/// SHA-1 einer Datei (blockierend, daher in einem eigenen Thread).
pub async fn sha1_file(file: &Path) -> Res<String> {
    let file = file.to_path_buf();
    tokio::task::spawn_blocking(move || -> Res<String> {
        use std::io::Read;
        let mut f = std::fs::File::open(&file)?;
        let mut h = Sha1::new();
        let mut buf = vec![0u8; 64 * 1024];
        loop {
            let n = f.read(&mut buf)?;
            if n == 0 {
                break;
            }
            h.update(&buf[..n]);
        }
        Ok(hex::encode(h.finalize()))
    })
    .await
    .map_err(|e| Error::new(e.to_string()))?
}

/// Prüft, ob eine Datei schon korrekt vorhanden ist.
pub async fn is_valid(file: &Path, sha1: Option<&str>, size: Option<u64>) -> bool {
    let meta = match std::fs::metadata(file) {
        Ok(m) if m.is_file() => m,
        _ => return false,
    };
    if let Some(s) = size {
        if meta.len() != s {
            return false;
        }
    }
    match sha1 {
        Some(h) if !h.is_empty() => {
            let want = h.to_lowercase();
            // Schnellstart: schon geprüfte, unveränderte Dateien nicht bei jedem Start neu durchrechnen
            if verified::is_known(file, &meta, &want) {
                return true;
            }
            let ok = sha1_file(file).await.map(|g| g == want).unwrap_or(false);
            if ok {
                verified::remember(file, &meta, &want);
            }
            ok
        }
        _ => meta.len() > 0,
    }
}

/// Merkt sich geprüfte Dateien (Pfad, Größe, Änderungszeit, SHA-1). Ändert sich eine Datei, wird sie wieder geprüft.
/// Spart bei jedem Start das Durchrechnen von tausenden Bibliotheken und Assets (mehrere Sekunden).
pub mod verified {
    use std::collections::HashMap;
    use std::path::Path;
    use std::sync::Mutex;

    static CACHE: Mutex<Option<HashMap<String, (u64, u128, String)>>> = Mutex::new(None);
    static DIRTY: Mutex<bool> = Mutex::new(false);

    fn file() -> std::path::PathBuf {
        crate::paths::cache(&["verified-files.json"])
    }

    fn mtime(meta: &std::fs::Metadata) -> u128 {
        meta.modified().ok().and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok()).map(|d| d.as_nanos()).unwrap_or(0)
    }

    fn with<T>(f: impl FnOnce(&mut HashMap<String, (u64, u128, String)>) -> T) -> T {
        let mut guard = CACHE.lock().unwrap();
        let map = guard.get_or_insert_with(|| {
            crate::store::read_json::<HashMap<String, (u64, String, String)>>(&file())
                .unwrap_or_default()
                .into_iter()
                .filter_map(|(k, (len, t, h))| Some((k, (len, t.parse().ok()?, h))))
                .collect()
        });
        f(map)
    }

    pub fn is_known(path: &Path, meta: &std::fs::Metadata, sha1: &str) -> bool {
        let t = mtime(meta);
        if t == 0 {
            return false;
        }
        let key = path.to_string_lossy().into_owned();
        with(|m| m.get(&key).is_some_and(|(len, mt, h)| *len == meta.len() && *mt == t && h == sha1))
    }

    pub fn remember(path: &Path, meta: &std::fs::Metadata, sha1: &str) {
        let t = mtime(meta);
        if t == 0 {
            return;
        }
        let key = path.to_string_lossy().into_owned();
        with(|m| m.insert(key, (meta.len(), t, sha1.to_string())));
        *DIRTY.lock().unwrap() = true;
    }

    /// Nach einer Installation einmal speichern.
    pub fn save() {
        let mut dirty = DIRTY.lock().unwrap();
        if !*dirty {
            return;
        }
        let out: HashMap<String, (u64, String, String)> = with(|m| m.iter().map(|(k, (len, t, h))| (k.clone(), (*len, t.to_string(), h.clone()))).collect());
        if crate::store::write_json(&file(), &out).is_ok() {
            *dirty = false;
        }
    }
}

#[derive(Default, Clone)]
pub struct Dl<'a> {
    pub sha1: Option<&'a str>,
    pub size: Option<u64>,
    pub headers: Vec<(String, String)>,
    pub force: bool,
}

/// Lädt eine Datei herunter (Prüfsumme, Wiederholungen, atomares Umbenennen).
/// Überspringt den Download, wenn die Datei bereits gültig ist. Rückgabe: true = geladen.
pub async fn download(url: &str, dest: &Path, o: Dl<'_>) -> Res<bool> {
    if !o.force && is_valid(dest, o.sha1, o.size).await {
        return Ok(false);
    }
    if let Some(dir) = dest.parent() {
        tokio::fs::create_dir_all(dir).await?;
    }
    let name = dest.file_name().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default();
    let tmp = dest.with_file_name(format!("{name}.{:08x}.part", rand::random::<u32>()));
    let opts = Opts { headers: o.headers.clone(), timeout: Some(Duration::from_secs(300)) };
    let mut last = Error::new("Download fehlgeschlagen");
    for i in 0..3u64 {
        let attempt = async {
            let res = request(reqwest::Method::GET, url, &Body::None, &opts, 2).await?;
            let mut file = tokio::fs::File::create(&tmp).await?;
            let mut hasher = Sha1::new();
            let mut s = res.bytes_stream();
            while let Some(chunk) = s.next().await {
                let chunk = chunk?;
                hasher.update(&chunk);
                file.write_all(&chunk).await?;
            }
            file.flush().await?;
            drop(file);
            if let Some(want) = o.sha1.filter(|h| !h.is_empty()) {
                if hex::encode(hasher.finalize()) != want.to_lowercase() {
                    return Err(Error::new(format!("Prüfsumme falsch bei {name}")));
                }
            }
            tokio::fs::rename(&tmp, dest).await?;
            Ok::<_, Error>(())
        };
        match attempt.await {
            Ok(()) => return Ok(true),
            Err(e) => {
                let _ = tokio::fs::remove_file(&tmp).await;
                let stop = e.status == Some(404);
                last = e;
                if stop {
                    break;
                }
                tokio::time::sleep(Duration::from_millis(700 * (i + 1))).await;
            }
        }
    }
    Err(last)
}

/// Führt Aufgaben mit begrenzter Parallelität aus. Fehler werden gesammelt; der erste wird gemeldet.
pub async fn pool<T, F, Fut>(items: Vec<T>, limit: usize, worker: F, on_progress: impl Fn(usize, usize)) -> Res<()>
where
    F: Fn(T) -> Fut,
    Fut: std::future::Future<Output = Res<()>>,
{
    let total = items.len();
    let done = AtomicUsize::new(0);
    let errors: Arc<Mutex<Vec<Error>>> = Arc::new(Mutex::new(Vec::new()));
    let mut s = stream::iter(items.into_iter().map(|i| worker(i))).buffer_unordered(limit.max(1));
    while let Some(r) = s.next().await {
        if let Err(e) = r {
            errors.lock().unwrap().push(e);
        }
        let d = done.fetch_add(1, Ordering::SeqCst) + 1;
        on_progress(d, total);
    }
    let errs = errors.lock().unwrap();
    if let Some(first) = errs.first() {
        let mut e = first.clone();
        if errs.len() > 1 {
            e.message = format!("{} (und {} weitere Fehler)", e.message, errs.len() - 1);
        }
        return Err(e);
    }
    Ok(())
}
