/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Wenig-Leben-Warnung: roter, pulsierender Rand am Bildschirm, wenn deine Herzen knapp werden. */
public class LowHealthModule extends Module {
	private static LowHealthModule instance;
	private final Setting hearts = add(Setting.number("Ab Herzen", 4, 1, 10, 0.5));
	private final Setting strength = add(Setting.number("Stärke", 0.6, 0.2, 1.0, 0.05));

	public LowHealthModule() {
		super("Wenig-Leben-Warnung", "Roter Rand am Bildschirm, wenn du wenig Leben hast", Category.PVP);
		instance = this;
	}

	public static void render(GuiGraphicsExtractor g) {
		if (instance == null || !instance.isEnabled()) return;
		var p = mc.player;
		if (p == null || p.isCreative() || p.isSpectator() || !p.isAlive()) return;
		float hp = p.getHealth();
		float limit = (float) (instance.hearts.num() * 2);
		if (hp > limit) return;
		// je weniger Leben, desto kraeftiger; dazu ein ruhiges Pulsieren
		float danger = 1f - Math.max(0f, hp - 1f) / Math.max(1f, limit);
		double t = (System.currentTimeMillis() % 1200L) / 1200.0;
		float pulse = (float) (0.75 + 0.25 * Math.sin(t * Math.PI * 2));
		float a = (float) instance.strength.num() * (0.35f + 0.65f * danger) * pulse;
		int w = g.guiWidth(), h = g.guiHeight();
		int depth = Math.max(12, Math.min(w, h) / 7);
		int steps = 12;
		for (int i = 0; i < steps; i++) {
			int alpha = Math.round(a * 200 * (1f - i / (float) steps) / steps * 2.2f);
			if (alpha <= 0) continue;
			int c = (Math.min(255, alpha) << 24) | 0xD01818;
			int d0 = depth * i / steps, d1 = depth * (i + 1) / steps;
			g.fill(0, d0, w, d1, c);
			g.fill(0, h - d1, w, h - d0, c);
			g.fill(d0, d1, d1, h - d1, c);
			g.fill(w - d1, d1, w - d0, h - d1, c);
		}
	}
}
