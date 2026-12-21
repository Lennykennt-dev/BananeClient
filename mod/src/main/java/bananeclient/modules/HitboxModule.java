/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;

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

	private static boolean shown() {
		return mc.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES);
	}

	private static void flip() {
		mc.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES);
	}

	@Override
	public void onEnable() {
		applied = false;
	}

	@Override
	public void onTick() {
		// erst im Spiel umschalten (beim Start ist die Liste evtl. noch nicht geladen)
		if (applied || mc.debugEntries == null || mc.player == null) return;
		if (!shown()) flip();
		applied = true;
	}

	@Override
	public void onDisable() {
		if (applied && mc.debugEntries != null && shown()) flip();
		applied = false;
	}
}
