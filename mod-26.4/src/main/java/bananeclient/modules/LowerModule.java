/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import com.mojang.blaze3d.vertex.PoseStack;

/**
 * Stellt Dinge in der Ich-Ansicht tiefer, damit sie weniger Sicht verdecken:
 * In 26.4 die Flammen, wenn du brennst (Schild/Items gehen hier noch nicht: Minecraft hat die
 * Hand-Anzeige ab 26.3 komplett neu gebaut).
 * Reine Anzeige, an deinem Spiel aendert sich nichts.
 */
public class LowerModule extends Module {
	private static LowerModule instance;

	private final Setting fire = add(Setting.number("Feuer tiefer", 0.30, 0, 0.6, 0.05));

	public LowerModule() {
		super("Tiefer stellen", "Feuer beim Brennen tiefer anzeigen (weniger Sicht verdeckt)", Category.GAMEPLAY);
		instance = this;
	}

	private static boolean on() {
		return instance != null && instance.isEnabled();
	}

	/** Wie weit die Flammen beim Brennen nach unten rutschen. */
	public static float fireOffset() {
		return on() ? (float) instance.fire.num() : 0f;
	}

	// Hilfen fuer die Mixins: verschieben vor dem Zeichnen, danach wieder zuruecksetzen
	private static PoseStack firePose;

	public static void pushFire(PoseStack pose) {
		firePose = push(pose, fireOffset());
	}

	public static void popFire() {
		if (firePose != null) firePose.popPose();
		firePose = null;
	}

	private static PoseStack push(PoseStack pose, float offset) {
		if (pose == null || offset <= 0f) return null;
		pose.pushPose();
		pose.translate(0f, -offset, 0f);
		return pose;
	}
}
