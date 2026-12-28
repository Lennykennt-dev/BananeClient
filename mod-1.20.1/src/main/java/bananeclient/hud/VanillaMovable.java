/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import com.google.gson.JsonObject;
import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Verschiebt Vanilla-Elemente (Bossleiste, Scoreboard, Effekte, Actionbar, Titel) per Matrix-Verschiebung.
 * Herzen, Hunger, Ruestung und Level bleiben absichtlich unveraendert.
 */
public class VanillaMovable extends Module implements Movable {
	public enum Kind { BOSSBAR, SCOREBOARD, EFFECTS, ACTIONBAR, TITLE }

	public final Kind kind;
	private double dx, dy;
	private final Setting hide = add(Setting.bool("Ausblenden", false));
	private final Setting scale = add(Setting.number("Größe", 1.0, 0.5, 2.0, 0.1));

	public VanillaMovable(String name, String description, Kind kind) {
		super(name, description, Category.HUD);
		this.kind = kind;
		defaultOn();
	}

	public boolean hidden() { return hide.bool(); }
	public float offsetX() { return (float) Math.round(dx); }
	public float offsetY() { return (float) Math.round(dy); }
	public float scaleValue() { return (float) scale.num(); }

	@Override
	public Module module() { return this; }

	/** Unverschobenes Rechteck des Vanilla-Elements (Naeherung fuer den Editor). */
	public int[] baseRect(int sw, int sh) {
		return switch (kind) {
			case BOSSBAR -> new int[]{(sw - 182) / 2, 3, 182, 19};
			case SCOREBOARD -> new int[]{sw - 94, sh / 2 - 40, 92, 80};
			case EFFECTS -> new int[]{sw - 77, 1, 76, 26};
			case ACTIONBAR -> new int[]{sw / 2 - 70, sh - 72, 140, 12};
			case TITLE -> new int[]{sw / 2 - 90, sh / 2 - 44, 180, 54};
		};
	}

	@Override
	public int[] rect(int sw, int sh) {
		int[] b = baseRect(sw, sh);
		float s = scaleValue();
		// Skalierung um die Mitte des Elements
		int w = Math.round(b[2] * s), h = Math.round(b[3] * s);
		int x = b[0] + (b[2] - w) / 2 + (int) offsetX();
		int y = b[1] + (b[3] - h) / 2 + (int) offsetY();
		return new int[]{x, y, Math.max(1, w), Math.max(1, h)};
	}

	/** Mittelpunkt des Basisrechtecks, um den skaliert wird. */
	public float[] pivot(int sw, int sh) {
		int[] b = baseRect(sw, sh);
		return new float[]{b[0] + b[2] / 2f, b[1] + b[3] / 2f};
	}

	@Override
	public void drag(double ddx, double ddy, int sw, int sh) {
		int[] r = rect(sw, sh);
		double nx = Math.max(0, Math.min(r[0] + ddx, sw - r[2]));
		double ny = Math.max(0, Math.min(r[1] + ddy, sh - r[3]));
		dx += nx - r[0];
		dy += ny - r[1];
	}

	@Override
	public void scroll(double amount) {
		scale.cycle(amount > 0 ? 1 : -1);
	}

	@Override
	public void preview(GuiGraphics g, int sw, int sh) {
		int[] r = rect(sw, sh);
		var font = mc.font;
		if (hide.bool()) {
			g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0x55FF5555);
			g.drawString(font, Lang.t("ausgeblendet"), r[0] + 4, r[1] + 4, 0xFFFFFFFF, true);
			return;
		}
		float[] p = pivot(sw, sh);
		int[] b = baseRect(sw, sh);
		g.pose().pushPose();
		g.pose().translate(p[0] + offsetX(), p[1] + offsetY(), 0);
		g.pose().scale(scaleValue(), scaleValue(), 1);
		g.pose().translate(-p[0], -p[1], 0);
		int x = b[0], y = b[1], w = b[2], h = b[3];
		switch (kind) {
			case BOSSBAR -> {
				String t = Lang.t("Beispiel-Boss");
				g.drawString(font, t, x + (w - font.width(t)) / 2, y, 0xFFFFFFFF, true);
				g.fill(x, y + 12, x + w, y + 17, 0xFF3A1F2A);
				g.fill(x, y + 12, x + (int) (w * 0.68), y + 17, 0xFFD94BA8);
			}
			case SCOREBOARD -> {
				g.fill(x, y, x + w, y + 11, 0x66000000);
				g.fill(x, y + 11, x + w, y + h, 0x4D000000);
				String t = Lang.t("Beispiel-Server");
				g.drawString(font, t, x + (w - font.width(t)) / 2, y + 2, 0xFFFFE066, false);
				String[] rows = {"Kills: 12", "Tode: 3", "Coins: 840", "Rang: Gold", "", "play.server.de"};
				for (int i = 0; i < rows.length; i++) {
					g.drawString(font, Lang.t(rows[i]), x + 3, y + 14 + i * 10, i == 5 ? 0xFFFFE066 : 0xFFFFFFFF, false);
					if (i < 4) {
						String n = String.valueOf(6 - i);
						g.drawString(font, n, x + w - 3 - font.width(n), y + 14 + i * 10, 0xFFFF5555, false);
					}
				}
			}
			case EFFECTS -> {
				int[] colors = {0xFF7CAFC6, 0xFFE49A3A, 0xFF932423};
				for (int i = 0; i < 3; i++) {
					int ex = x + w - 25 * (i + 1) + 1;
					g.fill(ex, y, ex + 24, y + 24, 0xFF2B2B33);
					g.fill(ex + 1, y + 1, ex + 23, y + 23, 0xFF3C3C46);
					g.fill(ex + 6, y + 6, ex + 18, y + 18, colors[i]);
				}
			}
			case ACTIONBAR -> {
				String t = Lang.t("Beispiel-Actionbar");
				g.drawString(font, t, x + (w - font.width(t)) / 2, y + 2, 0xFF6BE38A, true);
			}
			case TITLE -> {
				g.pose().pushPose();
				g.pose().translate(x + w / 2f, y + 6, 0);
				g.pose().scale(3f, 3f, 1);
				String t = Lang.t("Titel");
				g.drawString(font, t, -font.width(t) / 2, 0, 0xFFFFFFFF, true);
				g.pose().popPose();
				String s = Lang.t("Untertitel");
				g.drawString(font, s, x + (w - font.width(s)) / 2, y + 40, 0xFFDDDDDD, true);
			}
		}
		g.pose().popPose();
	}

	@Override
	public void resetExtra() {
		dx = 0;
		dy = 0;
	}

	@Override
	protected void saveExtra(JsonObject o) {
		o.addProperty("dx", dx);
		o.addProperty("dy", dy);
	}

	@Override
	protected void loadExtra(JsonObject o) {
		if (o.has("dx")) dx = o.get("dx").getAsDouble();
		if (o.has("dy")) dy = o.get("dy").getAsDouble();
	}
}
