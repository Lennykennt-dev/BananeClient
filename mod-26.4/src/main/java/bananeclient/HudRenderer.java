/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import bananeclient.gui.HudEditorScreen;
import bananeclient.hud.HudModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Zeichnet alle aktiven HUD-Module (wird vor dem Chat in die Vanilla-HUD-Reihenfolge eingehaengt). */
public final class HudRenderer {
	public static void render(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		Cps.poll();
		if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) return;
		if (mc.gui.screen() instanceof HudEditorScreen) return;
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
