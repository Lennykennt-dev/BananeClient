# Banana Client

Eigener Minecraft-Launcher mit Client-Mod, ohne Cheats.

| Ordner | Inhalt |
|---|---|
| `mod/` | Fabric-Mod für Minecraft 1.21.11: Client-Menü (Rechtsshift), 89 Module (viele wie bei Lunar Client: Freelook, eigener Himmel auch animiert, Songtexte, Toggle Sneak, Chunk-Grenzen, Lichtlevel, Wetter & Zeit …), Themes und eigenes Design, selbst gemaltes Fadenkreuz, frei verschiebbares HUD, Wegpunkte in der Welt, Fullbright, Freecam, Rüstungsleiste, Effekt-Status, Essens-Info, Tiefer stellen, PvP-Anzeigen (Reach, Combo, Gegner-Info, Hitboxen …), Video-Fenster und Import aus anderen Launchern (Lunar, Modrinth, CurseForge, Prism) im Launcher, 8in1 für 1.21.11, Banana-Badges, Zoom, FPS-Boost, Englisch (Standard) und Deutsch |
| `mod-26.4/` | Dieselbe Mod für Minecraft 26.4 (Vulkan-Renderer von Mojang) |
| `server/badges/` | Badge-Server (Cloudflare Worker) für Owner/Admin/Developer/Mod/Member |
| `mod-1.20.1/` | Dieselbe Mod für Minecraft 1.20.1 (Java 17) |
| `launcher/` | Launcher in Rust (Tauri): Profile, Modrinth/CurseForge, Modpacks, mehrere Microsoft-Accounts, Log-Fenster, Skins und Umhänge, VulkanMod-Schalter, Sprachwahl Deutsch/Englisch |
| `launcher/downloader/` | Kleiner Downloader in Rust, der das aktuelle Setup von GitHub lädt und startet |
| `download-seite/` | Fertige Webseite mit Download-Knopf für den Downloader |
| `.github/workflows/` | GitHub baut beide Mods, Launcher, Setup und Downloader automatisch und stellt die Download-Seite online |
| `ANLEITUNG.md` | Schritt für Schritt: bauen, einrichten, veröffentlichen |
| `LICENSE.txt` | Proprietäre Lizenz: Änderungen nur mit deiner schriftlichen Erlaubnis |

Starte mit der **ANLEITUNG.md**. Für Downloads für andere reicht Abschnitt 5: Repository hochladen, auf *Run workflow* klicken, fertig.
