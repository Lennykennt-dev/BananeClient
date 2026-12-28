/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;

/**
 * Wetter und Tageszeit nur fuer dich ändern (wie "Time Changer" und "Weather Changer" bei Lunar).
 * Der Server und andere Spieler merken davon nichts.
 */
public class WeatherTimeModule extends Module {
	private static WeatherTimeModule instance;

	private final Setting weather = add(Setting.choice("Wetter", 1, "Wie der Server", "Immer klar", "Regen", "Gewitter"));
	private final Setting time = add(Setting.choice("Tageszeit", 0, "Wie der Server", "Morgen", "Mittag", "Abend", "Nacht", "Eigene"));
	private final Setting hour = add(Setting.number("Eigene Uhrzeit", 12, 0, 23.5, 0.5));

	public WeatherTimeModule() {
		super("Wetter & Zeit", "Wetter und Tageszeit nur bei dir ändern (Server merkt nichts)", Category.GAMEPLAY);
		instance = this;
	}

	private static boolean on() {
		return instance != null && instance.isEnabled();
	}

	/** Regenstaerke 0..1 oder -1 = nicht aendern. */
	public static float rain() {
		if (!on()) return -1f;
		return switch (instance.weather.choice()) {
			case 1 -> 0f;
			case 2, 3 -> 1f;
			default -> -1f;
		};
	}

	/** Gewitterstaerke 0..1 oder -1 = nicht aendern. */
	public static float thunder() {
		if (!on()) return -1f;
		return switch (instance.weather.choice()) {
			case 1, 2 -> 0f;
			case 3 -> 1f;
			default -> -1f;
		};
	}

	/** Feste Tageszeit in Ticks oder -1 = nicht aendern. 0 Ticks = 6 Uhr morgens. */
	public static long dayTime(long serverTime) {
		if (!on()) return -1;
		long ticks = switch (instance.time.choice()) {
			case 1 -> 1000;
			case 2 -> 6000;
			case 3 -> 12500;
			case 4 -> 18000;
			case 5 -> Math.floorMod(Math.round(instance.hour.num() * 1000.0) - 6000L, 24000L);
			default -> -1;
		};
		if (ticks < 0) return -1;
		// Tag-Zaehler (Mondphasen) vom Server behalten
		return Math.floorDiv(serverTime, 24000L) * 24000L + ticks;
	}
}
