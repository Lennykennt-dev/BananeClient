/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import bananeclient.Config;
import bananeclient.Lang;
import bananeclient.Palette;
import bananeclient.Waypoints;
import bananeclient.Waypoints.Waypoint;
import bananeclient.modules.MenuStyleModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Wegpunkt anlegen oder bearbeiten.
 * - Koordinaten einfuegen: "x y z" (oder "x z") im X-Feld verteilt sich auf alle Felder.
 * - Leertaste im X- oder Y-Feld springt ins naechste Feld.
 * - "~" steht fuer deine Position, z. B. "~5" (Y: Augenhoehe).
 */
public class WaypointEditScreen extends Screen {
	private final Screen parent;
	private final Waypoint waypoint;
	private final boolean isNew;
	private EditBox name;
	private final EditBox[] coords = new EditBox[3];
	private int color;
	private boolean visible;
	private boolean updating;
	private String error = "";

	public WaypointEditScreen(Screen parent, Waypoint waypoint, boolean isNew) {
		super(Component.literal(Lang.t(isNew ? "Neuer Wegpunkt" : "Wegpunkt bearbeiten")));
		this.parent = parent;
		this.waypoint = waypoint;
		this.isNew = isNew;
		this.color = waypoint.color;
		this.visible = waypoint.visible;
	}

	// ---------- Aufteilung ----------
	private int pw() { return Math.min(300, this.width - 24); }
	private int ph() { return 196; }
	private int px() { return (this.width - pw()) / 2; }
	private int py() { return Math.max(8, (this.height - ph()) / 2); }
	private int fieldW() { return (pw() - 20 - 12) / 3; }

	private int[] swatch(int i) {
		int size = 16, gap = 6;
		return new int[] {px() + 10 + i * (size + gap), py() + 112, size, size};
	}

	private int[] visibleToggle() { return new int[] {px() + pw() - 10 - 22, py() + 115, 22, 10}; }
	private int[] saveBtn() { return new int[] {px() + pw() - 10 - 90, py() + ph() - 30, 90, 20}; }
	private int[] cancelBtn() { return new int[] {px() + pw() - 10 - 90 - 6 - 80, py() + ph() - 30, 80, 20}; }
	private int[] deleteBtn() { return new int[] {px() + 10, py() + ph() - 30, 70, 20}; }

	@Override
	protected void init() {
		String oldName = name == null ? waypoint.name : name.getValue();
		String[] old = new String[3];
		for (int i = 0; i < 3; i++) {
			old[i] = coords[i] == null ? String.valueOf(i == 0 ? waypoint.x : i == 1 ? waypoint.y : waypoint.z) : coords[i].getValue();
		}
		name = new EditBox(this.font, px() + 10, py() + 40, pw() - 20, 18, Component.literal(Lang.t("Name")));
		name.setMaxLength(40);
		name.setValue(oldName);
		addRenderableWidget(name);
		for (int i = 0; i < 3; i++) {
			final int index = i;
			EditBox box = new EditBox(this.font, px() + 10 + i * (fieldW() + 6), py() + 80, fieldW(), 18, Component.literal("XYZ".substring(i, i + 1)));
			box.setMaxLength(48);
			box.setValue(old[i]);
			box.setResponder(v -> onCoordChanged(index, v));
			coords[i] = box;
			addRenderableWidget(box);
		}
		setFocused(name);
	}

	/** Einfuegen von "x y z" verteilen, Leertaste springt ins naechste Feld. */
	private void onCoordChanged(int index, String value) {
		if (updating) return;
		error = "";
		String trimmed = value.trim();
		String[] parts = trimmed.isEmpty() ? new String[0] : trimmed.split("[\\s,;/]+");
		updating = true;
		try {
			if (index == 0 && parts.length >= 2 && allCoords(parts)) {
				if (parts.length == 2) {
					coords[0].setValue(parts[0]);
					coords[2].setValue(parts[1]);
				} else {
					for (int i = 0; i < 3; i++) coords[i].setValue(parts[i]);
				}
				setFocused(coords[2]);
				return;
			}
			if (index < 2 && value.endsWith(" ") && parts.length == 1) {
				coords[index].setValue(trimmed);
				setFocused(coords[index + 1]);
			}
		} finally {
			updating = false;
		}
	}

	private static boolean allCoords(String[] parts) {
		for (String p : parts) if (!p.matches("~?-?\\d*(\\.\\d+)?") || p.isEmpty()) return false;
		return true;
	}

	/** Liest eine Koordinate; "~" ist relativ zur eigenen Position. null bei Fehler. */
	private Integer parse(int index, String text) {
		String t = text.trim().replace(',', '.');
		if (t.isEmpty()) return null;
		var p = this.minecraft == null ? null : this.minecraft.player;
		double base = 0;
		if (t.startsWith("~")) {
			if (p == null) return null;
			base = index == 0 ? p.getX() : index == 1 ? Math.floor(p.getEyeY()) : p.getZ();
			t = t.substring(1);
			if (t.isEmpty()) return (int) Math.floor(base);
		}
		try {
			return (int) Math.floor(base + Double.parseDouble(t));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void save() {
		Integer[] v = new Integer[3];
		for (int i = 0; i < 3; i++) {
			v[i] = parse(i, coords[i].getValue());
			if (v[i] == null) {
				error = Lang.f("%s ist keine gültige Zahl", "XYZ".substring(i, i + 1));
				setFocused(coords[i]);
				return;
			}
		}
		String n = name.getValue().trim();
		waypoint.name = n.isEmpty() ? Waypoints.nextName() : n;
		waypoint.x = v[0];
		waypoint.y = v[1];
		waypoint.z = v[2];
		waypoint.color = color;
		waypoint.visible = visible;
		if (isNew) Waypoints.add(waypoint);
		else Config.save();
		onClose();
	}

	// ---------- Zeichnen ----------

	@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		// Ab 26.4 liefert der Extractor die Mauskoordinaten selbst
		int mx = g.mouseX(), my = g.mouseY();
		if (parent != null && MenuStyleModule.blur()) super.extractBackground(g);
		g.fill(0, 0, this.width, this.height, 0x55000000);
		Ui.round(g, px(), py(), px() + pw(), py() + ph(), MenuStyleModule.surface(Palette.BG), 8);
		// Vorschau der Markierung im Titel
		Ui.round(g, px() + 10, py() + 9, px() + 26, py() + 25, Waypoints.COLORS[color], 5);
		String ini = name == null || name.getValue().isBlank() ? "?" : name.getValue().trim().substring(0, 1).toUpperCase();
		g.text(this.font, ini, px() + 10 + (16 - this.font.width(ini)) / 2 + 1, py() + 13, 0xFF2C1C0E, false);
		g.text(this.font, this.title.getString(), px() + 32, py() + 13, Palette.TEXT, false);
		String dim = Waypoints.dimName(waypoint.dim);
		g.text(this.font, dim, px() + pw() - 10 - this.font.width(dim), py() + 13, Palette.MUTED, false);
		g.text(this.font, Lang.t("Name"), px() + 10, py() + 30, Palette.MUTED, false);
		for (int i = 0; i < 3; i++) {
			g.text(this.font, "XYZ".substring(i, i + 1), px() + 10 + i * (fieldW() + 6), py() + 70, Palette.MUTED, false);
		}
		g.text(this.font, Lang.t("Farbe"), px() + 10, py() + 102, Palette.MUTED, false);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int mx = g.mouseX(), my = g.mouseY();
		super.extractRenderState(g);
		for (int i = 0; i < Waypoints.COLORS.length; i++) {
			int[] r = swatch(i);
			if (i == color) Ui.round(g, r[0] - 2, r[1] - 2, r[0] + r[2] + 2, r[1] + r[3] + 2, 0xFFFFF6DC, 6);
			Ui.round(g, r[0], r[1], r[0] + r[2], r[1] + r[3], Waypoints.COLORS[i], 5);
		}
		int[] t = visibleToggle();
		String label = Lang.t("Anzeigen");
		g.text(this.font, label, t[0] - 6 - this.font.width(label), t[1] + 1, Palette.MUTED, false);
		Ui.toggle(g, t[0], t[1], visible, Palette.ACCENT);
		int y = py() + 138;
		if (!error.isEmpty()) {
			g.text(this.font, error, px() + 10, y, 0xFFFF6B6B, false);
		} else {
			for (String line : Ui.wrap(this.font, Lang.t("Tipp: „x y z“ ins X-Feld einfügen füllt alle Felder. ~ steht für deine Position."), pw() - 20)) {
				g.text(this.font, line, px() + 10, y, 0xFFB9976C, false);
				y += 10;
			}
		}
		if (!isNew) Ui.button(g, this.font, deleteBtn(), Lang.t("Löschen"), Ui.in(deleteBtn(), mx, my), false);
		Ui.button(g, this.font, cancelBtn(), Lang.t("Abbrechen"), Ui.in(cancelBtn(), mx, my), false);
		Ui.button(g, this.font, saveBtn(), Lang.t("Speichern"), Ui.in(saveBtn(), mx, my), true);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (event.button() == 0) {
			for (int i = 0; i < Waypoints.COLORS.length; i++) {
				if (Ui.in(swatch(i), mx, my)) {
					color = i;
					return true;
				}
			}
			int[] t = visibleToggle();
			if (mx >= t[0] - 60 && mx <= t[0] + t[2] && my >= t[1] - 3 && my <= t[1] + t[3] + 3) {
				visible = !visible;
				return true;
			}
			if (Ui.in(saveBtn(), mx, my)) {
				save();
				return true;
			}
			if (Ui.in(cancelBtn(), mx, my)) {
				onClose();
				return true;
			}
			if (!isNew && Ui.in(deleteBtn(), mx, my)) {
				Waypoints.remove(waypoint);
				onClose();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			save();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) this.minecraft.gui.setScreen(parent);
	}
}
