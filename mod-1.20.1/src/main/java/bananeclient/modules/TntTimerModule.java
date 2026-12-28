/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;

/** Zeigt über gezündetem TNT, wie lange es noch bis zur Explosion dauert (wie "TNT Countdown" bei Lunar). */
public class TntTimerModule extends Module {
	private static TntTimerModule instance;

	public final Setting range = add(Setting.number("Reichweite", 32, 8, 64, 4));

	public TntTimerModule() {
		super("TNT-Countdown", "Sekunden bis zur Explosion über gezündetem TNT", Category.GAMEPLAY);
		instance = this;
		defaultOn();
	}

	public static TntTimerModule get() {
		return instance != null && instance.isEnabled() ? instance : null;
	}
}
