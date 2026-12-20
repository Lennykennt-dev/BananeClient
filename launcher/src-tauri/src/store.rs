//! JSON lesen und atomar schreiben. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten.
use crate::error::Res;
use serde::{de::DeserializeOwned, Serialize};
use std::path::Path;

pub fn read_json<T: DeserializeOwned>(file: &Path) -> Option<T> {
    let text = std::fs::read_to_string(file).ok()?;
    serde_json::from_str(text.trim_start_matches('\u{feff}')).ok()
}

pub fn read_json_or<T: DeserializeOwned>(file: &Path, fallback: T) -> T {
    read_json(file).unwrap_or(fallback)
}

/// Schreibt erst in eine .tmp-Datei und benennt dann um, damit bei Abstürzen nichts kaputt geht.
pub fn write_json<T: Serialize + ?Sized>(file: &Path, data: &T) -> Res<()> {
    if let Some(dir) = file.parent() {
        std::fs::create_dir_all(dir)?;
    }
    let tmp = file.with_extension(format!("{}.{}.tmp", std::process::id(), rand::random::<u32>()));
    std::fs::write(&tmp, serde_json::to_string_pretty(data)?)?;
    std::fs::rename(&tmp, file).map_err(|e| {
        let _ = std::fs::remove_file(&tmp);
        e
    })?;
    Ok(())
}
