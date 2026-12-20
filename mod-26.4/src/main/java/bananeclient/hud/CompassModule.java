/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Palette;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/** Kompassleiste. Minecraft: Yaw 0 = Sueden, 90 = Westen, 180 = Norden, -90 = Osten. */
public class CompassModule extends HudModule {
	private static final String[] NAMES = {"S", "SW", "W", "NW", "N", "NO", "O", "SO"};
	private static final int[] ANGLES = {0, 45, 90, 135, 180, -135, -90, -45};
	private final Setting width = add(Setting.number("Breite", 180, 100, 300, 10));
	private final Setting degrees = add(Setting.bool("Gradzahl", true));

	public CompassModule(double x, double y) {
		super("Kompass", "Kompassleiste mit Himmelsrichtungen", Category.HUD, x, y);
	}

	@Override
	protected int[] measure(boolean editor) {
		return new int[]{(int) width.num(), degrees.bool() ? 26 : 16};
	}

	@Override
	protected void render(GuiGraphicsExtractor g, boolean editor) {
		int wd = (int) width.num();
		int half = wd / 2;
		float yaw = mc.player != null ? Mth.wrapDegrees(mc.player.getYRot()) : 0f;
		for (int d = -180; d < 180; d += 15) {
			float rel = Mth.wrapDegrees(d - yaw);
			if (Math.abs(rel) > 88f) continue;
			int x = half + Math.round(rel / 90f * (half - 8));
			g.fill(x, 11, x + 1, 13, 0x77FFFFFF);
		}
		for (int i = 0; i < NAMES.length; i++) {
			float rel = Mth.wrapDegrees(ANGLES[i] - yaw);
			if (Math.abs(rel) > 88f) continue;
			int x = half + Math.round(rel / 90f * (half - 8));
			String n = Lang.t(NAMES[i]);
			int c = NAMES[i].equals("N") ? 0xFFFF6B6B : (NAMES[i].length() == 1 ? 0xFFFFFFFF : 0xFF9A9AA8);
			g.text(mc.font, n, x - mc.font.width(n) / 2, 2, c, true);
		}
		g.fill(half, 12, half + 1, 16, Palette.ACCENT);
		if (degrees.bool()) {
			int deg = Math.floorMod(Math.round(yaw + 180f), 360);
			String t = deg + "°";
			g.text(mc.font, t, half - mc.font.width(t) / 2, 17, Palette.MUTED, true);
		}
	}
}
