/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import com.google.gson.JsonObject;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.modules.DesignModule;
import bananeclient.Setting;
import bananeclient.gui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Basis fuer frei platzierbare HUD-Elemente. Position wird als Anteil der Bildschirmgroesse gespeichert. */
public abstract class HudModule extends Module implements Movable {
	private static final int SNAP = 4;

	public double posX, posY;
	private final double defX, defY;
	protected final Setting scale = add(Setting.number("Größe", 1.0, 0.5, 3.0, 0.1));
	protected final Setting background = add(Setting.number("Hintergrund", 35, 0, 100, 5));
	protected final Setting backgroundTone = add(Setting.choice("Hintergrund-Ton", 0, TONE_NAMES));
	protected final Setting rounded = add(Setting.bool("Runde Ecken", false));
	protected final Setting border = add(Setting.choice("Rahmen", 0, borderNames()));
	protected final Setting minWidth = add(Setting.number("Breite (0 = auto)", 0, 0, 400, 2));
	protected final Setting minHeight = add(Setting.number("Höhe (0 = auto)", 0, 0, 200, 2));
	protected final Setting align = add(Setting.choice("Ausrichtung", 0, "Links", "Mitte", "Rechts"));
	/** Kastengroesse (unskaliert) und Groesse des eigentlichen Inhalts. */
	protected int w, h, cw, ch;

	private static final String[] TONE_NAMES = {"Schwarz", "Kakao", "Banane", "Weiß", "Blau", "Rot", "Grün", "Lila"};
	private static final int[] TONES = {0x000000, 0x2A1B0F, 0xFFD93B, 0xFFFFFF, 0x1E3A6E, 0x6E1E1E, 0x1E5A2A, 0x4A2A6E};

	private static String[] borderNames() {
		String[] out = new String[Palette.NAMES.length + 1];
		out[0] = "Aus";
		System.arraycopy(Palette.NAMES, 0, out, 1, Palette.NAMES.length);
		return out;
	}

	protected HudModule(String name, String description, Category category, double x, double y) {
		super(name, description, category);
		this.posX = this.defX = x;
		this.posY = this.defY = y;
	}

	/** Inhaltsgroesse (unskaliert): {Breite, Hoehe}. 0 = nichts anzeigen. */
	protected abstract int[] measure(boolean editor);

	protected abstract void render(GuiGraphicsExtractor g, boolean editor);

	@Override
	public Module module() { return this; }

	private int scaledW() { return (int) Math.ceil(w * scale.num()); }
	private int scaledH() { return (int) Math.ceil(h * scale.num()); }

	private int px(int sw) {
		return Math.max(0, Math.min((int) Math.round(posX * sw), Math.max(0, sw - scaledW())));
	}

	private int py(int sh) {
		return Math.max(0, Math.min((int) Math.round(posY * sh), Math.max(0, sh - scaledH())));
	}

	/** Inhalt messen und Kastengroesse aus Mindestbreite/-hoehe bestimmen. */
	private void size(boolean editor) {
		int[] size = measure(editor);
		cw = size[0];
		ch = size[1];
		w = cw <= 0 ? 0 : Math.max(cw, (int) minWidth.num());
		h = ch <= 0 ? 0 : Math.max(ch, (int) minHeight.num());
	}

	public final void draw(GuiGraphicsExtractor g, int sw, int sh, boolean editor) {
		size(editor);
		if (w <= 0 || h <= 0) return;
		float s = (float) scale.num();
		g.pose().pushMatrix();
		g.pose().translate((float) px(sw), (float) py(sh));
		g.pose().scale(s, s);
		int alpha = (int) Math.round(background.num() * 2.55);
		int tone = DesignModule.hudBackground();
		int bg = (alpha << 24) | (tone >= 0 ? tone : TONES[Math.min(backgroundTone.choice(), TONES.length - 1)]);
		int radius = rounded.bool() ? 4 : 0;
		if (alpha > 0) {
			if (radius > 0) Ui.round(g, 0, 0, w, h, bg, radius);
			else g.fill(0, 0, w, h, bg);
		}
		int allBorder = DesignModule.hudBorder();
		if (border.choice() > 0 || allBorder != -1) {
			int bc = allBorder != -1 ? allBorder : Palette.get(border.choice() - 1, 0);
			if (radius > 0) Ui.roundOutline(g, 0, 0, w, h, bc, radius);
			else Ui.outline(g, 0, 0, w, h, bc);
		}
		// Inhalt im (eventuell breiteren) Kasten ausrichten
		int ox = switch (align.choice()) {
			case 1 -> (w - cw) / 2;
			case 2 -> w - cw;
			default -> 0;
		};
		int oy = (h - ch) / 2;
		g.pose().translate((float) ox, (float) oy);
		render(g, editor);
		g.pose().popMatrix();
	}

	@Override
	public int[] rect(int sw, int sh) {
		size(true);
		w = Math.max(1, w);
		h = Math.max(1, h);
		return new int[]{px(sw), py(sh), Math.max(1, scaledW()), Math.max(1, scaledH())};
	}

	@Override
	public void drag(double dx, double dy, int sw, int sh) {
		double rw = scaledW(), rh = scaledH();
		double x = Math.max(0, Math.min(posX * sw + dx, sw - rw));
		double y = Math.max(0, Math.min(posY * sh + dy, sh - rh));
		if (x < SNAP) x = 0;
		if (x > sw - rw - SNAP) x = sw - rw;
		if (Math.abs(x + rw / 2.0 - sw / 2.0) < SNAP) x = sw / 2.0 - rw / 2.0;
		if (y < SNAP) y = 0;
		if (y > sh - rh - SNAP) y = sh - rh;
		posX = sw > 0 ? x / sw : 0;
		posY = sh > 0 ? y / sh : 0;
	}

	@Override
	public void preview(GuiGraphicsExtractor g, int sw, int sh) {
		draw(g, sw, sh, true);
	}

	@Override
	public void scroll(double amount) {
		scale.cycle(amount > 0 ? 1 : -1);
	}

	@Override
	public boolean resizable() {
		return true;
	}

	@Override
	public void resize(int edge, double mx, double my, int sw, int sh) {
		int[] r = rect(sw, sh);
		double s = scale.num();
		if (edge == 3) {
			// Ecke: alles groesser/kleiner, Seitenverhaeltnis bleibt
			double fx = (mx - r[0]) / Math.max(1.0, w), fy = (my - r[1]) / Math.max(1.0, h);
			scale.setNum(Math.max(fx, fy));
			return;
		}
		if (edge == 1) {
			double want = (mx - r[0]) / s;
			minWidth.setNum(want <= cw + 1 ? 0 : want);
		} else if (edge == 2) {
			double want = (my - r[1]) / s;
			minHeight.setNum(want <= ch + 1 ? 0 : want);
		}
	}

	@Override
	public void resetExtra() {
		posX = defX;
		posY = defY;
	}

	@Override
	protected void saveExtra(JsonObject o) {
		o.addProperty("x", posX);
		o.addProperty("y", posY);
	}

	@Override
	protected void loadExtra(JsonObject o) {
		if (o.has("x")) posX = Math.max(0, Math.min(1, o.get("x").getAsDouble()));
		if (o.has("y")) posY = Math.max(0, Math.min(1, o.get("y").getAsDouble()));
	}
}
