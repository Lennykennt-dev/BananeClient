# Banana Client – Anleitung

Diese Anleitung führt dich in fünf Schritten von den Quelldateien zum fertigen Installer.
Rechteinhaber in Lizenz und Dateiköpfen ist **Lennykennt**. Den schnellsten Weg zum fertigen Download für andere
beschreibt Abschnitt 5: Dort baut GitHub alles automatisch, du brauchst weder IntelliJ noch Rust oder Node.js.

Der Client besteht aus drei Teilen: dem **Launcher** (in Rust mit Tauri geschrieben), der **Mod** für
Minecraft **1.21.11** (Ordner `mod`), der Mod für Minecraft **26.4** mit Mojangs neuem Vulkan-Renderer
(Ordner `mod-26.4`) und der Mod für Minecraft **1.20.1** (Ordner `mod-1.20.1`). Die Mod selbst ist Java, weil Minecraft Java Edition nur Java-Mods laden kann.

## 1. Die Mods bauen (IntelliJ IDEA)

1. **IntelliJ IDEA Community** installieren und den Ordner `mod` (für 1.21.11), `mod-26.4` (für 26.4) oder `mod-1.20.1` (für 1.20.1) öffnen
   (*File → Open*, dann *Trust Project*).
2. *File → Project Structure → Project → SDK*: **Download JDK** wählen, Version **25**, Anbieter Eclipse Temurin.
   (Das Projekt basiert auf der offiziellen Fabric-Vorlage für 1.21.11. Deren Build-Werkzeug braucht Java 25;
   die Mod für 1.21.11 wird trotzdem für Java 21 gebaut, das Minecraft 1.21.11 nutzt. Minecraft 26.4 nutzt Java 25, die 1.20.1-Mod wird für Java 17 gebaut.)
3. *Settings → Build, Execution, Deployment → Build Tools → Gradle*: **Gradle JVM** auf dieselbe Java-25-Version stellen.
4. Rechts den **Gradle**-Reiter öffnen und auf das Neu-laden-Symbol klicken. Beim ersten Mal lädt Gradle Minecraft
   herunter, das dauert einige Minuten.
5. Im Gradle-Reiter **Tasks → build → build** doppelklicken.
6. Fertige Datei: `build/libs/bananeclient-1.0.0.jar` im jeweiligen Ordner (nicht die Datei mit `-sources`).

Zum schnellen Testen ohne Launcher: Im Gradle-Reiter **Tasks → fabric → runClient** startet Minecraft direkt
aus IntelliJ mit der Mod.

Ohne IntelliJ geht es auch auf GitHub (Abschnitt 5): Nach jedem Hochladen baut GitHub die Mod automatisch,
das Ergebnis liegt unter *Actions → Prüfen → Artifacts*.

**Falls der Build scheitert:** Kopiere die rote Fehlermeldung (die erste Zeile mit `error:`) und schick sie mir.
Ich konnte die Mods hier nicht gegen das echte Minecraft kompilieren, weil Minecraft in meiner Umgebung nicht
herunterladbar ist. Die Namen für 1.21.11 habe ich mit Fabric API 1.21.11, der offiziellen Fabric-Vorlage und
Sodium abgeglichen. Für 26.4 habe ich Fabric API 26.4, die Fabric-Vorlage 26.4, Sodium, Zoomify und Mod Menu für 26.4
sowie die Umstiegs-Anleitungen von NeoForged (26.1 bis 26.4) genutzt. Bei 26.4 ist das Risiko eines Build-Fehlers
höher, weil Mojang dort viel umgebaut hat (Grafik, SDL-Eingabe, Tastencodes).

## 2. Microsoft-Anmeldung einrichten (einmalig)

Jeder Launcher außer dem offiziellen braucht eine eigene, von Mojang freigegebene App-ID.

1. Auf **portal.azure.com** mit einem Microsoft-Konto anmelden (kostenlos).
2. **App-Registrierungen → Neue Registrierung**
   - Name: `Banana Client Launcher`
   - Unterstützte Kontotypen: **Nur persönliche Microsoft-Konten**
   - Umleitungs-URI: Plattform **Öffentlicher Client/nativ (mobil und Desktop)**, Wert
     `https://login.microsoftonline.com/common/oauth2/nativeclient`
3. Nach dem Erstellen die **Anwendungs-ID (Client-ID)** kopieren.
4. Unter **Authentifizierung** die Option **Öffentliche Clientflows zulassen** auf **Ja** stellen und speichern.
5. Freigabe für Minecraft beantragen: **https://aka.ms/mce-reviewappid** ausfüllen und die Client-ID angeben.
   Mojang prüft das von Hand, es kann einige Tage bis Wochen dauern. Bis dahin meldet der Launcher beim Anmelden:
   *"Mojang hat deine Azure-App noch nicht für Minecraft freigeschaltet."*
6. Im Launcher unter **Einstellungen → Azure-App-ID** die Client-ID eintragen.

## 3. CurseForge freischalten (optional)

Modrinth funktioniert sofort. Für CurseForge auf **console.curseforge.com** anmelden, unter **API Keys** einen
Schlüssel erstellen und ihn im Launcher unter **Einstellungen → CurseForge-API-Schlüssel** eintragen.

## 4. Den Launcher starten und testen

Der Launcher ist in **Rust** geschrieben (mit **Tauri**). Die Oberfläche ist HTML/CSS, alles andere (Anmeldung,
Downloads, Profile, Spielstart) läuft in Rust. Das Setup ist dadurch nur wenige MB groß.

1. **Rust** von rustup.rs und **Node.js 22 LTS** von nodejs.org installieren (Node.js nur für das Tauri-Werkzeug).
   Unter Windows fragt rustup nach den "Visual Studio Build Tools": mit Ja bestätigen.
2. Die gebauten Mods nach `launcher/resources/bananeclient-1.21.11.jar`, `launcher/resources/bananeclient-26.4.jar`
   und `launcher/resources/bananeclient-1.20.1.jar` kopieren (umbenennen nicht vergessen).
3. Im Ordner `launcher` ein Terminal öffnen:
   ```
   npm install
   npm start
   ```
   Der erste Start dauert einige Minuten, weil Rust alles einmal übersetzt.
4. Tests laufen mit `npm test` (Übersetzungen und 18 Rust-Tests).

Erster Start im Launcher:
1. **Accounts → Account hinzufügen** und mit Microsoft anmelden. Weitere Accounts genauso hinzufügen;
   oben rechts wechselst du mit einem Klick.
2. **Profile → Neues Profil**: Name, Minecraft **1.20.1**, **1.21.11** oder **26.4**, Loader **Fabric**, "Empfohlene Mods" an lassen.
3. Auf **Spielen** klicken. Beim ersten Start lädt der Launcher Minecraft, Java und die Bibliotheken. Das
   Log-Fenster öffnet sich automatisch.

Was der Launcher kann:
- **Profile** mit fester Version (jede Version als Vanilla, ab 1.14 mit Fabric), eigenem Ordner, RAM, Fenstergröße,
  Java-Argumenten und optionaler Direktverbindung zu einem Server.
- **Entdecken**: Mods, Ressourcenpakete, Shader, Datapacks und Modpacks von Modrinth und CurseForge suchen und
  ins gewählte Profil installieren. Benötigte Mods werden automatisch mitinstalliert.
- **Modpacks** (Modrinth `.mrpack` und CurseForge `.zip`) werden als neues Profil angelegt, auch per Datei-Import.
  Unterstützt werden Fabric- und Vanilla-Modpacks, keine Forge/NeoForge-Packs.
- **Datapacks** gehören in Minecraft immer zu einer Welt. Im Profil unter *Datapacks* kopierst du sie in eine Welt.
- **Logs**: eigenes Fenster mit Filter, Warnungen/Fehler-Ansicht, Kopieren und "Spiel beenden".
- **Skins**: Auf der Seite *Skins* siehst du, was dein aktiver Account trägt (vorne und hinten, mit Umhang).
  Unter *Meine Skins* sammelst du beliebig viele Skins: **Skin hinzufügen** (PNG-Datei, 64×64 oder 64×32 Pixel,
  die Armbreite wird automatisch erkannt) oder **Von Spieler übernehmen** (Skin eines anderen Spielers per Name
  kopieren). Mit **Anziehen** lädt der Launcher den Skin direkt zu deinem Minecraft-Account hoch. Außerdem kannst du
  Skins umbenennen, die Armbreite ändern, den aktuellen Skin in die Sammlung speichern, zum Standard-Skin zurück
  und einen deiner Umhänge wählen. Die Sammlung liegt in `%APPDATA%\.bananeclient\launcher\skins`.
  Mojang erlaubt nur wenige Skin-Wechsel kurz hintereinander; andere sehen den neuen Skin, sobald du einem Server
  neu beitrittst.
- Die **Banana-Client-Mod** und die Fabric API werden automatisch in jedes Profil gelegt, in dem die Mod laufen kann
  (Fabric mit Minecraft 1.20.1, 1.21.11 oder 26.4, jeweils die passende Version): beim Erstellen, beim Ändern, beim
  Modpack-Import und vor jedem Start. Aus anderen Profilen wird sie automatisch entfernt, damit Minecraft dort nicht
  abstürzt; der Launcher zeigt dann einen Hinweis.

**Vulkan:** Ab Minecraft **26.4** rendert das Spiel selbst mit Vulkan, dafür brauchst du nichts zu tun. Für ältere
Fabric-Profile (z. B. 1.21.11) gibt es im Profil unter *Einstellungen* den Schalter **Vulkan-Renderer (VulkanMod)**.
Ist er an, installiert der Launcher VulkanMod von Modrinth und pausiert Sodium, Iris und ImmediatelyFast, weil sie
nicht zusammen mit VulkanMod laufen (Shader gehen dann nicht). Schaltest du ihn aus, wird alles wieder wie vorher.
Gibt es VulkanMod für die Version des Profils nicht, schaltet der Launcher den Schalter mit einem Hinweis wieder aus.

**Sprache:** Banana Client startet auf **Englisch** (Launcher, Setup, Downloader und Menü im Spiel). Unter
*Einstellungen → Sprache* wählst du Deutsch oder English. Das gilt sofort für den Launcher und das
Log-Fenster und beim nächsten Spielstart auch für das Banana-Client-Menü im Spiel (Module, Einstellungen, Meldungen).
Ist *Minecraft-Sprache anpassen* an, stellt der Launcher auch Minecraft selbst auf die gewählte Sprache um.
**Theme:** Unter *Einstellungen → Aussehen* wählst du die Farben des Launchers: Banane, Erdbeere, Minze, Nacht
(dunkel), Ozean oder Lava. Die Farben im Spiel stellst du im Modul *Design* ein.
Neue Texte trägst du in `launcher/src/shared/i18n.js` (Launcher) und `mod/src/main/java/bananeclient/Lang.java`
(Mod) ein.

Alle Daten liegen in `%APPDATA%\.bananeclient` (Windows). Anmeldedaten werden mit dem Schlüsselbund von Windows
verschlüsselt.

## 5. Download für andere (automatisch über GitHub)

Am Ende gibt es diese Dateien zum Herunterladen und eine eigene Webseite mit Download-Knopf:

| Datei | Wofür |
|---|---|
| `BananeClient-Downloader.exe` | Kleiner **Downloader** im Bananen-Look: lädt das aktuelle Setup von GitHub und startet es |
| `BananeClient-Setup.exe` | Komplettes Setup, funktioniert auch offline, kannst du direkt weitergeben |
| `bananeclient-1.20.1.jar`, `bananeclient-1.21.11.jar`, `bananeclient-26.4.jar` | Nur die Mod, für Leute mit eigenem Launcher |

**Einmalig einrichten (ca. 10 Minuten):**
1. Kostenloses Konto auf **github.com** anlegen und **GitHub Desktop** installieren (desktop.github.com).
2. In GitHub Desktop: *File → Add local repository* → den Ordner `BananeClient` wählen → *create a repository*
   anklicken → *Create repository*.
3. Oben auf **Publish repository** klicken, Name `bananeclient` lassen und den Haken bei
   **"Keep this code private" entfernen**. Downloads aus privaten Repositories funktionieren für andere nicht.
   Deine Lizenz verbietet trotzdem, den Code zu verändern oder weiterzugeben.
4. Auf github.com im Repository: **Settings → Pages → Source: GitHub Actions** wählen.
5. Damit deine Nutzer nichts eintragen müssen: **Settings → Secrets and variables → Actions**
   - Reiter *Variables* → *New repository variable*: Name `AZURE_CLIENT_ID`, Wert = deine Azure-App-ID (Abschnitt 2)
   - Reiter *Secrets* → *New repository secret*: Name `CURSEFORGE_API_KEY`, Wert = dein CurseForge-Schlüssel (optional)

   Beides wird beim Bauen in den Launcher eingesetzt. Hinweis: Was im Launcher steckt, kann man technisch auslesen;
   das ist bei allen Launchern so und für diese beiden Werte üblich.

**Eine neue Version veröffentlichen:**
1. Auf github.com im Repository den Reiter **Actions** öffnen.
2. Links **"Banana Client veröffentlichen"** wählen → **Run workflow** → grün bestätigen.
3. Nach etwa 15–25 Minuten liegt unter **Releases** die neue Version mit allen Dateien.
   GitHub baut dabei beide Mods, legt sie in den Launcher, baut Setup und Downloader in Rust und lädt alles hoch.

**Deine Download-Seite** ist danach unter `https://DEIN-NAME.github.io/bananeclient/` erreichbar (der genaue Link
steht unter *Settings → Pages*). Der Knopf "Herunterladen" zeigt dort automatisch immer auf den Downloader
der neuesten Version, du musst keine Links anpassen. Die Seite aktualisiert sich bei jeder Änderung im Ordner
`download-seite` von selbst.

**Für ein Update** erhöhst du in `launcher/package.json` die Zeile `"version": "1.0.0"` (z. B. auf `1.0.1`), klickst in
GitHub Desktop auf *Commit to main* und *Push origin* und startest dann wieder "Banana Client veröffentlichen".

**Gut zu wissen**
- Windows zeigt bei neuen, nicht signierten Programmen eine SmartScreen-Warnung ("Unbekannter Herausgeber").
  Nutzer klicken auf *Weitere Informationen → Trotzdem ausführen*. Weg bekommt man sie nur mit einem gekauften
  Code-Signing-Zertifikat.
- Lokal bauen geht auch, auf einem Windows-PC im Ordner `launcher`: `npm install`, dann `npm run build` (Setup in
  `src-tauri/target/release/bundle/nsis`) und `npm run build:downloader` (Downloader in
  `downloader/src-tauri/target/release`). Lokal gebaut lädt der Downloader von `DEIN-GITHUB-NAME/bananeclient`;
  auf GitHub wird dein Repository automatisch eingetragen.
- Woanders gehostet (eigener Webspace)? Dann in `download-seite/index.html` oben im Skript `DEIN-GITHUB-NAME`
  eintragen.

## Die Mod im Spiel

| Taste / Befehl | Funktion |
|---|---|
| **Rechtsshift** | Client-Menü öffnen und schließen (andere Taste: im Menü oben rechts auf **Taste** klicken) |
| Linksklick auf ein Modul | an/aus |
| Rechtsklick auf ein Modul oder Klick auf **···** | alle Einstellungen (Schieberegler, Farben, Schalter, Zurücksetzen) |
| Einfach lostippen | springt in die Modulsuche (in 26.4 ist die Suche beim Öffnen gleich aktiv) |
| Maus kurz auf einer Karte halten | zeigt die ganze Beschreibung |
| **HUD bearbeiten** (im Menü) | Menü verschwindet, alles frei verschieben; Mausrad = Größe, Rechtsklick = Einstellungen |
| **C** (halten) | Zoom |
| **B** | Neuer Wegpunkt genau da, wo du stehst |
| **N** | Wegpunkt-Liste: suchen, ein-/ausblenden, bearbeiten, löschen |
| **Linke Alt-Taste** (halten) | Freelook: Kamera hinter dich, mit der Maus um dich herum schauen, dabei weiterlaufen (Modul *Freelook* muss an sein) |
| **F4** | Freecam an/aus |
| `/wp add <Name>`, `/wp del <Name>`, `/wp list`, `/wp clear` | Wegpunkte per Befehl |

**Wegpunkte:** Wegpunkte erscheinen direkt in der Welt mit Blockumriss, Name und Entfernung (Modul
*Wegpunkt-Markierungen*). Überlappen sich Beschriftungen, zeigt der Client bei weiter entfernten nur
Farbe und Entfernung. Beim Anlegen kannst du `x y z` (oder `x z`) ins X-Feld einfügen, dann füllen sich
alle Felder; die Leertaste springt ins nächste Feld, und `~` steht für deine Position (z. B. `~5`).
Oberwelt-Wegpunkte werden im Nether umgerechnet angezeigt (und umgekehrt). Das Modul *Todespunkt* setzt
beim Sterben automatisch einen Wegpunkt „Tod“.

**Rüstungsleiste:** zeigt deine Rüstung in vier Feldern direkt neben der Hotbar, im gleichen Stil wie die Hotbar.
Wird ein Teil fast kaputt, blinkt das Feld rot. Mit Rechtsklick auf das Modul stellst du Seite (links/rechts),
Abstand, Haltbarkeit als Zahl und die Warnschwelle ein.

**HUD bearbeiten:** Im HUD-Editor hat jedes Element kleine Griffe: rechte Kante ziehen = länger, untere Kante =
höher, Ecke = alles größer. Per Rechtsklick lässt sich alles einstellen (Farbe, Fett, Hintergrund, Rahmen, runde Ecken,
Innen- und Zeilenabstand, Ausrichtung …).

**Minecraft 1.20.1:** Die 1.20.1-Version hat dieselben Module. Ausnahmen, weil das alte Minecraft das nicht
hergibt: *Actionbar* und *Titel* lassen sich dort nicht verschieben.

**PvP** (eigene Kategorie im Menü): *Reach-Anzeige* (wie weit weg du zuletzt getroffen hast, nach 3 Sekunden
„Kein Treffer“), *Combo-Zähler*, *Gegner-Info* (Name, Leben, Abstand), *Treffsicherheit*, *Angriffs-Ladung*,
Zähler für *Totems*, *Goldäpfel*, *Perlen* (mit Wartezeit) und *Tränke*, *Wenig-Leben-Warnung* (roter Rand) und
*Treffer-Sound* und *Hitboxen* (wie F3 + B, nur per Modul). Das sind reine Anzeigen: Sie zeigen nur, was dein Spiel sowieso weiß, und helfen nicht beim Treffen.

**Von anderem Launcher übernehmen (Launcher):** Unter *Profile → Von anderem Launcher* zeigt der Launcher alle
gefundenen Profile aus Minecraft Launcher, Lunar Client, Modrinth App, CurseForge und Prism Launcher. Ein Klick auf
*Übernehmen* kopiert Mods, Ressourcenpakete, Shader, Einstellungen und Serverliste in ein neues Profil. Lunars
eingebaute Mods und HUD gehören zu Lunar und lassen sich nicht mitnehmen; Forge-Mods laufen nicht mit Fabric.

**8in1 (nur 1.21.11):** Die Mod *8in1* von einem Freund (mit Erlaubnis eingebunden) kommt automatisch in jedes
1.21.11-Profil. Im Spiel **Rechts-Alt** drücken: Ressourcenpakete suchen und herunterladen, Pakete mischen und
Mods installieren, ohne Browser. Ressourcenpakete gehen sofort, neue Mods erst nach einem Neustart von Minecraft
(das kann Minecraft technisch nicht anders). Die Datei liegt in `launcher/resources/extra-mods/1.21.11/`.

**Banana-Badges:** Neben Spielernamen (über dem Kopf und in der Tab-Liste) zeigt die Mod Abzeichen: *Owner*,
*Admin*, *Developer*, *Mod* und *Member*. Jeder, der Banana Client startet, ist automatisch *Member*. Nur
Banana-Client-Nutzer sehen die Badges. Dafür meldet sich jeder Client mit UUID und Spielernamen bei deinem
Badge-Server (nichts anderes). Wer das nicht will: im Modul *Banana-Badges* „Mich als Banana-Spieler zeigen“ aus.

Badge-Server einrichten (einmalig, kostenlos, keine Karte nötig):
1. Auf **dash.cloudflare.com** ein Konto anlegen.
2. **Storage & Databases → D1 SQL Database → Create** und den Namen `banana-badges` geben.
3. **Compute (Workers) → Workers & Pages → Create → Start with Hello World**, Name `banana-badges`, **Deploy**.
4. **Edit code**, alles löschen, den Inhalt von `server/badges/worker.js` einfügen und **Deploy** klicken.
5. Im Worker unter **Bindings → Add binding → D1 database**: Variablenname `DB`, Datenbank `banana-badges`.
6. Unter **Settings → Variables and Secrets → Add**: Typ *Text*, Name `OWNER_UUID`, Wert = deine UUID.
   Die UUID zeigt der Launcher auf der Seite **Badges** an (mit dem Account Lennykennt angemeldet).
7. Die Adresse des Workers kopieren (`https://banana-badges.<dein-name>.workers.dev`) und bei GitHub unter
   **Settings → Secrets and variables → Actions → Variables** als `BADGE_SERVER` eintragen. Neu bauen.
   (Zum Testen geht die Adresse auch im Launcher unter *Einstellungen → Badge-Server*.)

Badges vergeben: Im Launcher mit **Lennykennt** anmelden, links auf **Badges**. Dort steht jeder Banana-Client-Spieler;
Rolle auswählen, fertig. Spieler, die noch nie Banana Client gestartet haben, gehen über *Spielername → Vergeben*.
Der Server prüft bei jeder Änderung über Mojang, dass wirklich du angemeldet bist. Im Spiel sichtbar nach spätestens
5 Minuten.

**Owner-Schlüssel** (wenn „Mojang konnte die Anmeldung nicht bestätigen“ erscheint): Mojang lehnt Anfragen von
Cloudflare manchmal ab. Dann beweist du mit einem geheimen Schlüssel, dass du der Owner bist:
1. Denk dir einen langen geheimen Text aus (mindestens 12 Zeichen, z. B. `BananeGeheim-7391-Kiwi`).
2. Im Worker unter **Settings → Variables and Secrets → Add**: Typ *Secret*, Name `OWNER_KEY`, Wert = dein Text,
   **Deploy**.
3. Im Launcher **Einstellungen → Owner-Schlüssel**: denselben Text eintragen.
4. Auf der Seite **Badges** auf **Nochmal laden** klicken.
Den Schlüssel niemandem zeigen und nicht bei GitHub eintragen.

**Startseite:** Sobald du mit deinem Microsoft-Account angemeldet bist, zeigt die Startseite deinen eigenen Skin.

**Video-Fenster (Launcher):** Im Launcher unter *Video* einen YouTube-Link einfügen und *Abspielen* drücken. Das Video
läuft in einem kleinen Fenster oben rechts, das im Vordergrund bleibt. Spiel Minecraft dafür im Fenster oder
maximiert, nicht im Vollbild (F11), sonst liegt das Video hinter dem Spiel.

**Essens-Info** (wie AppleSkin): Ein goldener Rahmen um die Hunger-Keulen zeigt deine Sättigung. Hältst du
Essen in der Hand, blinkt an der Hungerleiste, wie viel du dazubekommst. Im Tooltip von Essen stehen Hunger und Sättigung.

**Tiefer stellen** (Kategorie Gameplay): stellt Schild, Totem, andere Items in der Hand und die Flammen beim Brennen
tiefer, damit sie weniger Sicht verdecken. Wie weit, stellst du per Rechtsklick ein. In der 26.4-Version geht
vorerst nur das Feuer.

**Effekt-Status:** Auf den Effektsymbolen oben rechts stehen Restzeit und Stufe (z. B. „1:30“ und „II“).
Kurz vor Ende wird die Zeit rot. Einstellbar per Rechtsklick auf *Effekt-Status* (Kategorie HUD).

**Fullbright und Freecam:** *Fullbright* (Kategorie Gameplay) macht alles hell, auch nachts und in Höhlen;
beim Ausschalten kommt deine eigene Helligkeit zurück. *Freecam* (Taste **F4**) löst die Kamera von deiner
Figur: Bewegen mit W/A/S/D, Leertaste hoch, Schleichen runter, Sprinten schneller. Deine Figur bleibt
stehen und schaut weiter in dieselbe Richtung. Im Einzelspieler geht Freecam immer. Auf Servern musst du im Modul (Rechtsklick)
„Auch auf Servern“ einschalten. Nutze sie dort nur, wenn der Server es erlaubt: viele Server verbieten
Freecam, weil man damit in fremde Basen schauen kann. Frag im Zweifel ein Teammitglied.

Im HUD-Editor sind Beispiele für Bossleiste, Scoreboard, Effekt-Symbole, Actionbar und Titel zu sehen und
verschiebbar. Herzen, Hunger, Rüstung und Level bleiben fest. Alle Einstellungen und Positionen werden sofort in
`config/bananeclient.json` gespeichert und bleiben nach einem Neustart erhalten. Tasten lassen sich unter
*Optionen → Steuerung → Banana Client* ändern.

**Durchsichtiges Menü:** Das Modul *Menüstil* (Kategorie HUD) macht Menü und Einstellungsfenster
durchsichtig, sodass die Welt sichtbar bleibt. Per Rechtsklick stellst du die Transparenz (0–90 %) und das
Abdunkeln ein. Ausgeschaltet ist das Menü wieder deckend.

**Module nach dem Vorbild von Lunar Client** (alle im Menü an- und ausschaltbar):

| Modul | Was es macht |
|---|---|
| *Freelook* | Taste halten (linke Alt): Die Kamera geht hinter dich (oder vor dich, Einstellung *Ansicht*), du siehst dich selbst und schaust mit der Maus herum. Mit WASD läufst du ganz normal weiter. Halten oder Umschalten. |
| *Eigener Himmel* | Dein Himmel aus dem Launcher (Seite **Himmel**), auch animiert. Im Modul wählst du den Himmel und ob Sonne, Mond & Sterne zu sehen sind. |
| *Songtexte* | Der Text der Musik, die gerade läuft (Spotify, Browser, Apple Music …), schwebt um dich herum, vor dir oder unten am Bildschirm. |
| *Toggle Sneak* | Schleich-Taste einmal drücken, Schleichen bleibt an. Nochmal drücken = aus. |
| *Kamera-Effekte* | Kein Wackeln bei Schaden (No Hurt Cam), kein Kopfwippen, kein Sprint-Zoom, kein Übelkeit-Wabern, kein Dunkelheit-Pulsieren, kein Blitz-Flackern, Verzauberungs-Glanz einstellbar. |
| *Wetter & Zeit* | Wetter (immer klar, Regen, Gewitter) und Tageszeit nur bei dir. Der Server merkt nichts. |
| *Chunk-Grenzen* | Grenzen des aktuellen Chunks als Linien (wie F3 + G), Farbe und Raster einstellbar. |
| *Lichtlevel-Anzeige* | Zahlen auf dem Boden: rot = Blocklicht 0, hier können Monster spawnen. Gut zum Ausleuchten. |
| *TNT-Countdown* | Sekunden bis zur Explosion über gezündetem TNT. |
| *Name verstecken* | Dein Name erscheint bei dir als „Ich“, „Du“ … (Tab-Liste, über dem Kopf). |
| *Biom*, *Lichtlevel*, *Blockabstand*, *Ressourcenpakete* | Info-Anzeigen fürs HUD. |
| *Stoppuhr* | Start/Stopp und Zurücksetzen in den Einstellungen des Moduls. |
| *Aufgesammelt* | Zeigt kurz „+3 Erde“, wenn Items ins Inventar kommen. |
| *Haltbarkeits-Warnung* | Warnt, wenn Rüstung oder Werkzeug fast kaputt ist. |
| *Kills*, *Beste Combo* | PvP-Zähler für diese Sitzung. |

**Eigener Himmel** (Launcher → **Himmel**):
1. Auf **Bild oder GIF hinzufügen** klicken (oder die Datei auf die Seite ziehen) oder eine **Vorlage** anklicken.
   - Panorama (doppelt so breit wie hoch): wird genau auf den Himmel umgerechnet.
   - Fertige Skybox (3 : 2, Raster wie bei OptiFine: oben *unten, oben, Süden*, unten *Westen, Norden, Osten*): wird direkt übernommen.
   - Jedes andere Foto: läuft als Band rund um den Horizont.
   - **Animiertes GIF**: wird ein animierter Himmel (bis 48 Bilder, mit den Zeiten aus dem GIF).
2. Den gewünschten Himmel anklicken (gelber Rand = aktiv). Mit dem kleinen **x** löschst du einen.
3. Spiel starten. Der Launcher legt alle Himmel als kleine Zusatz-Mod (`mods/bananeclient-sky.jar`) in Fabric-Profile
   und lädt einmal die Himmels-Mod **Nuit** (für 1.20.1: **FabricSkyBoxes**). Ist der Fabric Loader dafür zu alt,
   stellt er ihn auf den neuesten.
4. Im Spiel: Modul **Eigener Himmel** → *Himmel* wechseln, *Sonne, Mond & Sterne* an/aus. Das geht sofort, ohne Neuladen.
Nur du siehst den Himmel. Gezeichnet wird er nur in der Oberwelt.

**Songtexte**: Modul **Songtexte** im Spiel einschalten. Solange es an ist, schaut der Launcher, welches Lied läuft
(Windows: über die Medien-Steuerung von Windows, also Spotify, Browser, Apple Music …; sonst über Spotify), und holt
den zeitlich passenden Text kostenlos von lrclib.net. Zeilen gleiten weich ein und aus, der gesungene Teil füllt sich
wie beim Karaoke in der Akzentfarbe, und der Text folgt deinem Blick gedämpft, ohne zu ruckeln. Im Modul: *Anzeige*
(vor dir schwebend, rundherum, unten am Bildschirm), Abstand, Bewegung, Größe, Farbe, *Karaoke-Effekt*,
*Hintergrund*, nächste Zeile, Liedtitel und *Versatz*, falls der Text etwas zu früh oder zu spät kommt.
Im Launcher kann man es unter *Einstellungen → Songtexte im Spiel* ganz ausschalten.

**HUD bearbeiten** rastet jetzt ein: Kanten und Mitte springen an Bildschirmrand, Bildschirmmitte und an andere
HUD-Elemente, sobald sie näher als 5 Pixel sind (gelbe Linie).

**Design (selbst gestalten):** Im Modul *Design* (Kategorie HUD) stellst du ein:
- *Theme*: Banane, Erdbeere, Minze, Nacht, Ozean, Lava oder *Eigene* (mit *Eigener Farbton* und *Eigener Hintergrund*).
  Das Theme färbt das ganze Menü; außerdem gibt es überall die Farbe „Theme“ zur Auswahl.
- *Menügröße (%)*, *Spalten* (Auto, 1–4) und *Kompakte Karten* (ohne Beschreibung).
- *HUD-Textfarbe / Beschriftungsfarbe / Rahmenfarbe / Hintergrund für alle*: ändert alle HUD-Module auf einmal.
  „Aus“ = jedes Modul behält seine eigene Farbe.

**Menü-Taste:** Im Menü oben rechts neben der Suche steht die aktuelle Taste. Klick drauf: Die Tastenbelegung von
Minecraft öffnet sich, dort unter *Banana Client* eine neue Taste wählen.

**Fadenkreuz selbst malen:** Modul *Fadenkreuz* → Einstellungen → *Fadenkreuz malen*. 15 × 15 Raster:
Linksklick malt, Rechtsklick radiert, gedrückt halten und ziehen malt weiter. *Spiegeln* malt gleichzeitig auf
den anderen Seiten (Standard: alle vier). Rechts siehst du eine Vorschau in echter Größe. *Fertig* (oder Enter)
speichert und stellt den Stil auf „Selbst gemalt“. *Pixelgröße (gemalt)* macht es größer.

**Menü-Design:** Das Menü ist scharf und eckig gestaltet: keine runden Ecken, keine Verläufe, kein Leuchten.
Alle Bewegungen dauern 180–260 ms und laufen linear oder mit der leichten Kurve `cubic-bezier(0.4, 0, 0.2, 1)`,
ohne Nachfedern. Das Fenster schiebt sich von oben herein, das Einstellungsfenster von rechts. Schalter füllen
sich von links nach rechts mit Bananengelb, die Modulkarten erscheinen nacheinander im 30-ms-Takt.

**Schnellstart** (*Einstellungen → Schnellstart*, Standard: an): Damit startet Minecraft auch mit vielen Mods schneller.
- Bibliotheken und Assets (tausende Dateien) werden nur beim ersten Mal per Prüfsumme kontrolliert. Danach reicht
  ein Blick auf Größe und Änderungszeit. Ändert sich eine Datei, wird sie wieder ganz geprüft.
- Java bekommt gleich den ganzen Arbeitsspeicher (kein ständiges Vergrößern beim Laden) und legt ab Java 19
  (Minecraft 1.21 und neuer) ein Klassen-Archiv an. Der allererste Start ist normal, ab dem zweiten geht es schneller.
- In Fabric-Profile kommen einmalig **ModernFix** (lädt Modelle und Texturen erst, wenn sie gebraucht werden) und
  **FerriteCore** (weniger Arbeitsspeicher). Sind sie schon da (z. B. im Modpack), passiert nichts. Löschst du sie,
  kommen sie nicht wieder.
- Im Log steht nach dem Start: „Minecraft war nach … Sekunden bereit“.
Tipp für 60+ Mods: im Profil 6–8 GB Arbeitsspeicher einstellen und das Spiel auf einer SSD installieren.

**Gleiche Einstellungen in allen Profilen:** Was du im Spiel einstellst (Grafik, Ton, Tasten, Banana-Client-Module,
HUD-Positionen, Wegpunkte), speichert der Launcher beim Beenden von Minecraft für alle Profile. Beim nächsten Start
eines anderen Profils ist alles gleich. Ressourcenpakete bleiben je Profil. Ausschalten: *Einstellungen →
Spiel-Einstellungen in allen Profilen gleich*. Wichtig: Minecraft richtig beenden (Spiel verlassen), dann wird gespeichert.

**FPS:** Das Modul *FPS-Boost* senkt teure Grafikoptionen und hebt das FPS-Limit auf; beim Ausschalten stellt es
deine alten Einstellungen exakt wieder her. Den größten Gewinn bringen die empfohlenen Mods (Sodium, Lithium,
FerriteCore, ImmediatelyFast, EntityCulling), die der Launcher beim Erstellen eines Profils mitinstalliert.

## Häufige Probleme

| Meldung | Lösung |
|---|---|
| "Azure-App-ID ist ungültig" | Kontotyp muss "persönliche Microsoft-Konten" enthalten, Umleitungs-URI prüfen (Schritt 2). |
| "Mojang hat deine Azure-App noch nicht freigeschaltet" | Freigabe-Antrag abwarten (Schritt 2, Punkt 5). |
| "besitzt Minecraft: Java Edition nicht" | Mit dem Konto anmelden, das Minecraft gekauft hat. |
| "Banana-Client-Mod nicht gefunden" | die passende `bananeclient-<Version>.jar` (1.20.1, 1.21.11 oder 26.4) in `launcher/resources` legen oder unter *Einstellungen → Banana-Client-Mod* auswählen. |
| Spiel stürzt sofort ab | Log-Fenster öffnen, auf *Fehler* filtern und die roten Zeilen kopieren. Oft hilft es, im Profil einzelne Mods zu deaktivieren. |
