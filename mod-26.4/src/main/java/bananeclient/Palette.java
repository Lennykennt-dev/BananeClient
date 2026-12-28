/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

/**
 * Farben des Clients. Alle Werte sind ARGB. Die Menue-Farben sind nicht fest: das Modul "Design" setzt
 * sie ueber {@link #applyTheme}. Standard ist das Bananen-Schema.
 */
public final class Palette {
	public static final String[] NAMES = {"Weiß", "Lila", "Blau", "Cyan", "Grün", "Gelb", "Orange", "Rot", "Rosa", "Grau", "Banane", "Regenbogen", "Theme"};
	private static final int[] RGB = {0xFFFFFF, 0xB18CFF, 0x6EA8FF, 0x5FE3E0, 0x6BE38A, 0xFFD93B, 0xFFAA5C, 0xFF6B6B, 0xFF8FCF, 0xA0A0AE};
	/** Index der animierten Farbe "Banane" (Gelb -> Pfirsich -> Rosa). */
	public static final int BANANA = RGB.length;
	public static final int RAINBOW = RGB.length + 1;
	/** Index der aktuellen Theme-Akzentfarbe. */
	public static final int THEME = RGB.length + 2;

	// Aktuelles Farbschema (wird vom Modul "Design" gesetzt)
	public static int ACCENT, CYAN, MAGENTA, ACCENT_DARK, ACCENT_HOVER, ON_ACCENT;
	public static int LEAF = 0xFF6FCB6A;
	public static int BG, SIDEBAR, CARD, CARD_HOVER, CARD_ON, PANEL, WINDOW, BUTTON, BUTTON_HOVER;
	public static int LINE, BORDER_SOFT, TOGGLE_OFF, SCROLL;
	public static int TEXT, TEXT_DIM, TEXT_HOVER, MUTED;

	static {
		bananaTheme();
	}

	/** Das Original-Schema: warme Kakao-Flaechen, Bananengelb, Pfirsich und Rosa. */
	public static void bananaTheme() {
		ACCENT = 0xFFFFD93B;
		CYAN = 0xFFFFB36B;
		MAGENTA = 0xFFFF8FAB;
		ACCENT_DARK = 0xFFE9AD00;
		ACCENT_HOVER = 0xFFFFE066;
		ON_ACCENT = 0xFF2A1708;
		BG = 0xF2201409;
		SIDEBAR = 0xB02C1C0E;
		CARD = 0xE6382515;
		CARD_HOVER = 0xF046301C;
		CARD_ON = 0xF0533C14;
		PANEL = 0xF52A1B0F;
		WINDOW = 0xFF2C1C0E;
		BUTTON = 0xFF2A1B10;
		BUTTON_HOVER = 0xFF3A2718;
		LINE = 0xFF5E4428;
		BORDER_SOFT = 0xFF3E2A1A;
		TOGGLE_OFF = 0xFF5C4630;
		SCROLL = 0xFF8A6A42;
		TEXT = 0xFFFFF6DC;
		TEXT_DIM = 0xFFE3CBA6;
		TEXT_HOVER = 0xFFF0DDBE;
		MUTED = 0xFFD4B68E;
	}

	/**
	 * Setzt ein Farbschema aus wenigen Grundfarben (RGB ohne Alpha): Akzent, Zweit- und Drittfarbe,
	 * dunkle Grundflaeche und Textfarbe. Alle anderen Menue-Farben werden daraus abgeleitet.
	 */
	public static void applyTheme(int accent, int second, int third, int surface, int text) {
		int a = 0xFF000000 | accent, s = 0xFF000000 | surface, t = 0xFF000000 | text;
		ACCENT = a;
		CYAN = 0xFF000000 | second;
		MAGENTA = 0xFF000000 | third;
		ACCENT_DARK = lerp(a, 0xFF000000, 0.18f);
		ACCENT_HOVER = lerp(a, 0xFFFFFFFF, 0.35f);
		ON_ACCENT = lerp(s, 0xFF000000, 0.25f);
		BG = withAlpha(s, 0xF2);
		SIDEBAR = withAlpha(lerp(s, t, 0.05f), 0xB0);
		CARD = withAlpha(lerp(s, t, 0.10f), 0xE6);
		CARD_HOVER = withAlpha(lerp(s, t, 0.17f), 0xF0);
		CARD_ON = withAlpha(lerp(lerp(s, t, 0.10f), a, 0.22f), 0xF0);
		PANEL = withAlpha(lerp(s, t, 0.04f), 0xF5);
		WINDOW = lerp(s, t, 0.05f);
		BUTTON = lerp(s, t, 0.05f);
		BUTTON_HOVER = lerp(s, t, 0.12f);
		LINE = lerp(s, t, 0.28f);
		BORDER_SOFT = lerp(s, t, 0.16f);
		TOGGLE_OFF = lerp(s, t, 0.26f);
		SCROLL = lerp(s, t, 0.45f);
		TEXT = t;
		TEXT_DIM = lerp(t, s, 0.12f);
		TEXT_HOVER = lerp(t, s, 0.06f);
		MUTED = lerp(t, s, 0.25f);
	}

	/** Farbe einer Auswahl-Einstellung fuer das Farbfeld im Menue, -1 = keine Farbauswahl. */
	public static int swatch(String[] options, int choice) {
		if (options == NAMES) return get(choice, 0);
		if (options != null && options.length == NAMES.length + 1 && "Aus".equals(options[0])) return choice == 0 ? -1 : get(choice - 1, 0);
		return -1;
	}

	public static int get(int idx, int offset) {
		if (idx == BANANA) return banana(offset);
		if (idx == THEME) return ACCENT;
		if (idx < 0 || idx >= RGB.length) return rainbow(offset);
		return 0xFF000000 | RGB[idx];
	}

	/** Wandert langsam zwischen Bananengelb, Pfirsich und Rosa hin und her. */
	public static int banana(int offset) {
		double t = (System.currentTimeMillis() / 1600.0 + offset * 0.15) % 2.0;
		double k = t < 1 ? t : 2 - t;
		return k < 0.5 ? lerp(ACCENT, CYAN, (float) (k * 2)) : lerp(CYAN, MAGENTA, (float) ((k - 0.5) * 2));
	}

	/** Lineare Mischung zweier ARGB-Farben (t = 0..1). */
	public static int lerp(int a, int b, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
				| (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
	}

	public static int rainbow(int offset) {
		float hue = ((System.currentTimeMillis() / 15L + offset * 18L) % 360L) / 360f;
		return 0xFF000000 | hsv(hue, 0.55f, 1f);
	}

	/** HSV (0..1) nach RGB, ohne Minecraft-Hilfsfunktionen. */
	public static int hsv(float h, float s, float v) {
		int i = (int) Math.floor(h * 6f) % 6;
		float f = h * 6f - (float) Math.floor(h * 6f);
		float p = v * (1f - s), q = v * (1f - f * s), t = v * (1f - (1f - f) * s);
		float r, g, b;
		switch (i) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
		}
		return ((int) (r * 255f) << 16) | ((int) (g * 255f) << 8) | (int) (b * 255f);
	}

	public static int withAlpha(int argb, int alpha) {
		return (Math.max(0, Math.min(255, alpha)) << 24) | (argb & 0xFFFFFF);
	}

	private Palette() {}
}
