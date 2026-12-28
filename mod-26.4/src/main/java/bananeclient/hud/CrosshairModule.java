/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;
import bananeclient.gui.CrosshairEditorScreen;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Eigenes Fadenkreuz (ersetzt das Vanilla-Fadenkreuz, solange aktiv). Auch selbst gemalt (15 x 15 Pixel). */
public class CrosshairModule extends Module {
	/** Groesse des Mal-Rasters (ungerade, damit es eine Mitte gibt). */
	public static final int GRID = 15;
	private static final int STYLE_PAINTED = 4;

	private final Setting style = add(Setting.choice("Stil", 0, "Kreuz", "Punkt", "Kreuz + Punkt", "T-Form", "Selbst gemalt"));
	private final Setting size = add(Setting.number("Länge", 4, 1, 12, 1));
	private final Setting gap = add(Setting.number("Abstand", 2, 0, 8, 1));
	private final Setting thickness = add(Setting.number("Dicke", 1, 1, 4, 1));
	private final Setting color = add(Setting.choice("Farbe", 0, Palette.NAMES));
	private final Setting outline = add(Setting.bool("Umrandung", true));
	private final Setting pixelSize = add(Setting.number("Pixelgröße (gemalt)", 1, 1, 4, 1));
	private final Setting paint = add(Setting.action("Fadenkreuz malen", () -> mc.gui.setScreen(new CrosshairEditorScreen(mc.gui.screen(), this))));

	/** Gemalte Pixel als ARGB, 0 = leer. Index = y * GRID + x. */
	private final int[] pixels = new int[GRID * GRID];

	public CrosshairModule() {
		super("Fadenkreuz", "Eigenes Fadenkreuz mit Farbe und Größe, oder selbst gemalt", Category.HUD);
		defaultPixels();
	}

	public int[] pixels() {
		return pixels;
	}

	/** Startbild: ein kleines weisses Kreuz mit Luecke. */
	public void defaultPixels() {
		java.util.Arrays.fill(pixels, 0);
		int c = GRID / 2;
		for (int i = 2; i <= 5; i++) {
			pixels[c * GRID + c - i] = 0xFFFFFFFF;
			pixels[c * GRID + c + i] = 0xFFFFFFFF;
			pixels[(c - i) * GRID + c] = 0xFFFFFFFF;
			pixels[(c + i) * GRID + c] = 0xFFFFFFFF;
		}
		pixels[c * GRID + c] = 0xFFFFFFFF;
	}

	/** Beim Malen gleich den Stil "Selbst gemalt" waehlen und das Modul einschalten. */
	public void usePainted() {
		while (style.choice() != STYLE_PAINTED) style.cycle(1);
		if (!isEnabled()) setEnabled(true);
	}

	@Override
	public void resetExtra() {
		defaultPixels();
	}

	@Override
	protected void saveExtra(JsonObject o) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < pixels.length; i++) {
			if (i > 0) sb.append(',');
			if (pixels[i] != 0) sb.append(Integer.toHexString(pixels[i]));
		}
		o.addProperty("pixels", sb.toString());
	}

	@Override
	protected void loadExtra(JsonObject o) {
		if (!o.has("pixels")) return;
		String[] parts = o.get("pixels").getAsString().split(",", -1);
		if (parts.length != pixels.length) return;
		for (int i = 0; i < pixels.length; i++) {
			try {
				pixels[i] = parts[i].isEmpty() ? 0 : (int) Long.parseLong(parts[i], 16);
			} catch (NumberFormatException e) {
				pixels[i] = 0;
			}
		}
	}

	private void rect(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int c) {
		if (outline.bool()) g.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xC0000000);
		g.fill(x1, y1, x2, y2, c);
	}

	/** Gemaltes Fadenkreuz um (cx, cy) zeichnen, p = Bildschirmpixel je Rasterpunkt. */
	public static void drawPainted(GuiGraphicsExtractor g, int[] px, int cx, int cy, int p) {
		int half = GRID / 2;
		for (int y = 0; y < GRID; y++) {
			for (int x = 0; x < GRID; x++) {
				int c = px[y * GRID + x];
				if (c == 0) continue;
				int sx = cx + (x - half) * p, sy = cy + (y - half) * p;
				g.fill(sx, sy, sx + p, sy + p, c);
			}
		}
	}

	public void render(GuiGraphicsExtractor g) {
		int cx = g.guiWidth() / 2, cy = g.guiHeight() / 2;
		int st = style.choice();
		if (st == STYLE_PAINTED) {
			drawPainted(g, pixels, cx, cy, (int) pixelSize.num());
			return;
		}
		int len = (int) size.num(), gp = (int) gap.num(), t = (int) thickness.num();
		int lo = t / 2, hi = t - lo;
		int c = Palette.get(color.choice(), 0);
		boolean lines = st == 0 || st == 2 || st == 3;
		boolean dot = st == 1 || st == 2;
		if (lines) {
			if (st != 3) rect(g, cx - lo, cy - gp - len, cx + hi, cy - gp, c);
			rect(g, cx - lo, cy + gp + 1, cx + hi, cy + gp + 1 + len, c);
			rect(g, cx - gp - len, cy - lo, cx - gp, cy + hi, c);
			rect(g, cx + gp + 1, cy - lo, cx + gp + 1 + len, cy + hi, c);
		}
		if (dot) rect(g, cx - lo, cy - lo, cx + hi, cy + hi, c);
	}
}
