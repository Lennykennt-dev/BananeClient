/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

/** Farben des Clients. Alle Werte sind ARGB mit voller Deckkraft. */
public final class Palette {
	public static final String[] NAMES = {"Weiß", "Lila", "Blau", "Cyan", "Grün", "Gelb", "Orange", "Rot", "Rosa", "Grau", "Banane", "Regenbogen"};
	private static final int[] RGB = {0xFFFFFF, 0xB18CFF, 0x6EA8FF, 0x5FE3E0, 0x6BE38A, 0xFFD93B, 0xFFAA5C, 0xFF6B6B, 0xFF8FCF, 0xA0A0AE};
	/** Index der animierten Farbe "Banane" (Gelb -> Pfirsich -> Rosa). */
	public static final int BANANA = RGB.length;
	public static final int RAINBOW = RGB.length + 1;

	// Bananen-Farbschema: warme Kakao-Flaechen, Bananengelb, Pfirsich und Rosa
	public static final int ACCENT = 0xFFFFD93B;
	/** Zweitfarbe (Pfirsich). */
	public static final int CYAN = 0xFFFFB36B;
	/** Drittfarbe (Rosa). */
	public static final int MAGENTA = 0xFFFF8FAB;
	public static final int ACCENT_DARK = 0xFFE9AD00;
	public static final int LEAF = 0xFF6FCB6A;
	public static final int BG = 0xF2201409;
	public static final int SIDEBAR = 0xB02C1C0E;
	public static final int CARD = 0xE6382515;
	public static final int CARD_HOVER = 0xF046301C;
	public static final int CARD_ON = 0xF0533C14;
	public static final int LINE = 0xFF5E4428;
	public static final int TEXT = 0xFFFFF6DC;
	public static final int MUTED = 0xFFD4B68E;
	public static final int TOGGLE_OFF = 0xFF5C4630;

	public static int get(int idx, int offset) {
		if (idx == BANANA) return banana(offset);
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
