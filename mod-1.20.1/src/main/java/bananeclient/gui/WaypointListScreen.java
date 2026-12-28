/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import bananeclient.Config;
import bananeclient.Lang;
import bananeclient.Palette;
import bananeclient.Waypoints;
import bananeclient.Waypoints.Waypoint;
import bananeclient.modules.MenuStyleModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Liste aller Wegpunkte dieser Welt: suchen, ein-/ausblenden, bearbeiten, neu anlegen. */
public class WaypointListScreen extends Screen {
	private static final int ROW = 30;
	private final Screen parent;
	private EditBox search;
	private float scroll;

	public WaypointListScreen(Screen parent) {
		super(Component.literal(Lang.t("Wegpunkte")));
		this.parent = parent;
	}

	// ---------- Aufteilung ----------
	private int pw() { return Math.min(420, this.width - 24); }
	private int px() { return (this.width - pw()) / 2; }
	private int py() { return 18; }
	private int ph() { return this.height - 36; }
	private int[] listArea() { return new int[] {px() + 10, py() + 56, pw() - 20, ph() - 56 - 40}; }
	private int[] newBtn() { return new int[] {px() + pw() - 10 - 130, py() + ph() - 30, 130, 20}; }
	private int[] doneBtn() { return new int[] {px() + 10, py() + ph() - 30, 80, 20}; }

	private int[] row(int i) {
		int[] a = listArea();
		return new int[] {a[0], a[1] + i * ROW - Math.round(scroll), a[2], ROW - 4};
	}

	private int[] eye(int[] r) { return new int[] {r[0] + r[2] - 30, r[1] + (r[3] - 10) / 2, 22, 10}; }

	private List<Waypoint> visible() {
		String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
		List<Waypoint> out = new ArrayList<>();
		for (Waypoint w : Waypoints.all()) {
			if (q.isEmpty() || w.name.toLowerCase(Locale.ROOT).contains(q)) out.add(w);
		}
		// erst die aus dieser Dimension, dann nach Entfernung
		String here = Waypoints.dim();
		out.sort((a, b) -> {
			boolean ah = a.dim.equals(here), bh = b.dim.equals(here);
			if (ah != bh) return ah ? -1 : 1;
			return Double.compare(Waypoints.dist(a) < 0 ? 1e12 : Waypoints.dist(a), Waypoints.dist(b) < 0 ? 1e12 : Waypoints.dist(b));
		});
		return out;
	}

	private int maxScroll(int count) {
		return Math.max(0, count * ROW - listArea()[3]);
	}

	@Override
	protected void init() {
		String old = search == null ? "" : search.getValue();
		search = new EditBox(this.font, px() + 10, py() + 30, pw() - 20, 18, Component.literal(Lang.t("Suchen")));
		search.setHint(Component.literal(Lang.t("Wegpunkte durchsuchen ...")).withStyle(s -> s.withColor(0xB9976C)));
		search.setValue(old);
		search.setResponder(s -> scroll = 0);
		addRenderableWidget(search);
	}

	@Override
	public void renderBackground(GuiGraphics g) {
		if (MenuStyleModule.blur()) super.renderBackground(g);
		if (MenuStyleModule.darken()) g.fill(0, 0, this.width, this.height, 0x66000000);
		Ui.box(g, px(), py(), px() + pw(), py() + ph(), MenuStyleModule.surface(Palette.BG));
		g.drawString(this.font, Lang.t("Wegpunkte"), px() + 12, py() + 11, Palette.TEXT, false);
		String info = Lang.f("%d in dieser Welt", Waypoints.all().size());
		g.drawString(this.font, info, px() + pw() - 12 - this.font.width(info), py() + 11, Palette.MUTED, false);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		// 1.20.1: Hintergrund wird nicht automatisch gezeichnet
		this.renderBackground(g);
		super.render(g, mx, my, delta);
		List<Waypoint> list = visible();
		scroll = Math.max(0, Math.min(scroll, maxScroll(list.size())));
		int[] a = listArea();
		if (list.isEmpty()) {
			String t = Waypoints.all().isEmpty() ? Lang.t("Noch keine Wegpunkte. Drück B im Spiel oder klick auf „Neuer Wegpunkt“.") : Lang.t("Nichts gefunden.");
			int y = a[1] + 18;
			for (String line : Ui.wrap(this.font, t, a[2] - 20)) {
				g.drawString(this.font, line, a[0] + (a[2] - this.font.width(line)) / 2, y, Palette.MUTED, false);
				y += 11;
			}
		}
		g.enableScissor(a[0], a[1], a[0] + a[2], a[1] + a[3]);
		String here = Waypoints.dim();
		for (int i = 0; i < list.size(); i++) {
			int[] r = row(i);
			if (r[1] + r[3] < a[1] || r[1] > a[1] + a[3]) continue;
			Waypoint w = list.get(i);
			boolean hover = Ui.in(r, mx, my) && my >= a[1] && my <= a[1] + a[3];
			Ui.box(g, r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? Palette.CARD_HOVER : Palette.CARD);
			// Farbmarke mit Anfangsbuchstabe
			int bx = r[0] + 6, by = r[1] + (r[3] - 16) / 2;
			Ui.box(g, bx, by, bx + 16, by + 16, w.visible ? w.argb() : Palette.withAlpha(w.argb(), 0x66));
			String ini = w.death ? "✖" : w.initial();
			g.drawString(this.font, ini, bx + (16 - this.font.width(ini)) / 2 + 1, by + 4, Palette.WINDOW, false);
			int tx = bx + 24;
			int nameColor = w.visible ? Palette.TEXT : Palette.MUTED;
			String name = fit(w.name, r[2] - 150);
			g.drawString(this.font, name, tx, r[1] + 4, nameColor, false);
			String coords = w.x + "  " + w.y + "  " + w.z + (w.dim.equals(here) ? "" : "   · " + Waypoints.dimName(w.dim));
			g.drawString(this.font, coords, tx, r[1] + 15, Palette.MUTED, false);
			String dist = Waypoints.distText(w);
			if (!dist.isEmpty()) g.drawString(this.font, dist, r[0] + r[2] - 40 - this.font.width(dist), r[1] + (r[3] - 8) / 2, Palette.MUTED, false);
			int[] e = eye(r);
			Ui.toggle(g, e[0], e[1], w.visible, Palette.ACCENT);
		}
		g.disableScissor();
		int max = maxScroll(list.size());
		if (max > 0) {
			int barH = Math.max(18, a[3] * a[3] / (a[3] + max));
			int barY = a[1] + Math.round((a[3] - barH) * (scroll / max));
			Ui.box(g, a[0] + a[2] + 3, barY, a[0] + a[2] + 6, barY + barH, Palette.withAlpha(Palette.TEXT, 0x80));
		}
		Ui.button(g, this.font, doneBtn(), Lang.t("Fertig"), Ui.in(doneBtn(), mx, my), false);
		Ui.button(g, this.font, newBtn(), "+ " + Lang.t("Neuer Wegpunkt"), Ui.in(newBtn(), mx, my), true);
	}

	@Override
	public boolean mouseClicked(double eventX, double eventY, int eventButton) {
		double mx = eventX, my = eventY;
		if (eventButton == 0) {
			if (Ui.in(doneBtn(), mx, my)) {
				onClose();
				return true;
			}
			if (Ui.in(newBtn(), mx, my)) {
				if (this.minecraft != null) this.minecraft.setScreen(new WaypointEditScreen(this, Waypoints.draft(), true));
				return true;
			}
			int[] a = listArea();
			if (Ui.in(a, mx, my)) {
				List<Waypoint> list = visible();
				for (int i = 0; i < list.size(); i++) {
					int[] r = row(i);
					if (!Ui.in(r, mx, my)) continue;
					Waypoint w = list.get(i);
					int[] e = eye(r);
					if (mx >= e[0] - 4) {
						w.visible = !w.visible;
						Config.save();
					} else if (this.minecraft != null) {
						this.minecraft.setScreen(new WaypointEditScreen(this, w, false));
					}
					return true;
				}
			}
		}
		return super.mouseClicked(eventX, eventY, eventButton);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sy) {
		double sx = 0;
		scroll = Math.max(0, Math.min(scroll - (float) sy * ROW, maxScroll(visible().size())));
		return true;
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) this.minecraft.setScreen(parent);
	}

	/** Kuerzt Text mit "…", damit er in die Breite passt. */
	private String fit(String text, int maxWidth) {
		if (this.font.width(text) <= maxWidth) return text;
		String t = text;
		while (!t.isEmpty() && this.font.width(t + "…") > maxWidth) t = t.substring(0, t.length() - 1);
		return t + "…";
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
