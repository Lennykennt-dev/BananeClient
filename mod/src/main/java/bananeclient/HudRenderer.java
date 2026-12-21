/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import bananeclient.gui.HudEditorScreen;
import bananeclient.hud.HudModule;
import bananeclient.hud.WaypointRenderer;
import bananeclient.modules.ArmorBarModule;
import bananeclient.modules.FoodInfoModule;
import bananeclient.modules.LowHealthModule;
import bananeclient.modules.FreecamModule;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Zeichnet alle aktiven HUD-Module (wird vor dem Chat in die Vanilla-HUD-Reihenfolge eingehaengt). */
public final class HudRenderer {
	public static void render(GuiGraphics g, DeltaTracker tracker) {
		Minecraft mc = Minecraft.getInstance();
		Cps.poll();
		PvpStats.frame();
		FreecamModule.frame();
		if (mc.player == null || mc.level == null || mc.options.hideGui) return;
		if (mc.screen instanceof HudEditorScreen) return;
		try {
			WaypointRenderer.render(g);
		} catch (Exception e) {
			BananeClient.LOG.debug("Wegpunkt-Fehler", e);
		}
		try {
			ArmorBarModule.render(g);
		} catch (Exception e) {
			BananeClient.LOG.debug("Rüstungsleisten-Fehler", e);
		}
		FoodInfoModule.render(g);
		LowHealthModule.render(g);
		int sw = g.guiWidth(), sh = g.guiHeight();
		for (Module m : ModuleManager.all()) {
			if (m instanceof HudModule h && h.isEnabled()) {
				try {
					h.draw(g, sw, sh, false);
				} catch (Exception e) {
					BananeClient.LOG.debug("HUD-Fehler in {}", m.name, e);
				}
			}
		}
	}

	private HudRenderer() {}
}
