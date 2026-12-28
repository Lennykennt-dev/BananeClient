/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;

/**
 * Stellt Dinge in der Ich-Ansicht tiefer, damit sie weniger Sicht verdecken:
 * Schild, Totem, andere Items in der Hand und die Flammen, wenn du brennst.
 * Reine Anzeige, an deinem Spiel aendert sich nichts.
 */
public class LowerModule extends Module {
	private static LowerModule instance;

	private final Setting shield = add(Setting.number("Schild tiefer", 0.20, 0, 0.6, 0.05));
	private final Setting totem = add(Setting.number("Totem tiefer", 0.15, 0, 0.6, 0.05));
	private final Setting other = add(Setting.number("Andere Items tiefer", 0, 0, 0.6, 0.05));
	private final Setting fire = add(Setting.number("Feuer tiefer", 0.30, 0, 0.6, 0.05));

	public LowerModule() {
		super("Tiefer stellen", "Schild, Totem, Items und Feuer tiefer anzeigen (weniger Sicht verdeckt)", Category.GAMEPLAY);
		instance = this;
	}

	private static boolean on() {
		return instance != null && instance.isEnabled();
	}

	/** Wie weit ein Item in der Hand nach unten rutscht (in Bloecken). */
	public static float handOffset(ItemStack stack) {
		if (!on() || stack == null || stack.isEmpty()) return 0f;
		if (stack.getItem() instanceof ShieldItem) return (float) instance.shield.num();
		if (stack.is(Items.TOTEM_OF_UNDYING)) return (float) instance.totem.num();
		return (float) instance.other.num();
	}

	/** Wie weit die Flammen beim Brennen nach unten rutschen. */
	public static float fireOffset() {
		return on() ? (float) instance.fire.num() : 0f;
	}

	// Hilfen fuer die Mixins: verschieben vor dem Zeichnen, danach wieder zuruecksetzen
	private static PoseStack handPose, firePose;

	/** Vor dem Zeichnen eines Items in der Hand (nur deine eigene Ich-Ansicht). */
	public static void pushHand(PoseStack pose, LivingEntity entity, ItemStack stack) {
		handPose = null;
		if (entity != mc.player || !mc.options.getCameraType().isFirstPerson()) return;
		handPose = push(pose, handOffset(stack));
	}

	public static void popHand() {
		if (handPose != null) handPose.popPose();
		handPose = null;
	}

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
