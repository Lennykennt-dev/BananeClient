/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.BananeClient;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.mixin.OptionInstanceAccessor;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;

/**
 * Macht alles hell, auch nachts und in Hoehlen. Setzt die Helligkeit ueber den Regler hinaus
 * (wie die bekannten Fullbright-Mods) und stellt beim Ausschalten deinen Wert wieder her.
 */
public class FullbrightModule extends Module {
	private static final double BRIGHT = 16.0;
	private double original = -1;
	private boolean broken;

	public FullbrightModule() {
		super("Fullbright", "Alles hell, auch nachts und in Höhlen", Category.GAMEPLAY);
	}

	@Override
	public void onEnable() {
		apply();
	}

	@Override
	public void onTick() {
		// Wurde die Helligkeit in den Optionen geaendert, wieder hochsetzen
		Options o = mc.options;
		if (o != null && !broken && o.gamma().get() < BRIGHT - 0.01) apply();
	}

	@SuppressWarnings("unchecked")
	private void apply() {
		Options o = mc.options;
		if (o == null || broken) return;
		double current = o.gamma().get();
		if (current <= 1.0) original = current;
		try {
			((OptionInstanceAccessor<Double>) (Object) o.gamma()).bananeclient$setValue(BRIGHT);
		} catch (Throwable t) {
			broken = true;
			BananeClient.LOG.warn("Fullbright konnte die Helligkeit nicht setzen", t);
		}
	}

	@Override
	public void onDisable() {
		Options o = mc.options;
		if (o == null || original < 0) return;
		OptionInstance<Double> gamma = o.gamma();
		try {
			gamma.set(original);
		} catch (Throwable ignored) {
			// Wert bleibt wie er ist
		}
	}
}
