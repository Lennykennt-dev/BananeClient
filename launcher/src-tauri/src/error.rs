//! Banane Client Launcher – Fehler-Typ. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten.
use std::fmt;

/// Fehler mit deutscher Meldung (die Oberfläche übersetzt sie), optionalem Code und HTTP-Daten.
#[derive(Debug, Clone, Default)]
pub struct Error {
    pub message: String,
    pub code: Option<String>,
    pub status: Option<u16>,
    pub body: Option<String>,
}

pub type Res<T> = Result<T, Error>;

impl Error {
    pub fn new(msg: impl Into<String>) -> Self {
        Error { message: msg.into(), ..Default::default() }
    }
    pub fn coded(msg: impl Into<String>, code: &str) -> Self {
        Error { message: msg.into(), code: Some(code.to_string()), ..Default::default() }
    }
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.message)
    }
}

impl std::error::Error for Error {}

impl From<std::io::Error> for Error {
    fn from(e: std::io::Error) -> Self {
        Error::new(e.to_string())
    }
}
impl From<serde_json::Error> for Error {
    fn from(e: serde_json::Error) -> Self {
        Error::new(format!("Ungültige Daten: {e}"))
    }
}
impl From<reqwest::Error> for Error {
    fn from(e: reqwest::Error) -> Self {
        if e.is_timeout() {
            return Error::new("Zeitüberschreitung bei der Verbindung");
        }
        Error::new(format!("Netzwerkfehler: {e}"))
    }
}
impl From<zip::result::ZipError> for Error {
    fn from(e: zip::result::ZipError) -> Self {
        Error::new(format!("ZIP-Datei fehlerhaft: {e}"))
    }
}
impl From<String> for Error {
    fn from(s: String) -> Self {
        Error::new(s)
    }
}
impl From<&str> for Error {
    fn from(s: &str) -> Self {
        Error::new(s)
    }
}
impl From<tauri::Error> for Error {
    fn from(e: tauri::Error) -> Self {
        Error::new(e.to_string())
    }
}

/// Kurzform: `bail!("Text {x}")`
#[macro_export]
macro_rules! bail {
    ($($t:tt)*) => { return Err($crate::error::Error::new(format!($($t)*))) };
}
