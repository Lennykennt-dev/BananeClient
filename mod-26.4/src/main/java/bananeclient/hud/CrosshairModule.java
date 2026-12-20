/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Eigenes Fadenkreuz (ersetzt das Vanilla-Fadenkreuz, solange aktiv). */
public class CrosshairModule extends Module {
	private final Setting style = add(Setting.choice("Stil", 0, "Kreuz", "Punkt", "Kreuz + Punkt", "T-Form"));
	private final Setting size = add(Setting.number("Länge", 4, 1, 12, 1));
	private final Setting gap = add(Setting.number("Abstand", 2, 0, 8, 1));
	private final Setting thickness = add(Setting.number("Dicke", 1, 1, 4, 1));
	private final Setting color = add(Setting.choice("Farbe", 0, Palette.NAMES));
	private final Setting outline = add(Setting.bool("Umrandung", true));

	public CrosshairModule() {
		super("Fadenkreuz", "Eigenes Fadenkreuz mit Farbe und Größe", Category.HUD);
	}

	private void rect(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c) {
		if (outline.bool()) g.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xC0000000);
		g.fill(x1, y1, x2, y2, c);
	}

	public void render(GuiGraphicsExtractor g) {
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		int len = (int) size.num(), gp = (int) gap.num(), t = (int) thickness.num();
		int lo = t / 2, hi = t - lo;
		int c = Palette.get(color.choice(), 0);
		int st = style.choice();
		boolean lines = st == 0 || st == 2 || st == 3;
		boolean dot = st == 1 || st == 2;
		if (lines) {
			if (st != 3) rect(g, cx - lo, cy - gp - len, cx + hi, cy - gp, c);
			rect(g, cx - lo, cy + gp + 1, cx + hi, cy + gp + 1 + len, c);
			rect(g, cx - gp - len, cy - lo, cx - gp, cy + hi, c);
			rect(g, cx + gp + 1, cy - lo, cx + gp + 1 + len, cy + hi, c);
		}
		if (dot) rect(g, cx - lo, cy - lo, cx + hi, cy + hi, c);
	}
}
