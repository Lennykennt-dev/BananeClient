/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import java.util.List;
import bananeclient.Config;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;
import bananeclient.modules.MenuStyleModule;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Einstellungsfenster fuer ein Modul (Rechtsklick auf ein Modul). */
public final class SettingsPanel {
	public enum Result { NONE, CONSUMED, CLOSE }

	private static final int W = 270;
	private static final int SLIDER_W = 96;

	private final Module module;
	private final long openedAt = System.nanoTime();
	private final float[] hover = new float[64];
	private final float[] anim = new float[64];
	private final float[] sliderVal = new float[64];
	private boolean animInit;
	private long lastFrame = System.nanoTime();
	private Setting dragging;
	private int x, y, h, rowH;

	public SettingsPanel(Module module) {
		this.module = module;
	}

	public Module module() { return module; }

	private int rows() { return 1 + module.settings().size(); }

	private void layout(int sw, int sh) {
		rowH = Math.max(16, Math.min(22, (sh - 16 - 64) / Math.max(1, rows())));
		h = 34 + rows() * rowH + 34;
		x = (sw - W) / 2;
		y = Math.max(4, (sh - h) / 2);
	}

	private int[] row(int i) { return new int[]{x + 10, y + 30 + i * rowH, W - 20, rowH - 2}; }
	private int[] slider(int i) { int[] r = row(i); return new int[]{r[0] + r[2] - 8 - SLIDER_W - 30, r[1], SLIDER_W, r[3]}; }
	private int[] resetBtn() { return new int[]{x + 10, y + h - 28, 100, 18}; }
	private int[] doneBtn() { return new int[]{x + W - 110, y + h - 28, 100, 18}; }
	private int[] frame() { return new int[]{x, y, W, h}; }

	/** Zielwert der Animation fuer Zeile i (Schalter an/aus). */
	private float target(int i) {
		if (i == 0) return module.isEnabled() ? 1f : 0f;
		Setting s = module.settings().get(i - 1);
		return s.type == Setting.Type.BOOL && s.bool() ? 1f : 0f;
	}

	public void render(GuiGraphics g, Font font, int sw, int sh, int mx, int my) {
		layout(sw, sh);
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;
		int n = Math.min(rows(), hover.length);
		if (!animInit) {
			for (int i = 0; i < n; i++) {
				anim[i] = target(i);
				if (i > 0 && module.settings().get(i - 1).type == Setting.Type.NUMBER) sliderVal[i] = (float) module.settings().get(i - 1).fraction();
			}
			animInit = true;
		}
		float open = Anim.easeOut(Anim.since(openedAt) / 0.2f);

		g.nextStratum();
		g.fill(0, 0, sw, sh, MenuStyleModule.surface(Palette.withAlpha(0x140A03, Math.round(0x50 * open))));
		float s0 = 0.95f + 0.05f * open;
		g.pose().pushMatrix();
		g.pose().translate(x + W / 2f, y + h / 2f + (1f - open) * 8f);
		g.pose().scale(s0, s0);
		g.pose().translate(-(x + W / 2f), -(y + h / 2f));
		Ui.round(g, x, y, x + W, y + h, MenuStyleModule.surface(0xF52A1B0F), 8);
		g.fillGradient(x + 4, y + 2, x + W - 4, y + 40, MenuStyleModule.surface(0x30FFD93B), 0x00000000);
		Ui.roundOutline(g, x, y, x + W, y + h, 0xFF6B4A2B, 8);
		g.fill(x + 10, y, x + W - 10, y + 1, Palette.withAlpha(Palette.banana(0), 220));
		g.drawString(font, Lang.t(module.name), x + 12, y + 10, Palette.ACCENT, true);
		String cat = Lang.t(module.category.label);
		g.drawString(font, cat, x + W - 12 - font.width(cat), y + 10, Palette.MUTED, false);
		g.fill(x + 10, y + 24, x + W - 10, y + 25, Palette.LINE);

		List<Setting> settings = module.settings();
		for (int i = 0; i < rows(); i++) {
			int[] r = row(i);
			int k = Math.min(i, hover.length - 1);
			hover[k] = Anim.approach(hover[k], Ui.in(r, mx, my) ? 1f : 0f, dt, 16f);
			anim[k] = Anim.approach(anim[k], target(i), dt, 16f);
			Ui.round(g, r[0], r[1], r[0] + r[2], r[1] + r[3], MenuStyleModule.surface(Palette.lerp(Palette.CARD, Palette.CARD_HOVER, hover[k])), 5);
			if (hover[k] > 0.02f) Ui.roundOutline(g, r[0], r[1], r[0] + r[2], r[1] + r[3], Palette.withAlpha(Palette.ACCENT, Math.round(120 * hover[k])), 5);
			int ty = r[1] + (r[3] - 8) / 2;
			if (i == 0) {
				g.drawString(font, Lang.t("Aktiviert"), r[0] + 8, ty, Palette.TEXT, false);
				Ui.toggle(g, r[0] + r[2] - 28, r[1] + (r[3] - 10) / 2, anim[k]);
				continue;
			}
			Setting s = settings.get(i - 1);
			g.drawString(font, Lang.t(s.name), r[0] + 8, ty, Palette.TEXT, false);
			switch (s.type) {
				case BOOL -> Ui.toggle(g, r[0] + r[2] - 28, r[1] + (r[3] - 10) / 2, anim[k]);
				case NUMBER -> {
					int[] sl = slider(i);
					int cy = sl[1] + sl[3] / 2;
					sliderVal[k] = dragging == s ? (float) s.fraction() : Anim.approach(sliderVal[k], (float) s.fraction(), dt, 18f);
					Ui.round(g, sl[0], cy - 2, sl[0] + sl[2], cy + 2, Palette.TOGGLE_OFF, 2);
					int kx = sl[0] + Math.round(sliderVal[k] * sl[2]);
					if (kx > sl[0] + 1) Ui.round(g, sl[0], cy - 2, kx, cy + 2, Palette.lerp(Palette.CYAN, Palette.ACCENT, sliderVal[k]), 2);
					int kr = dragging == s || hover[k] > 0.5f ? 5 : 4;
					Ui.round(g, kx - kr, cy - kr, kx + kr, cy + kr, 0xFFFFFFFF, kr);
					String v = s.display();
					g.drawString(font, v, r[0] + r[2] - 8 - font.width(v), ty, Palette.ACCENT, false);
				}
				case CHOICE -> {
					String v = s.display();
					boolean isColor = s.name.toLowerCase().contains("farbe");
					int color = isColor ? Palette.get(s.choice(), 0) : Palette.ACCENT;
					String txt = "‹ " + v + " ›";
					int tx = r[0] + r[2] - 8 - font.width(txt);
					g.drawString(font, txt, tx, ty, color, false);
					if (isColor) Ui.round(g, tx - 12, r[1] + (r[3] - 8) / 2, tx - 4, r[1] + (r[3] - 8) / 2 + 8, color, 4);
				}
			}
		}
		Ui.button(g, font, resetBtn(), Lang.t("Zurücksetzen"), Ui.in(resetBtn(), mx, my), false);
		Ui.button(g, font, doneBtn(), Lang.t("Fertig"), Ui.in(doneBtn(), mx, my), true);
		g.pose().popMatrix();
	}

	public Result click(int sw, int sh, double mx, double my, int button) {
		layout(sw, sh);
		if (!Ui.in(frame(), mx, my) || Ui.in(doneBtn(), mx, my)) {
			Config.save();
			return Result.CLOSE;
		}
		if (Ui.in(resetBtn(), mx, my)) {
			module.resetAll();
			Config.save();
			return Result.CONSUMED;
		}
		if (Ui.in(row(0), mx, my)) {
			module.toggle();
			return Result.CONSUMED;
		}
		List<Setting> settings = module.settings();
		for (int i = 1; i < rows(); i++) {
			if (!Ui.in(row(i), mx, my)) continue;
			Setting s = settings.get(i - 1);
			switch (s.type) {
				case BOOL -> s.toggle();
				case CHOICE -> s.cycle(button == 1 ? -1 : 1);
				case NUMBER -> {
					int[] sl = slider(i);
					if (button == 0 && mx >= sl[0] - 4 && mx <= sl[0] + sl[2] + 4) {
						dragging = s;
						s.setFraction((mx - sl[0]) / sl[2]);
					} else {
						s.cycle(button == 1 ? -1 : 1);
					}
				}
			}
			module.onSettingChanged();
			return Result.CONSUMED;
		}
		return Result.CONSUMED;
	}

	public boolean drag(int sw, int sh, double mx) {
		if (dragging == null) return false;
		layout(sw, sh);
		int idx = module.settings().indexOf(dragging) + 1;
		if (idx <= 0) {
			dragging = null;
			return false;
		}
		int[] sl = slider(idx);
		double before = dragging.num();
		dragging.setFraction((mx - sl[0]) / sl[2]);
		if (dragging.num() != before) module.onSettingChanged();
		return true;
	}

	public void release() {
		if (dragging != null) {
			dragging = null;
			Config.save();
		}
	}
}
