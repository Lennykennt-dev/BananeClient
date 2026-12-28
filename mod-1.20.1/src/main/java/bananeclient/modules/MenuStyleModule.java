/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;

/** Aussehen des Client-Menues: Transparenz, Unschaerfe und schwebende Bananen. Ausgeschaltet = deckendes Menue. */
public class MenuStyleModule extends Module {
	private static MenuStyleModule instance;

	private final Setting transparency = add(Setting.number("Transparenz", 55, 0, 90, 5));
	private final Setting blur = add(Setting.bool("Welt unscharf", false));
	private final Setting darken = add(Setting.bool("Welt abdunkeln", false));
	private final Setting stars = add(Setting.bool("Schwebende Bananen", true));

	public MenuStyleModule() {
		super("Menüstil", "Durchsichtiges Menü, die Welt bleibt sichtbar", Category.HUD);
		instance = this;
		defaultOn();
	}

	private static boolean on() {
		return instance != null && instance.isEnabled();
	}

	/** Deckkraft-Faktor 0..1 fuer Flaechen (Text bleibt immer voll sichtbar). */
	public static float opacity() {
		return on() ? 1f - (float) instance.transparency.num() / 100f : 1f;
	}

	/** Flaechenfarbe mit Menue-Transparenz. */
	public static int surface(int argb) {
		int base = argb >>> 24;
		return Palette.withAlpha(argb, Math.round(base * opacity()));
	}

	public static boolean blur() {
		return !on() || instance.blur.bool();
	}

	public static boolean darken() {
		return on() && instance.darken.bool();
	}

	public static boolean stars() {
		return !on() || instance.stars.bool();
	}
}
