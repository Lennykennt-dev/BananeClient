/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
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
 * Mausrad = Groesse, Rechtsklick = Einstellungen.
 */
public class HudEditorScreen extends Screen {
	private final Screen parent;
	private Movable dragging, selected;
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
			if (sel || m == hovered) {
				String t = Lang.t(m.module().name);
				int ty = r[1] - 11 >= 0 ? r[1] - 11 : r[1] + r[3] + 2;
				g.fill(r[0] - 1, ty - 1, r[0] + this.font.width(t) + 3, ty + 9, 0xCC000000);
				g.text(this.font, t, r[0] + 1, ty, sel ? Palette.ACCENT : 0xFFFFFFFF, false);
			}
		}
		if (panel == null) {
			String help = Lang.t("Ziehen: verschieben  ·  Mausrad: Größe  ·  Rechtsklick: Einstellungen  ·  ESC: zurück");
			int hw = this.font.width(help);
			g.fill(this.width / 2 - hw / 2 - 6, this.height - 46, this.width / 2 + hw / 2 + 6, this.height - 34, 0xAA000000);
			g.centeredText(this.font, help, this.width / 2, this.height - 44, 0xFFFFFFFF);
		}
		super.extractRenderState(g);
		if (panel != null) panel.render(g, this.font, this.width, this.height, mx, my);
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
		Movable m = at(event.x(), event.y());
		if (event.button() == 0) {
			dragging = selected = m;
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
		if (dragging != null) {
			dragging.drag(dragX, dragY, this.width, this.height);
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (panel != null) panel.release();
		if (dragging != null) {
			dragging = null;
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
