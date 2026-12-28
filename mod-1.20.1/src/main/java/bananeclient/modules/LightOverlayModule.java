/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;

/**
 * Lichtlevel auf dem Boden anzeigen: Wo Monster spawnen können (Blocklicht 0), steht eine rote Zahl.
 * Praktisch beim Bauen, um alles richtig auszuleuchten.
 */
public class LightOverlayModule extends Module {
	private static LightOverlayModule instance;

	public final Setting radius = add(Setting.number("Radius", 8, 4, 16, 1));
	public final Setting onlyDanger = add(Setting.bool("Nur dunkle Stellen", false));

	public LightOverlayModule() {
		super("Lichtlevel-Anzeige", "Zeigt das Licht auf dem Boden, rot = hier können Monster spawnen", Category.GAMEPLAY);
		instance = this;
	}

	public static LightOverlayModule get() {
		return instance != null && instance.isEnabled() ? instance : null;
	}
}
