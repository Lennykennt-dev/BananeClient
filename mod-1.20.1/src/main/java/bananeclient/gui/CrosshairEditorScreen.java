/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import bananeclient.Config;
import bananeclient.Lang;
import bananeclient.Palette;
import bananeclient.hud.CrosshairModule;
import bananeclient.modules.MenuStyleModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Fadenkreuz selbst malen: 15 x 15 Raster. Linksklick malt, Rechtsklick radiert, gedrueckt halten und ziehen
 * malt weiter. Mit "Spiegeln" wird gleichzeitig auf der anderen Seite gemalt.
 */
public class CrosshairEditorScreen extends Screen {
	private static final int N = CrosshairModule.GRID;
	private static final int[] COLORS = {
			0xFFFFFFFF, 0xFF000000, 0xFFFF4040, 0xFFFF9A2E, 0xFFFFD93B, 0xFF5BE06B,
			0xFF4FE3E0, 0xFF4C8DFF, 0xFFA77BFF, 0xFFFF7FC8, 0xFF9A9AA6, 0xFF00FF66,
	};
	private static final String[] MIRRORS = {"Aus", "Links/Rechts", "Oben/Unten", "Alle vier Seiten"};

	private final Screen parent;
	private final CrosshairModule module;
	private final int[] px;
	private final int[] undo;
	private int color = 0xFFFFFFFF;
	private boolean eraser;
	private int mirror = 3;
	private int painting = -1;
	private boolean showGrid = true;

	public CrosshairEditorScreen(Screen parent, CrosshairModule module) {
		super(Component.literal("Banana Client"));
		this.parent = parent;
		this.module = module;
		this.px = module.pixels();
		this.undo = px.clone();
	}

	// ---------- Aufteilung ----------

	private int cell() { return Math.max(6, Math.min(14, (this.height - 90) / N)); }
	private int gridW() { return cell() * N; }
	private int pw() { return gridW() + 200; }
	private int ph() { return Math.max(gridW(), 184) + 60; }
	private int px0() { return (this.width - pw()) / 2; }
	private int py0() { return (this.height - ph()) / 2; }
	private int gx() { return px0() + 12; }
	private int gy() { return py0() + 32; }
	private int sideX() { return gx() + gridW() + 14; }

	private int[] swatch(int i) { return new int[]{sideX() + (i % 6) * 26, gy() + (i / 6) * 22, 22, 18}; }
	private int[] btn(int row) { return new int[]{sideX(), gy() + 48 + row * 20, 152, 17}; }
	private int[] eraserBtn() { return btn(0); }
	private int[] mirrorBtn() { return btn(1); }
	private int[] gridBtn() { return btn(2); }
	private int[] clearBtn() { return new int[]{sideX(), gy() + 48 + 3 * 20, 74, 17}; }
	private int[] templateBtn() { return new int[]{sideX() + 78, gy() + 48 + 3 * 20, 74, 17}; }
	private int[] cancelBtn() { return new int[]{px0() + pw() - 12 - 152, py0() + ph() - 26, 74, 18}; }
	private int[] doneBtn() { return new int[]{px0() + pw() - 12 - 74, py0() + ph() - 26, 74, 18}; }

	/** Rasterzelle unter der Maus oder -1. */
	private int cellAt(double mx, double my) {
		int c = cell();
		int x = (int) Math.floor((mx - gx()) / c), y = (int) Math.floor((my - gy()) / c);
		if (x < 0 || y < 0 || x >= N || y >= N) return -1;
		return y * N + x;
	}

	private void set(int x, int y, int value) {
		px[y * N + x] = value;
		int mx = N - 1 - x, my = N - 1 - y;
		if (mirror == 1 || mirror == 3) px[y * N + mx] = value;
		if (mirror == 2 || mirror == 3) px[my * N + x] = value;
		if (mirror == 3) px[my * N + mx] = value;
	}

	private void paintAt(double mx, double my) {
		int i = cellAt(mx, my);
		if (i < 0) return;
		int value = painting == 1 || eraser ? 0 : color;
		set(i % N, i / N, value);
	}

	// ---------- Zeichnen ----------

	@Override
	public void renderBackground(GuiGraphics g) {
		g.fill(0, 0, this.width, this.height, 0x88000000);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		// 1.20.1: Hintergrund wird nicht automatisch gezeichnet
		this.renderBackground(g);
		super.render(g, mx, my, delta);
		int x0 = px0(), y0 = py0(), c = cell();
		Ui.box(g, x0, y0, x0 + pw(), y0 + ph(), MenuStyleModule.surface(Palette.BG));
		Ui.outline(g, x0, y0, x0 + pw(), y0 + ph(), Palette.LINE);
		Ui.box(g, x0, y0, x0 + pw(), y0 + 2, Palette.ACCENT);
		g.drawString(this.font, Lang.t("Fadenkreuz malen"), x0 + 12, y0 + 11, Palette.ACCENT, false);
		String hint = Lang.t("Links: malen · Rechts: radieren");
		g.drawString(this.font, hint, x0 + pw() - 12 - this.font.width(hint), y0 + 11, Palette.MUTED, false);

		// Raster: Schachbrett als "leer", Mitte markiert
		int gx = gx(), gy = gy();
		for (int y = 0; y < N; y++) {
			for (int x = 0; x < N; x++) {
				int sx = gx + x * c, sy = gy + y * c;
				int v = px[y * N + x];
				int empty = ((x + y) & 1) == 0 ? 0xFF2A2A30 : 0xFF34343C;
				g.fill(sx, sy, sx + c, sy + c, empty);
				if (v != 0) g.fill(sx, sy, sx + c, sy + c, v);
			}
		}
		if (showGrid) {
			for (int i = 0; i <= N; i++) {
				g.fill(gx + i * c, gy, gx + i * c + 1, gy + gridW(), 0x30FFFFFF);
				g.fill(gx, gy + i * c, gx + gridW(), gy + i * c + 1, 0x30FFFFFF);
			}
		}
		int mid = N / 2;
		Ui.outline(g, gx + mid * c, gy + mid * c, gx + (mid + 1) * c + 1, gy + (mid + 1) * c + 1, Palette.withAlpha(Palette.ACCENT, 0x90));
		Ui.outline(g, gx - 1, gy - 1, gx + gridW() + 1, gy + gridW() + 1, Palette.LINE);
		int hoverCell = cellAt(mx, my);
		if (hoverCell >= 0) {
			int hx = gx + (hoverCell % N) * c, hy = gy + (hoverCell / N) * c;
			Ui.outline(g, hx, hy, hx + c + 1, hy + c + 1, 0xFFFFFFFF);
		}

		// Farben
		for (int i = 0; i < COLORS.length + 1; i++) {
			int[] r = swatch(i);
			int col = i < COLORS.length ? COLORS[i] : Palette.ACCENT;
			Ui.box(g, r[0], r[1], r[0] + r[2], r[1] + r[3], col);
			boolean sel = !eraser && col == color;
			Ui.outline(g, r[0], r[1], r[0] + r[2], r[1] + r[3], sel ? 0xFFFFFFFF : Palette.BORDER_SOFT);
			if (sel) Ui.outline(g, r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, Palette.ACCENT);
		}
		Ui.button(g, this.font, eraserBtn(), Lang.t("Radierer") + ": " + Lang.t(eraser ? "An" : "Aus"), eraser || Ui.in(eraserBtn(), mx, my), eraser);
		Ui.button(g, this.font, mirrorBtn(), Lang.t("Spiegeln") + ": " + Lang.t(MIRRORS[mirror]), Ui.in(mirrorBtn(), mx, my), false);
		Ui.button(g, this.font, gridBtn(), Lang.t("Gitterlinien") + ": " + Lang.t(showGrid ? "An" : "Aus"), Ui.in(gridBtn(), mx, my), false);
		Ui.button(g, this.font, clearBtn(), Lang.t("Leeren"), Ui.in(clearBtn(), mx, my), false);
		Ui.button(g, this.font, templateBtn(), Lang.t("Vorlage"), Ui.in(templateBtn(), mx, my), false);

		// Vorschau in echter Groesse auf hellem und dunklem Grund
		int pvY = gy + 48 + 4 * 20 + 4;
		g.drawString(this.font, Lang.t("Vorschau"), sideX(), pvY, Palette.MUTED, false);
		int box = 36;
		Ui.box(g, sideX(), pvY + 12, sideX() + box, pvY + 12 + box, 0xFF1B2430);
		Ui.box(g, sideX() + box + 6, pvY + 12, sideX() + 2 * box + 6, pvY + 12 + box, 0xFF9CC9F0);
		CrosshairModule.drawPainted(g, px, sideX() + box / 2, pvY + 12 + box / 2, 1);
		CrosshairModule.drawPainted(g, px, sideX() + box + 6 + box / 2, pvY + 12 + box / 2, 1);
		int big = 2 * box + 12;
		if (sideX() + big + box <= x0 + pw() - 4) {
			Ui.box(g, sideX() + big, pvY + 12, sideX() + big + box, pvY + 12 + box, 0xFF3B5E2B);
			CrosshairModule.drawPainted(g, px, sideX() + big + box / 2, pvY + 12 + box / 2, 2);
		}

		Ui.button(g, this.font, cancelBtn(), Lang.t("Abbrechen"), Ui.in(cancelBtn(), mx, my), false);
		Ui.button(g, this.font, doneBtn(), Lang.t("Fertig"), Ui.in(doneBtn(), mx, my), true);
	}

	// ---------- Eingaben ----------

	@Override
	public boolean mouseClicked(double eventX, double eventY, int eventButton) {
		double mx = eventX, my = eventY;
		int button = eventButton;
		if (cellAt(mx, my) >= 0 && (button == 0 || button == 1)) {
			painting = button;
			paintAt(mx, my);
			return true;
		}
		if (button == 0) {
			for (int i = 0; i < COLORS.length + 1; i++) {
				if (Ui.in(swatch(i), mx, my)) {
					color = i < COLORS.length ? COLORS[i] : Palette.ACCENT;
					eraser = false;
					return true;
				}
			}
			if (Ui.in(eraserBtn(), mx, my)) {
				eraser = !eraser;
				return true;
			}
			if (Ui.in(mirrorBtn(), mx, my)) {
				mirror = (mirror + 1) % MIRRORS.length;
				return true;
			}
			if (Ui.in(gridBtn(), mx, my)) {
				showGrid = !showGrid;
				return true;
			}
			if (Ui.in(clearBtn(), mx, my)) {
				java.util.Arrays.fill(px, 0);
				return true;
			}
			if (Ui.in(templateBtn(), mx, my)) {
				module.defaultPixels();
				return true;
			}
			if (Ui.in(cancelBtn(), mx, my)) {
				System.arraycopy(undo, 0, px, 0, px.length);
				close(false);
				return true;
			}
			if (Ui.in(doneBtn(), mx, my)) {
				close(true);
				return true;
			}
		}
		return super.mouseClicked(eventX, eventY, eventButton);
	}

	@Override
	public boolean mouseDragged(double eventX, double eventY, int eventButton, double dragX, double dragY) {
		if (painting >= 0) {
			paintAt(eventX, eventY);
			return true;
		}
		return super.mouseDragged(eventX, eventY, eventButton, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double eventX, double eventY, int eventButton) {
		painting = -1;
		return super.mouseReleased(eventX, eventY, eventButton);
	}

	@Override
	public boolean keyPressed(int eventKey, int eventScan, int eventMods) {
		if (eventKey == GLFW.GLFW_KEY_ENTER) {
			close(true);
			return true;
		}
		return super.keyPressed(eventKey, eventScan, eventMods);
	}

	private void close(boolean save) {
		if (save) module.usePainted();
		Config.save();
		if (this.minecraft != null) this.minecraft.setScreen(parent);
	}

	@Override
	public void onClose() {
		close(true);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
