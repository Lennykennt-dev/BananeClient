/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import bananeclient.Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Kleine Zeichenhilfen fuer ein cleanes, flaches Design. */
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

	/** Schalter im iOS-Stil. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, int accent) {
		toggle(g, x, y, on ? 1f : 0f);
	}

	/** Animierter Schalter: progress 0 = aus, 1 = an. Farbe gleitet von Kakao zu Bananengelb. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, float progress) {
		int track = Palette.lerp(Palette.TOGGLE_OFF, Palette.ACCENT, progress);
		round(g, x, y, x + 20, y + 10, track, 5);
		int kx = x + 1 + Math.round(10 * progress);
		round(g, kx, y + 1, kx + 8, y + 9, 0xFFFFFFFF, 4);
	}

	/** Button mit Verlauf, Text zentriert. */
	public static void button(GuiGraphicsExtractor g, Font font, int[] r, String text, boolean hover, boolean primary) {
		if (primary) {
			// Verlauf als abgerundete Zeilen
			for (int i = 0; i < r[3]; i++) {
				int c = Palette.lerp(hover ? 0xFFFFEB8A : 0xFFFFE066, hover ? 0xFFFFC928 : 0xFFF2B705, i / (float) Math.max(1, r[3] - 1));
				int rr = Math.min(5, r[3] / 2);
				int inset = 0;
				if (i < rr) inset = (int) Math.round(rr - Math.sqrt(rr * rr - (rr - i - 0.5) * (rr - i - 0.5)));
				else if (i >= r[3] - rr) { int j = r[3] - 1 - i; inset = (int) Math.round(rr - Math.sqrt(rr * rr - (rr - j - 0.5) * (rr - j - 0.5))); }
				g.fill(r[0] + inset, r[1] + i, r[0] + r[2] - inset, r[1] + i + 1, c);
			}
		} else {
			round(g, r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? 0xFF4A3220 : 0xFF3A2718, 5);
		}
		g.text(font, text, r[0] + (r[2] - font.width(text)) / 2, r[1] + (r[3] - 8) / 2, primary ? 0xFF3B2414 : 0xFFFFFFFF, false);
	}

	private Ui() {}
}
