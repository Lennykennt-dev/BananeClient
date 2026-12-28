/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;
import com.google.gson.JsonObject;

/**
 * Banana Client selbst gestalten: Farbschema (Theme) fuer Menue und HUD, Menuegroesse und Spalten,
 * und Farben, die fuer alle HUD-Module auf einmal gelten.
 */
public class DesignModule extends Module {
	private static DesignModule instance;

	private static final String[] THEMES = {"Banane", "Erdbeere", "Minze", "Nacht", "Ozean", "Lava", "Eigene"};
	/** Je Theme: Akzent, Zweitfarbe, Drittfarbe, Grundflaeche, Text (RGB). Banane nutzt das Original-Schema. */
	private static final int[][] PRESETS = {
			{0xFFD93B, 0xFFB36B, 0xFF8FAB, 0x201409, 0xFFF6DC},
			{0xFF5C7A, 0xFF9EAE, 0xFFD1DC, 0x22090E, 0xFFEFF2},
			{0x4FE3A8, 0x8FF0C8, 0xB8F5E0, 0x0A1D17, 0xE9FFF6},
			{0x9D8CFF, 0x6EA8FF, 0xFF8FCF, 0x0F1020, 0xEEF0FF},
			{0x3FC5FF, 0x5FE3E0, 0xA0E9FF, 0x07182A, 0xE6F6FF},
			{0xFF7A2E, 0xFFB347, 0xFF4F4F, 0x1C0B05, 0xFFF0E4},
	};
	private static final String[] SURFACES = {"Kakao", "Schwarz", "Nachtblau", "Waldgrün", "Weinrot", "Lila"};
	private static final int[] SURFACE_RGB = {0x201409, 0x0E0E10, 0x0B1426, 0x0A1A10, 0x220A10, 0x170C26};

	private static String[] withOff(String[] names) {
		String[] out = new String[names.length + 1];
		out[0] = "Aus";
		System.arraycopy(names, 0, out, 1, names.length);
		return out;
	}

	private final Setting theme = add(Setting.choice("Theme", 0, THEMES));
	private final Setting hue = add(Setting.number("Eigener Farbton", 45, 0, 360, 5));
	private final Setting surface = add(Setting.choice("Eigener Hintergrund", 0, SURFACES));
	private final Setting size = add(Setting.number("Menügröße (%)", 100, 70, 130, 5));
	private final Setting columns = add(Setting.choice("Spalten", 0, "Auto", "1", "2", "3", "4"));
	private final Setting compact = add(Setting.bool("Kompakte Karten", false));
	private final Setting hudText = add(Setting.choice("HUD-Textfarbe für alle", 0, withOff(Palette.NAMES)));
	private final Setting hudLabel = add(Setting.choice("HUD-Beschriftungsfarbe für alle", 0, withOff(Palette.NAMES)));
	private final Setting hudBorder = add(Setting.choice("HUD-Rahmenfarbe für alle", 0, withOff(Palette.NAMES)));
	private final Setting hudBackground = add(Setting.choice("HUD-Hintergrund für alle", 0, "Aus", "Theme", "Schwarz", "Weiß"));

	public DesignModule() {
		super("Design", "Farben, Theme und Größe des Banana Clients selbst einstellen", Category.HUD);
		instance = this;
		defaultOn();
		apply();
	}

	private static boolean on() {
		return instance != null && instance.isEnabled();
	}

	/** Farbschema neu setzen (nach jeder Aenderung). */
	public void apply() {
		int t = isEnabled() ? theme.choice() : 0;
		if (t == 0) {
			Palette.bananaTheme();
		} else if (t < PRESETS.length) {
			int[] p = PRESETS[t];
			Palette.applyTheme(p[0], p[1], p[2], p[3], p[4]);
		} else {
			float h = (float) (hue.num() / 360.0);
			int accent = Palette.hsv(h, 0.72f, 1f);
			int second = Palette.hsv((h + 0.06f) % 1f, 0.5f, 1f);
			int third = Palette.hsv((h + 0.92f) % 1f, 0.45f, 1f);
			int text = Palette.hsv(h, 0.06f, 1f);
			Palette.applyTheme(accent, second, third, SURFACE_RGB[Math.min(surface.choice(), SURFACE_RGB.length - 1)], text);
		}
	}

	@Override
	public void onEnable() { apply(); }

	@Override
	public void onDisable() { apply(); }

	@Override
	public void onSettingChanged() { apply(); }

	@Override
	protected void loadExtra(JsonObject o) { apply(); }

	/** Faktor fuer die Menuegroesse (0.7 .. 1.3). */
	public static float menuScale() {
		return on() ? (float) instance.size.num() / 100f : 1f;
	}

	/** Feste Spaltenzahl im Menue, 0 = automatisch. */
	public static int columns() {
		return on() ? instance.columns.choice() : 0;
	}

	public static boolean compact() {
		return on() && instance.compact.bool();
	}

	/** Textfarbe fuer HUD-Module: eigene Farbe, ausser "fuer alle" ist gesetzt. */
	public static int hudText(int own, int offset) {
		return on() && instance.hudText.choice() > 0 ? Palette.get(instance.hudText.choice() - 1, offset) : own;
	}

	public static int hudLabel(int own, int offset) {
		return on() && instance.hudLabel.choice() > 0 ? Palette.get(instance.hudLabel.choice() - 1, offset) : own;
	}

	/** Rahmen: -1 = Modul entscheidet selbst, sonst ARGB-Farbe fuer alle. */
	public static int hudBorder() {
		return on() && instance.hudBorder.choice() > 0 ? Palette.get(instance.hudBorder.choice() - 1, 0) : -1;
	}

	/** Hintergrund-Ton (RGB) fuer alle HUD-Module, -1 = Modul entscheidet selbst. */
	public static int hudBackground() {
		if (!on()) return -1;
		return switch (instance.hudBackground.choice()) {
			case 1 -> Palette.CARD & 0xFFFFFF;
			case 2 -> 0x000000;
			case 3 -> 0xFFFFFF;
			default -> -1;
		};
	}
}
