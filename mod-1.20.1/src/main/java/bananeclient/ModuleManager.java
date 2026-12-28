/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ModuleManager {
	private static final List<Module> MODULES = new ArrayList<>();
	private static boolean started;

	public static void add(Module m) {
		for (Module other : MODULES) {
			if (other.name.equals(m.name)) throw new IllegalStateException("Doppelter Modulname: " + m.name);
		}
		MODULES.add(m);
	}

	public static List<Module> all() { return Collections.unmodifiableList(MODULES); }
	public static boolean isStarted() { return started; }

	/** Nach dem Spielstart: onEnable fuer alle aus der Config aktiven Module. */
	public static void start() {
		started = true;
		for (Module m : MODULES) {
			if (!m.isEnabled()) continue;
			try {
				m.onEnable();
			} catch (Exception e) {
				BananeClient.LOG.error("Fehler beim Start von {}", m.name, e);
			}
		}
	}

	public static void stop() {
		for (Module m : MODULES) {
			if (!m.isEnabled()) continue;
			try {
				m.onDisable();
			} catch (Exception ignored) {
				// beim Beenden egal
			}
		}
		started = false;
	}

	public static void tick() {
		if (!started) return;
		for (Module m : MODULES) {
			if (!m.isEnabled()) continue;
			try {
				m.onTick();
			} catch (Exception e) {
				BananeClient.LOG.debug("Tick-Fehler in {}", m.name, e);
			}
		}
	}

	private ModuleManager() {}
}
