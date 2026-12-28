/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;

/**
 * Hitboxen: schaltet die Minecraft-eigene Hitbox-Anzeige (wie F3 + B) per Modul an und aus.
 * Es wird nur die eingebaute Anzeige benutzt, darum gelten dieselben Regeln wie fuer F3 + B.
 */
public class HitboxModule extends Module {
	/** true, wenn wir die Anzeige eingeschaltet haben (dann schalten wir sie beim Ausschalten wieder aus). */
	private boolean applied;

	public HitboxModule() {
		super("Hitboxen", "Zeigt die Hitboxen von Spielern und Mobs (wie F3 + B)", Category.PVP);
	}

	@Override
	public void onEnable() {
		applied = false;
	}

	@Override
	public void onTick() {
		if (applied || mc.player == null) return;
		mc.getEntityRenderDispatcher().setRenderHitBoxes(true);
		applied = true;
	}

	@Override
	public void onDisable() {
		if (applied && mc.getEntityRenderDispatcher().shouldRenderHitBoxes()) mc.getEntityRenderDispatcher().setRenderHitBoxes(false);
		applied = false;
	}
}
