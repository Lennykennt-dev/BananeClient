/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import java.util.Random;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Hintergrund des Menues: kleine Pixel-Bananen, Herzchen und Funkeln, die langsam nach oben schweben. */
public final class BananaSky {
	private static final int COUNT = 46;
	private final float[] x = new float[COUNT], y = new float[COUNT], speed = new float[COUNT], phase = new float[COUNT];
	private final int[] kind = new int[COUNT];
	private final long start = System.nanoTime();

	/** Pixel-Banane, Zeile fuer Zeile: 1 = Schale, 2 = Rand, 3 = Stiel. */
	private static final String[] BANANA = {
		"....33",
		"....32",
		"...212",
		"...211",
		"..2111",
		".2111.",
		"2111..",
		"32....",
	};
	private static final String[] HEART = {".1.1.", "11111", "11111", ".111.", "..1.."};

	public BananaSky() {
		Random r = new Random(7);
		for (int i = 0; i < COUNT; i++) {
			x[i] = r.nextFloat();
			y[i] = r.nextFloat();
			speed[i] = 0.012f + r.nextFloat() * 0.02f;
			phase[i] = r.nextFloat() * 6.283f;
			float k = r.nextFloat();
			kind[i] = k < 0.35f ? 0 : k < 0.55f ? 1 : 2;
		}
	}

	/** Zeichnet eine Pixel-Banane mit Pixelgroesse {@code px}. */
	public static void banana(GuiGraphicsExtractor g, int x0, int y0, int px, int alpha) {
		int peel = (alpha << 24) | 0xFFD93B, edge = (alpha << 24) | 0xE9AD00, stem = (alpha << 24) | 0x7A5230;
		for (int row = 0; row < BANANA.length; row++) {
			String line = BANANA[row];
			for (int col = 0; col < line.length(); col++) {
				char c = line.charAt(col);
				if (c == '.') continue;
				int color = c == '1' ? peel : c == '2' ? edge : stem;
				g.fill(x0 + col * px, y0 + row * px, x0 + (col + 1) * px, y0 + (row + 1) * px, color);
			}
		}
	}

	private static void heart(GuiGraphicsExtractor g, int x0, int y0, int alpha) {
		int color = (alpha << 24) | 0xFF8FAB;
		for (int row = 0; row < HEART.length; row++)
			for (int col = 0; col < HEART[row].length(); col++)
				if (HEART[row].charAt(col) == '1') g.fill(x0 + col, y0 + row, x0 + col + 1, y0 + row + 1, color);
	}

	public void render(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
		float t = (System.nanoTime() - start) / 1_000_000_000f;
		int w = x2 - x1, h = y2 - y1;
		if (w <= 0 || h <= 0) return;
		for (int i = 0; i < COUNT; i++) {
			float py = 1f - ((y[i] + t * speed[i]) % 1f);
			float sway = (float) Math.sin(t * 0.7f + phase[i]) * 6f;
			int sx = x1 + (int) (x[i] * w + sway), sy = y1 + (int) (py * h) - 8;
			// am Rand weich ein- und ausblenden
			float edgeFade = Math.min(1f, Math.min(py, 1f - py) * 6f);
			int alpha = (int) (edgeFade * 70f);
			if (alpha < 6) continue;
			switch (kind[i]) {
				case 0 -> banana(g, sx, sy, 1, alpha);
				case 1 -> heart(g, sx, sy, alpha);
				default -> {
					float tw = 0.5f + 0.5f * (float) Math.sin(t * 2.2f + phase[i]);
					int a = (int) (alpha * 1.6f * tw);
					int c = (Math.min(255, a) << 24) | 0xFFF3B0;
					g.fill(sx, sy - 1, sx + 1, sy + 2, c);
					g.fill(sx - 1, sy, sx + 2, sy + 1, c);
				}
			}
		}
	}
}
