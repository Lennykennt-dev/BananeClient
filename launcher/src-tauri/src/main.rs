// Banane Client Launcher. Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt.
// Ohne diese Zeile öffnet Windows beim Start zusätzlich ein schwarzes Konsolenfenster (cmd).
// Nur in der fertigen Version; beim Entwickeln (debug) bleibt die Konsole für Meldungen offen.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    banane_launcher::run()
}
