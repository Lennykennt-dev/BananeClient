//! Mojang-Regeln und Platzhalter in Startargumenten. Copyright (c) 2026 Lennykennt.
use crate::platform::Env;
use regex::Regex;
use serde_json::{Map, Value};
use std::sync::OnceLock;

fn truthy(v: Option<&Value>) -> bool {
    match v {
        None | Some(Value::Null) => false,
        Some(Value::Bool(b)) => *b,
        Some(Value::Number(n)) => n.as_f64().map(|x| x != 0.0).unwrap_or(false),
        Some(Value::String(s)) => !s.is_empty(),
        Some(_) => true,
    }
}

pub fn rule_matches(rule: &Value, env: &Env) -> bool {
    if let Some(os) = rule.get("os") {
        if let Some(name) = os.get("name").and_then(Value::as_str) {
            if name != env.os {
                return false;
            }
        }
        if let Some(arch) = os.get("arch").and_then(Value::as_str) {
            if arch != env.arch {
                return false;
            }
        }
        if let Some(ver) = os.get("version").and_then(Value::as_str) {
            match Regex::new(ver) {
                Ok(re) if re.is_match(&env.os_version) => {}
                _ => return false,
            }
        }
    }
    if let Some(features) = rule.get("features").and_then(Value::as_object) {
        for (k, v) in features {
            if truthy(env.features.get(k)) != truthy(Some(v)) {
                return false;
            }
        }
    }
    true
}

/// Ohne Regeln ist alles erlaubt; sonst gewinnt die letzte passende Regel.
pub fn allowed(rules: Option<&Value>, env: &Env) -> bool {
    let list = match rules.and_then(Value::as_array) {
        Some(l) if !l.is_empty() => l,
        _ => return true,
    };
    let mut result = false;
    for rule in list {
        if rule_matches(rule, env) {
            result = rule.get("action").and_then(Value::as_str) == Some("allow");
        }
    }
    result
}

fn placeholder() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"\$\{([a-zA-Z0-9_]+)\}").unwrap())
}

/// Ersetzt ${platzhalter}. Unbekannte Platzhalter bleiben stehen.
pub fn fill(s: &str, vars: &Map<String, Value>) -> String {
    placeholder()
        .replace_all(s, |c: &regex::Captures| match vars.get(&c[1]) {
            Some(Value::String(v)) => v.clone(),
            Some(Value::Null) | None => c[0].to_string(),
            Some(v) => v.to_string(),
        })
        .into_owned()
}

/// Verarbeitet eine Argumentliste im modernen Format (Strings und {rules, value}).
pub fn process_args(list: Option<&Value>, env: &Env, vars: &Map<String, Value>) -> Vec<String> {
    let mut out = Vec::new();
    for entry in list.and_then(Value::as_array).into_iter().flatten() {
        match entry {
            Value::String(s) => out.push(fill(s, vars)),
            Value::Object(o) => {
                if !allowed(o.get("rules"), env) {
                    continue;
                }
                match o.get("value") {
                    Some(Value::Array(a)) => {
                        for v in a {
                            out.push(fill(&value_str(v), vars));
                        }
                    }
                    Some(v) => out.push(fill(&value_str(v), vars)),
                    None => {}
                }
            }
            _ => {}
        }
    }
    out
}

pub fn value_str(v: &Value) -> String {
    match v {
        Value::String(s) => s.clone(),
        other => other.to_string(),
    }
}
