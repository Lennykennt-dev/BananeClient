/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.BananeClient;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Freelook (wie bei Lunar): Taste halten (Standard: linke Alt-Taste) und dich mit der Maus von allen Seiten
 * anschauen, waehrend du weiter in dieselbe Richtung laeufst. Die Kamera bleibt nah an deiner Figur.
 */
public class FreelookModule extends Module {
	private static FreelookModule instance;

	private final Setting mode = add(Setting.choice("Taste", 0, "Halten", "Umschalten"));
	private final Setting distance = add(Setting.number("Abstand", 4, 2, 8, 0.5));
	private final Setting invert = add(Setting.bool("Maus umkehren (hoch/runter)", false));
	private ArmorStand cam;
	private CameraType savedType;
	private boolean toggled;

	public FreelookModule() {
		super("Freelook", "Taste halten und dich von allen Seiten anschauen (Standard: linke Alt-Taste)", Category.GAMEPLAY);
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
		if (want && cam == null) start();
		else if (!want && cam != null) stop();
		if (cam != null) {
			if (mc.player.isDeadOrDying() || cam.level() != mc.level) {
				stop();
				return;
			}
			place();
		}
		if (!hooked) {
			hooked = true;
			ClientTickEvents.START_CLIENT_TICK.register(client -> blockClicks());
		}
	}

	private boolean hooked;

	/** Vor den Tastenaktionen: waehrend Freelook nichts angreifen oder benutzen (man zielt ja nicht mit der Figur). */
	private void blockClicks() {
		if (cam == null) return;
		while (mc.options.keyAttack.consumeClick()) { /* verwerfen */ }
		while (mc.options.keyUse.consumeClick()) { /* verwerfen */ }
		mc.options.keyAttack.setDown(false);
		mc.options.keyUse.setDown(false);
	}

	private void start() {
		var p = mc.player;
		cam = new ArmorStand(EntityTypes.ARMOR_STAND, mc.level);
		cam.setInvisible(true);
		cam.setNoGravity(true);
		cam.setYRot(p.getYRot());
		cam.setXRot(Math.max(-60f, Math.min(80f, p.getXRot() + 15f)));
		cam.yRotO = cam.getYRot();
		cam.xRotO = cam.getXRot();
		fixHead();
		place();
		cam.xo = cam.getX();
		cam.yo = cam.getY();
		cam.zo = cam.getZ();
		savedType = mc.options.getCameraType();
		mc.options.setCameraType(CameraType.FIRST_PERSON);
		mc.setCameraEntity(cam);
	}

	private void stop() {
		cam = null;
		toggled = false;
		if (mc.player != null) mc.setCameraEntity(mc.player);
		if (savedType != null) mc.options.setCameraType(savedType);
		savedType = null;
	}

	@Override
	public void onDisable() {
		if (cam != null) stop();
	}

	/** Kamera hinter die Figur setzen (alte und neue Position, damit es beim Zeichnen weich bleibt). */
	private void place() {
		var p = mc.player;
		double yaw = Math.toRadians(cam.getYRot()), pitch = Math.toRadians(cam.getXRot());
		double dx = -Math.sin(yaw) * Math.cos(pitch), dy = -Math.sin(pitch), dz = Math.cos(yaw) * Math.cos(pitch);
		double eyeH = p.getEyeHeight(), camEye = cam.getEyeHeight();
		Vec3 eye = new Vec3(p.getX(), p.getY() + eyeH, p.getZ());
		double d = distance.num();
		// Nicht durch Waende schauen: Kamera vor dem ersten Block anhalten
		Vec3 back = new Vec3(eye.x - dx * d, eye.y - dy * d, eye.z - dz * d);
		HitResult hit = mc.level.clip(new ClipContext(eye, back, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
		if (hit != null && hit.getType() != HitResult.Type.MISS) d = Math.max(0.3, hit.getLocation().distanceTo(eye) - 0.25);
		cam.xo = p.xo - dx * d;
		cam.yo = p.yo + eyeH - dy * d - camEye;
		cam.zo = p.zo - dz * d;
		cam.setPos(p.getX() - dx * d, p.getY() + eyeH - dy * d - camEye, p.getZ() - dz * d);
	}

	private void fixHead() {
		cam.yHeadRot = cam.getYRot();
		cam.yHeadRotO = cam.yRotO;
		cam.yBodyRot = cam.getYRot();
		cam.yBodyRotO = cam.yRotO;
	}

	/** Mausbewegung waehrend Freelook: dreht nur die Kamera, die Figur schaut weiter geradeaus. */
	public static boolean turn(Entity entity, double yaw, double pitch) {
		if (instance == null || instance.cam == null || entity != mc.player) return false;
		instance.cam.turn(yaw, instance.invert.bool() ? -pitch : pitch);
		instance.fixHead();
		instance.place();
		return true;
	}

	public static boolean active() {
		return instance != null && instance.cam != null;
	}
}
