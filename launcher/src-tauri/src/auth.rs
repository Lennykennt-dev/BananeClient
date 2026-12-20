//! Microsoft-Login für Minecraft: Microsoft (OAuth2 + PKCE) -> Xbox Live -> XSTS -> Minecraft.
//! Benötigt eine eigene Azure-App-ID, die Mojang für die Minecraft-API freigeschaltet hat.
//! Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
use crate::error::{Error, Res};
use crate::http;
use base64::Engine;
use serde_json::{json, Value};
use sha2::{Digest, Sha256};

pub const AUTHORIZE: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize";
pub const TOKEN: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
pub const REDIRECT_URI: &str = "https://login.microsoftonline.com/common/oauth2/nativeclient";
pub const SCOPE: &str = "XboxLive.signin offline_access";

#[derive(Clone, Debug)]
pub struct Pkce {
    pub verifier: String,
    pub challenge: String,
    pub state: String,
}

fn b64(bytes: &[u8]) -> String {
    base64::engine::general_purpose::URL_SAFE_NO_PAD.encode(bytes)
}

pub fn create_pkce() -> Pkce {
    let mut v = [0u8; 48];
    rand::RngCore::fill_bytes(&mut rand::thread_rng(), &mut v);
    let s: [u8; 16] = rand::random();
    let verifier = b64(&v);
    let challenge = b64(&Sha256::digest(verifier.as_bytes()));
    Pkce { verifier, challenge, state: b64(&s) }
}

pub fn authorize_url(client_id: &str, pkce: &Pkce) -> String {
    let q: String = url::form_urlencoded::Serializer::new(String::new())
        .append_pair("client_id", client_id)
        .append_pair("response_type", "code")
        .append_pair("redirect_uri", REDIRECT_URI)
        .append_pair("scope", SCOPE)
        .append_pair("code_challenge", &pkce.challenge)
        .append_pair("code_challenge_method", "S256")
        .append_pair("state", &pkce.state)
        .append_pair("prompt", "select_account")
        .finish();
    format!("{AUTHORIZE}?{q}")
}

#[derive(Debug, PartialEq)]
pub enum Redirect {
    Code(String),
    Failed(String),
}

/// Liest code/Fehler aus der Weiterleitungs-URL. None = (noch) nicht die Weiterleitung.
pub fn parse_redirect(u: &str, pkce: &Pkce) -> Option<Redirect> {
    if !u.starts_with(REDIRECT_URI) {
        return None;
    }
    let parsed = url::Url::parse(u).ok()?;
    let get = |k: &str| parsed.query_pairs().find(|(a, _)| a == k).map(|(_, v)| v.into_owned());
    if let Some(err) = get("error") {
        let desc = get("error_description").unwrap_or_else(|| err.clone());
        return Some(Redirect::Failed(if err == "access_denied" { "Anmeldung abgebrochen".into() } else { desc }));
    }
    if get("state").as_deref() != Some(pkce.state.as_str()) {
        return Some(Redirect::Failed("Ungültige Antwort von Microsoft (state)".into()));
    }
    Some(match get("code") {
        Some(c) => Redirect::Code(c),
        None => Redirect::Failed("Keine Anmeldedaten erhalten".into()),
    })
}

async fn ms_token(client_id: &str, params: &[(&str, &str)]) -> Res<Value> {
    let mut form = vec![("client_id", client_id), ("scope", SCOPE)];
    form.extend_from_slice(params);
    match http::post_form::<Value>(TOKEN, &form, &Default::default()).await {
        Ok(v) => Ok(v),
        Err(e) => {
            let body: Value = serde_json::from_str(e.body.as_deref().unwrap_or("{}")).unwrap_or(json!({}));
            match body["error"].as_str() {
                Some("invalid_grant") => Err(Error::coded("Die Anmeldung ist abgelaufen. Bitte den Account neu hinzufügen.", "reauth")),
                Some("unauthorized_client") | Some("invalid_client") => Err(Error::coded(
                    "Die Azure-App-ID ist ungültig oder nicht für private Microsoft-Konten freigegeben (siehe Anleitung).",
                    "client",
                )),
                _ => Err(Error::new(format!(
                    "Microsoft-Anmeldung fehlgeschlagen: {}",
                    body["error_description"].as_str().unwrap_or(&e.message)
                ))),
            }
        }
    }
}

fn xsts_error(code: u64) -> Option<&'static str> {
    Some(match code {
        2148916227 => "Dieses Xbox-Konto ist gesperrt.",
        2148916233 => "Zu diesem Microsoft-Konto gibt es kein Xbox-Profil. Melde dich einmal auf minecraft.net an und lege eins an.",
        2148916235 => "Xbox Live ist in deinem Land nicht verfügbar.",
        2148916236 | 2148916237 => "Für dieses Konto ist eine Altersbestätigung bei Xbox nötig.",
        2148916238 => "Kinderkonto: Ein Erwachsener muss das Konto zu einer Microsoft-Familie hinzufügen.",
        _ => return None,
    })
}

#[derive(Debug, Clone)]
pub struct McAccount {
    pub uuid: String,
    pub name: String,
    pub mc_token: String,
    pub mc_token_expires: i64,
    pub ms_refresh_token: String,
}

async fn minecraft_from_ms(ms_access: &str) -> Res<(String, String, String, i64)> {
    let xbl: Value = http::post_json(
        "https://user.auth.xboxlive.com/user/authenticate",
        &json!({
            "Properties": { "AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": format!("d={ms_access}") },
            "RelyingParty": "http://auth.xboxlive.com",
            "TokenType": "JWT"
        }),
        &Default::default(),
    )
    .await
    .map_err(|e| Error::new(format!("Xbox-Anmeldung fehlgeschlagen ({})", e.message)))?;
    let uhs = xbl["DisplayClaims"]["xui"][0]["uhs"].as_str().unwrap_or("").to_string();

    let xsts: Value = match http::post_json(
        "https://xsts.auth.xboxlive.com/xsts/authorize",
        &json!({
            "Properties": { "SandboxId": "RETAIL", "UserTokens": [xbl["Token"]] },
            "RelyingParty": "rp://api.minecraftservices.com/",
            "TokenType": "JWT"
        }),
        &Default::default(),
    )
    .await
    {
        Ok(v) => v,
        Err(e) => {
            let xerr = serde_json::from_str::<Value>(e.body.as_deref().unwrap_or("{}")).ok().and_then(|b| b["XErr"].as_u64());
            return Err(Error::new(
                xerr.and_then(xsts_error).map(String::from).unwrap_or_else(|| format!("Xbox-Freigabe fehlgeschlagen ({})", e.message)),
            ));
        }
    };

    let mc: Value = match http::post_json(
        "https://api.minecraftservices.com/authentication/login_with_xbox",
        &json!({ "identityToken": format!("XBL3.0 x={uhs};{}", xsts["Token"].as_str().unwrap_or("")) }),
        &Default::default(),
    )
    .await
    {
        Ok(v) => v,
        Err(e) if e.status == Some(403) => {
            return Err(Error::coded(
                "Mojang hat deine Azure-App noch nicht für Minecraft freigeschaltet. Antrag: https://aka.ms/mce-reviewappid (siehe Anleitung).",
                "client",
            ))
        }
        Err(e) => return Err(Error::new(format!("Minecraft-Anmeldung fehlgeschlagen ({})", e.message))),
    };
    let token = mc["access_token"].as_str().unwrap_or("").to_string();
    let opts = http::Opts::default().header("Authorization", &format!("Bearer {token}"));
    let profile: Value = match http::get_json("https://api.minecraftservices.com/minecraft/profile", &opts).await {
        Ok(v) => v,
        Err(e) if e.status == Some(404) => {
            return Err(Error::coded("Dieses Microsoft-Konto besitzt Minecraft: Java Edition nicht (oder hat noch keinen Spielernamen).", "noGame"))
        }
        Err(e) => return Err(Error::new(format!("Profil konnte nicht geladen werden ({})", e.message))),
    };
    let expires = crate::profiles::now_ms() + mc["expires_in"].as_i64().unwrap_or(86400) * 1000 - 5 * 60 * 1000;
    Ok((
        profile["id"].as_str().unwrap_or("").to_string(),
        profile["name"].as_str().unwrap_or("").to_string(),
        token,
        expires,
    ))
}

/// Code aus dem Login-Fenster -> vollständiger Account.
pub async fn finish_login(client_id: &str, code: &str, pkce: &Pkce) -> Res<McAccount> {
    let ms = ms_token(client_id, &[
        ("grant_type", "authorization_code"),
        ("code", code),
        ("redirect_uri", REDIRECT_URI),
        ("code_verifier", &pkce.verifier),
    ])
    .await?;
    let (uuid, name, mc_token, mc_token_expires) = minecraft_from_ms(ms["access_token"].as_str().unwrap_or("")).await?;
    Ok(McAccount { uuid, name, mc_token, mc_token_expires, ms_refresh_token: ms["refresh_token"].as_str().unwrap_or("").to_string() })
}

/// Erneuert die Tokens eines Accounts mit dem gespeicherten Refresh-Token.
pub async fn refresh(client_id: &str, refresh_token: &str) -> Res<McAccount> {
    let ms = ms_token(client_id, &[("grant_type", "refresh_token"), ("refresh_token", refresh_token)]).await?;
    let (uuid, name, mc_token, mc_token_expires) = minecraft_from_ms(ms["access_token"].as_str().unwrap_or("")).await?;
    Ok(McAccount {
        uuid,
        name,
        mc_token,
        mc_token_expires,
        ms_refresh_token: ms["refresh_token"].as_str().unwrap_or(refresh_token).to_string(),
    })
}
