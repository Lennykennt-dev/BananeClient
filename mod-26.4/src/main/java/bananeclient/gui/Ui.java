/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import bananeclient.Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Zeichenhilfen: scharfe, eckige Formen (runde Formen nur noch fuer HUD-Elemente mit "Runde Ecken"). */
public final class Ui {
	/** Rechteck mit abgerundeten Ecken (Radius 4). Zeilenweise ohne Ueberlappung, daher auch fuer halbtransparente Farben. */
	public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c) {
		round(g, x1, y1, x2, y2, c, 4);
	}

	/** Rechteck mit frei waehlbarem Eckenradius (Kreisbogen pro Pixelzeile). */
	public static void round(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c, int radius) {
		int w = x2 - x1, h = y2 - y1;
		if (w <= 0 || h <= 0) return;
		int r = Math.min(radius, Math.min(w, h) / 2);
		if (r <= 0) {
			g.fill(x1, y1, x2, y2, c);
			return;
		}
		for (int i = 0; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			g.fill(x1 + inset, y1 + i, x2 - inset, y1 + i + 1, c);
			g.fill(x1 + inset, y2 - i - 1, x2 - inset, y2 - i, c);
		}
		if (h > 2 * r) g.fill(x1, y1 + r, x2, y2 - r, c);
	}

	/** Duenner Rahmen mit runden Ecken. */
	public static void roundOutline(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c, int radius) {
		int w = x2 - x1, h = y2 - y1;
		int r = Math.min(radius, Math.min(w, h) / 2);
		if (r <= 0) {
			outline(g, x1, y1, x2, y2, c);
			return;
		}
		g.fill(x1 + r, y1, x2 - r, y1 + 1, c);
		g.fill(x1 + r, y2 - 1, x2 - r, y2, c);
		g.fill(x1, y1 + r, x1 + 1, y2 - r, c);
		g.fill(x2 - 1, y1 + r, x2, y2 - r, c);
		for (int i = 1; i < r; i++) {
			double dy = r - i - 0.5;
			int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			int prev = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - (dy + 1) * (dy + 1))));
			int a = Math.min(inset, prev), b = Math.max(inset, prev) + 1;
			g.fill(x1 + a, y1 + i, x1 + b, y1 + i + 1, c);
			g.fill(x2 - b, y1 + i, x2 - a, y1 + i + 1, c);
			g.fill(x1 + a, y2 - i - 1, x1 + b, y2 - i, c);
			g.fill(x2 - b, y2 - i - 1, x2 - a, y2 - i, c);
		}
	}

	public static void outline(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c) {
		g.fill(x1, y1, x2, y1 + 1, c);
		g.fill(x1, y2 - 1, x2, y2, c);
		g.fill(x1, y1 + 1, x1 + 1, y2 - 1, c);
		g.fill(x2 - 1, y1 + 1, x2, y2 - 1, c);
	}

	/** Bricht Text in Zeilen mit hoechstens maxWidth Pixeln um. */
	public static java.util.List<String> wrap(Font font, String text, int maxWidth) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.length() == 0 ? word : line + " " + word;
			if (font.width(test) > maxWidth && line.length() > 0) {
				lines.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (line.length() > 0) lines.add(line.toString());
		return lines;
	}

	public static boolean in(int[] r, double x, double y) {
		return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
	}

	/** Scharfe, gefuellte Flaeche ohne Rundung. */
	public static void box(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c) {
		if (x2 > x1 && y2 > y1) g.fill(x1, y1, x2, y2, c);
	}

	/** Schalter: eckige Spur, die sich von links nach rechts mit Bananengelb fuellt. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, int accent) {
		toggle(g, x, y, on ? 1f : 0f);
	}

	/** progress 0 = aus, 1 = an. Rechteckige Fuellung von links, harte Kanten, weisse Kante am Fuellstand. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, float progress) {
		int w = 20, h = 10;
		box(g, x, y, x + w, y + h, Palette.TOGGLE_OFF);
		int fill = Math.round((w - 2) * progress);
		box(g, x + 1, y + 1, x + 1 + fill, y + h - 1, Palette.ACCENT);
		int edge = x + 1 + fill;
		box(g, Math.min(edge, x + w - 3), y + 1, Math.min(edge, x + w - 3) + 2, y + h - 1, 0xFFFFFFFF);
		outline(g, x, y, x + w, y + h, progress > 0.5f ? Palette.ACCENT : Palette.LINE);
	}

	/** Knopf: Hauptknopf = volle Bananengelb-Flaeche, sonst dunkle Flaeche mit duennem Rand. */
	public static void button(GuiGraphicsExtractor g, Font font, int[] r, String text, boolean hover, boolean primary) {
		if (primary) {
			box(g, r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? Palette.ACCENT_HOVER : Palette.ACCENT);
			if (hover) outline(g, r[0], r[1], r[0] + r[2], r[1] + r[3], 0xFFFFFFFF);
		} else {
			box(g, r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? Palette.BUTTON_HOVER : Palette.BUTTON);
			outline(g, r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? Palette.ACCENT : Palette.LINE);
		}
		g.text(font, text, r[0] + (r[2] - font.width(text)) / 2, r[1] + (r[3] - 8) / 2, primary ? Palette.ON_ACCENT : 0xFFFFFFFF, false);
	}

	private Ui() {}
}
