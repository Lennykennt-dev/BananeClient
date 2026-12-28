/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.BananeClient;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.CameraType;
import net.minecraft.world.entity.Entity;

/**
 * Freelook (wie bei Lunar): Taste halten (Standard: linke Alt-Taste), die Kamera springt hinter dich und du
 * schaust dich mit der Maus von allen Seiten an. Du siehst deine Figur und kannst ganz normal weiterlaufen,
 * denn die Figur behaelt ihre Blickrichtung.
 */
public class FreelookModule extends Module {
	private static FreelookModule instance;

	private final Setting mode = add(Setting.choice("Taste", 0, "Halten", "Umschalten"));
	private final Setting view = add(Setting.choice("Ansicht", 0, "Von hinten", "Von vorne"));
	private final Setting invert = add(Setting.bool("Maus umkehren (hoch/runter)", false));
	private boolean active, toggled;
	/** Wird true, sobald die Kamera-Drehung wirklich ankommt (Mixin). Sonst dreht die Maus normal die Figur. */
	private static boolean hooked;
	private int activeTicks;
	private float camYaw, camPitch;
	private CameraType savedType;

	public FreelookModule() {
		super("Freelook", "Taste halten und dich von allen Seiten anschauen, dabei weiterlaufen (Standard: linke Alt-Taste)", Category.GAMEPLAY);
		instance = this;
	}

	private boolean wanted() {
		if (!isEnabled() || mc.player == null || mc.level == null || FreecamModule.active()) return false;
		var key = BananeClient.freelookKey;
		if (key == null) return false;
		if (mode.choice() == 1) {
			while (key.consumeClick()) toggled = !toggled;
			return toggled;
		}
		return key.isDown() && mc.gui.screen() == null;
	}

	@Override
	public void onTick() {
		boolean want = wanted();
		if (want && !active) start();
		else if (!want && active) stop();
		if (active) activeTicks++;
		if (active && (mc.player == null || mc.player.isDeadOrDying())) stop();
	}

	private void start() {
		var p = mc.player;
		// Von vorne: Kamera schaut dich an (180 Grad gedreht)
		camYaw = p.getYRot() + (view.choice() == 1 ? 180f : 0f);
		camPitch = view.choice() == 1 ? -p.getXRot() : p.getXRot();
		savedType = mc.options.getCameraType();
		mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		active = true;
		activeTicks = 0;
	}

	private void stop() {
		active = false;
		toggled = false;
		if (savedType != null) mc.options.setCameraType(savedType);
		savedType = null;
	}

	@Override
	public void onDisable() {
		if (active) stop();
	}

	/** Mausbewegung waehrend Freelook: dreht nur die Kamera, die Figur schaut weiter geradeaus. */
	public static boolean turn(Entity entity, double yaw, double pitch) {
		if (instance == null || !instance.active || entity != mc.player) return false;
		// Kommt die eigene Kamera-Drehung nicht an (andere Minecraft-Version), Maus normal weitergeben
		if (!hooked && instance.activeTicks > 3) return false;
		instance.camYaw += (float) yaw * 0.15f;
		float dp = (float) pitch * 0.15f * (instance.invert.bool() ? -1f : 1f);
		instance.camPitch = Math.max(-90f, Math.min(90f, instance.camPitch + dp));
		return true;
	}

	public static boolean active() {
		return instance != null && instance.active;
	}

	/** Vom Kamera-Mixin aufgerufen: die Drehung kommt an. */
	public static void markHooked() {
		hooked = true;
	}

	public static float yaw() {
		return instance.camYaw;
	}

	public static float pitch() {
		return instance.camPitch;
	}
}
