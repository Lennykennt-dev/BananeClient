//! Betriebssystem und Architektur in Mojangs Schreibweise. Copyright (c) 2026 Lennykennt.
use serde_json::{Map, Value};

#[derive(Debug, Clone)]
pub struct Env {
    pub os: String,
    pub arch: String,
    pub os_version: String,
    pub features: Map<String, Value>,
}

pub fn os_name() -> &'static str {
    if cfg!(windows) {
        "windows"
    } else if cfg!(target_os = "macos") {
        "osx"
    } else {
        "linux"
    }
}

pub fn arch() -> &'static str {
    match std::env::consts::ARCH {
        "x86_64" => "x64",
        "x86" => "x86",
        "aarch64" => "arm64",
        "arm" => "arm32",
        other => other,
    }
}

pub fn env() -> Env {
    Env {
        os: os_name().into(),
        arch: arch().into(),
        os_version: os_info::get().version().to_string(),
        features: Map::new(),
    }
}

/// Schlüssel der Java-Laufzeit in Mojangs Manifest.
pub fn java_platform_key() -> &'static str {
    match (os_name(), arch()) {
        ("windows", "arm64") => "windows-arm64",
        ("windows", "x86") => "windows-x86",
        ("windows", _) => "windows-x64",
        ("osx", "arm64") => "mac-os-arm64",
        ("osx", _) => "mac-os",
        (_, "x86") => "linux-i386",
        _ => "linux",
    }
}
