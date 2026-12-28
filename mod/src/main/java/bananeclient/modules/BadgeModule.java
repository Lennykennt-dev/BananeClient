/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;

/** Banana-Badges anzeigen (Owner, Admin, Developer, Mod, Member) und den eigenen Client melden. */
public class BadgeModule extends Module {
	private static BadgeModule instance;
	private final Setting overHead = add(Setting.bool("Über dem Kopf", true));
	private final Setting tab = add(Setting.bool("In der Tab-Liste", true));
	private final Setting share = add(Setting.bool("Mich als Banana-Spieler zeigen", true));

	public BadgeModule() {
		super("Banana-Badges", "Badges neben den Namen anderer Banana-Client-Spieler", Category.INFO);
		instance = this;
	}

	public static boolean active() {
		return instance != null && instance.isEnabled();
	}

	public static boolean overHead() {
		return active() && instance.overHead.bool();
	}

	public static boolean inTab() {
		return active() && instance.tab.bool();
	}

	public static boolean share() {
		return active() && instance.share.bool();
	}
}
