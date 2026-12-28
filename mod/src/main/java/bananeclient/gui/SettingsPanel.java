/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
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
	private final Anim.Tween[] sliderVal = new Anim.Tween[64];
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
				sliderVal[i] = new Anim.Tween(Anim.FAST);
			}
			animInit = true;
		}
		float open = Anim.ease(Anim.since(openedAt) / Anim.SLOW);

		g.nextStratum();
		g.fill(0, 0, sw, sh, MenuStyleModule.surface(Palette.withAlpha(0x140A03, Math.round(0x50 * open))));
		// Fenster schiebt sich von rechts herein: harte Kanten, keine Skalierung
		g.pose().pushMatrix();
		g.pose().translate(Math.round((1f - open) * 32f), 0f);
		Ui.box(g, x, y, x + W, y + h, MenuStyleModule.surface(Palette.PANEL));
		Ui.outline(g, x, y, x + W, y + h, Palette.LINE);
		Ui.box(g, x, y, x + W, y + 2, Palette.ACCENT);
		g.drawString(font, Lang.t(module.name), x + 12, y + 10, Palette.ACCENT, false);
		String cat = Lang.t(module.category.label);
		g.drawString(font, cat, x + W - 12 - font.width(cat), y + 10, Palette.MUTED, false);
		g.fill(x + 10, y + 24, x + W - 10, y + 25, Palette.LINE);

		List<Setting> settings = module.settings();
		for (int i = 0; i < rows(); i++) {
			int[] r = row(i);
			int k = Math.min(i, hover.length - 1);
			hover[k] = Anim.step(hover[k], Ui.in(r, mx, my) ? 1f : 0f, dt, Anim.FAST);
			anim[k] = Anim.step(anim[k], target(i), dt, Anim.FAST);
			Ui.box(g, r[0], r[1], r[0] + r[2], r[1] + r[3], MenuStyleModule.surface(Palette.CARD));
			if (hover[k] > 0f) Ui.box(g, r[0], r[1], r[0] + Math.round(r[2] * Anim.ease(hover[k])), r[1] + r[3], MenuStyleModule.surface(Palette.CARD_HOVER));
			if (hover[k] >= 1f) Ui.outline(g, r[0], r[1], r[0] + r[2], r[1] + r[3], Palette.ACCENT);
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
					if (sliderVal[k] == null) sliderVal[k] = new Anim.Tween(Anim.FAST);
					float f = (float) s.fraction();
					if (dragging == s) sliderVal[k].snap(f);
					float val = sliderVal[k].get(f);
					Ui.box(g, sl[0], cy - 1, sl[0] + sl[2], cy + 1, Palette.TOGGLE_OFF);
					int kx = sl[0] + Math.round(val * sl[2]);
					Ui.box(g, sl[0], cy - 1, kx, cy + 1, Palette.ACCENT);
					Ui.box(g, kx - 2, cy - 5, kx + 2, cy + 5, dragging == s || hover[k] >= 1f ? Palette.ACCENT : 0xFFFFFFFF);
					String v = s.display();
					g.drawString(font, v, r[0] + r[2] - 8 - font.width(v), ty, Palette.ACCENT, false);
				}
				case ACTION -> {
					String txt = s.display() + " ›";
					g.drawString(font, txt, r[0] + r[2] - 8 - font.width(txt), ty, Palette.ACCENT, false);
				}
				case CHOICE -> {
					String v = s.display();
					int sw0 = Palette.swatch(s.options(), s.choice());
					boolean isColor = sw0 != -1;
					int color = isColor ? sw0 : Palette.ACCENT;
					String txt = "‹ " + v + " ›";
					int tx = r[0] + r[2] - 8 - font.width(txt);
					g.drawString(font, txt, tx, ty, color, false);
					if (isColor) Ui.box(g, tx - 12, r[1] + (r[3] - 8) / 2, tx - 4, r[1] + (r[3] - 8) / 2 + 8, color);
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
				case ACTION -> {
					Config.save();
					s.run();
					return Result.CONSUMED;
				}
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
