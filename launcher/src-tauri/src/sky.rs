//! Eigener Himmel: Eigene Bilder, Panoramen, animierte GIFs und fertige Vorlagen werden zu Skyboxen für die
//! Himmels-Mod Nuit (ab Minecraft 1.21) bzw. FabricSkyBoxes (1.20.1). Der Launcher packt alle Himmel in eine
//! kleine Zusatz-Mod (mods/bananeclient-sky.jar), im Spiel wählt das Modul „Eigener Himmel“ den aktiven aus.
//! Formate geprüft an den Quellen von Nuit 1.0.0 (docs/schema.md) und FabricSkyBoxes 0.7.3 (docs/schema-v2.md).
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.

use std::f64::consts::PI;
use std::io::Write;
use std::path::{Path, PathBuf};

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::error::{Error, Res};
use crate::{bail, paths, store};

/// Datei der Zusatz-Mod im mods-Ordner und Liste für das Modul im Spiel.
pub const JAR_NAME: &str = "bananeclient-sky.jar";
pub const LIST_FILE: &str = "bananeclient-skies.json";
/// Namensraum der Texturen in der Zusatz-Mod.
const TEX_NS: &str = "bananeclient_sky";
/// Größte Zahl an Bildern einer Animation (mehr wird gleichmäßig ausgedünnt).
const MAX_FRAMES: usize = 48;

/// Vorlagen: (ID, Name)
pub const PRESETS: [(&str, &str); 6] = [
    ("sunset", "Sonnenuntergang"),
    ("night", "Sternennacht"),
    ("banana", "Bananen-Himmel"),
    ("aurora", "Polarlicht"),
    ("ocean", "Tiefblau"),
    ("candy", "Zuckerwatte"),
];

/// Ein RGBA-Bild im Speicher.
#[derive(Clone)]
pub struct Img {
    pub w: u32,
    pub h: u32,
    pub px: Vec<u8>,
}

impl Img {
    fn new(w: u32, h: u32) -> Img {
        Img { w, h, px: vec![0; (w * h * 4) as usize] }
    }
    fn get(&self, x: u32, y: u32) -> [u8; 4] {
        let i = ((y.min(self.h - 1) * self.w + x.min(self.w - 1)) * 4) as usize;
        [self.px[i], self.px[i + 1], self.px[i + 2], self.px[i + 3]]
    }
    fn set(&mut self, x: u32, y: u32, c: [u8; 4]) {
        let i = ((y * self.w + x) * 4) as usize;
        self.px[i..i + 4].copy_from_slice(&c);
    }
}

// ---------- Würfel-Seiten ----------

/// Raster 3 x 2 wie bei OptiFine-Himmeln: oben unten, oben, Süden / unten Westen, Norden, Osten.
/// Gibt für Feld (Spalte, Zeile) und Punkt (u, v) in -1..1 (v = +1 oben) die Blickrichtung (x, y, z) zurück.
/// Minecraft: +x = Osten, +y = oben, +z = Süden.
pub fn face_dir(col: u32, row: u32, u: f64, v: f64) -> [f64; 3] {
    match (col, row) {
        (0, 0) => [u, -1.0, -v],  // unten
        (1, 0) => [u, 1.0, v],    // oben
        (2, 0) => [-u, v, 1.0],   // Süden
        (0, 1) => [-1.0, v, -u],  // Westen
        (1, 1) => [u, v, -1.0],   // Norden
        _ => [1.0, v, u],         // Osten
    }
}

fn norm(d: [f64; 3]) -> [f64; 3] {
    let l = (d[0] * d[0] + d[1] * d[1] + d[2] * d[2]).sqrt().max(1e-9);
    [d[0] / l, d[1] / l, d[2] / l]
}

/// Würfel-Textur (3 x 2) aus einer Farbfunktion über die Blickrichtung bauen.
fn render_cube(size: u32, color: impl Fn([f64; 3]) -> [u8; 4]) -> Img {
    let mut img = Img::new(size * 3, size * 2);
    for row in 0..2 {
        for col in 0..3 {
            for y in 0..size {
                for x in 0..size {
                    let u = (x as f64 + 0.5) / size as f64 * 2.0 - 1.0;
                    let v = 1.0 - (y as f64 + 0.5) / size as f64 * 2.0;
                    let d = norm(face_dir(col, row, u, v));
                    img.set(col * size + x, row * size + y, color(d));
                }
            }
        }
    }
    img
}

fn mix(a: [f64; 3], b: [f64; 3], t: f64) -> [f64; 3] {
    let t = t.clamp(0.0, 1.0);
    [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t]
}

fn rgb(c: u32) -> [f64; 3] {
    [((c >> 16) & 255) as f64, ((c >> 8) & 255) as f64, (c & 255) as f64]
}

fn px(c: [f64; 3]) -> [u8; 4] {
    [c[0].clamp(0.0, 255.0) as u8, c[1].clamp(0.0, 255.0) as u8, c[2].clamp(0.0, 255.0) as u8, 255]
}

/// Kleine, feste Zufallszahl aus einer Richtung (für Sterne, immer gleich).
fn hash(d: [f64; 3], scale: f64) -> f64 {
    let (x, y, z) = ((d[0] * scale).floor(), (d[1] * scale).floor(), (d[2] * scale).floor());
    let n = (x * 127.1 + y * 311.7 + z * 74.7).sin() * 43758.5453;
    n - n.floor()
}

fn stars(d: [f64; 3], base: [f64; 3], density: f64) -> [f64; 3] {
    if d[1] < -0.05 {
        return base;
    }
    let h = hash(d, 180.0);
    if h > 1.0 - density {
        let b = (h - (1.0 - density)) / density;
        return mix(base, [255.0, 250.0, 235.0], 0.45 + b * 0.55);
    }
    base
}

/// Vorlage als Würfel-Textur erzeugen.
pub fn preset(id: &str, size: u32) -> Res<Img> {
    let img = match id {
        "sunset" => render_cube(size, |d| {
            let e = d[1];
            let c = if e > 0.0 {
                mix(mix(rgb(0xFF9A5C), rgb(0xE8668A), (e * 2.5).min(1.0)), rgb(0x3B3B8F), ((e - 0.35) * 1.6).max(0.0))
            } else {
                mix(rgb(0xFF9A5C), rgb(0x40203A), (-e * 3.0).min(1.0))
            };
            // Sonnenschein im Westen
            let sun = (-d[0]).max(0.0).powf(24.0) * (1.0 - e.abs()).max(0.0);
            px(mix(c, rgb(0xFFE6A0), sun))
        }),
        "night" => render_cube(size, |d| {
            let e = d[1];
            let c = if e > 0.0 { mix(rgb(0x1A2350), rgb(0x05060F), (e * 1.4).min(1.0)) } else { mix(rgb(0x1A2350), rgb(0x020208), (-e * 3.0).min(1.0)) };
            px(stars(d, c, 0.012))
        }),
        "banana" => render_cube(size, |d| {
            let e = d[1];
            let c = if e > 0.0 { mix(rgb(0xFFF1B0), rgb(0x8FD3FF), (e * 1.3).min(1.0)) } else { mix(rgb(0xFFF1B0), rgb(0xFFD93B), (-e * 2.0).min(1.0)) };
            px(c)
        }),
        "aurora" => render_cube(size, |d| {
            let e = d[1];
            let mut c = if e > 0.0 { mix(rgb(0x0B2233), rgb(0x03070D), (e * 1.2).min(1.0)) } else { mix(rgb(0x0B2233), rgb(0x010305), (-e * 3.0).min(1.0)) };
            c = stars(d, c, 0.008);
            // Wellige gruene Baender
            let az = d[2].atan2(d[0]);
            let wave = 0.38 + 0.08 * (az * 3.0).sin() + 0.04 * (az * 7.0).sin();
            let band = (-((e - wave) * 9.0).powi(2)).exp();
            let band2 = (-((e - wave - 0.16) * 12.0).powi(2)).exp() * 0.6;
            c = mix(c, rgb(0x4DFFB0), band * 0.85);
            px(mix(c, rgb(0xB070FF), band2 * 0.7))
        }),
        "ocean" => render_cube(size, |d| {
            let e = d[1];
            px(if e > 0.0 { mix(rgb(0x7FD8FF), rgb(0x1F5FBF), (e * 1.2).min(1.0)) } else { mix(rgb(0x7FD8FF), rgb(0x0B2A55), (-e * 2.5).min(1.0)) })
        }),
        "candy" => render_cube(size, |d| {
            let e = d[1];
            let az = d[2].atan2(d[0]);
            let c = mix(rgb(0xFFC6E5), rgb(0xA8D8FF), ((az.sin() + 1.0) / 2.0) * 0.7 + e.max(0.0) * 0.3);
            px(if e < 0.0 { mix(c, rgb(0xFFB3D9), (-e * 2.0).min(1.0)) } else { c })
        }),
        _ => bail!("Unbekannte Himmel-Vorlage"),
    };
    Ok(img)
}

// ---------- Eigene Bilder ----------

fn from_rgba(img: image::RgbaImage) -> Img {
    Img { w: img.width(), h: img.height(), px: img.into_raw() }
}

fn check_size(w: u32, h: u32) -> Res<()> {
    if w < 16 || h < 16 || w > 16384 || h > 16384 {
        bail!("Das Bild ist zu klein oder zu groß");
    }
    Ok(())
}

/// Beliebiges Bild (PNG, JPG, WebP, BMP, erstes Bild eines GIFs) lesen.
pub fn decode_image(bytes: &[u8]) -> Res<Img> {
    let img = image::load_from_memory(bytes).map_err(|e| Error::new(format!("Das Bild konnte nicht gelesen werden ({e})")))?;
    check_size(img.width(), img.height())?;
    Ok(from_rgba(img.to_rgba8()))
}

/// Alle Bilder eines (animierten) GIFs mit Dauer in Millisekunden. Bei mehr als 48 Bildern wird ausgedünnt.
pub fn decode_gif(bytes: &[u8]) -> Res<Vec<(Img, u32)>> {
    use image::AnimationDecoder;
    let dec = image::codecs::gif::GifDecoder::new(std::io::Cursor::new(bytes)).map_err(|e| Error::new(format!("Das GIF konnte nicht gelesen werden ({e})")))?;
    let frames = dec.into_frames().collect_frames().map_err(|e| Error::new(format!("Das GIF konnte nicht gelesen werden ({e})")))?;
    if frames.is_empty() {
        bail!("Das GIF enthält keine Bilder");
    }
    let mut out: Vec<(Img, u32)> = Vec::new();
    for f in frames {
        let (n, d) = f.delay().numer_denom_ms();
        let ms = if d == 0 { 100 } else { (n / d).max(20) };
        let buf = f.into_buffer();
        check_size(buf.width(), buf.height())?;
        out.push((from_rgba(buf), ms));
    }
    if out.len() > MAX_FRAMES {
        // gleichmäßig ausdünnen, Gesamtdauer bleibt gleich
        let total: u32 = out.iter().map(|(_, ms)| *ms).sum();
        let step = out.len() as f64 / MAX_FRAMES as f64;
        let picked: Vec<Img> = (0..MAX_FRAMES).map(|i| out[(i as f64 * step) as usize].0.clone()).collect();
        let each = (total / MAX_FRAMES as u32).max(20);
        out = picked.into_iter().map(|img| (img, each)).collect();
    }
    Ok(out)
}

pub fn encode_png(img: &Img) -> Res<Vec<u8>> {
    let mut out = Vec::new();
    {
        let mut enc = png::Encoder::new(&mut out, img.w, img.h);
        enc.set_color(png::ColorType::Rgba);
        enc.set_depth(png::BitDepth::Eight);
        let mut wr = enc.write_header().map_err(|e| crate::error::Error::new(e.to_string()))?;
        wr.write_image_data(&img.px).map_err(|e| crate::error::Error::new(e.to_string()))?;
    }
    Ok(out)
}

/// Bilinear abtasten (x, y in Pixeln).
fn sample(img: &Img, x: f64, y: f64) -> [u8; 4] {
    let x = x.clamp(0.0, img.w as f64 - 1.0);
    let y = y.clamp(0.0, img.h as f64 - 1.0);
    let (x0, y0) = (x.floor() as u32, y.floor() as u32);
    let (fx, fy) = (x - x0 as f64, y - y0 as f64);
    let (a, b, c, d) = (img.get(x0, y0), img.get(x0 + 1, y0), img.get(x0, y0 + 1), img.get(x0 + 1, y0 + 1));
    let mut out = [0u8; 4];
    for i in 0..4 {
        let top = a[i] as f64 * (1.0 - fx) + b[i] as f64 * fx;
        let bot = c[i] as f64 * (1.0 - fx) + d[i] as f64 * fx;
        out[i] = (top * (1.0 - fy) + bot * fy).round() as u8;
    }
    out
}

/// Eigenes Bild umwandeln: 3 x 2-Skybox wird übernommen, ein Panorama (2 : 1) auf die Würfelseiten umgerechnet,
/// jedes andere Bild rundherum als Horizont-Band mit sanftem Verlauf nach oben und unten gelegt.
pub fn from_image(src: &Img) -> Img {
    from_image_sized(src, 512)
}

/// Wie `from_image`, mit größter Kantenlänge einer Würfelseite.
pub fn from_image_sized(src: &Img, max_face: u32) -> Img {
    let ratio = src.w as f64 / src.h as f64;
    if (ratio - 1.5).abs() < 0.02 {
        // schon eine Skybox: höchstens verkleinern
        let size = (src.h / 2).min(max_face).max(8);
        let mut out = Img::new(size * 3, size * 2);
        let s = src.h as f64 / 2.0 / size as f64;
        for y in 0..size * 2 {
            for x in 0..size * 3 {
                out.set(x, y, sample(src, (x as f64 + 0.5) * s - 0.5, (y as f64 + 0.5) * s - 0.5));
            }
        }
        return out;
    }
    let size = (src.w / 4).clamp(64, max_face);
    let panorama = (ratio - 2.0).abs() < 0.15;
    let top = sample(src, src.w as f64 / 2.0, 0.0);
    let bottom = sample(src, src.w as f64 / 2.0, src.h as f64 - 1.0);
    render_cube(size, |d| {
        let az = d[0].atan2(-d[2]); // 0 = Norden, im Uhrzeigersinn
        let u = (az / (2.0 * PI) + 0.5).rem_euclid(1.0);
        let el = d[1].asin(); // -PI/2 .. PI/2
        if panorama {
            let v = 0.5 - el / PI;
            return sample(src, u * src.w as f64 - 0.5, v * src.h as f64 - 0.5);
        }
        // Normales Bild: als Band um den Horizont (+-35 Grad), darüber und darunter Farbverlauf
        let band = 35f64.to_radians();
        if el.abs() <= band {
            let v = 0.5 - el / (2.0 * band);
            sample(src, u * src.w as f64 - 0.5, v * src.h as f64 - 0.5)
        } else {
            let edge = sample(src, u * src.w as f64 - 0.5, if el > 0.0 { 0.0 } else { src.h as f64 - 1.0 });
            let target = if el > 0.0 { top } else { bottom };
            let t = ((el.abs() - band) / (PI / 2.0 - band)).clamp(0.0, 1.0);
            let mut c = [0u8; 4];
            for i in 0..4 {
                c[i] = (edge[i] as f64 * (1.0 - t) + target[i] as f64 * t) as u8;
            }
            c
        }
    })
}

// ---------- Bibliothek ----------

#[derive(Serialize, Deserialize, Clone, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Sky {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub animated: bool,
    /// Dauer jedes Bilds (nur animiert)
    #[serde(default)]
    pub frame_ms: Vec<u32>,
    #[serde(default)]
    pub preset: Option<String>,
}

pub fn dir() -> PathBuf {
    paths::launcher(&["skies"])
}

fn library_file(base: &Path) -> PathBuf {
    base.join("library.json")
}

pub fn list_in(base: &Path) -> Vec<Sky> {
    store::read_json::<Vec<Sky>>(&library_file(base)).unwrap_or_default()
}

pub fn list() -> Vec<Sky> {
    list_in(&dir())
}

fn save_list(base: &Path, list: &[Sky]) -> Res<()> {
    std::fs::create_dir_all(base)?;
    store::write_json(&library_file(base), &list)?;
    Ok(())
}

fn new_id(list: &[Sky]) -> String {
    loop {
        let id = format!("s{:08x}", rand::random::<u32>());
        if !list.iter().any(|s| s.id == id) {
            return id;
        }
    }
}

/// Bilder eines Himmels: ein Bild (fest) oder alle Bilder der Animation.
pub fn frames_of(base: &Path, sky: &Sky) -> Vec<PathBuf> {
    let d = base.join(&sky.id);
    if sky.animated {
        (0..sky.frame_ms.len()).map(|i| d.join(format!("f{i:03}.png"))).collect()
    } else {
        vec![d.join("sky.png")]
    }
}

/// Festen Himmel (fertige 3 x 2-Skybox) speichern.
pub fn add_static(base: &Path, name: &str, img: &Img, preset: Option<&str>) -> Res<Sky> {
    let mut list = list_in(base);
    let sky = Sky { id: new_id(&list), name: name.to_string(), animated: false, frame_ms: Vec::new(), preset: preset.map(String::from) };
    let d = base.join(&sky.id);
    std::fs::create_dir_all(&d)?;
    std::fs::write(d.join("sky.png"), encode_png(img)?)?;
    list.push(sky.clone());
    save_list(base, &list)?;
    Ok(sky)
}

/// Animierten Himmel speichern (jedes Bild schon als 3 x 2-Skybox).
pub fn add_animated(base: &Path, name: &str, frames: &[(Img, u32)]) -> Res<Sky> {
    if frames.len() < 2 {
        bail!("Eine Animation braucht mindestens zwei Bilder");
    }
    let mut list = list_in(base);
    let sky = Sky { id: new_id(&list), name: name.to_string(), animated: true, frame_ms: frames.iter().map(|(_, ms)| *ms).collect(), preset: None };
    let d = base.join(&sky.id);
    std::fs::create_dir_all(&d)?;
    for (i, (img, _)) in frames.iter().enumerate() {
        std::fs::write(d.join(format!("f{i:03}.png")), encode_png(img)?)?;
    }
    list.push(sky.clone());
    save_list(base, &list)?;
    Ok(sky)
}

/// Bilddatei (oder GIF) einlesen und als Himmel speichern. Rückgabe: der neue Himmel.
pub fn import_bytes(base: &Path, name: &str, bytes: &[u8]) -> Res<Sky> {
    let is_gif = bytes.starts_with(b"GIF8");
    if is_gif {
        let frames = decode_gif(bytes)?;
        if frames.len() > 1 {
            // Animiert: kleinere Würfelseiten, damit die Bildertafel nicht riesig wird
            let face = if frames.len() > 24 { 192 } else { 256 };
            let cubes: Vec<(Img, u32)> = frames.iter().map(|(img, ms)| (from_image_sized(img, face), *ms)).collect();
            return add_animated(base, name, &cubes);
        }
        return add_static(base, name, &from_image(&frames[0].0), None);
    }
    add_static(base, name, &from_image(&decode_image(bytes)?), None)
}

/// Vorlage hinzufügen (oder die schon vorhandene zurückgeben).
pub fn add_preset(base: &Path, id: &str) -> Res<Sky> {
    if let Some(s) = list_in(base).into_iter().find(|s| s.preset.as_deref() == Some(id)) {
        return Ok(s);
    }
    let name = PRESETS.iter().find(|(p, _)| *p == id).map(|(_, n)| *n).ok_or_else(|| Error::new("Unbekannte Himmel-Vorlage"))?;
    add_static(base, name, &preset(id, 512)?, Some(id))
}

pub fn remove(base: &Path, id: &str) -> Res<()> {
    let mut list = list_in(base);
    list.retain(|s| s.id != id);
    save_list(base, &list)?;
    if id.chars().all(|c| c.is_ascii_alphanumeric()) && !id.is_empty() {
        let _ = std::fs::remove_dir_all(base.join(id));
    }
    Ok(())
}

pub fn rename(base: &Path, id: &str, name: &str) -> Res<()> {
    let mut list = list_in(base);
    if let Some(s) = list.iter_mut().find(|s| s.id == id) {
        s.name = name.trim().chars().take(40).collect();
    }
    save_list(base, &list)
}

// ---------- Zusatz-Mod für das Spiel ----------

/// Minecraft 1.20 und älter: FabricSkyBoxes 0.7 (altes Format), sonst Nuit 1.0.
pub fn legacy(mc: &str) -> bool {
    mc.starts_with("1.20") || mc.starts_with("1.19") || mc.starts_with("1.18")
}

/// Unter diesem Namen führt die Himmels-Mod den Himmel (das Modul im Spiel findet ihn darüber).
pub fn key_of(mc: &str, id: &str, deko: bool) -> String {
    let suffix = if deko { "_deko" } else { "" };
    if legacy(mc) { format!("{TEX_NS}:sky/{id}{suffix}.json") } else { format!("nuit:sky/bananeclient/{id}{suffix}.json") }
}

/// Spalten und Zeilen der Bildertafel (Nuit zählt spaltenweise: Bild i liegt in Spalte i / Zeilen, Zeile i % Zeilen).
pub fn grid(n: usize) -> (usize, usize) {
    let rows = (n as f64).sqrt().ceil().max(1.0) as usize;
    let cols = n.div_ceil(rows);
    (cols, rows)
}

/// Bildertafel für Nuit bauen. Leere Felder am Ende bekommen das letzte Bild (mit 1 ms Dauer).
fn sheet(frames: &[Img]) -> (Img, usize, usize) {
    let (cols, rows) = grid(frames.len());
    let (fw, fh) = (frames[0].w, frames[0].h);
    let mut out = Img::new(fw * cols as u32, fh * rows as u32);
    for i in 0..cols * rows {
        let f = &frames[i.min(frames.len() - 1)];
        let (cx, cy) = ((i / rows) as u32 * fw, (i % rows) as u32 * fh);
        for y in 0..fh.min(f.h) {
            let src = ((y * f.w) * 4) as usize;
            let dst = (((cy + y) * out.w + cx) * 4) as usize;
            let len = (fw.min(f.w) * 4) as usize;
            out.px[dst..dst + len].copy_from_slice(&f.px[src..src + len]);
        }
    }
    (out, cols, rows)
}

fn nuit_props(layer: i32, mc: &str) -> Value {
    let mut p = json!({ "layer": layer, "blend": "normal", "sunSkyTint": false });
    if mc.starts_with("26.") {
        // Ab 26.4: unten nicht in Nebelfarbe ausblenden, das Bild geht bis ganz nach unten
        p["occluder"] = json!({ "enabled": false });
    }
    p
}

fn overworld_nuit() -> Value {
    json!({ "dimensions": { "entries": ["minecraft:overworld"] } })
}

/// Himmel-Datei (JSON) für Nuit 1.0.
pub fn nuit_json(sky: &Sky, layer: i32, mc: &str, frames: usize) -> Value {
    if sky.animated {
        let (cols, rows) = grid(frames);
        let mut durations = serde_json::Map::new();
        for (i, ms) in sky.frame_ms.iter().enumerate() {
            durations.insert((i + 1).to_string(), json!(ms));
        }
        for i in frames..cols * rows {
            durations.insert((i + 1).to_string(), json!(1));
        }
        json!({
            "schemaVersion": 1,
            "type": "multi-textured",
            "properties": nuit_props(layer, mc),
            "conditions": overworld_nuit(),
            "animatableTextures": [{
                "texture": format!("{TEX_NS}:textures/sky/{}.png", sky.id),
                "uvRange": { "minU": 0.0, "minV": 0.0, "maxU": 1.0, "maxV": 1.0 },
                "gridColumns": cols,
                "gridRows": rows,
                "duration": sky.frame_ms.first().copied().unwrap_or(100),
                "interpolate": false,
                "frameDuration": durations
            }]
        })
    } else {
        json!({
            "schemaVersion": 1,
            "type": "square-textured",
            "texture": format!("{TEX_NS}:textures/sky/{}.png", sky.id),
            "properties": nuit_props(layer, mc),
            "conditions": overworld_nuit()
        })
    }
}

/// Sonne, Mond und Sterne als eigene Ebene über dem Himmel (Nuit).
pub fn nuit_deko_json(layer: i32) -> Value {
    json!({
        "schemaVersion": 1,
        "type": "decorations",
        "showSun": true,
        "showMoon": true,
        "showStars": true,
        "properties": { "layer": layer },
        "conditions": overworld_nuit()
    })
}

/// Himmel-Datei für FabricSkyBoxes 0.7 (Minecraft 1.20.1). Mit `deko` samt Sonne, Mond und Sternen.
pub fn fsb_json(sky: &Sky, priority: i32, deko: bool) -> Value {
    let mut v = json!({
        "schemaVersion": 2,
        "properties": { "priority": priority, "fade": { "alwaysOn": true }, "sunSkyTint": false },
        "conditions": { "worlds": ["minecraft:overworld"] },
        "decorations": { "showSun": deko, "showMoon": deko, "showStars": deko }
    });
    if sky.animated {
        let avg = sky.frame_ms.iter().sum::<u32>() as f64 / sky.frame_ms.len().max(1) as f64;
        v["type"] = json!("single-sprite-animated-square-textured");
        v["fps"] = json!((1000.0 / avg.max(20.0) * 100.0).round() / 100.0);
        v["animationTextures"] = json!((0..sky.frame_ms.len()).map(|i| format!("{TEX_NS}:textures/sky/{}_f{i:03}.png", sky.id)).collect::<Vec<_>>());
    } else {
        v["type"] = json!("single-sprite-square-textured");
        v["texture"] = json!(format!("{TEX_NS}:textures/sky/{}.png", sky.id));
    }
    v
}

/// Zusatz-Mod (ZIP) mit allen Himmeln für eine Minecraft-Version bauen. Der ausgewählte liegt ganz oben,
/// so stimmt das Bild auch, falls das Modul im Spiel die anderen nicht ausblenden kann.
pub fn build_jar(base: &Path, skies: &[Sky], selected: &str, mc: &str) -> Res<Vec<u8>> {
    let mut buf = std::io::Cursor::new(Vec::new());
    {
        let mut zip = zip::ZipWriter::new(&mut buf);
        let opt = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Deflated)
            .last_modified_time(zip::DateTime::default());
        let stored = zip::write::SimpleFileOptions::default()
            .compression_method(zip::CompressionMethod::Stored)
            .last_modified_time(zip::DateTime::default());
        let put = |zip: &mut zip::ZipWriter<&mut std::io::Cursor<Vec<u8>>>, name: &str, data: &[u8], o: zip::write::SimpleFileOptions| -> Res<()> {
            zip.start_file(name, o).map_err(|e| Error::new(e.to_string()))?;
            zip.write_all(data)?;
            Ok(())
        };
        let fmj = json!({
            "schemaVersion": 1,
            "id": "bananeclient_sky",
            "version": "1.0.0",
            "name": "Banana Client Skies",
            "description": "Eigene Himmel aus dem Banana Client Launcher",
            "authors": ["Lennykennt"],
            "environment": "client"
        });
        put(&mut zip, "fabric.mod.json", serde_json::to_string_pretty(&fmj)?.as_bytes(), opt)?;
        for sky in skies {
            let top = sky.id == selected;
            let files = frames_of(base, sky);
            let mut imgs = Vec::new();
            for f in &files {
                let bytes = std::fs::read(f).map_err(|_| Error::new(format!("Himmel „{}“ ist unvollständig", sky.name)))?;
                imgs.push(bytes);
            }
            if imgs.is_empty() {
                continue;
            }
            let tex = |name: &str| format!("assets/{TEX_NS}/textures/sky/{name}.png");
            if legacy(mc) {
                if sky.animated {
                    for (i, b) in imgs.iter().enumerate() {
                        put(&mut zip, &tex(&format!("{}_f{i:03}", sky.id)), b, stored)?;
                    }
                } else {
                    put(&mut zip, &tex(&sky.id), &imgs[0], stored)?;
                }
                let prio = if top { 10 } else { 0 };
                put(&mut zip, &format!("assets/{TEX_NS}/sky/{}.json", sky.id), serde_json::to_string_pretty(&fsb_json(sky, prio, false))?.as_bytes(), opt)?;
                put(&mut zip, &format!("assets/{TEX_NS}/sky/{}_deko.json", sky.id), serde_json::to_string_pretty(&fsb_json(sky, prio + 1, true))?.as_bytes(), opt)?;
            } else {
                if sky.animated {
                    let decoded: Vec<Img> = imgs.iter().map(|b| decode_image(b)).collect::<Res<_>>()?;
                    let (sheet_img, _, _) = sheet(&decoded);
                    put(&mut zip, &tex(&sky.id), &encode_png(&sheet_img)?, stored)?;
                } else {
                    put(&mut zip, &tex(&sky.id), &imgs[0], stored)?;
                }
                let layer = if top { 10 } else { 0 };
                put(&mut zip, &format!("assets/nuit/sky/bananeclient/{}.json", sky.id), serde_json::to_string_pretty(&nuit_json(sky, layer, mc, imgs.len()))?.as_bytes(), opt)?;
                put(&mut zip, &format!("assets/nuit/sky/bananeclient/{}_deko.json", sky.id), serde_json::to_string_pretty(&nuit_deko_json(layer + 1))?.as_bytes(), opt)?;
            }
        }
        zip.finish().map_err(|e| Error::new(e.to_string()))?;
    }
    Ok(buf.into_inner())
}

/// Liste für das Modul im Spiel (config/bananeclient-skies.json).
pub fn list_json(skies: &[Sky], selected: &str, mc: &str) -> Value {
    json!({
        "selected": selected,
        "skies": skies.iter().map(|s| json!({
            "id": s.id,
            "name": s.name,
            "animated": s.animated,
            "key": key_of(mc, &s.id, false),
            "dekoKey": key_of(mc, &s.id, true),
        })).collect::<Vec<_>>()
    })
}

/// Himmel ins Profil legen (Zusatz-Mod + Liste) oder alles wieder entfernen. Rückgabe: true = Himmel aktiv.
pub fn sync_profile(game_dir: &Path, base: &Path, selected: &str, mc: &str) -> Res<bool> {
    let skies = list_in(base);
    let jar = game_dir.join("mods").join(JAR_NAME);
    let list_file = game_dir.join("config").join(LIST_FILE);
    // Reste eines älteren Versuchs (Ressourcenpaket) aufräumen
    let _ = std::fs::remove_dir_all(game_dir.join("resourcepacks").join("BananaSky"));
    if skies.is_empty() || selected.is_empty() {
        let _ = std::fs::remove_file(&jar);
        let _ = std::fs::remove_file(&list_file);
        return Ok(false);
    }
    let bytes = build_jar(base, &skies, selected, mc)?;
    if std::fs::read(&jar).ok().as_deref() != Some(&bytes[..]) {
        std::fs::create_dir_all(game_dir.join("mods"))?;
        let tmp = jar.with_extension("jar.tmp");
        std::fs::write(&tmp, &bytes)?;
        std::fs::rename(&tmp, &jar)?;
    }
    std::fs::create_dir_all(game_dir.join("config"))?;
    store::write_json(&list_file, &list_json(&skies, selected, mc))?;
    Ok(true)
}

/// Kleines Vorschaubild (PNG, Base64) der aktuellen Himmel-Textur für den Launcher.
pub fn preview_base64(img: &Img, max_w: u32) -> Res<String> {
    use base64::Engine;
    let scale = (img.w as f64 / max_w as f64).max(1.0);
    let (w, h) = ((img.w as f64 / scale) as u32, (img.h as f64 / scale) as u32);
    let mut small = Img::new(w.max(1), h.max(1));
    for y in 0..small.h {
        for x in 0..small.w {
            small.set(x, y, sample(img, (x as f64 + 0.5) * scale - 0.5, (y as f64 + 0.5) * scale - 0.5));
        }
    }
    Ok(format!("data:image/png;base64,{}", base64::engine::general_purpose::STANDARD.encode(encode_png(&small)?)))
}
