/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import com.google.gson.JsonObject;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Basis fuer frei platzierbare HUD-Elemente. Position wird als Anteil der Bildschirmgroesse gespeichert. */
public abstract class HudModule extends Module implements Movable {
	private static final int SNAP = 4;

	public double posX, posY;
	private final double defX, defY;
	protected final Setting scale = add(Setting.number("Größe", 1.0, 0.5, 3.0, 0.1));
	protected final Setting background = add(Setting.number("Hintergrund", 35, 0, 100, 5));
	protected int w, h;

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

	public final void draw(GuiGraphicsExtractor g, int sw, int sh, boolean editor) {
		int[] size = measure(editor);
		w = size[0];
		h = size[1];
		if (w <= 0 || h <= 0) return;
		float s = (float) scale.num();
		g.pose().pushMatrix();
		g.pose().translate((float) px(sw), (float) py(sh));
		g.pose().scale(s, s);
		int alpha = (int) Math.round(background.num() * 2.55);
		if (alpha > 0) g.fill(0, 0, w, h, alpha << 24);
		render(g, editor);
		g.pose().popMatrix();
	}

	@Override
	public int[] rect(int sw, int sh) {
		int[] size = measure(true);
		w = Math.max(1, size[0]);
		h = Math.max(1, size[1]);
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
