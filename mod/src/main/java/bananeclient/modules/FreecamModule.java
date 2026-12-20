/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.CameraType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.ClientInput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * Freie Kamera, z. B. um Gebautes von aussen anzuschauen. Im Einzelspieler immer verfuegbar,
 * auf Servern nur, wenn "Auch auf Servern" eingeschaltet ist (nur mit Erlaubnis des Servers nutzen).
 * Die Kamera folgt einem unsichtbaren Hilfsobjekt, deine Figur bleibt stehen.
 */
public class FreecamModule extends Module {
	private static FreecamModule instance;

	private final Setting speed = add(Setting.number("Tempo", 1.0, 0.1, 4.0, 0.1));
	private final Setting servers = add(Setting.bool("Auch auf Servern", false));
	private ArmorStand cam;
	private ClientInput savedInput;
	private ClientInput dummyInput;
	private CameraType savedType;
	private ClientLevel level;
	/** Wird true, sobald die Mausbewegung direkt an die Kamera geht (EntityTurnMixin). */
	private static boolean turnHooked;

	public FreecamModule() {
		super("Freecam", "Kamera frei bewegen, z. B. um Gebautes anzuschauen (Taste F4)", Category.GAMEPLAY);
		instance = this;
	}

	public static FreecamModule get() {
		return instance;
	}

	public static boolean active() {
		return instance != null && instance.cam != null;
	}

	private void overlay(String text) {
		if (mc.player != null) mc.player.displayClientMessage(Component.literal("§e" + text), true);
	}

	@Override
	public void onEnable() {
		if (mc.player == null || mc.level == null) {
			setEnabled(false);
			return;
		}
		if (!allowedHere()) {
			overlay(Lang.t("Freecam auf Servern: im Modul „Auch auf Servern“ einschalten"));
			setEnabled(false);
			return;
		}
		var p = mc.player;
		cam = new ArmorStand(EntityType.ARMOR_STAND, mc.level);
		cam.setInvisible(true);
		cam.setNoGravity(true);
		cam.setPos(p.getX(), p.getEyeY() - cam.getEyeHeight(), p.getZ());
		cam.xo = cam.getX();
		cam.yo = cam.getY();
		cam.zo = cam.getZ();
		syncRotation();
		level = mc.level;
		savedInput = p.input;
		dummyInput = new ClientInput();
		p.input = dummyInput;
		savedType = mc.options.getCameraType();
		mc.options.setCameraType(CameraType.FIRST_PERSON);
		mc.smartCull = false;
		mc.setCameraEntity(cam);
		overlay(Lang.t(mc.hasSingleplayerServer() ? "Freecam an" : "Freecam an – nur nutzen, wenn der Server es erlaubt"));
	}

	@Override
	public void onDisable() {
		if (cam == null) return;
		cam = null;
		mc.smartCull = true;
		if (mc.player != null) {
			mc.setCameraEntity(mc.player);
			if (mc.player.input == dummyInput && savedInput != null) mc.player.input = savedInput;
			overlay(Lang.t("Freecam aus"));
		}
		if (savedType != null) mc.options.setCameraType(savedType);
		savedInput = null;
		dummyInput = null;
	}

	/** Wird vor dem Speichern der Einstellungen aufgerufen: Freecam startet nie von selbst. */
	public void resetAfterLoad() {
		if (isEnabled()) setEnabled(false);
	}

	@Override
	public void onTick() {
		var p = mc.player;
		if (cam == null || p == null || mc.level != level || p.isDeadOrDying() || !allowedHere()) {
			setEnabled(false);
			return;
		}
		// Die Figur bleibt stehen, Klicks wirken nicht aus der Kamera heraus
		if (p.input != dummyInput) p.input = dummyInput;
		while (mc.options.keyAttack.consumeClick()) { /* verwerfen */ }
		while (mc.options.keyUse.consumeClick()) { /* verwerfen */ }
		mc.options.keyAttack.setDown(false);
		mc.options.keyUse.setDown(false);

		double s = speed.num() * (mc.options.keySprint.isDown() ? 2.5 : 1.0);
		double f = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
		double r = (mc.options.keyRight.isDown() ? 1 : 0) - (mc.options.keyLeft.isDown() ? 1 : 0);
		double v = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
		double yaw = Math.toRadians(cam.getYRot());
		double mx = -Math.sin(yaw) * f - Math.cos(yaw) * r;
		double mz = Math.cos(yaw) * f - Math.sin(yaw) * r;
		double len = Math.sqrt(mx * mx + mz * mz);
		if (len > 1) {
			mx /= len;
			mz /= len;
		}
		cam.xo = cam.getX();
		cam.yo = cam.getY();
		cam.zo = cam.getZ();
		cam.setPos(cam.getX() + mx * s, cam.getY() + v * s, cam.getZ() + mz * s);
	}

	private boolean allowedHere() {
		return mc.hasSingleplayerServer() || servers.bool();
	}

	/**
	 * Mausbewegung: Waehrend Freecam dreht sich nur die Kamera, deine Figur schaut weiter in dieselbe
	 * Richtung. Gibt true zurueck, wenn die Drehung uebernommen wurde (dann dreht sich die Figur nicht).
	 */
	public static boolean turn(Entity entity, double yaw, double pitch) {
		if (instance == null || instance.cam == null || entity != mc.player) return false;
		turnHooked = true;
		instance.cam.turn(yaw, pitch);
		instance.fixHead();
		return true;
	}

	/** Jedes Bild (Ersatzweg, falls der Maus-Haken fehlt): Kamera schaut wie die Figur. */
	public static void frame() {
		if (instance == null || instance.cam == null || mc.player == null) return;
		if (!turnHooked) instance.syncRotation();
		instance.fixHead();
	}

	private void syncRotation() {
		var p = mc.player;
		if (p == null || cam == null) return;
		cam.setYRot(p.getYRot());
		cam.setXRot(p.getXRot());
		cam.yRotO = cam.getYRot();
		cam.xRotO = cam.getXRot();
		fixHead();
	}

	/**
	 * Die Kamera eines Lebewesens schaut in die Richtung seines Kopfes. Der Kopf des Hilfsobjekts wird
	 * nie von selbst bewegt, darum wird er hier immer auf die Blickrichtung gesetzt
	 * (sonst wackelt das Bild und die Steuerung wirkt verdreht).
	 */
	private void fixHead() {
		if (cam == null) return;
		cam.yHeadRot = cam.getYRot();
		cam.yHeadRotO = cam.yRotO;
		cam.yBodyRot = cam.getYRot();
		cam.yBodyRotO = cam.yRotO;
	}
}
