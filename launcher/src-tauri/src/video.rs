//! Video-Fenster: spielt ein YouTube-Video in einem kleinen Fenster, das über anderen Fenstern bleibt
//! (oben rechts, z. B. über Minecraft im Fenstermodus).
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.

/// Holt die Video-ID aus einem YouTube-Link (watch, youtu.be, shorts, embed, live, music).
pub fn youtube_id(link: &str) -> Option<String> {
    let link = link.trim();
    let url = url::Url::parse(link)
        .or_else(|_| url::Url::parse(&format!("https://{link}")))
        .ok()?;
    let host = url.host_str()?.trim_start_matches("www.").trim_start_matches("m.").to_ascii_lowercase();
    let segs: Vec<&str> = url.path_segments().map(|s| s.filter(|p| !p.is_empty()).collect()).unwrap_or_default();
    let id = match host.as_str() {
        "youtu.be" => segs.first().map(|s| s.to_string()),
        "youtube.com" | "music.youtube.com" | "youtube-nocookie.com" => match segs.as_slice() {
            ["watch", ..] => url.query_pairs().find(|(k, _)| k == "v").map(|(_, v)| v.into_owned()),
            ["shorts" | "embed" | "live" | "v", id, ..] => Some(id.to_string()),
            _ => None,
        },
        _ => None,
    }?;
    let ok = (6..=20).contains(&id.len()) && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_');
    ok.then_some(id)
}

/// Startzeit aus dem Link (?t=90 oder ?t=1m30s) in Sekunden, falls vorhanden.
pub fn start_seconds(link: &str) -> Option<u32> {
    let url = url::Url::parse(link.trim()).ok()?;
    let t = url.query_pairs().find(|(k, _)| k == "t" || k == "start")?.1.into_owned();
    if let Ok(s) = t.trim_end_matches('s').parse::<u32>() {
        return Some(s);
    }
    let (mut total, mut num) = (0u32, String::new());
    for c in t.chars() {
        if c.is_ascii_digit() {
            num.push(c);
        } else {
            let n: u32 = num.parse().ok()?;
            num.clear();
            total += match c {
                'h' => n * 3600,
                'm' => n * 60,
                's' => n,
                _ => return None,
            };
        }
    }
    Some(total)
}

/// Adresse, die im Video-Fenster geöffnet wird.
pub fn watch_url(link: &str) -> Option<String> {
    let id = youtube_id(link)?;
    Some(match start_seconds(link) {
        Some(t) if t > 0 => format!("https://www.youtube.com/watch?v={id}&t={t}s"),
        _ => format!("https://www.youtube.com/watch?v={id}"),
    })
}
