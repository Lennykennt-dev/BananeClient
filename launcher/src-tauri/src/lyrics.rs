//! Songtexte im Spiel: Der Launcher erkennt das Lied, das gerade läuft, holt den zeitlich passenden
//! Songtext von lrclib.net und legt ihn für die Mod in config/bananeclient-lyrics.json.
//! Windows: über die Medien-Steuerung von Windows (Spotify, Browser, Apple Music … mit genauer Position),
//! sonst am Spotify-Fenstertitel. Linux: über playerctl.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.

use std::path::Path;
use std::time::{SystemTime, UNIX_EPOCH};

use serde_json::{json, Value};

use crate::error::Res;
use crate::http;

pub const FILE_NAME: &str = "bananeclient-lyrics.json";

#[derive(Debug, Clone, PartialEq)]
pub enum Player {
    /// Spotify läuft nicht
    Off,
    /// Spotify ist offen, spielt aber gerade nichts (Pause)
    Paused,
    Playing { artist: String, title: String },
    /// Mit genauer Position (Windows-Medien-Steuerung oder playerctl)
    Exact { artist: String, title: String, position_ms: u64, playing: bool },
}

/// Eine Zeile aus `tasklist /fo csv` in Felder zerlegen ("a","b,c","d").
pub fn csv_fields(line: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut quoted = false;
    let mut chars = line.chars().peekable();
    while let Some(c) = chars.next() {
        match c {
            '"' if quoted && chars.peek() == Some(&'"') => {
                cur.push('"');
                chars.next();
            }
            '"' => quoted = !quoted,
            ',' if !quoted => out.push(std::mem::take(&mut cur)),
            _ => cur.push(c),
        }
    }
    out.push(cur);
    out
}

/// Aus der Ausgabe von `tasklist /v /fo csv /nh /fi "imagename eq Spotify.exe"` den Zustand lesen.
/// Spielt Spotify, heißt das Fenster "Künstler - Titel", sonst "Spotify", "Spotify Premium" o. Ä.
pub fn parse_tasklist(output: &str) -> Player {
    let mut seen = false;
    for line in output.lines() {
        let f = csv_fields(line.trim());
        if f.len() < 2 || !f[0].eq_ignore_ascii_case("Spotify.exe") {
            continue;
        }
        seen = true;
        let title = f.last().map(|s| s.trim()).unwrap_or("");
        if let Some((artist, song)) = title.split_once(" - ") {
            if !artist.trim().is_empty() && !song.trim().is_empty() {
                return Player::Playing { artist: artist.trim().to_string(), title: song.trim().to_string() };
            }
        }
    }
    if seen { Player::Paused } else { Player::Off }
}

/// LRC-Songtext ("[01:23.45] Text") in (Millisekunden, Text) zerlegen, nach Zeit sortiert.
pub fn parse_lrc(lrc: &str) -> Vec<(u64, String)> {
    let mut out = Vec::new();
    for line in lrc.lines() {
        let mut rest = line.trim();
        let mut times = Vec::new();
        while let Some(stripped) = rest.strip_prefix('[') {
            let Some(end) = stripped.find(']') else { break };
            let tag = &stripped[..end];
            rest = stripped[end + 1..].trim_start();
            let Some((m, s)) = tag.split_once(':') else { continue };
            let (Ok(m), Ok(s)) = (m.trim().parse::<u64>(), s.trim().parse::<f64>()) else { continue };
            times.push(m * 60_000 + (s * 1000.0).round() as u64);
        }
        for t in times {
            out.push((t, rest.to_string()));
        }
    }
    out.sort_by_key(|(t, _)| *t);
    out
}

pub fn now_ms() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0)
}

/// Merkt sich das aktuelle Lied und schätzt die Position (Spotify zeigt sie nicht im Fenstertitel):
/// Start = Moment, in dem der Titel erschien; Pause hält die Uhr an.
#[derive(Default)]
pub struct Tracker {
    pub artist: String,
    pub title: String,
    pub lines: Vec<(u64, String)>,
    pub synced: bool,
    pub playing: bool,
    position_ms: u64,
    since: u64,
}

impl Tracker {
    pub fn position(&self, now: u64) -> u64 {
        if self.playing { self.position_ms + now.saturating_sub(self.since) } else { self.position_ms }
    }

    /// Neuer Zustand von Spotify. Rückgabe: true, wenn ein neues Lied angefangen hat (Songtext laden).
    pub fn update(&mut self, p: &Player, now: u64) -> bool {
        match p {
            Player::Exact { artist, title, position_ms, playing } => {
                let new = *artist != self.artist || *title != self.title;
                if new {
                    self.artist = artist.clone();
                    self.title = title.clone();
                    self.lines.clear();
                    self.synced = false;
                }
                self.position_ms = *position_ms;
                self.since = now;
                self.playing = *playing;
                new
            }
            Player::Playing { artist, title } => {
                if *artist != self.artist || *title != self.title {
                    self.artist = artist.clone();
                    self.title = title.clone();
                    self.lines.clear();
                    self.synced = false;
                    self.position_ms = 0;
                    self.since = now;
                    self.playing = true;
                    return true;
                }
                if !self.playing {
                    self.since = now;
                    self.playing = true;
                }
                false
            }
            Player::Paused | Player::Off => {
                if self.playing {
                    self.position_ms = self.position(now);
                    self.playing = false;
                }
                if *p == Player::Off {
                    self.artist.clear();
                    self.title.clear();
                    self.lines.clear();
                }
                false
            }
        }
    }

    pub fn to_json(&self, now: u64) -> Value {
        json!({
            "title": self.title,
            "artist": self.artist,
            "playing": self.playing,
            "positionMs": self.position(now),
            "at": now,
            "synced": self.synced,
            "lines": self.lines.iter().map(|(t, s)| json!([t, s])).collect::<Vec<_>>(),
        })
    }
}

/// Songtext von lrclib.net holen (frei, ohne Anmeldung). Zuerst mit Zeitangaben, sonst ohne.
pub async fn fetch(artist: &str, title: &str) -> Res<(Vec<(u64, String)>, bool)> {
    let enc = |s: &str| url::form_urlencoded::byte_serialize(s.as_bytes()).collect::<String>();
    let url = format!("https://lrclib.net/api/search?track_name={}&artist_name={}", enc(title), enc(artist));
    let list: Value = http::get_json(&url, &http::Opts::default()).await?;
    let items = list.as_array().cloned().unwrap_or_default();
    if let Some(s) = items.iter().find_map(|i| i["syncedLyrics"].as_str().filter(|s| !s.trim().is_empty())) {
        return Ok((parse_lrc(s), true));
    }
    if let Some(p) = items.iter().find_map(|i| i["plainLyrics"].as_str().filter(|s| !s.trim().is_empty())) {
        let lines = p.lines().filter(|l| !l.trim().is_empty()).map(|l| (0, l.trim().to_string())).collect();
        return Ok((lines, false));
    }
    Ok((Vec::new(), false))
}

/// Eine Zeile vom Medien-Beobachter (JSON) lesen. `None` = nichts Brauchbares.
pub fn parse_media_line(line: &str) -> Option<Player> {
    let v: Value = serde_json::from_str(line.trim()).ok()?;
    if v["ok"] != true {
        return Some(Player::Off);
    }
    let title = v["title"].as_str().unwrap_or("").trim().to_string();
    if title.is_empty() {
        return Some(Player::Off);
    }
    let artist = v["artist"].as_str().unwrap_or("").trim().to_string();
    let pos = v["pos"].as_f64().unwrap_or(0.0).max(0.0) as u64;
    Some(Player::Exact { artist, title, position_ms: pos, playing: v["playing"] == true })
}

/// Ausgabe von `playerctl metadata --format '{{status}}\t{{artist}}\t{{title}}\t{{position}}'` lesen.
pub fn parse_playerctl(out: &str) -> Player {
    let line = out.lines().next().unwrap_or("");
    let f: Vec<&str> = line.split('\t').collect();
    if f.len() < 4 || f[2].trim().is_empty() {
        return Player::Off;
    }
    let pos_us = f[3].trim().parse::<u64>().unwrap_or(0);
    Player::Exact { artist: f[1].trim().to_string(), title: f[2].trim().to_string(), position_ms: pos_us / 1000, playing: f[0].trim() == "Playing" }
}

/// Windows: PowerShell-Skript, das jede Sekunde das aktuelle Medium der Windows-Medien-Steuerung meldet.
#[cfg(windows)]
mod media {
    use std::io::{BufRead, BufReader};
    use std::sync::Mutex;
    use std::time::Instant;

    const SCRIPT: &str = r#"
$ErrorActionPreference = 'SilentlyContinue'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, [Type]$type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $t.Wait(-1) | Out-Null; $t.Result }
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
while ($true) {
  $o = @{ ok = $false }
  $s = $null
  if ($mgr) { $s = $mgr.GetCurrentSession() }
  if ($s) {
    $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
    $tl = $s.GetTimelineProperties()
    $playing = ("$($s.GetPlaybackInfo().PlaybackStatus)" -eq 'Playing')
    $pos = $tl.Position.TotalMilliseconds
    $age = ([DateTimeOffset]::Now - $tl.LastUpdatedTime).TotalMilliseconds
    if ($playing -and $age -gt 0 -and $age -lt 21600000) { $pos += $age }
    $o = @{ ok = $true; title = $p.Title; artist = $p.Artist; pos = [int64]$pos; playing = $playing }
  }
  [Console]::Out.WriteLine(($o | ConvertTo-Json -Compress))
  [Console]::Out.Flush()
  Start-Sleep -Milliseconds 1000
}
"#;

    static LATEST: Mutex<Option<(String, Instant)>> = Mutex::new(None);
    static CHILD: Mutex<Option<std::process::Child>> = Mutex::new(None);

    fn start() {
        use base64::Engine;
        use std::os::windows::process::CommandExt;
        let mut guard = CHILD.lock().unwrap();
        if let Some(c) = guard.as_mut() {
            if matches!(c.try_wait(), Ok(None)) {
                return; // läuft noch
            }
        }
        let utf16: Vec<u8> = SCRIPT.encode_utf16().flat_map(|u| u.to_le_bytes()).collect();
        let encoded = base64::engine::general_purpose::STANDARD.encode(utf16);
        let child = std::process::Command::new("powershell")
            .args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", &encoded])
            .stdout(std::process::Stdio::piped())
            .stderr(std::process::Stdio::null())
            .stdin(std::process::Stdio::null())
            .creation_flags(0x0800_0000) // kein Konsolenfenster
            .spawn();
        let Ok(mut child) = child else { return };
        if let Some(out) = child.stdout.take() {
            std::thread::spawn(move || {
                for line in BufReader::new(out).lines().map_while(Result::ok) {
                    *LATEST.lock().unwrap() = Some((line, Instant::now()));
                }
            });
        }
        *guard = Some(child);
    }

    /// Letzter Stand (höchstens 4 Sekunden alt). Startet den Beobachter bei Bedarf.
    pub fn latest() -> Option<super::Player> {
        start();
        let guard = LATEST.lock().unwrap();
        let (line, at) = guard.as_ref()?;
        if at.elapsed().as_secs() > 4 {
            return None;
        }
        super::parse_media_line(line)
    }

    /// Beobachter beenden (kein Spiel läuft mehr).
    pub fn stop() {
        if let Some(mut c) = CHILD.lock().unwrap().take() {
            let _ = c.kill();
        }
        *LATEST.lock().unwrap() = None;
    }
}

/// Medien-Beobachter beenden, wenn kein Spiel mehr läuft (spart Leistung).
pub fn stop_watcher() {
    #[cfg(windows)]
    media::stop();
}

/// Aktuelles Lied abfragen.
pub fn query_player() -> Player {
    #[cfg(target_os = "linux")]
    {
        let out = std::process::Command::new("playerctl")
            .args(["metadata", "--format", "{{status}}\t{{artist}}\t{{title}}\t{{position}}"])
            .stderr(std::process::Stdio::null())
            .output();
        return match out {
            Ok(o) if o.status.success() => parse_playerctl(&String::from_utf8_lossy(&o.stdout)),
            _ => Player::Off,
        };
    }
    #[cfg(windows)]
    {
        // Erst die Medien-Steuerung (genau, jede App), sonst der Spotify-Fenstertitel
        if let Some(p) = media::latest() {
            if p != Player::Off {
                return p;
            }
        }
        use std::os::windows::process::CommandExt;
        let out = std::process::Command::new("tasklist")
            .args(["/v", "/fo", "csv", "/nh", "/fi", "imagename eq Spotify.exe"])
            .creation_flags(0x0800_0000) // kein Konsolenfenster
            .output();
        match out {
            Ok(o) => parse_tasklist(&String::from_utf8_lossy(&o.stdout)),
            Err(_) => Player::Off,
        }
    }
    #[cfg(not(any(windows, target_os = "linux")))]
    {
        Player::Off
    }
}

/// Datei für die Mod schreiben (atomar, damit die Mod nie eine halbe Datei liest).
pub fn write_for_game(game_dir: &Path, data: &Value) -> Res<()> {
    let dir = game_dir.join("config");
    std::fs::create_dir_all(&dir)?;
    let tmp = dir.join(format!("{FILE_NAME}.tmp"));
    std::fs::write(&tmp, serde_json::to_string(data)?)?;
    std::fs::rename(&tmp, dir.join(FILE_NAME))?;
    Ok(())
}
