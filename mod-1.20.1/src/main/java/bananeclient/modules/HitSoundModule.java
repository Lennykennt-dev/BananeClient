/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.sounds.SoundEvents;

/** Treffer-Sound: kurzer Ton, wenn du einen Gegner triffst. Nur du hoerst ihn. */
public class HitSoundModule extends Module {
	private static HitSoundModule instance;
	private final Setting volume = add(Setting.number("Lautstärke", 0.6, 0.1, 1.0, 0.05));
	private final Setting pitch = add(Setting.number("Tonhöhe", 1.4, 0.5, 2.0, 0.05));

	public HitSoundModule() {
		super("Treffer-Sound", "Spielt einen Ton, wenn du einen Gegner triffst", Category.PVP);
		instance = this;
	}

	public static void play() {
		if (instance == null || !instance.isEnabled() || mc.player == null) return;
		try {
			mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, (float) instance.volume.num(), (float) instance.pitch.num());
		} catch (Exception ignored) {
			// Ton ist nur Zusatz
		}
	}
}
