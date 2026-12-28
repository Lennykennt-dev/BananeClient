/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import bananeclient.BananeClient;
import bananeclient.Category;
import bananeclient.Config;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.ModuleManager;
import bananeclient.Palette;
import bananeclient.modules.DesignModule;
import bananeclient.modules.MenuStyleModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Hauptmenue (Rechtsshift): Modulkarten nach Kategorien, Suche, HUD-Editor.
 * Stil: scharf, eckig, praezise. Uebergaenge linear oder mit cubic-bezier(0.4, 0, 0.2, 1) in 180-260 ms,
 * keine Rundungen, keine Verlaeufe, kein Federn. Bananengelb nur als volle Flaeche oder duenner Rand.
 */
public class ClientGui extends Screen {
	private static final int SIDE = 116, CARD_H = 42, CARD_H_COMPACT = 28, GAP = 6, MIN_CARD_W = 132, KEY_W = 104;
	private static final float OPEN_TIME = 0.24f, CLOSE_TIME = 0.18f, STAGGER = 0.03f;
	private static final Map<Module, Float> KNOBS = new HashMap<>();
	private static Category lastFilter;

	private final Map<Module, Float> hoverAnim = new HashMap<>();
	private final float[] catHover = new float[Category.values().length + 1];
	private final long openedAt = System.nanoTime();
	private long closingAt = -1;
	private long lastFrame = System.nanoTime();
	private float dt;

	private Category filter = lastFilter;
	private float scroll, scrollTarget;
	private boolean draggingBar;
	private final Anim.Tween catY = new Anim.Tween(Anim.FAST);
	private final Anim.Tween scrollAnim = new Anim.Tween(Anim.FAST);
	private long listChangedAt = System.nanoTime();
	private String lastQuery = "";
	private Module hovered;
	private long hoveredSince;
	private float editHover, dotsHover;

	private EditBox search;
	private SettingsPanel panel;
	private int wx, wy, ww, wh, cx, cy, cw, ch;

	public ClientGui() {
		super(Component.literal("Banana Client"));
	}

	@Override
	protected void init() {
		// Groesse aus dem Modul "Design" (70-130 %)
		float scale = DesignModule.menuScale();
		ww = Math.min(this.width - 16, Math.round(580 * scale));
		wh = Math.min(this.height - 16, Math.round(330 * scale));
		wx = (this.width - ww) / 2;
		wy = (this.height - wh) / 2;
		cx = wx + SIDE + 10;
		cy = wy + 36;
		cw = ww - SIDE - 24;
		ch = wh - 44;
		String old = search != null ? search.getValue() : "";
		search = new EditBox(this.font, cx + 20, wy + 13, cw - 32 - KEY_W, 12, Component.literal(Lang.t("Suche")));
		search.setBordered(false);
		search.setMaxLength(40);
		search.setHint(Component.literal(Lang.t("Module durchsuchen ...")).withStyle(s -> s.withColor(0xB9976C)));
		search.setValue(old);
		search.setResponder(s -> {
			scrollTarget = 0;
			listChangedAt = System.nanoTime();
		});
		search.visible = panel == null;
		addRenderableWidget(search);
	}

	// ---------- Layout ----------

	private List<Module> visible() {
		String q = search == null ? "" : search.getValue().toLowerCase(Locale.ROOT).trim();
		List<Module> out = new ArrayList<>();
		for (Module m : ModuleManager.all()) {
			if (filter != null && m.category != filter) continue;
			if (!q.isEmpty() && !m.name.toLowerCase(Locale.ROOT).contains(q) && !m.description.toLowerCase(Locale.ROOT).contains(q)
					&& !Lang.t(m.name).toLowerCase(Locale.ROOT).contains(q) && !Lang.t(m.description).toLowerCase(Locale.ROOT).contains(q)) continue;
			out.add(m);
		}
		return out;
	}

	private int cols() {
		int fit = Math.max(1, (cw + GAP) / (MIN_CARD_W + GAP));
		int fixed = DesignModule.columns();
		return fixed > 0 ? Math.max(1, Math.min(fixed, (cw + GAP) / (64 + GAP))) : fit;
	}

	private int cardH() { return DesignModule.compact() ? CARD_H_COMPACT : CARD_H; }
	private int cardW() { int c = cols(); return (cw - (c - 1) * GAP) / c; }

	private int[] card(int i) {
		int c = cols();
		return new int[]{cx + (i % c) * (cardW() + GAP), cy + (i / c) * (cardH() + GAP) - Math.round(scroll), cardW(), cardH()};
	}

	/** Kleiner Knopf "..." unten rechts auf einer Karte: oeffnet die Einstellungen. */
	private int[] dots(int[] r) {
		if (DesignModule.compact()) return new int[]{r[0] + r[2] - 52, r[1] + (r[3] - 11) / 2, 18, 11};
		return new int[]{r[0] + r[2] - 24, r[1] + r[3] - 15, 18, 11};
	}

	private int maxScroll(int n) {
		int rows = (n + cols() - 1) / cols();
		return Math.max(0, rows * (cardH() + GAP) - GAP - ch);
	}

	private int[] category(int i) { return new int[]{wx + 8, wy + 46 + i * 21, SIDE - 16, 19}; }
	private int[] editBtn() { return new int[]{wx + 8, wy + wh - 30, SIDE - 16, 21}; }
	/** Knopf neben der Suche: zeigt die Menue-Taste und oeffnet die Tastenbelegung. */
	private int[] keyBtn() { return new int[]{cx + cw - KEY_W, wy + 8, KEY_W, 19}; }
	private int[] content() { return new int[]{cx, cy, cw, ch}; }
	private int[] scrollbar() { return new int[]{cx + cw + 3, cy, 5, ch}; }

	private int countOn(Category c) {
		int n = 0;
		for (Module m : ModuleManager.all()) if ((c == null || m.category == c) && m.isEnabled()) n++;
		return n;
	}

	private int selectedIndex() {
		if (filter == null) return 0;
		return filter.ordinal() + 1;
	}

	// ---------- Animation ----------

	/** 0..1: 1 = ganz offen. Beim Schliessen laeuft der Wert linear zurueck. */
	private float visibility() {
		if (closingAt >= 0) return 1f - Anim.clamp01(Anim.since(closingAt) / CLOSE_TIME);
		return Anim.ease(Anim.since(openedAt) / OPEN_TIME);
	}

	/** Das Fenster schiebt sich streng geometrisch von oben herein (keine Skalierung, kein Federn). */
	private void pushWindowTransform(GuiGraphics g) {
		g.pose().pushPose();
		g.pose().translate(0f, Math.round(-(1f - visibility()) * 24f), 0);
	}

	private boolean interactive() {
		return closingAt < 0 && panel == null;
	}

	// ---------- Zeichnen ----------
	private int lastMouseX, lastMouseY;

	@Override
	public void renderBackground(GuiGraphics g) {
		// 1.20.1: renderBackground bekommt keine Mausposition, darum die aus render() nehmen
		int mx = lastMouseX, my = lastMouseY;
		long now = System.nanoTime();
		dt = Math.min(0.1f, (now - lastFrame) / 1_000_000_000f);
		lastFrame = now;

		if (MenuStyleModule.darken()) g.fill(0, 0, this.width, this.height, Palette.withAlpha(0x000000, Math.round(0x66 * visibility())));
		// Waehrend die Einstellungen offen sind, nur das Einstellungsfenster zeigen
		if (panel != null) return;

		boolean active = interactive();
		String q = search == null ? "" : search.getValue();
		if (!q.equals(lastQuery)) {
			lastQuery = q;
			listChangedAt = now;
		}

		pushWindowTransform(g);

		// Fenster: harte Kanten, flache Flaechen, oben eine feste Bananengelb-Linie
		Ui.box(g, wx, wy, wx + ww, wy + wh, MenuStyleModule.surface(Palette.BG));
		Ui.box(g, wx, wy, wx + SIDE, wy + wh, MenuStyleModule.surface(Palette.SIDEBAR));
		Ui.outline(g, wx, wy, wx + ww, wy + wh, Palette.LINE);
		Ui.box(g, wx, wy, wx + ww, wy + 2, Palette.ACCENT);
		Ui.box(g, wx + SIDE, wy + 2, wx + SIDE + 1, wy + wh - 1, Palette.LINE);

		drawLogo(g);
		drawCategories(g, mx, my, active);

		// HUD bearbeiten
		editHover = Anim.step(editHover, active && Ui.in(editBtn(), mx, my) ? 1f : 0f, dt, Anim.FAST);
		Ui.button(g, this.font, editBtn(), Lang.t("HUD bearbeiten"), editHover > 0.5f, true);
		g.drawString(this.font, Lang.t("Linksklick: an/aus"), wx + 10, wy + wh - 56, Palette.MUTED, false);
		g.drawString(this.font, Lang.t("Rechtsklick: Optionen"), wx + 10, wy + wh - 45, Palette.MUTED, false);

		// Suchleiste mit Lupe
		boolean searching = search != null && search.isFocused();
		int sEnd = cx + cw - KEY_W - 4;
		Ui.box(g, cx, wy + 8, sEnd, wy + 27, MenuStyleModule.surface(searching ? Palette.CARD_HOVER : Palette.CARD));
		Ui.outline(g, cx, wy + 8, sEnd, wy + 27, searching ? Palette.ACCENT : Palette.BORDER_SOFT);
		drawMagnifier(g, cx + 7, wy + 12, searching ? Palette.ACCENT : Palette.MUTED);
		// Menue-Taste: anklicken oeffnet die Tastenbelegung von Minecraft
		String keyName = BananeClient.guiKey == null ? "" : BananeClient.guiKey.getTranslatedKeyMessage().getString();
		String keyLabel = this.font.plainSubstrByWidth(Lang.t("Taste") + ": " + keyName, KEY_W - 10);
		Ui.button(g, this.font, keyBtn(), keyLabel, active && Ui.in(keyBtn(), mx, my), false);

		drawCards(g, mx, my, active);
		g.pose().popPose();
	}

	/** Logo: geometrisches Zeichen (gelbes Quadrat mit schraeg abgeschnittener Ecke), kein Wackeln. */
	private void drawLogo(GuiGraphics g) {
		int px = wx + 10, py = wy + 11;
		Ui.box(g, px, py, px + 14, py + 14, Palette.ACCENT);
		for (int i = 0; i < 5; i++) Ui.box(g, px + 14 - 5 + i, py, px + 14, py + 1 + i, MenuStyleModule.surface(Palette.SIDEBAR));
		Ui.box(g, px + 4, py + 4, px + 10, py + 10, Palette.ON_ACCENT);
		g.drawString(this.font, "Banana Client", wx + 29, wy + 11, Palette.ACCENT, false);
		g.drawString(this.font, BananeClient.MC_VERSION, wx + 29, wy + 22, Palette.MUTED, false);
	}

	private void drawCategories(GuiGraphics g, int mx, int my, boolean active) {
		Category[] cats = Category.values();
		int targetY = category(selectedIndex())[1];
		// Auswahl-Marker gleitet geometrisch (Standardkurve, 180 ms)
		int[] first = category(0);
		int y = Math.round(catY.get(targetY));
		Ui.box(g, first[0], y, first[0] + first[2], y + first[3], MenuStyleModule.surface(Palette.CARD_ON));
		Ui.box(g, first[0], y, first[0] + 2, y + first[3], Palette.ACCENT);

		for (int i = 0; i <= cats.length; i++) {
			Category c = i == 0 ? null : cats[i - 1];
			int[] r = category(i);
			boolean sel = i == selectedIndex();
			catHover[i] = Anim.step(catHover[i], active && !sel && Ui.in(r, mx, my) ? 1f : 0f, dt, Anim.FAST);
			if (catHover[i] > 0f) {
				// Hover: Flaeche fuellt sich von links nach rechts
				Ui.box(g, r[0], r[1], r[0] + Math.round(r[2] * Anim.ease(catHover[i])), r[1] + r[3], MenuStyleModule.surface(Palette.CARD_HOVER));
			}
			int textColor = sel || catHover[i] >= 1f ? 0xFFFFFFFF : Palette.TEXT_DIM;
			int tx = r[0] + 9;
			g.drawString(this.font, Lang.t(c == null ? "Alle Module" : c.label), tx, r[1] + 6, textColor, false);
			String n = String.valueOf(countOn(c));
			int nw = this.font.width(n);
			if (sel) Ui.box(g, r[0] + r[2] - nw - 10, r[1] + 4, r[0] + r[2] - 4, r[1] + r[3] - 4, Palette.ACCENT);
			else Ui.outline(g, r[0] + r[2] - nw - 10, r[1] + 4, r[0] + r[2] - 4, r[1] + r[3] - 4, Palette.LINE);
			g.drawString(this.font, n, r[0] + r[2] - nw - 7, r[1] + 6, sel ? Palette.ON_ACCENT : Palette.MUTED, false);
		}
	}

	private void drawMagnifier(GuiGraphics g, int x, int y, int c) {
		g.fill(x + 1, y, x + 5, y + 1, c);
		g.fill(x, y + 1, x + 1, y + 5, c);
		g.fill(x + 5, y + 1, x + 6, y + 5, c);
		g.fill(x + 1, y + 5, x + 5, y + 6, c);
		g.fill(x + 5, y + 6, x + 7, y + 8, c);
		g.fill(x + 7, y + 8, x + 9, y + 10, c);
	}

	private void drawCards(GuiGraphics g, int mx, int my, boolean active) {
		List<Module> list = visible();
		int max = maxScroll(list.size());
		scrollTarget = Math.max(0, Math.min(scrollTarget, max));
		scroll = draggingBar ? scrollTarget : scrollAnim.get(scrollTarget);
		if (draggingBar) scrollAnim.snap(scrollTarget);
		float sinceChange = Anim.since(listChangedAt);
		boolean inContent = Ui.in(content(), mx, my);
		Module newHovered = null;

		g.enableScissor(cx, cy, cx + cw, cy + ch);
		for (int i = 0; i < list.size(); i++) {
			int[] r = card(i);
			// Karten erscheinen streng nacheinander, alle 30 ms eine, mit hartem Schnitt
			if (sinceChange < Math.min(i, 24) * STAGGER) continue;
			if (r[1] + r[3] < cy || r[1] > cy + ch) continue;
			Module m = list.get(i);
			boolean hover = active && inContent && Ui.in(r, mx, my);
			if (hover) newHovered = m;
			float h = Anim.step(hoverAnim.getOrDefault(m, 0f), hover ? 1f : 0f, dt, Anim.FAST);
			hoverAnim.put(m, h);
			float knob = Anim.step(KNOBS.getOrDefault(m, m.isEnabled() ? 1f : 0f), m.isEnabled() ? 1f : 0f, dt, Anim.FAST);
			KNOBS.put(m, knob);

			int y = r[1];
			Ui.box(g, r[0], y, r[0] + r[2], y + r[3], MenuStyleModule.surface(m.isEnabled() ? Palette.CARD_ON : Palette.CARD));
			// Hover: Flaeche fuellt sich von links, dazu ein duenner gelber Rand
			if (h > 0f) Ui.box(g, r[0], y, r[0] + Math.round(r[2] * Anim.ease(h)), y + r[3], MenuStyleModule.surface(Palette.CARD_HOVER));
			Ui.outline(g, r[0], y, r[0] + r[2], y + r[3], h >= 1f ? Palette.ACCENT : Palette.BORDER_SOFT);
			// An: volle gelbe Leiste links, waechst linear von oben nach unten
			if (knob > 0f) Ui.box(g, r[0], y, r[0] + 2, y + Math.round(r[3] * knob), Palette.ACCENT);
			boolean compact = DesignModule.compact();
			int nameMax = r[2] - (compact ? 62 : 42);
			g.drawString(this.font, this.font.plainSubstrByWidth(Lang.t(m.name), nameMax), r[0] + 10, compact ? y + (r[3] - 8) / 2 : y + 9, 0xFFFFFFFF, false);
			if (!compact) {
				String desc = Lang.t(m.description);
				int descMax = r[2] - (m.settings().isEmpty() ? 18 : 40);
				g.drawString(this.font, this.font.plainSubstrByWidth(desc, descMax), r[0] + 10, y + 25, h >= 1f ? Palette.TEXT_HOVER : Palette.MUTED, false);
			}
			Ui.toggle(g, r[0] + r[2] - 29, compact ? y + (r[3] - 10) / 2 : y + 8, knob);

			if (!m.settings().isEmpty()) {
				int[] d = dots(new int[]{r[0], y, r[2], r[3]});
				boolean overDots = hover && Ui.in(d, mx, my);
				if (overDots) Ui.box(g, d[0], d[1], d[0] + d[2], d[1] + d[3], Palette.ACCENT);
				int dc = overDots ? Palette.ON_ACCENT : h >= 1f ? Palette.TEXT : Palette.MUTED;
				for (int k = 0; k < 3; k++) g.fill(d[0] + 4 + k * 4, d[1] + 5, d[0] + 6 + k * 4, d[1] + 7, dc);
			}
		}
		g.disableScissor();

		if (newHovered != hovered) {
			hovered = newHovered;
			hoveredSince = System.nanoTime();
		}

		// Scrollleiste (eckig, ziehbar)
		if (max > 0) {
			int[] sb = scrollbar();
			int barH = Math.max(20, ch * ch / (ch + max));
			int barY = cy + Math.round((ch - barH) * (scroll / max));
			boolean overBar = active && Ui.in(sb, mx, my);
			Ui.box(g, sb[0] + 2, sb[1], sb[0] + 3, sb[1] + sb[3], Palette.withAlpha(Palette.LINE, 0x80));
			Ui.box(g, sb[0], barY, sb[0] + sb[2], barY + barH, draggingBar || overBar ? Palette.ACCENT : Palette.SCROLL);
		}
		if (list.isEmpty()) {
			g.drawCenteredString(this.font, Lang.t("Keine Module gefunden"), cx + cw / 2, cy + 34, Palette.MUTED);
		}
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		// 1.20.1: Hintergrund wird nicht automatisch gezeichnet
		lastMouseX = mx;
		lastMouseY = my;
		this.renderBackground(g);
		if (panel == null) {
			pushWindowTransform(g);
			super.render(g, mx, my, delta);
			g.pose().popPose();
			drawTooltip(g, mx, my);
		} else {
			super.render(g, mx, my, delta);
			panel.render(g, this.font, this.width, this.height, mx, my);
		}
	}

	/** Volle Beschreibung, wenn sie auf der Karte abgeschnitten ist und die Maus kurz verweilt. */
	private void drawTooltip(GuiGraphics g, int mx, int my) {
		if (hovered == null || !interactive()) return;
		float t = Anim.since(hoveredSince);
		if (t < 0.45f) return;
		String desc = Lang.t(hovered.description);
		int maxW = cardW() - (hovered.settings().isEmpty() ? 18 : 40);
		if (this.font.width(desc) <= maxW) return;
		List<String> lines = Ui.wrap(this.font, desc, 180);
		int w = 0;
		for (String l : lines) w = Math.max(w, this.font.width(l));
		int h = lines.size() * 10 + 8;
		int x = Math.min(mx + 10, this.width - w - 14), y = Math.min(my + 12, this.height - h - 4);
		Ui.box(g, x, y, x + w + 12, y + h, Palette.PANEL);
		Ui.outline(g, x, y, x + w + 12, y + h, Palette.ACCENT);
		for (int i = 0; i < lines.size(); i++) g.drawString(this.font, lines.get(i), x + 6, y + 5 + i * 10, Palette.TEXT, false);
	}

	// ---------- Eingaben ----------

	private void openPanel(Module m) {
		panel = new SettingsPanel(m);
		search.visible = false;
		search.setFocused(false);
		setFocused(null);
	}

	private void closePanel() {
		panel = null;
		search.visible = true;
		Config.save();
		// Groesse/Spalten koennen sich im Modul "Design" geaendert haben
		rebuildWidgets();
	}

	private void setFilter(Category c) {
		if (c == filter) return;
		filter = lastFilter = c;
		scroll = scrollTarget = 0;
		listChangedAt = System.nanoTime();
	}

	private void scrollToMouse(double my) {
		int max = maxScroll(visible().size());
		if (max <= 0) return;
		int barH = Math.max(20, ch * ch / (ch + max));
		float f = (float) ((my - cy - barH / 2.0) / Math.max(1, ch - barH));
		scrollTarget = scroll = Anim.clamp01(f) * max;
		scrollAnim.snap(scrollTarget);
	}

	@Override
	public boolean mouseClicked(double eventX, double eventY, int eventButton) {
		double mx = eventX, my = eventY;
		int button = eventButton;
		if (closingAt >= 0) return true;

		if (panel != null) {
			if (panel.click(this.width, this.height, mx, my, button) == SettingsPanel.Result.CLOSE) closePanel();
			return true;
		}

		Category[] cats = Category.values();
		for (int i = 0; i <= cats.length; i++) {
			if (Ui.in(category(i), mx, my)) {
				setFilter(i == 0 ? null : cats[i - 1]);
				return true;
			}
		}
		if (Ui.in(editBtn(), mx, my)) {
			if (this.minecraft != null) this.minecraft.setScreen(new HudEditorScreen(this));
			return true;
		}
		if (Ui.in(keyBtn(), mx, my) && button == 0) {
			if (this.minecraft != null) this.minecraft.setScreen(new KeyBindsScreen(this, this.minecraft.options));
			return true;
		}
		if (maxScroll(visible().size()) > 0 && Ui.in(scrollbar(), mx, my) && button == 0) {
			draggingBar = true;
			scrollToMouse(my);
			return true;
		}
		if (Ui.in(content(), mx, my)) {
			List<Module> list = visible();
			for (int i = 0; i < list.size(); i++) {
				int[] r = card(i);
				if (!Ui.in(r, mx, my)) continue;
				Module m = list.get(i);
				if (button == 1 || (!m.settings().isEmpty() && Ui.in(dots(r), mx, my))) {
					openPanel(m);
				} else if (button == 0) {
					m.toggle();
					Config.save();
				}
				return true;
			}
		}
		return super.mouseClicked(eventX, eventY, eventButton);
	}

	@Override
	public boolean mouseDragged(double eventX, double eventY, int eventButton, double dragX, double dragY) {
		if (panel != null && panel.drag(this.width, this.height, eventX)) return true;
		if (draggingBar) {
			scrollToMouse(eventY);
			return true;
		}
		return super.mouseDragged(eventX, eventY, eventButton, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double eventX, double eventY, int eventButton) {
		draggingBar = false;
		if (panel != null) panel.release();
		return super.mouseReleased(eventX, eventY, eventButton);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sy) {
		double sx = 0;
		if (panel == null && Ui.in(content(), mx, my)) {
			scrollTarget = Math.max(0, Math.min(scrollTarget - (float) sy * 34f, maxScroll(visible().size())));
			return true;
		}
		return super.mouseScrolled(mx, my, sy);
	}

	@Override
	public boolean keyPressed(int eventKey, int eventScan, int eventMods) {
		int key = eventKey;
		boolean searchFocused = search != null && search.isFocused();
		// Menue-Taste (frei waehlbar, Standard Rechtsshift) schliesst das Menue wieder
		if (BananeClient.guiKey != null && BananeClient.guiKey.matches(eventKey, eventScan) && !searchFocused) {
			onClose();
			return true;
		}
		// Einfach lostippen: Buchstaben und Zahlen springen in die Suche
		if (panel == null && !searchFocused && search != null
				&& ((key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z) || (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9))) {
			setFocused(search);
			search.setFocused(true);
		}
		return super.keyPressed(eventKey, eventScan, eventMods);
	}

	@Override
	public void tick() {
		super.tick();
		if (closingAt >= 0 && Anim.since(closingAt) >= CLOSE_TIME) {
			closingAt = -1;
			super.onClose();
		}
	}

	@Override
	public void onClose() {
		if (panel != null) {
			closePanel();
			return;
		}
		if (closingAt < 0) closingAt = System.nanoTime();
	}

	@Override
	public void removed() {
		Config.save();
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
