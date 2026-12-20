//! Maven-Koordinaten. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten.
use crate::error::Res;

/// "group:artifact:version[:classifier][@ext]" -> Pfad im Maven-Repository (mit /).
pub fn maven_path(name: &str) -> Res<String> {
    let (coords, ext) = match name.find('@') {
        Some(i) => (&name[..i], &name[i + 1..]),
        None => (name, "jar"),
    };
    let parts: Vec<&str> = coords.split(':').collect();
    if parts.len() < 3 {
        crate::bail!("Ungültiger Bibliotheksname: {name}");
    }
    let classifier = parts.get(3).filter(|c| !c.is_empty()).map(|c| format!("-{c}")).unwrap_or_default();
    Ok(format!(
        "{}/{}/{}/{}-{}{}.{}",
        parts[0].replace('.', "/"),
        parts[1],
        parts[2],
        parts[1],
        parts[2],
        classifier,
        ext
    ))
}

/// Schlüssel ohne Version, um doppelte Bibliotheken zu erkennen.
pub fn library_key(name: &str) -> String {
    let base = name.split('@').next().unwrap_or("");
    let p: Vec<&str> = base.split(':').collect();
    let g = p.first().copied().unwrap_or("");
    let a = p.get(1).copied().unwrap_or("");
    match p.get(3) {
        Some(c) if !c.is_empty() => format!("{g}:{a}:{c}"),
        _ => format!("{g}:{a}"),
    }
}

pub fn classifier_of(name: &str) -> Option<String> {
    let base = name.split('@').next().unwrap_or("");
    base.split(':').nth(3).filter(|c| !c.is_empty()).map(String::from)
}
