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
import bananeclient.modules.MenuStyleModule;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Hauptmenue (Rechtsshift): Modulkarten nach Kategorien, Suche, HUD-Editor.
 * Alle Bewegungen sind zeitbasiert animiert und laufen bei jeder Bildrate gleich weich.
 */
public class ClientGui extends Screen {
	private static final int SIDE = 116, CARD_H = 42, GAP = 6, MIN_CARD_W = 132;
	private static final float OPEN_TIME = 0.24f, CLOSE_TIME = 0.14f;
	private static final BananaSky STARS = new BananaSky();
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
	private float catY = -1;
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
		ww = Math.min(this.width - 16, 580);
		wh = Math.min(this.height - 16, 330);
		wx = (this.width - ww) / 2;
		wy = (this.height - wh) / 2;
		cx = wx + SIDE + 10;
		cy = wy + 36;
		cw = ww - SIDE - 24;
		ch = wh - 44;
		String old = search != null ? search.getValue() : "";
		search = new EditBox(this.font, cx + 20, wy + 13, cw - 28, 12, Component.literal(Lang.t("Suche")));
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

	private int cols() { return Math.max(1, (cw + GAP) / (MIN_CARD_W + GAP)); }
	private int cardW() { int c = cols(); return (cw - (c - 1) * GAP) / c; }

	private int[] card(int i) {
		int c = cols();
		return new int[]{cx + (i % c) * (cardW() + GAP), cy + (i / c) * (CARD_H + GAP) - Math.round(scroll), cardW(), CARD_H};
	}

	/** Kleiner Knopf "..." unten rechts auf einer Karte: oeffnet die Einstellungen. */
	private int[] dots(int[] r) { return new int[]{r[0] + r[2] - 24, r[1] + r[3] - 15, 18, 11}; }

	private int maxScroll(int n) {
		int rows = (n + cols() - 1) / cols();
		return Math.max(0, rows * (CARD_H + GAP) - GAP - ch);
	}

	private int[] category(int i) { return new int[]{wx + 8, wy + 46 + i * 21, SIDE - 16, 19}; }
	private int[] editBtn() { return new int[]{wx + 8, wy + wh - 30, SIDE - 16, 21}; }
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

	/** 0..1: 1 = ganz offen. Beim Schliessen laeuft der Wert zurueck. */
	private float visibility() {
		if (closingAt >= 0) return 1f - Anim.easeIn(Anim.since(closingAt) / CLOSE_TIME);
		return Anim.easeOut(Anim.since(openedAt) / OPEN_TIME);
	}

	private void pushWindowTransform(GuiGraphics g) {
		float v = visibility();
		float s = 0.94f + 0.06f * v;
		float pivotX = wx + ww / 2f, pivotY = wy + wh / 2f;
		g.pose().pushPose();
		g.pose().translate(pivotX, pivotY + (1f - v) * 10f, 0);
		g.pose().scale(s, s, 1);
		g.pose().translate(-pivotX, -pivotY, 0);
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

		if (MenuStyleModule.blur()) super.renderBackground(g);
		if (MenuStyleModule.darken()) g.fill(0, 0, this.width, this.height, Palette.withAlpha(0x000000, Math.round(0x66 * visibility())));
		// Waehrend die Einstellungen offen sind, nur das (ebenfalls durchsichtige) Einstellungsfenster zeigen
		if (panel != null) return;

		boolean active = interactive();
		String q = search == null ? "" : search.getValue();
		if (!q.equals(lastQuery)) {
			lastQuery = q;
			listChangedAt = now;
		}

		pushWindowTransform(g);

		// Fenster mit schwebenden Bananen und warmem Schimmer
		Ui.round(g, wx, wy, wx + ww, wy + wh, MenuStyleModule.surface(Palette.BG), 8);
		g.enableScissor(wx + 2, wy + 2, wx + ww - 2, wy + wh - 2);
		g.fillGradient(wx, wy, wx + ww, wy + wh / 2, MenuStyleModule.surface(0x30FFD93B), 0x00000000);
		g.fillGradient(wx, wy + wh / 2, wx + ww, wy + wh, 0x00000000, MenuStyleModule.surface(0x26FF8FAB));
		if (MenuStyleModule.stars()) STARS.render(g, wx, wy, wx + ww, wy + wh);
		g.fill(wx + 2, wy + 2, wx + SIDE, wy + wh - 2, MenuStyleModule.surface(Palette.SIDEBAR));
		g.disableScissor();
		Ui.roundOutline(g, wx, wy, wx + ww, wy + wh, 0xFF6B4A2B, 8);
		g.fill(wx + 10, wy, wx + ww - 10, wy + 1, Palette.withAlpha(Palette.banana(0), 220));
		g.fill(wx + SIDE, wy + 8, wx + SIDE + 1, wy + wh - 8, Palette.LINE);

		drawLogo(g);
		drawCategories(g, mx, my, active);

		// HUD bearbeiten
		editHover = Anim.approach(editHover, active && Ui.in(editBtn(), mx, my) ? 1f : 0f, dt, 16f);
		Ui.button(g, this.font, editBtn(), Lang.t("HUD bearbeiten"), editHover > 0.5f, true);
		g.drawString(this.font, Lang.t("Linksklick: an/aus"), wx + 10, wy + wh - 56, Palette.MUTED, false);
		g.drawString(this.font, Lang.t("Rechtsklick: Optionen"), wx + 10, wy + wh - 45, Palette.MUTED, false);

		// Suchleiste mit Lupe
		boolean searching = search != null && search.isFocused();
		Ui.round(g, cx, wy + 8, cx + cw, wy + 27, MenuStyleModule.surface(searching ? Palette.CARD_HOVER : Palette.CARD), 6);
		if (searching) Ui.roundOutline(g, cx, wy + 8, cx + cw, wy + 27, Palette.withAlpha(Palette.CYAN, 140), 6);
		drawMagnifier(g, cx + 7, wy + 12, searching ? Palette.CYAN : Palette.MUTED);

		drawCards(g, mx, my, active);
		g.pose().popPose();
	}

	/** Kleine Pixel-Banane als Logo. */
	private void drawLogo(GuiGraphics g) {
		int px = wx + 10, py = wy + 11;
		float bob = (float) Math.sin(System.nanoTime() / 400_000_000.0) * 1.2f;
		g.pose().pushPose();
		g.pose().translate(0f, bob, 0);
		BananaSky.banana(g, px, py, 2, 255);
		g.pose().popPose();
		g.drawString(this.font, "Banana Client", wx + 29, wy + 13, Palette.ACCENT, true);
		g.drawString(this.font, BananeClient.MC_VERSION, wx + 29, wy + 24, Palette.MUTED, false);
	}

	private void drawCategories(GuiGraphics g, int mx, int my, boolean active) {
		Category[] cats = Category.values();
		int targetY = category(selectedIndex())[1];
		catY = catY < 0 ? targetY : Anim.approach(catY, targetY, dt, 18f);
		// gleitender Auswahl-Marker
		int[] first = category(0);
		int y = Math.round(catY);
		Ui.round(g, first[0], y, first[0] + first[2], y + first[3], MenuStyleModule.surface(Palette.CARD_ON), 6);
		g.fillGradient(first[0], y + 4, first[0] + 2, y + first[3] - 4, Palette.CYAN, Palette.ACCENT);

		for (int i = 0; i <= cats.length; i++) {
			Category c = i == 0 ? null : cats[i - 1];
			int[] r = category(i);
			boolean sel = i == selectedIndex();
			catHover[i] = Anim.approach(catHover[i], active && !sel && Ui.in(r, mx, my) ? 1f : 0f, dt, 16f);
			if (catHover[i] > 0.02f) {
				Ui.round(g, r[0], r[1], r[0] + r[2], r[1] + r[3], Palette.withAlpha(Palette.CARD_HOVER, Math.round(140 * catHover[i])), 6);
			}
			int textColor = sel ? 0xFFFFFFFF : Palette.lerp(0xFFE3CBA6, 0xFFFFFFFF, catHover[i]);
			int tx = r[0] + 9 + Math.round(catHover[i] * 2f);
			g.drawString(this.font, Lang.t(c == null ? "Alle Module" : c.label), tx, r[1] + 6, textColor, false);
			String n = String.valueOf(countOn(c));
			int nw = this.font.width(n);
			Ui.round(g, r[0] + r[2] - nw - 12, r[1] + 4, r[0] + r[2] - 4, r[1] + r[3] - 4, sel ? 0x66B88A1E : 0x335E4428, 5);
			g.drawString(this.font, n, r[0] + r[2] - nw - 8, r[1] + 6, sel ? Palette.CYAN : Palette.MUTED, false);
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
		scroll = Anim.approach(scroll, scrollTarget, dt, 20f);
		float sinceChange = Anim.since(listChangedAt);
		boolean inContent = Ui.in(content(), mx, my);
		Module newHovered = null;

		g.enableScissor(cx, cy, cx + cw, cy + ch);
		for (int i = 0; i < list.size(); i++) {
			int[] r = card(i);
			// Karten erscheinen nacheinander mit einer kleinen Aufwaertsbewegung
			float appear = Anim.easeOut((sinceChange - Math.min(i, 14) * 0.022f) / 0.22f);
			int lift = Math.round((1f - appear) * 10f);
			r[1] += lift;
			if (r[1] + r[3] < cy || r[1] > cy + ch) continue;
			Module m = list.get(i);
			boolean hover = active && inContent && Ui.in(r, mx, my);
			if (hover) newHovered = m;
			float h = Anim.approach(hoverAnim.getOrDefault(m, 0f), hover ? 1f : 0f, dt, 16f);
			hoverAnim.put(m, h);
			float knob = Anim.approach(KNOBS.getOrDefault(m, m.isEnabled() ? 1f : 0f), m.isEnabled() ? 1f : 0f, dt, 16f);
			KNOBS.put(m, knob);

			int base = Palette.lerp(Palette.CARD, Palette.CARD_ON, knob);
			int bg = Palette.lerp(base, Palette.CARD_HOVER, h * 0.6f);
			int y = r[1] - Math.round(h);
			Ui.round(g, r[0], y, r[0] + r[2], y + r[3], MenuStyleModule.surface(bg), 6);
			if (h > 0.02f) Ui.roundOutline(g, r[0], y, r[0] + r[2], y + r[3], Palette.withAlpha(Palette.lerp(Palette.ACCENT, Palette.CYAN, knob), Math.round(170 * h)), 6);
			if (knob > 0.02f) {
				int barH = Math.round((r[3] - 14) * knob);
				int top = y + (r[3] - barH) / 2;
				g.fillGradient(r[0] + 1, top, r[0] + 3, top + barH, Palette.CYAN, Palette.ACCENT);
			}
			g.drawString(this.font, this.font.plainSubstrByWidth(Lang.t(m.name), r[2] - 42), r[0] + 10, y + 9, 0xFFFFFFFF, false);
			String desc = Lang.t(m.description);
			int descMax = r[2] - (m.settings().isEmpty() ? 18 : 40);
			g.drawString(this.font, this.font.plainSubstrByWidth(desc, descMax), r[0] + 10, y + 25, Palette.lerp(Palette.MUTED, 0xFFF0DDBE, h * 0.5f), false);
			Ui.toggle(g, r[0] + r[2] - 29, y + 8, knob);

			if (!m.settings().isEmpty()) {
				int[] d = dots(new int[]{r[0], y, r[2], r[3]});
				boolean overDots = hover && Ui.in(d, mx, my);
				if (overDots) Ui.round(g, d[0], d[1], d[0] + d[2], d[1] + d[3], 0x66B88A1E, 5);
				int dc = overDots ? 0xFFFFFFFF : Palette.lerp(Palette.MUTED, 0xFFFFF0D0, h);
				for (int k = 0; k < 3; k++) g.fill(d[0] + 4 + k * 4, d[1] + 5, d[0] + 6 + k * 4, d[1] + 7, dc);
			}
		}
		g.disableScissor();

		if (newHovered != hovered) {
			hovered = newHovered;
			hoveredSince = System.nanoTime();
		}

		// Scrollleiste (rund, ziehbar)
		if (max > 0) {
			int[] sb = scrollbar();
			int barH = Math.max(20, ch * ch / (ch + max));
			int barY = cy + Math.round((ch - barH) * (scroll / max));
			boolean overBar = active && Ui.in(sb, mx, my);
			Ui.round(g, sb[0], sb[1], sb[0] + sb[2], sb[1] + sb[3], 0x405E4428, 2);
			Ui.round(g, sb[0], barY, sb[0] + sb[2], barY + barH, draggingBar || overBar ? 0xFFE9C46A : 0xFF8A6A42, 2);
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
		Ui.round(g, x, y, x + w + 12, y + h, 0xF22A1B0F, 5);
		Ui.roundOutline(g, x, y, x + w + 12, y + h, Palette.withAlpha(Palette.ACCENT, 200), 5);
		for (int i = 0; i < lines.size(); i++) g.drawString(this.font, lines.get(i), x + 6, y + 5 + i * 10, 0xFFFFF3DA, false);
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
		if (key == GLFW.GLFW_KEY_RIGHT_SHIFT && !searchFocused) {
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
