/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;

/** Setzt beim Sterben automatisch einen Wegpunkt "Tod" (der vorherige wird ersetzt). */
public class DeathPointModule extends Module {
	private static DeathPointModule instance;

	public DeathPointModule() {
		super("Todespunkt", "Merkt sich automatisch, wo du zuletzt gestorben bist", Category.GAMEPLAY);
		instance = this;
	}

	public static boolean active() {
		return instance != null && instance.isEnabled();
	}
}
