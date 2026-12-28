/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import java.util.ArrayList;
import java.util.List;
import bananeclient.Config;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.ModuleManager;
import bananeclient.Palette;
import bananeclient.hud.Movable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * HUD-Editor: Das Menue ist ausgeblendet, alle aktiven Elemente lassen sich mit der Maus verschieben.
 * Mausrad = Groesse, Rechtsklick = Einstellungen. Griffe am Rand: Breite, Hoehe und Groesse ziehen.
 */
public class HudEditorScreen extends Screen {
	private final Screen parent;
	private Movable dragging, selected, resizing;
	/** Position ohne Einrasten (folgt genau der Maus) und aktuelle Einrast-Linien (-1 = keine). */
	private double rawX, rawY;
	private int snapX = -1, snapY = -1;
	private static final int SNAP = 5;

	/**
	 * Einrasten wie bei Lunar: Kanten und Mitte rasten an Bildschirmrand, Bildschirmmitte und an anderen
	 * HUD-Elementen ein, sobald sie naeher als 5 Pixel sind.
	 */
	private double[] snap(Movable self, double x, double y, int w, int h) {
		snapX = -1;
		snapY = -1;
		java.util.List<Integer> xs = new java.util.ArrayList<>(java.util.List.of(0, this.width / 2, this.width));
		java.util.List<Integer> ys = new java.util.ArrayList<>(java.util.List.of(0, this.height / 2, this.height));
		for (Movable o : movables()) {
			if (o == self) continue;
			int[] r = o.rect(this.width, this.height);
			xs.add(r[0]);
			xs.add(r[0] + r[2]);
			xs.add(r[0] + r[2] / 2);
			ys.add(r[1]);
			ys.add(r[1] + r[3]);
			ys.add(r[1] + r[3] / 2);
		}
		double bestX = SNAP + 1, bestY = SNAP + 1, outX = x, outY = y;
		int[] offX = {0, w / 2, w}, offY = {0, h / 2, h};
		for (int line : xs) {
			for (int off : offX) {
				double d = Math.abs(x + off - line);
				if (d < bestX) {
					bestX = d;
					outX = line - off;
					snapX = line;
				}
			}
		}
		for (int line : ys) {
			for (int off : offY) {
				double d = Math.abs(y + off - line);
				if (d < bestY) {
					bestY = d;
					outY = line - off;
					snapY = line;
				}
			}
		}
		if (bestX > SNAP) snapX = -1;
		if (bestY > SNAP) snapY = -1;
		return new double[]{bestX <= SNAP ? outX : x, bestY <= SNAP ? outY : y};
	}
	private int resizeEdge;
	private static final int GRIP = 4;
	private SettingsPanel panel;
	private Button doneButton, resetButton;

	public HudEditorScreen(Screen parent) {
		super(Component.literal("HUD bearbeiten"));
		this.parent = parent;
	}

	private List<Movable> movables() {
		List<Movable> out = new ArrayList<>();
		for (Module m : ModuleManager.all()) {
			if (m instanceof Movable mv && m.isEnabled()) out.add(mv);
		}
		return out;
	}

	@Override
	protected void init() {
		doneButton = addRenderableWidget(Button.builder(Component.literal(Lang.t("Fertig")), b -> onClose())
				.bounds(this.width / 2 - 104, this.height - 28, 100, 20).build());
		resetButton = addRenderableWidget(Button.builder(Component.literal(Lang.t("Alles zurücksetzen")), b -> {
			for (Movable m : movables()) m.module().resetExtra();
			Config.save();
		}).bounds(this.width / 2 + 4, this.height - 28, 100, 20).build());
		updateButtons();
	}

	private void updateButtons() {
		if (doneButton != null) doneButton.setVisible(panel == null);
		if (resetButton != null) resetButton.setVisible(panel == null);
	}

	/** Kein dunkler Hintergrund: man sieht Welt und HUD wie im Spiel. */
	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mx = g.mouseX(), my = g.mouseY();
		// Hilfslinien beim Ziehen
		if (dragging != null) {
			g.fill(this.width / 2, 0, this.width / 2 + 1, this.height, 0x40FFFFFF);
			g.fill(0, this.height / 2, this.width, this.height / 2 + 1, 0x40FFFFFF);
			// Einrast-Linien (Bildschirmmitte, Raender, andere Elemente)
			if (snapX >= 0) g.fill(snapX, 0, snapX + 1, this.height, Palette.ACCENT);
			if (snapY >= 0) g.fill(0, snapY, this.width, snapY + 1, Palette.ACCENT);
		}
		Movable hovered = panel == null ? at(mx, my) : null;
		for (Movable m : movables()) {
			try {
				m.preview(g, this.width, this.height);
			} catch (Exception ignored) {
				// Vorschau darf den Editor nie abstuerzen lassen
			}
			int[] r = m.rect(this.width, this.height);
			boolean sel = m == selected || m == dragging;
			int frame = sel ? Palette.ACCENT : (m == hovered ? 0xCCFFFFFF : 0x55FFFFFF);
			Ui.outline(g, r[0] - 1, r[1] - 1, r[0] + r[2] + 1, r[1] + r[3] + 1, frame);
			if (m.resizable() && (sel || m == hovered || m == resizing)) drawGrips(g, r, edge(m, mx, my));
			if (sel || m == hovered) {
				String t = Lang.t(m.module().name);
				int ty = r[1] - 11 >= 0 ? r[1] - 11 : r[1] + r[3] + 2;
				g.fill(r[0] - 1, ty - 1, r[0] + this.font.width(t) + 3, ty + 9, 0xCC000000);
				g.text(this.font, t, r[0] + 1, ty, sel ? Palette.ACCENT : 0xFFFFFFFF, false);
			}
		}
		if (panel == null) {
			String help = Lang.t("Ziehen: verschieben  ·  Rand ziehen: länger/höher  ·  Mausrad: Größe  ·  Rechtsklick: Einstellungen");
			int hw = this.font.width(help);
			g.fill(this.width / 2 - hw / 2 - 6, this.height - 46, this.width / 2 + hw / 2 + 6, this.height - 34, 0xAA000000);
			g.centeredText(this.font, help, this.width / 2, this.height - 44, 0xFFFFFFFF);
		}
		super.extractRenderState(g);
		if (panel != null) panel.render(g, this.font, this.width, this.height, mx, my);
	}

	/** Griffe: rechts (Breite), unten (Hoehe), Ecke (alles groesser). Der Griff unter der Maus leuchtet. */
	private void drawGrips(GuiGraphicsExtractor g, int[] r, int hot) {
		int x1 = r[0] + r[2], y1 = r[1] + r[3];
		int cy = r[1] + r[3] / 2, cx = r[0] + r[2] / 2;
		int c1 = hot == 1 ? 0xFFFFFFFF : Palette.ACCENT, c2 = hot == 2 ? 0xFFFFFFFF : Palette.ACCENT, c3 = hot == 3 ? 0xFFFFFFFF : Palette.ACCENT;
		g.fill(x1, cy - 4, x1 + 2, cy + 4, c1);
		g.fill(cx - 4, y1, cx + 4, y1 + 2, c2);
		g.fill(x1 - 2, y1 - 2, x1 + 3, y1 + 3, 0xFF000000);
		g.fill(x1 - 1, y1 - 1, x1 + 2, y1 + 2, c3);
	}

	/** Welcher Griff liegt unter der Maus? 0 = keiner, 1 = rechte Kante, 2 = untere Kante, 3 = Ecke. */
	private int edge(Movable m, double mx, double my) {
		if (m == null || !m.resizable()) return 0;
		int[] r = m.rect(this.width, this.height);
		int x1 = r[0] + r[2], y1 = r[1] + r[3];
		boolean nearRight = Math.abs(mx - x1) <= GRIP && my >= r[1] - GRIP && my <= y1 + GRIP;
		boolean nearBottom = Math.abs(my - y1) <= GRIP && mx >= r[0] - GRIP && mx <= x1 + GRIP;
		if (nearRight && nearBottom) return 3;
		if (nearRight) return 1;
		if (nearBottom) return 2;
		return 0;
	}

	/** Griff eines Elements unter der Maus (ausgewaehlte zuerst). */
	private Movable gripAt(double mx, double my) {
		if (selected != null && movables().contains(selected) && edge(selected, mx, my) != 0) return selected;
		List<Movable> list = movables();
		for (int i = list.size() - 1; i >= 0; i--) {
			if (edge(list.get(i), mx, my) != 0) return list.get(i);
		}
		return null;
	}

	private Movable at(double mx, double my) {
		List<Movable> list = movables();
		for (int i = list.size() - 1; i >= 0; i--) {
			Movable m = list.get(i);
			if (Ui.in(m.rect(this.width, this.height), mx, my)) return m;
		}
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (panel != null) {
			if (panel.click(this.width, this.height, event.x(), event.y(), event.button()) == SettingsPanel.Result.CLOSE) {
				panel = null;
				updateButtons();
			}
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) return true;
		if (event.button() == 0) {
			Movable grip = gripAt(event.x(), event.y());
			if (grip != null) {
				resizing = selected = grip;
				resizeEdge = edge(grip, event.x(), event.y());
				return true;
			}
		}
		Movable m = at(event.x(), event.y());
		if (event.button() == 0) {
			dragging = selected = m;
			if (m != null) {
				int[] r = m.rect(this.width, this.height);
				rawX = r[0];
				rawY = r[1];
			}
			return m != null;
		}
		if (event.button() == 1 && m != null) {
			selected = m;
			panel = new SettingsPanel(m.module());
			updateButtons();
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (panel != null) return panel.drag(this.width, this.height, event.x());
		if (resizing != null) {
			resizing.resize(resizeEdge, event.x(), event.y(), this.width, this.height);
			return true;
		}
		if (dragging != null) {
			rawX += dragX;
			rawY += dragY;
			int[] r = dragging.rect(this.width, this.height);
			double[] t = snap(dragging, rawX, rawY, r[2], r[3]);
			dragging.drag(t[0] - r[0], t[1] - r[1], this.width, this.height);
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (panel != null) panel.release();
		if (dragging != null || resizing != null) {
			dragging = null;
			resizing = null;
			Config.save();
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (panel == null && sy != 0) {
			Movable m = at(mx, my);
			if (m != null) {
				m.scroll(sy);
				Config.save();
				return true;
			}
		}
		return super.mouseScrolled(mx, my, sx, sy);
	}

	@Override
	public void onClose() {
		if (panel != null) {
			panel = null;
			updateButtons();
			Config.save();
			return;
		}
		Config.save();
		if (this.minecraft != null) this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
