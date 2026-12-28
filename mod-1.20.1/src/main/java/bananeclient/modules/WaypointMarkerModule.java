/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;

/** Zeigt Wegpunkte direkt in der Welt: Blockumriss, Name und Entfernung. */
public class WaypointMarkerModule extends Module {
	private static WaypointMarkerModule instance;

	public final Setting outline = add(Setting.bool("Blockumriss", true));
	public final Setting labels = add(Setting.choice("Namen", 0, "Immer", "Beim Hinsehen"));
	public final Setting size = add(Setting.number("Größe", 1.0, 0.5, 2.0, 0.1));
	public final Setting maxDistance = add(Setting.number("Max. Entfernung", 10000, 100, 10000, 100));
	private final Setting convert = add(Setting.bool("Oberwelt und Nether umrechnen", true));

	public WaypointMarkerModule() {
		super("Wegpunkt-Markierungen", "Wegpunkte in der Welt anzeigen (B setzen, N Liste)", Category.HUD);
		instance = this;
	}

	public static WaypointMarkerModule get() {
		return instance;
	}

	/** Oberwelt-Wegpunkte im Nether (und umgekehrt) umgerechnet anzeigen. */
	public static boolean convert() {
		return instance == null || instance.convert.bool();
	}

	public static boolean deathPoints() {
		return DeathPointModule.active();
	}
}
