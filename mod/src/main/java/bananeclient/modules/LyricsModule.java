/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;

/**
 * Songtext der Musik, die du gerade hörst, schwebt im Spiel um dich herum.
 * Der Launcher erkennt das Lied und holt den Text; das Modul zeigt ihn an.
 */
public class LyricsModule extends Module {
	private static LyricsModule instance;

	public final Setting mode = add(Setting.choice("Anzeige", 0, "Vor dir schwebend", "Rundherum (dreht sich)", "Unten am Bildschirm"));
	public final Setting radius = add(Setting.number("Abstand", 3, 1.5, 6, 0.5));
	public final Setting copies = add(Setting.number("Anzahl rundherum", 3, 1, 4, 1));
	public final Setting karaoke = add(Setting.bool("Karaoke-Effekt", true));
	public final Setting background = add(Setting.bool("Hintergrund", false));
	public final Setting speed = add(Setting.number("Bewegung", 1, 0, 4, 0.5));
	public final Setting size = add(Setting.number("Größe", 1.2, 0.5, 3, 0.1));
	public final Setting color = add(Setting.choice("Farbe", Palette.THEME, Palette.NAMES));
	public final Setting next = add(Setting.bool("Nächste Zeile zeigen", true));
	public final Setting showTitle = add(Setting.bool("Liedtitel zeigen", true));
	public final Setting offset = add(Setting.number("Versatz (Sek.)", 0, -5, 5, 0.25));

	public LyricsModule() {
		super("Songtexte", "Text der Musik, die du hörst (Spotify, Browser …), schwebt um dich herum", Category.HUD);
		instance = this;
		try {
			ClientTickEvents.END_CLIENT_TICK.register(client -> tickMarker());
		} catch (Throwable ignored) {
			// nur in Testumgebungen ohne Fabric
		}
	}

	private int timer = 1000;
	private boolean markerOn;

	/**
	 * Dem Launcher Bescheid geben (Datei config/bananeclient-lyrics-on): Nur solange das Modul an ist,
	 * fragt er ab, welches Lied läuft. So läuft im Hintergrund nichts unnötig.
	 */
	private void tickMarker() {
		if (++timer < 40 && markerOn == isEnabled()) return;
		timer = 0;
		try {
			Path marker = FabricLoader.getInstance().getConfigDir().resolve("bananeclient-lyrics-on");
			if (isEnabled()) {
				if (!Files.exists(marker)) Files.writeString(marker, "1");
			} else {
				Files.deleteIfExists(marker);
			}
			markerOn = isEnabled();
		} catch (Exception ignored) {
			// Ordner schreibgeschützt: dann eben nicht
		}
	}

	public static LyricsModule get() {
		return instance != null && instance.isEnabled() ? instance : null;
	}
}
