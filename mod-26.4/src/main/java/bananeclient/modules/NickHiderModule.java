/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.Setting;
import java.util.UUID;
import net.minecraft.network.chat.Component;

/** Versteckt deinen eigenen Namen über dem Kopf und in der Tab-Liste (z. B. für Videos). Nur bei dir sichtbar. */
public class NickHiderModule extends Module {
	private static NickHiderModule instance;

	private final Setting name = add(Setting.choice("Anzeigen als", 0, "Ich", "Du", "Banane", "Spieler", "???"));

	public NickHiderModule() {
		super("Name verstecken", "Dein Name wird bei dir als „Ich“ o. Ä. angezeigt (gut für Videos)", Category.HUD);
		instance = this;
	}

	/** Eigenen Namen ersetzen, sonst unveraendert. */
	public static Component apply(UUID id, Component name) {
		if (instance == null || !instance.isEnabled() || name == null || mc.player == null || !mc.player.getUUID().equals(id)) return name;
		return Component.literal(Lang.t(instance.name.options()[instance.name.choice()]));
	}
}
