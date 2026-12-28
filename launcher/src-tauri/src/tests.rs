//! Tests für den Launcher-Kern (ohne Netzwerk). Copyright (c) 2026 Lennykennt.
use crate::launch::{build_arguments, redact, split_args, Ctx};
use crate::platform::Env;
use crate::{accounts, auth, content, install, maven, paths, profiles, rules, skins, versions};
use serde_json::{json, Map, Value};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{Arc, OnceLock};

fn home() -> &'static PathBuf {
    static H: OnceLock<PathBuf> = OnceLock::new();
    H.get_or_init(|| {
        let dir = std::env::temp_dir().join(format!("bananeclient-test-{}", rand::random::<u32>()));
        std::fs::create_dir_all(&dir).unwrap();
        std::env::set_var("BANANECLIENT_HOME", &dir);
        accounts::disable_keyring();
        paths::init(&dir);
        dir
    })
}

fn env(os: &str, arch: &str) -> Env {
    Env { os: os.into(), arch: arch.into(), os_version: "10.0".into(), features: Map::new() }
}

fn vanilla() -> Value {
    json!({
      "id": "1.21.11", "type": "release", "mainClass": "net.minecraft.client.main.Main",
      "assetIndex": { "id": "29", "url": "https://example/29.json", "sha1": "a", "size": 1 }, "assets": "29",
      "downloads": { "client": { "url": "https://example/client.jar", "sha1": "b", "size": 2 } },
      "javaVersion": { "component": "java-runtime-delta", "majorVersion": 21 },
      "libraries": [
        { "name": "com.mojang:brigadier:1.3.10", "downloads": { "artifact": { "path": "com/mojang/brigadier/1.3.10/brigadier-1.3.10.jar", "url": "https://libraries.minecraft.net/com/mojang/brigadier/1.3.10/brigadier-1.3.10.jar", "sha1": "c", "size": 3 } } },
        { "name": "org.lwjgl:lwjgl:3.3.3", "downloads": { "artifact": { "path": "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar", "url": "https://x/lwjgl.jar", "sha1": "d", "size": 4 } } },
        { "name": "org.lwjgl:lwjgl:3.3.3:natives-windows", "downloads": { "artifact": { "path": "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar", "url": "https://x/nw.jar", "sha1": "e", "size": 5 } }, "rules": [{ "action": "allow", "os": { "name": "windows" } }] },
        { "name": "org.lwjgl:lwjgl:3.3.3:natives-windows-arm64", "downloads": { "artifact": { "path": "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows-arm64.jar", "url": "https://x/nwa.jar", "sha1": "f", "size": 6 } }, "rules": [{ "action": "allow", "os": { "name": "windows" } }] },
        { "name": "org.lwjgl:lwjgl:3.3.3:natives-macos", "downloads": { "artifact": { "path": "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-macos.jar", "url": "https://x/nm.jar", "sha1": "g", "size": 7 } }, "rules": [{ "action": "allow", "os": { "name": "osx" } }] },
        { "name": "org.lwjgl:lwjgl:3.3.3:natives-macos-arm64", "downloads": { "artifact": { "path": "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-macos-arm64.jar", "url": "https://x/nma.jar", "sha1": "h", "size": 8 } }, "rules": [{ "action": "allow", "os": { "name": "osx" } }] },
        { "name": "org.ow2.asm:asm:9.0", "downloads": { "artifact": { "path": "org/ow2/asm/asm/9.0/asm-9.0.jar", "url": "https://x/asm-old.jar", "sha1": "i", "size": 9 } } }
      ],
      "arguments": {
        "game": ["--username", "${auth_player_name}", "--version", "${version_name}", "--gameDir", "${game_directory}", "--assetsDir", "${assets_root}", "--assetIndex", "${assets_index_name}", "--uuid", "${auth_uuid}", "--accessToken", "${auth_access_token}", "--userType", "${user_type}", "--versionType", "${version_type}",
          { "rules": [{ "action": "allow", "features": { "is_demo_user": true } }], "value": "--demo" },
          { "rules": [{ "action": "allow", "features": { "has_custom_resolution": true } }], "value": ["--width", "${resolution_width}", "--height", "${resolution_height}"] },
          { "rules": [{ "action": "allow", "features": { "is_quick_play_multiplayer": true } }], "value": ["--quickPlayMultiplayer", "${quickPlayMultiplayer}"] }],
        "jvm": [
          { "rules": [{ "action": "allow", "os": { "name": "osx" } }], "value": ["-XstartOnFirstThread"] },
          "-Djava.library.path=${natives_directory}", "-Dminecraft.launcher.brand=${launcher_name}", "-cp", "${classpath}"]
      }
    })
}

fn fabric() -> Value {
    json!({
      "id": "fabric-loader-0.17.3-1.21.11", "inheritsFrom": "1.21.11", "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
      "arguments": { "game": [], "jvm": ["-DFabricMcEmu= net.minecraft.client.main.Main "] },
      "libraries": [
        { "name": "org.ow2.asm:asm:9.8", "url": "https://maven.fabricmc.net/", "sha1": "j", "size": 10 },
        { "name": "net.fabricmc:fabric-loader:0.17.3", "url": "https://maven.fabricmc.net/" }
      ]
    })
}

fn noop() -> crate::install::Progress {
    Arc::new(|_: &str, _: usize, _: usize| {})
}

fn rt() -> tokio::runtime::Runtime {
    tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap()
}

fn mods_dir(p: &profiles::Profile) -> PathBuf {
    profiles::game_dir(p).join("mods")
}

fn write(p: &Path, s: &str) {
    std::fs::create_dir_all(p.parent().unwrap()).unwrap();
    std::fs::write(p, s).unwrap();
}

#[test]
fn regeln() {
    let win = env("windows", "x64");
    assert!(rules::allowed(None, &win));
    assert!(!rules::allowed(Some(&json!([{ "action": "allow", "os": { "name": "osx" } }])), &win));
    assert!(!rules::allowed(Some(&json!([{ "action": "allow" }, { "action": "disallow", "os": { "name": "windows" } }])), &win));
    assert!(!rules::allowed(Some(&json!([{ "action": "allow", "os": { "arch": "x86" } }])), &win));
    let mut f = win.clone();
    f.features.insert("has_custom_resolution".into(), json!(true));
    assert!(rules::allowed(Some(&json!([{ "action": "allow", "features": { "has_custom_resolution": true } }])), &f));
    assert!(!rules::allowed(Some(&json!([{ "action": "allow", "features": { "is_demo_user": true } }])), &win));
}

#[test]
fn maven_pfade() {
    assert_eq!(maven::maven_path("net.fabricmc:fabric-loader:0.17.3").unwrap(), "net/fabricmc/fabric-loader/0.17.3/fabric-loader-0.17.3.jar");
    assert_eq!(maven::maven_path("org.lwjgl:lwjgl:3.3.3:natives-windows").unwrap(), "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar");
    assert_eq!(maven::maven_path("a.b:c:1@zip").unwrap(), "a/b/c/1/c-1.zip");
    assert_eq!(maven::library_key("org.ow2.asm:asm:9.8"), "org.ow2.asm:asm");
    assert!(maven::maven_path("kaputt").is_err());
}

#[test]
fn fabric_zusammenfuehren() {
    let m = versions::merge(&fabric(), &vanilla());
    assert_eq!(m["mainClass"], "net.fabricmc.loader.impl.launch.knot.KnotClient");
    assert_eq!(m["jar"], "1.21.11");
    assert_eq!(m["assetIndex"]["id"], "29");
    assert_eq!(m["javaVersion"]["component"], "java-runtime-delta");
    let asm: Vec<&Value> = m["libraries"].as_array().unwrap().iter().filter(|l| l["name"].as_str().unwrap().starts_with("org.ow2.asm:asm:")).collect();
    assert_eq!(asm.len(), 1);
    assert_eq!(asm[0]["name"], "org.ow2.asm:asm:9.8");
    assert!(m["arguments"]["jvm"].as_array().unwrap().contains(&json!("-DFabricMcEmu= net.minecraft.client.main.Main ")));
}

#[test]
fn natives_je_system() {
    home();
    let m = versions::merge(&fabric(), &vanilla());
    let win = install::collect_libraries(&m, &env("windows", "x64")).unwrap();
    let names: Vec<String> = win.classpath.iter().map(|l| l.path.file_name().unwrap().to_string_lossy().into_owned()).collect();
    assert!(names.contains(&"lwjgl-3.3.3-natives-windows.jar".to_string()));
    assert!(!names.contains(&"lwjgl-3.3.3-natives-windows-arm64.jar".to_string()));
    assert!(!names.iter().any(|n| n.contains("macos")));
    let loader = win.classpath.iter().find(|l| l.path.ends_with("fabric-loader-0.17.3.jar")).unwrap();
    assert_eq!(loader.url, "https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.17.3/fabric-loader-0.17.3.jar");
    assert_eq!(win.natives.len(), 1);
    let mac = install::collect_libraries(&m, &env("osx", "arm64")).unwrap();
    let mac: Vec<String> = mac.classpath.iter().map(|l| l.path.file_name().unwrap().to_string_lossy().into_owned()).collect();
    assert!(mac.contains(&"lwjgl-3.3.3-natives-macos-arm64.jar".to_string()));
    assert!(!mac.contains(&"lwjgl-3.3.3-natives-macos.jar".to_string()));
}

fn test_auth() -> accounts::LaunchAuth {
    accounts::LaunchAuth { uuid: "abc".into(), name: "Steve".into(), access_token: "GEHEIM".into(), xuid: String::new() }
}

#[test]
fn startargumente() {
    let m = versions::merge(&fabric(), &vanilla());
    let profile = profiles::Profile { memory_mb: 4096, java_args: "-Dtest=\"a b\"".into(), server: "play.example.de".into(), ..Default::default() };
    let a = test_auth();
    let args = build_arguments(&Ctx {
        version: &m, profile: &profile, auth: &a, game_dir: Path::new("C:\\spiel"), natives_dir: Path::new("C:\\natives"),
        classpath: vec!["a.jar".into(), "b.jar".into()], assets_root: Path::new("C:\\assets"), game_assets: Path::new("C:\\assets"),
        env: env("windows", "x64"), library_dir: "C:\\libs".into(), fast: false, cds_archive: None,
    });
    let has = |x: &str| args.iter().any(|a| a == x);
    assert!(has("-Xmx4096M"));
    assert!(has("-Dtest=a b"));
    assert!(has("a.jar;b.jar"));
    assert!(!has("-XstartOnFirstThread"));
    assert!(has("-Djava.library.path=C:\\natives"));
    assert!(!has("--demo") && !has("--width"));
    let idx = |x: &str| args.iter().position(|a| a == x).unwrap();
    let main = idx("net.fabricmc.loader.impl.launch.knot.KnotClient");
    assert!(idx("-cp") < main && idx("--username") > main);
    assert_eq!(args[idx("--username") + 1], "Steve");
    assert_eq!(args[idx("--quickPlayMultiplayer") + 1], "play.example.de");
    assert_eq!(args.iter().filter(|a| *a == "--quickPlayMultiplayer").count(), 1);
    assert!(!args.iter().any(|a| a.contains("${")));
    assert!(!redact(&args.join(" "), "GEHEIM").contains("GEHEIM"));
}

#[test]
fn alte_versionen() {
    let old = json!({ "id": "1.8.9", "type": "release", "mainClass": "net.minecraft.client.main.Main", "assets": "1.8", "assetIndex": { "id": "1.8" }, "minecraftArguments": "--username ${auth_player_name} --session ${auth_session} --version ${version_name}", "libraries": [] });
    let profile = profiles::Profile { memory_mb: 2048, server: "mc.x.de:25566".into(), ..Default::default() };
    let a = accounts::LaunchAuth { uuid: "u".into(), name: "Alex".into(), access_token: "t".into(), xuid: String::new() };
    let args = build_arguments(&Ctx {
        version: &old, profile: &profile, auth: &a, game_dir: Path::new("/g"), natives_dir: Path::new("/n"), classpath: vec!["x.jar".into()],
        assets_root: Path::new("/a"), game_assets: Path::new("/a"), env: env("linux", "x64"), library_dir: "/l".into(), fast: false, cds_archive: None,
    });
    let idx = |x: &str| args.iter().position(|a| a == x).unwrap();
    assert!(args.iter().any(|a| a == "-Djava.library.path=/n"));
    assert_eq!(args[idx("--session") + 1], "token:t:u");
    assert_eq!(args[idx("--server") + 1], "mc.x.de");
    assert_eq!(args[idx("--port") + 1], "25566");
}

#[test]
fn pfad_ausbrueche() {
    let b = Path::new("/basis");
    assert!(paths::safe_join(b, "../boese.txt").is_err());
    assert!(paths::safe_join(b, "a/../../boese.txt").is_err());
    assert_eq!(paths::safe_join(b, "mods/x.jar").unwrap(), Path::new("/basis/mods/x.jar"));
}

#[test]
fn profile_verwalten() {
    home();
    let p = profiles::create(&json!({ "name": "PvP", "mcVersion": "1.21.11", "loader": "fabric" })).unwrap();
    assert!(mods_dir(&p).exists());
    let u = profiles::update(&p.id, &json!({ "memoryMb": 999999, "loader": "vanilla", "name": "  ", "vulkan": true })).unwrap();
    assert_eq!(u.memory_mb, 32768);
    assert_eq!(u.loader_version, None);
    assert_eq!(u.name, "Profil");
    assert!(!u.vulkan, "Vulkan nur in Fabric-Profilen");
    write(&mods_dir(&p).join("a.jar"), "x");
    let copy = profiles::duplicate(&p.id).unwrap();
    assert!(mods_dir(&copy).join("a.jar").exists());
    profiles::remove(&copy.id, true).unwrap();
    assert!(!profiles::game_dir(&copy).exists());
}

#[test]
fn inhalte() {
    home();
    let p = profiles::create(&json!({ "name": "Inhalte", "mcVersion": "1.21.11", "loader": "fabric" })).unwrap();
    write(&mods_dir(&p).join("sodium.jar"), "x");
    write(&mods_dir(&p).join("notiz.txt"), "x");
    let list = content::list_content(&p.id, "mod").unwrap();
    assert_eq!(list.as_array().unwrap().len(), 1);
    content::toggle_content(&p.id, "mod", "sodium.jar").unwrap();
    let list = content::list_content(&p.id, "mod").unwrap();
    assert_eq!(list[0]["enabled"], false);
    assert_eq!(list[0]["file"], "sodium.jar.disabled");
    content::toggle_content(&p.id, "mod", "sodium.jar.disabled").unwrap();
    assert_eq!(content::list_content(&p.id, "mod").unwrap()[0]["enabled"], true);
    assert!(content::toggle_content(&p.id, "mod", "../../x").is_err());
    content::remove_content(&p.id, "mod", "sodium.jar").unwrap();
    assert_eq!(content::list_content(&p.id, "mod").unwrap().as_array().unwrap().len(), 0);
}

#[test]
fn datapack_in_welt() {
    home();
    let p = profiles::create(&json!({ "name": "Welten", "mcVersion": "1.21.11", "loader": "vanilla" })).unwrap();
    let dir = profiles::game_dir(&p);
    write(&dir.join("saves/Meine Welt/level.dat"), "x");
    write(&dir.join("datapacks/pack.zip"), "zip");
    assert_eq!(content::list_worlds(&p.id).unwrap(), json!(["Meine Welt"]));
    content::copy_datapack_to_world(&p.id, "pack.zip", "Meine Welt").unwrap();
    assert!(dir.join("saves/Meine Welt/datapacks/pack.zip").exists());
    assert!(content::copy_datapack_to_world(&p.id, "pack.zip", "../../x").is_err());
}

#[test]
fn client_mod_nur_in_passende_profile() {
    let h = home();
    let jar = h.join("bananeclient-test.jar");
    write(&jar, "jar-inhalt");
    let r = rt();
    let van = profiles::create(&json!({ "name": "V", "mcVersion": "1.21.11", "loader": "vanilla" })).unwrap();
    assert_eq!(r.block_on(content::ensure_client_mod(&van, Some(jar.clone()), &noop())).unwrap(), None);
    assert!(!mods_dir(&van).join(content::CLIENT_JAR_NAME).exists());
    for mc in content::CLIENT_MOD_VERSIONS {
        let fab = profiles::create(&json!({ "name": "F", "mcVersion": mc, "loader": "fabric" })).unwrap();
        write(&mods_dir(&fab).join("fabric-api-0.1.jar"), "api");
        assert_eq!(r.block_on(content::ensure_client_mod(&fab, Some(jar.clone()), &noop())).unwrap(), None);
        assert_eq!(std::fs::read_to_string(mods_dir(&fab).join(content::CLIENT_JAR_NAME)).unwrap(), "jar-inhalt");
        let warn = r.block_on(content::ensure_client_mod(&fab, Some(h.join("fehlt.jar")), &noop())).unwrap();
        assert!(warn.unwrap().contains("nicht gefunden"));
    }
    let other = profiles::create(&json!({ "name": "O", "mcVersion": "1.19.4", "loader": "fabric" })).unwrap();
    write(&mods_dir(&other).join(content::CLIENT_JAR_NAME), "alt");
    r.block_on(content::ensure_client_mod(&other, Some(jar), &noop())).unwrap();
    assert!(!mods_dir(&other).join(content::CLIENT_JAR_NAME).exists(), "falsche Version wird entfernt");
}

#[test]
fn vulkanmod_schaltet_konflikte() {
    home();
    let r = rt();
    let p = profiles::create(&json!({ "name": "Vulkan", "mcVersion": "1.21.11", "loader": "fabric", "vulkan": true })).unwrap();
    assert!(p.vulkan);
    let mods = mods_dir(&p);
    write(&mods.join("vulkanmod_1.21.11-0.6.7.jar"), "v");
    write(&mods.join("sodium-fabric-0.8.jar"), "s");
    write(&mods.join("iris-1.9.jar"), "i");
    write(&mods.join("lithium-0.20.jar"), "l");
    r.block_on(content::sync_vulkan(&p, &noop())).unwrap();
    assert!(mods.join("sodium-fabric-0.8.jar.vulkan.disabled").exists());
    assert!(mods.join("iris-1.9.jar.vulkan.disabled").exists());
    assert!(mods.join("lithium-0.20.jar").exists(), "andere Mods bleiben an");
    let list = content::list_content(&p.id, "mod").unwrap();
    let sodium = list.as_array().unwrap().iter().find(|e| e["base"] == "sodium-fabric-0.8.jar").unwrap().clone();
    assert_eq!(sodium["enabled"], false);
    assert_eq!(sodium["locked"], true);
    assert!(content::toggle_content(&p.id, "mod", "sodium-fabric-0.8.jar.vulkan.disabled").is_err());

    let off = profiles::update(&p.id, &json!({ "vulkan": false })).unwrap();
    r.block_on(content::sync_vulkan(&off, &noop())).unwrap();
    assert!(mods.join("sodium-fabric-0.8.jar").exists());
    assert!(mods.join("iris-1.9.jar").exists());
    assert!(!mods.join("vulkanmod_1.21.11-0.6.7.jar").exists(), "VulkanMod wird entfernt");
}

#[test]
fn vulkan_eingebaut() {
    assert!(!content::vulkan_builtin("1.21.11"));
    assert!(!content::vulkan_builtin("26.3"));
    assert!(content::vulkan_builtin("26.4"));
    assert!(content::vulkan_builtin("27.1"));
    assert!(!content::vulkan_builtin("26w14a"));
}

fn make_zip(path: &Path, files: &[(&str, String)]) {
    let f = std::fs::File::create(path).unwrap();
    let mut z = zip::ZipWriter::new(f);
    for (name, data) in files {
        z.start_file(*name, zip::write::SimpleFileOptions::default()).unwrap();
        z.write_all(data.as_bytes()).unwrap();
    }
    z.finish().unwrap();
}

#[test]
fn mrpack_import() {
    let h = home();
    let r = rt();
    let good = h.join("good.mrpack");
    make_zip(&good, &[
        ("modrinth.index.json", json!({ "formatVersion": 1, "game": "minecraft", "name": "Testpack", "versionId": "1", "files": [], "dependencies": { "minecraft": "1.21.11", "fabric-loader": "0.17.3" } }).to_string()),
        ("overrides/config/test.txt", "hallo".into()),
        ("client-overrides/options.txt", "fov:0.5".into()),
    ]);
    let p = r.block_on(content::import_mrpack(&good, &noop(), None)).unwrap();
    assert_eq!(p.loader, "fabric");
    assert_eq!(p.loader_version.as_deref(), Some("0.17.3"));
    assert_eq!(std::fs::read_to_string(profiles::game_dir(&p).join("config/test.txt")).unwrap(), "hallo");
    assert!(profiles::game_dir(&p).join("options.txt").exists());

    let forge = h.join("forge.mrpack");
    make_zip(&forge, &[("modrinth.index.json", json!({ "name": "F", "files": [], "dependencies": { "minecraft": "1.20.1", "forge": "47" } }).to_string())]);
    assert!(r.block_on(content::import_mrpack(&forge, &noop(), None)).unwrap_err().message.contains("Fabric"));

    let evil = h.join("evil.mrpack");
    make_zip(&evil, &[("modrinth.index.json", json!({ "name": "Boese", "files": [{ "path": "../../boese.jar", "downloads": ["https://cdn.modrinth.com/x"], "hashes": {} }], "dependencies": { "minecraft": "1.21.11" } }).to_string())]);
    let err = r.block_on(content::import_mrpack(&evil, &noop(), None)).unwrap_err();
    assert!(err.message.contains("Unsicherer Pfad"), "{}", err.message);
    assert!(!profiles::list().iter().any(|x| x.name == "Boese"), "fehlgeschlagener Import wird entfernt");

    let host = h.join("host.mrpack");
    make_zip(&host, &[("modrinth.index.json", json!({ "name": "Host", "files": [{ "path": "mods/a.jar", "downloads": ["https://boese.example/a.jar"], "hashes": {} }], "dependencies": { "minecraft": "1.21.11" } }).to_string())]);
    assert!(r.block_on(content::import_mrpack(&host, &noop(), None)).unwrap_err().message.contains("nicht erlaubt"));
}

#[test]
fn accounts_wechseln() {
    home();
    accounts::test_upsert("u1", "Erster").unwrap();
    let l = accounts::test_upsert("u2", "Zweiter").unwrap();
    assert_eq!(l["accounts"].as_array().unwrap().len(), 2);
    assert_eq!(l["selected"], "u2");
    assert!(!l.to_string().contains("\"rt\""), "Tokens gehen nicht an die Oberfläche");
    assert_eq!(accounts::select("u1").unwrap()["selected"], "u1");
    assert_eq!(accounts::remove("u1").unwrap()["selected"], "u2");
    let a = rt().block_on(accounts::get_launch_auth("")).unwrap();
    assert_eq!(a.access_token, "mc");
}

#[test]
fn microsoft_weiterleitung() {
    let pk = auth::create_pkce();
    assert_eq!(auth::parse_redirect(&format!("{}?code=x&state={}", auth::REDIRECT_URI, pk.state), &pk), Some(auth::Redirect::Code("x".into())));
    assert!(matches!(auth::parse_redirect(&format!("{}?code=x&state=falsch", auth::REDIRECT_URI), &pk), Some(auth::Redirect::Failed(_))));
    assert_eq!(auth::parse_redirect("https://login.live.com/irgendwas", &pk), None);
}

#[test]
fn zusatzargumente() {
    assert_eq!(split_args("-Xss2M \"-Dpfad=C:\\Program Files\" '-Da=b c'"), vec!["-Xss2M", "-Dpfad=C:\\Program Files", "-Da=b c"]);
    assert!(split_args("").is_empty());
}

#[test]
fn sprache_weitergeben() {
    home();
    let p = profiles::create(&json!({ "name": "Sprache", "mcVersion": "1.21.11", "loader": "fabric" })).unwrap();
    let dir = profiles::game_dir(&p);
    let lang = || std::fs::read_to_string(dir.join("config/bananeclient-language.txt")).unwrap();
    let opts = || std::fs::read_to_string(dir.join("options.txt")).unwrap();
    content::write_language(&p, "en", "en_us", true).unwrap();
    assert_eq!(lang().trim(), "en");
    assert_eq!(opts(), "lang:en_us\n");
    std::fs::write(dir.join("options.txt"), "version:4440\nlang:de_de\nfov:0.0\n").unwrap();
    content::write_language(&p, "en", "en_us", true).unwrap();
    assert_eq!(opts(), "version:4440\nlang:en_us\nfov:0.0\n");
    content::write_language(&p, "de", "de_de", false).unwrap();
    assert!(opts().contains("lang:en_us"));
    assert_eq!(lang().trim(), "de");
}

// ---------- Skins ----------
fn skin_png(w: u32, h: u32, slim: bool) -> Vec<u8> {
    let mut px = vec![200u8; (w * h * 4) as usize];
    if slim && h == 64 {
        for y in 20..32 {
            for x in 52..56 {
                px[((y * w + x) * 4 + 3) as usize] = 0;
            }
        }
    }
    let mut out = Vec::new();
    {
        let mut enc = png::Encoder::new(&mut out, w, h);
        enc.set_color(png::ColorType::Rgba);
        enc.set_depth(png::BitDepth::Eight);
        enc.write_header().unwrap().write_image_data(&px).unwrap();
    }
    out
}

#[test]
fn skin_check_and_arm_width() {
    assert_eq!(skins::inspect(&skin_png(64, 64, false)).unwrap(), (64, 64, false));
    assert_eq!(skins::inspect(&skin_png(64, 64, true)).unwrap(), (64, 64, true));
    assert_eq!(skins::inspect(&skin_png(64, 32, false)).unwrap(), (64, 32, false));
    assert!(skins::inspect(&skin_png(32, 32, false)).unwrap_err().message.contains("64×64"));
    assert!(skins::inspect(b"GIF89a").is_err());
}

#[test]
fn skin_library_roundtrip() {
    home();
    let a = skins::add_bytes(&skin_png(64, 64, true), "  Banane\n", "auto").unwrap();
    assert_eq!(a["variant"], "slim");
    assert_eq!(a["name"], "Banane");
    assert!(a["data"].as_str().unwrap().starts_with("data:image/png;base64,"));
    let id = a["id"].as_str().unwrap().to_string();
    let b = skins::add_bytes(&skin_png(64, 64, false), "", "slim").unwrap();
    assert_eq!(b["variant"], "slim", "ausdrückliche Wahl gewinnt");
    assert_eq!(b["name"], "Neuer Skin");
    let u = skins::update(&id, Some("Süße Banane"), Some("classic")).unwrap();
    assert_eq!(u["name"], "Süße Banane");
    assert_eq!(u["variant"], "classic");
    assert!(skins::update(&id, None, Some("riesig")).is_err());
    let ids: Vec<String> = skins::list(None).as_array().unwrap().iter().map(|s| s["id"].as_str().unwrap().to_string()).collect();
    assert!(ids.contains(&id));
    skins::remove(&id).unwrap();
    assert!(!skins::list(None).as_array().unwrap().iter().any(|s| s["id"] == id.as_str()));
}

#[test]
fn skin_textures_and_names() {
    let tex = json!({ "textures": { "SKIN": { "url": "http://textures.minecraft.net/texture/abc123", "metadata": { "model": "slim" } } } });
    let value = base64::Engine::encode(&base64::engine::general_purpose::STANDARD, tex.to_string());
    let prof = json!({ "id": "x", "properties": [{ "name": "textures", "value": value }] });
    assert_eq!(skins::parse_textures_property(&prof), Some(("http://textures.minecraft.net/texture/abc123".into(), true)));
    assert_eq!(skins::parse_textures_property(&json!({ "properties": [] })), None);
    assert_eq!(skins::texture_url("http://textures.minecraft.net/texture/abc").as_deref(), Some("https://textures.minecraft.net/texture/abc"));
    assert_eq!(skins::texture_url("https://example.com/texture/abc"), None);
    assert!(skins::valid_player_name("Lenny_kennt1"));
    assert!(!skins::valid_player_name("a/b"));
    assert!(!skins::valid_player_name("viel_zu_langer_name_hier"));
}

#[test]
fn youtube_links_erkennen() {
    use crate::video::{start_seconds, watch_url, youtube_id};
    let id = Some("dQw4w9WgXcQ".to_string());
    assert_eq!(youtube_id("https://www.youtube.com/watch?v=dQw4w9WgXcQ"), id);
    assert_eq!(youtube_id("https://youtu.be/dQw4w9WgXcQ?si=abc"), id);
    assert_eq!(youtube_id("youtube.com/shorts/dQw4w9WgXcQ"), id);
    assert_eq!(youtube_id("https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ"), id);
    assert_eq!(youtube_id("https://www.youtube.com/embed/dQw4w9WgXcQ"), id);
    assert_eq!(youtube_id("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=x"), id);
    assert_eq!(youtube_id("  https://www.youtube.com/live/dQw4w9WgXcQ  "), id);
    assert_eq!(youtube_id("https://example.com/watch?v=dQw4w9WgXcQ"), None);
    assert_eq!(youtube_id("https://www.youtube.com/watch?v=<script>"), None);
    assert_eq!(youtube_id("hallo"), None);
    assert_eq!(start_seconds("https://youtu.be/dQw4w9WgXcQ?t=90"), Some(90));
    assert_eq!(start_seconds("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1m30s"), Some(90));
    assert_eq!(watch_url("https://youtu.be/dQw4w9WgXcQ?t=42").as_deref(), Some("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s"));
    assert_eq!(watch_url("https://youtu.be/dQw4w9WgXcQ").as_deref(), Some("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
}

#[test]
fn zusatz_mods_nur_in_passende_profile() {
    let h = home();
    let extra = h.join("extra");
    std::fs::create_dir_all(&extra).unwrap();
    let jar = extra.join("8in1.jar");
    write(&jar, "achtinone");
    let fab = profiles::create(&json!({ "name": "E", "mcVersion": "1.21.11", "loader": "fabric" })).unwrap();
    write(&mods_dir(&fab).join("eigene-mod.jar"), "meins");
    content::sync_extra_mods(&fab, &[jar.clone()]).unwrap();
    let target = mods_dir(&fab).join(format!("{}8in1.jar", content::EXTRA_PREFIX));
    assert_eq!(std::fs::read_to_string(&target).unwrap(), "achtinone");
    // ohne Zusatz-Mods wird die verwaltete Datei entfernt, die eigene Mod bleibt
    content::sync_extra_mods(&fab, &[]).unwrap();
    assert!(!target.exists());
    assert!(mods_dir(&fab).join("eigene-mod.jar").exists());
    // Vanilla-Profil bekommt nie Zusatz-Mods
    let van = profiles::create(&json!({ "name": "V2", "mcVersion": "1.21.11", "loader": "vanilla" })).unwrap();
    content::sync_extra_mods(&van, &[jar]).unwrap();
    assert!(!mods_dir(&van).join(format!("{}8in1.jar", content::EXTRA_PREFIX)).exists());
}

#[test]
fn profile_aus_anderen_launchern_finden_und_uebernehmen() {
    use crate::importer::{scan_in, import, version_in};
    assert_eq!(version_in("Fabulously Optimized 1.21.4").as_deref(), Some("1.21.4"));
    assert_eq!(version_in("fabric-1.20.1").as_deref(), Some("1.20.1"));
    assert_eq!(version_in("Mein Pack").as_deref(), None);
    let base = home().join("fremd");
    let appdata = base.join("AppData");
    let user = base.join("User");
    // .minecraft mit Paketen und Einstellungen
    write(&appdata.join(".minecraft").join("resourcepacks").join("Pack.zip"), "zip");
    write(&appdata.join(".minecraft").join("options.txt"), "fov:0.5");
    // Lunar mit eigenem Fabric-Ordner
    write(&user.join(".lunarclient").join("profiles").join("lunar").join("1.21").join("mods").join("fabric-1.21.11").join("zoom.jar"), "z");
    // Prism-Instanz mit Fabric
    let prism = appdata.join("PrismLauncher").join("instances").join("PvP");
    write(&prism.join("mmc-pack.json"), r#"{"components":[{"uid":"net.minecraft","version":"1.20.1"},{"uid":"net.fabricmc.fabric-loader","version":"0.16.0"}]}"#);
    write(&prism.join("instance.cfg"), "name=Mein PvP\n");
    write(&prism.join(".minecraft").join("mods").join("sodium.jar"), "s");
    write(&prism.join(".minecraft").join("mods").join("bananeclient.jar"), "alt");
    // CurseForge mit Forge
    let cf = user.join("curseforge").join("minecraft").join("Instances").join("RLCraft");
    write(&cf.join("minecraftinstance.json"), r#"{"name":"RLCraft","gameVersion":"1.12.2","baseModLoader":{"name":"forge-14.23.5"}}"#);
    write(&cf.join("mods").join("big.jar"), "f");

    let list = scan_in(&appdata, &user);
    let mc = list.iter().find(|s| s.launcher == "Minecraft Launcher").expect("Minecraft Launcher");
    assert_eq!((mc.resourcepacks, mc.has_options, mc.loader.as_str()), (1, true, "vanilla"));
    let lunar = list.iter().find(|s| s.launcher == "Lunar Client").expect("Lunar");
    assert_eq!((lunar.mc_version.as_deref(), lunar.mods, lunar.loader.as_str()), (Some("1.21.11"), 1, "fabric"));
    let pr = list.iter().find(|s| s.launcher == "Prism Launcher").expect("Prism");
    assert_eq!((pr.name.as_str(), pr.mc_version.as_deref(), pr.loader.as_str(), pr.mods), ("Mein PvP", Some("1.20.1"), "fabric", 2));
    let forge = list.iter().find(|s| s.launcher == "CurseForge").expect("CurseForge");
    assert_eq!((forge.loader.as_str(), forge.mc_version.as_deref()), ("forge", Some("1.12.2")));

    // Prism übernehmen: Mods ohne alte Client-Mod
    let (p, sum) = import(pr, "", "1.20.1").unwrap();
    assert_eq!((p.name.as_str(), p.loader.as_str(), p.mc_version.as_str()), ("Mein PvP", "fabric", "1.20.1"));
    assert!(mods_dir(&p).join("sodium.jar").exists());
    assert!(!mods_dir(&p).join("bananeclient.jar").exists());
    assert_eq!(sum["mods"], 1);
    // Lunar übernehmen: Mods aus dem Lunar-Ordner, Pakete und Einstellungen aus .minecraft
    let (l, _) = import(lunar, "Von Lunar", "1.21.11").unwrap();
    let g = profiles::game_dir(&l);
    assert!(g.join("mods").join("zoom.jar").exists() && g.join("resourcepacks").join("Pack.zip").exists() && g.join("options.txt").exists());
    // Forge-Mods passen nicht in ein Fabric-/Vanilla-Profil
    let (f, sum) = import(forge, "", "1.12.2").unwrap();
    assert_eq!(f.loader, "vanilla");
    assert_eq!(sum["skippedMods"], 1);
}

#[test]
fn badge_server_adresse() {
    use crate::badges::clean_server;
    assert_eq!(clean_server(" https://banana-badges.lenny.workers.dev/ ").as_deref(), Some("https://banana-badges.lenny.workers.dev"));
    assert_eq!(clean_server("http://unsicher.example"), None);
    assert_eq!(clean_server("kein link"), None);
    assert_eq!(clean_server(""), None);
}

#[test]
fn einstellungen_fuer_alle_profile() {
    let base = std::env::temp_dir().join(format!("bc-shared-{}", rand::random::<u32>()));
    let (a, b, shared) = (base.join("a"), base.join("b"), base.join("shared"));
    write(&a.join("options.txt"), "version:4671\nfov:0.5\nresourcePacks:[\"vanilla\",\"file/A.zip\"]\nkey_key.jump:key.keyboard.space\n");
    write(&a.join("config/bananeclient.json"), r#"{"modules":{"Zoom":{"enabled":true},"Nur121":{"x":1}},"waypoints":{"server:a":[1]}}"#);
    write(&b.join("options.txt"), "version:3465\nfov:0.0\nresourcePacks:[\"vanilla\",\"file/B.zip\"]\ngamma:1.0\n");
    write(&b.join("config/bananeclient.json"), r#"{"modules":{"Zoom":{"enabled":false},"Nur120":{"y":2}}}"#);
    // Profil A wurde gespielt -> gesichert, dann startet Profil B
    crate::shared_settings::push_from(&a, &shared).unwrap();
    crate::shared_settings::pull_into(&shared, &b).unwrap();
    let ob = std::fs::read_to_string(b.join("options.txt")).unwrap();
    assert!(ob.contains("fov:0.5"), "{ob}");
    assert!(ob.contains("key_key.jump:key.keyboard.space"));
    assert!(ob.contains("gamma:1.0"), "eigene Werte bleiben");
    assert!(ob.contains("version:3465") && !ob.contains("4671"), "Datenversion bleibt je Profil");
    assert!(ob.contains("file/B.zip") && !ob.contains("file/A.zip"), "Ressourcenpakete bleiben je Profil");
    let cb: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(b.join("config/bananeclient.json")).unwrap()).unwrap();
    assert_eq!(cb["modules"]["Zoom"]["enabled"], true);
    assert_eq!(cb["modules"]["Nur120"]["y"], 2, "Module nur dieser Version bleiben");
    assert_eq!(cb["waypoints"]["server:a"][0], 1);
    // B wird gespielt und geaendert -> zurueck in A
    write(&b.join("options.txt"), &ob.replace("fov:0.5", "fov:0.8"));
    crate::shared_settings::push_from(&b, &shared).unwrap();
    crate::shared_settings::pull_into(&shared, &a).unwrap();
    let oa = std::fs::read_to_string(a.join("options.txt")).unwrap();
    assert!(oa.contains("fov:0.8") && oa.contains("version:4671") && oa.contains("file/A.zip"), "{oa}");
    let so = std::fs::read_to_string(shared.join("options.txt")).unwrap();
    assert!(so.starts_with("version:4671"), "neueste Datenversion gemerkt: {so}");
    // Neues Profil ohne options.txt bekommt alles
    let c = base.join("c");
    crate::shared_settings::pull_into(&shared, &c).unwrap();
    let oc = std::fs::read_to_string(c.join("options.txt")).unwrap();
    assert!(oc.starts_with("version:4671") && oc.contains("fov:0.8") && !oc.contains("resourcePacks"), "{oc}");
    let _ = std::fs::remove_dir_all(&base);
}

#[test]
fn modpack_version_mit_banana_client() {
    use serde_json::json;
    let mr = vec![
        json!({"id":"neu","version_type":"release","loaders":["fabric"],"game_versions":["1.21.4"]}),
        json!({"id":"beta","version_type":"beta","loaders":["fabric"],"game_versions":["1.21.11"]}),
        json!({"id":"passt","version_type":"release","loaders":["fabric"],"game_versions":["1.21.11"]}),
        json!({"id":"forge","version_type":"release","loaders":["forge"],"game_versions":["1.20.1"]}),
    ];
    assert_eq!(content::pick_modrinth_pack_version(&mr).unwrap()["id"], "passt");
    assert_eq!(content::pick_modrinth_pack_version(&mr[..2]).unwrap()["id"], "beta");
    assert_eq!(content::pick_modrinth_pack_version(&mr[..1]).unwrap()["id"], "neu", "sonst wie bisher die neueste");
    let cf = vec![
        json!({"id":1,"releaseType":1,"gameVersions":["1.21.4","Fabric"]}),
        json!({"id":2,"releaseType":1,"gameVersions":["1.20.1","Forge"]}),
        json!({"id":3,"releaseType":1,"gameVersions":["1.20.1","Fabric"]}),
    ];
    assert_eq!(content::pick_curseforge_pack_file(&cf).unwrap()["id"], 3);
    assert_eq!(content::pick_curseforge_pack_file(&cf[..2]).unwrap()["id"], 1);
}

#[test]
fn schnellstart_argumente() {
    let m = versions::merge(&fabric(), &vanilla());
    let profile = profiles::Profile { memory_mb: 6144, ..Default::default() };
    let a = test_auth();
    let ctx = |fast: bool, cds: Option<std::path::PathBuf>| {
        build_arguments(&Ctx {
            version: &m, profile: &profile, auth: &a, game_dir: Path::new("/g"), natives_dir: Path::new("/n"), classpath: vec!["x.jar".into()],
            assets_root: Path::new("/a"), game_assets: Path::new("/a"), env: env("linux", "x64"), library_dir: "/l".into(), fast, cds_archive: cds,
        })
    };
    let slow = ctx(false, None);
    assert!(slow.iter().any(|x| x == "-Xms1024M"));
    assert!(!slow.iter().any(|x| x.contains("SharedArchive")));
    let fast = ctx(true, Some("/cache/cds/1.21.11.jsa".into()));
    assert!(fast.iter().any(|x| x == "-Xms6144M"), "Startspeicher = Höchstspeicher");
    assert!(fast.iter().any(|x| x == "-XX:+AutoCreateSharedArchive"));
    assert!(fast.iter().any(|x| x == "-XX:SharedArchiveFile=/cache/cds/1.21.11.jsa"));
    let main = fast.iter().position(|x| x == "net.fabricmc.loader.impl.launch.knot.KnotClient").unwrap();
    assert!(fast.iter().position(|x| x == "-XX:+AutoCreateSharedArchive").unwrap() < main, "JVM-Optionen vor der Hauptklasse");
    // Ohne Archiv (z. B. Java 17 für 1.20.1): kein CDS-Schalter
    assert!(!ctx(true, None).iter().any(|x| x.contains("SharedArchive")));
}

#[test]
fn gepruefte_dateien_merken() {
    let dir = std::env::temp_dir().join(format!("bc-verify-{}", rand::random::<u32>()));
    std::fs::create_dir_all(&dir).unwrap();
    let f = dir.join("lib.jar");
    std::fs::write(&f, b"hallo").unwrap();
    let sha = "fd4a1b8e5f1e1a3f8b5d38c0b4d81b0e6e6e3c7c"; // absichtlich falsch: darf nie als gueltig gelten
    let rt = tokio::runtime::Runtime::new().unwrap();
    assert!(!rt.block_on(crate::http::is_valid(&f, Some(sha), Some(5))));
    let real = rt.block_on(crate::http::sha1_file(&f)).unwrap();
    assert!(rt.block_on(crate::http::is_valid(&f, Some(&real), Some(5))));
    let meta = std::fs::metadata(&f).unwrap();
    assert!(crate::http::verified::is_known(&f, &meta, &real), "nach der Prüfung gemerkt");
    assert!(!crate::http::verified::is_known(&f, &meta, sha), "andere Prüfsumme zählt nicht");
    // Datei geändert (andere Größe) -> wieder richtig prüfen
    std::thread::sleep(std::time::Duration::from_millis(20));
    std::fs::write(&f, b"hallo welt").unwrap();
    let meta2 = std::fs::metadata(&f).unwrap();
    assert!(!crate::http::verified::is_known(&f, &meta2, &real));
    assert!(!rt.block_on(crate::http::is_valid(&f, Some(&real), Some(10))));
    let _ = std::fs::remove_dir_all(&dir);
}

#[test]
fn himmel_vorlagen_und_umrechnung() {
    use crate::sky;
    for (id, _) in sky::PRESETS {
        let img = sky::preset(id, 32).unwrap();
        assert_eq!((img.w, img.h), (96, 64), "{id}");
    }
    // PNG hin und zurück, Skybox 3:2 bleibt 3:2
    let pano = sky::preset("sunset", 64).unwrap();
    let back = sky::decode_image(&sky::encode_png(&pano).unwrap()).unwrap();
    assert_eq!((back.w, back.h), (192, 128));
    assert_eq!(sky::from_image(&back).w * 2, sky::from_image(&back).h * 3);
    // Seiten treffen sich: Westen (rechter Rand) und Norden (linker Rand) zeigen in dieselbe Richtung
    assert_eq!(sky::face_dir(0, 1, 1.0, 0.0), sky::face_dir(1, 1, -1.0, 0.0));
    assert_eq!(sky::face_dir(1, 1, 1.0, 0.0), sky::face_dir(2, 1, -1.0, 0.0));

    // Gegenprobe mit den Drehungen aus Nuit/FabricSkyBoxes (Utils.MATRIX4F_ROTATED_FACE, JOML-Reihenfolge):
    // Grundfläche y = -1, Bild-u nach +x, Bild-v (nach unten) nach +z.
    let (c, s_) = (|d: f64| d.to_radians().cos(), |d: f64| d.to_radians().sin());
    let rx = |p: [f64; 3], d: f64| [p[0], p[1] * c(d) - p[2] * s_(d), p[1] * s_(d) + p[2] * c(d)];
    let ry = |p: [f64; 3], d: f64| [p[0] * c(d) + p[2] * s_(d), p[1], -p[0] * s_(d) + p[2] * c(d)];
    let rz = |p: [f64; 3], d: f64| [p[0] * c(d) - p[1] * s_(d), p[0] * s_(d) + p[1] * c(d), p[2]];
    // Feld (Spalte, Zeile) -> Nuit-Seite: 0 unten, 1 Norden, 2 Süden, 3 oben, 4 Osten, 5 Westen
    let faces = [((0, 0), 0), ((1, 1), 1), ((2, 0), 2), ((1, 0), 3), ((2, 1), 4), ((0, 1), 5)];
    for ((col, row), face) in faces {
        for (u, v) in [(-0.7, 0.3), (0.5, -0.9), (0.0, 0.0)] {
            let base = [u, -1.0, -v];
            let p = match face {
                0 => base,
                1 => rx(base, 90.0),
                2 => rx(ry(base, 180.0), -90.0),
                3 => rx(base, 180.0),
                4 => rz(ry(base, -90.0), 90.0),
                _ => rz(ry(base, 90.0), -90.0),
            };
            let d = sky::face_dir(col, row, u, v);
            for k in 0..3 {
                assert!((p[k] - d[k]).abs() < 1e-9, "Seite {face} ({u},{v}): {p:?} != {d:?}");
            }
        }
    }
    // Bildertafel: Nuit zählt spaltenweise, alle Felder müssen belegt sein
    assert_eq!(sky::grid(1), (1, 1));
    assert_eq!(sky::grid(5), (2, 3));
    assert_eq!(sky::grid(48), (7, 7));
}

#[test]
fn himmel_bibliothek_und_zusatzmod() {
    use crate::sky;
    use std::io::Read;
    let base = std::env::temp_dir().join(format!("bc-skies-{}", rand::random::<u32>()));
    let a = sky::add_preset(&base, "night").unwrap();
    assert_eq!(sky::add_preset(&base, "night").unwrap().id, a.id, "Vorlage nicht doppelt");
    // Animiertes GIF (3 Bilder, 2:1 Panorama) bauen und einlesen
    let mut gif = Vec::new();
    {
        let mut enc = image::codecs::gif::GifEncoder::new(&mut gif);
        for (i, col) in [[255u8, 0, 0, 255], [0, 255, 0, 255], [0, 0, 255, 255]].iter().enumerate() {
            let buf = image::RgbaImage::from_pixel(64, 32, image::Rgba(*col));
            let delay = image::Delay::from_numer_denom_ms(100 + i as u32 * 50, 1);
            enc.encode_frame(image::Frame::from_parts(buf, 0, 0, delay)).unwrap();
        }
    }
    let anim = sky::import_bytes(&base, "Regenbogen", &gif).unwrap();
    assert!(anim.animated);
    assert_eq!(anim.frame_ms.len(), 3);
    assert_eq!(anim.frame_ms[0], 100);
    let jpg = {
        let mut out = std::io::Cursor::new(Vec::new());
        image::DynamicImage::ImageRgba8(image::RgbaImage::from_pixel(300, 120, image::Rgba([10, 120, 200, 255])))
            .to_rgb8()
            .write_to(&mut out, image::ImageFormat::Jpeg)
            .unwrap();
        out.into_inner()
    };
    let photo = sky::import_bytes(&base, "Foto", &jpg).unwrap();
    assert!(!photo.animated);
    assert_eq!(sky::list_in(&base).len(), 3);

    let read_zip = |bytes: &[u8]| {
        let mut z = zip::ZipArchive::new(std::io::Cursor::new(bytes.to_vec())).unwrap();
        let mut files = std::collections::HashMap::new();
        for i in 0..z.len() {
            let mut f = z.by_index(i).unwrap();
            let mut b = Vec::new();
            f.read_to_end(&mut b).unwrap();
            files.insert(f.name().to_string(), b);
        }
        files
    };
    let skies = sky::list_in(&base);
    // Nuit (1.21.11): JSON unter assets/nuit/sky, Namensraum beginnt mit "nuit"
    let jar = sky::build_jar(&base, &skies, &anim.id, "1.21.11").unwrap();
    assert_eq!(jar, sky::build_jar(&base, &skies, &anim.id, "1.21.11").unwrap(), "gleicher Inhalt = gleiche Datei");
    let f = read_zip(&jar);
    let fmj: serde_json::Value = serde_json::from_slice(&f["fabric.mod.json"]).unwrap();
    assert_eq!(fmj["id"], "bananeclient_sky");
    let j: serde_json::Value = serde_json::from_slice(&f[&format!("assets/nuit/sky/bananeclient/{}.json", anim.id)]).unwrap();
    assert_eq!(j["type"], "multi-textured");
    assert_eq!(j["schemaVersion"], 1);
    assert_eq!(j["properties"]["layer"], 10, "ausgewählter Himmel ganz oben");
    let at = &j["animatableTextures"][0];
    assert_eq!((at["gridColumns"].as_u64(), at["gridRows"].as_u64()), (Some(2), Some(2)), "3 Bilder -> 2 x 2 Felder");
    assert_eq!(at["frameDuration"]["1"], 100);
    assert_eq!(at["frameDuration"]["4"], 1, "leeres Feld wird übersprungen");
    let night: serde_json::Value = serde_json::from_slice(&f[&format!("assets/nuit/sky/bananeclient/{}.json", a.id)]).unwrap();
    assert_eq!(night["type"], "square-textured");
    assert_eq!(night["texture"], format!("bananeclient_sky:textures/sky/{}.png", a.id));
    assert_eq!(night["properties"]["layer"], 0);
    assert!(night["properties"].get("occluder").is_none(), "occluder erst ab 26.4");
    let deko: serde_json::Value = serde_json::from_slice(&f[&format!("assets/nuit/sky/bananeclient/{}_deko.json", a.id)]).unwrap();
    assert_eq!(deko["type"], "decorations");
    // Bildertafel hat die richtige Größe (Feld = 3:2-Skybox)
    let sheet = sky::decode_image(&f[&format!("assets/bananeclient_sky/textures/sky/{}.png", anim.id)]).unwrap();
    let cols = at["gridColumns"].as_u64().unwrap() as u32;
    let rows = at["gridRows"].as_u64().unwrap() as u32;
    assert_eq!(sheet.w / cols * 2, sheet.h / rows * 3);
    // 26.4: zusätzlich occluder aus
    let f26 = read_zip(&sky::build_jar(&base, &skies, &a.id, "26.4").unwrap());
    let n26: serde_json::Value = serde_json::from_slice(&f26[&format!("assets/nuit/sky/bananeclient/{}.json", a.id)]).unwrap();
    assert_eq!(n26["properties"]["occluder"]["enabled"], false);
    // FabricSkyBoxes (1.20.1): altes Format mit Einzelbildern
    let f120 = read_zip(&sky::build_jar(&base, &skies, &a.id, "1.20.1").unwrap());
    let fsb: serde_json::Value = serde_json::from_slice(&f120[&format!("assets/bananeclient_sky/sky/{}.json", anim.id)]).unwrap();
    assert_eq!(fsb["type"], "single-sprite-animated-square-textured");
    assert_eq!(fsb["schemaVersion"], 2);
    assert_eq!(fsb["properties"]["fade"]["alwaysOn"], true);
    assert_eq!(fsb["animationTextures"].as_array().unwrap().len(), 3);
    assert!(f120.contains_key(&format!("assets/bananeclient_sky/textures/sky/{}_f002.png", anim.id)));
    let fsb_n: serde_json::Value = serde_json::from_slice(&f120[&format!("assets/bananeclient_sky/sky/{}_deko.json", a.id)]).unwrap();
    assert_eq!(fsb_n["decorations"]["showSun"], true);
    assert_eq!(fsb_n["properties"]["priority"], 11);
    assert_eq!(sky::key_of("1.20.1", "x", true), "bananeclient_sky:sky/x_deko.json");
    assert_eq!(sky::key_of("26.4", "x", false), "nuit:sky/bananeclient/x.json");

    // Ins Profil legen und wieder entfernen
    let game = base.join("game");
    assert!(sky::sync_profile(&game, &base, &a.id, "1.21.11").unwrap());
    assert!(game.join("mods/bananeclient-sky.jar").exists());
    let list: serde_json::Value = serde_json::from_str(&std::fs::read_to_string(game.join("config/bananeclient-skies.json")).unwrap()).unwrap();
    assert_eq!(list["selected"], a.id.as_str());
    assert_eq!(list["skies"].as_array().unwrap().len(), 3);
    assert!(!sky::sync_profile(&game, &base, "", "1.21.11").unwrap());
    assert!(!game.join("mods/bananeclient-sky.jar").exists());
    sky::remove(&base, &photo.id).unwrap();
    assert_eq!(sky::list_in(&base).len(), 2);
    let _ = std::fs::remove_dir_all(&base);
}

#[test]
fn songtexte_spotify_und_lrc() {
    use crate::lyrics::{parse_lrc, parse_tasklist, Player, Tracker};
    let out = "\"Spotify.exe\",\"1234\",\"Console\",\"1\",\"120.000 K\",\"Running\",\"PC\\\\Lenny\",\"0:00:05\",\"N/A\"\r\n\"Spotify.exe\",\"5678\",\"Console\",\"1\",\"300.000 K\",\"Running\",\"PC\\\\Lenny\",\"0:01:10\",\"Cro - Bye Bye\"\r\n";
    assert_eq!(parse_tasklist(out), Player::Playing { artist: "Cro".into(), title: "Bye Bye".into() });
    let paused = "\"Spotify.exe\",\"5678\",\"Console\",\"1\",\"300.000 K\",\"Running\",\"PC\\\\Lenny\",\"0:01:10\",\"Spotify Premium\"\r\n";
    assert_eq!(parse_tasklist(paused), Player::Paused);
    assert_eq!(parse_tasklist("INFO: No tasks are running which match the specified criteria.\r\n"), Player::Off);
    // Titel mit Bindestrich: am ersten " - " trennen
    let dash = "\"Spotify.exe\",\"1\",\"C\",\"1\",\"1 K\",\"R\",\"U\",\"0\",\"Queen - Bohemian Rhapsody - Remastered 2011\"";
    assert_eq!(parse_tasklist(dash), Player::Playing { artist: "Queen".into(), title: "Bohemian Rhapsody - Remastered 2011".into() });

    let lrc = "[ar:Test]\n[00:01.50] Erste Zeile\n[00:05.00][00:20.25] Refrain\n[01:02.003] Letzte\nohne Zeit";
    let l = parse_lrc(lrc);
    assert_eq!(l, vec![(1500, "Erste Zeile".into()), (5000, "Refrain".into()), (20250, "Refrain".into()), (62003, "Letzte".into())]);

    let mut t = Tracker::default();
    let song = Player::Playing { artist: "A".into(), title: "B".into() };
    assert!(t.update(&song, 1000), "neues Lied");
    assert!(!t.update(&song, 3000));
    assert_eq!(t.position(3000), 2000);
    t.update(&Player::Paused, 4000);
    assert_eq!(t.position(9000), 3000, "Pause hält die Zeit an");
    t.update(&song, 10000);
    assert_eq!(t.position(11000), 4000, "weiter nach der Pause");
    assert_eq!(t.to_json(11000)["positionMs"], 4000);
}

#[test]
fn songtexte_genaue_position() {
    use crate::lyrics::{parse_media_line, parse_playerctl, Player, Tracker};
    let p = parse_media_line(r#"{"ok":true,"title":"Bye Bye","artist":"Cro","pos":61500,"playing":true}"#).unwrap();
    assert_eq!(p, Player::Exact { artist: "Cro".into(), title: "Bye Bye".into(), position_ms: 61500, playing: true });
    assert_eq!(parse_media_line(r#"{"ok":false}"#), Some(Player::Off));
    assert_eq!(parse_media_line("kaputt"), None);
    let mut t = Tracker::default();
    assert!(t.update(&p, 1000), "neues Lied");
    assert_eq!(t.position(2500), 63000, "Position läuft weiter");
    let paused = Player::Exact { artist: "Cro".into(), title: "Bye Bye".into(), position_ms: 70000, playing: false };
    assert!(!t.update(&paused, 3000));
    assert_eq!(t.position(9000), 70000, "Pause");
    assert_eq!(parse_playerctl("Playing\tCro\tBye Bye\t12345678\n"), Player::Exact { artist: "Cro".into(), title: "Bye Bye".into(), position_ms: 12345, playing: true });
    assert_eq!(parse_playerctl("No players found"), Player::Off);
}
