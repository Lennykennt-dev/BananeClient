/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.ModuleManager;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * Rüstungsleiste im Vanilla-Stil direkt neben der Hotbar: vier Plätze wie die Hotbar-Felder,
 * mit Haltbarkeitsbalken, optionaler Zahl und blinkender Warnung, wenn ein Teil bald kaputtgeht.
 * Nutzt den Hotbar-Rahmen des Spiels, passt also auch zu Ressourcenpaketen.
 */
public class ArmorBarModule extends Module {
	/** 1.20.1: Feld der zweiten Hand aus widgets.png (24/22, 29x24). */
	private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final int STEP = 20, STRIP_W = 3 * STEP + 22, OFFHAND_W = 29;

	private final Setting side = add(Setting.choice("Seite", 0, "Links", "Rechts"));
	private final Setting gap = add(Setting.number("Abstand", 7, 0, 60, 1));
	private final Setting numbers = add(Setting.choice("Haltbarkeit als Zahl", 0, "Aus", "Prozent", "Punkte"));
	private final Setting warn = add(Setting.bool("Warnung bei wenig Haltbarkeit", true));
	private final Setting warnAt = add(Setting.number("Warnung ab (%)", 15, 5, 50, 5));
	private final Setting empty = add(Setting.bool("Leere Plätze zeigen", true));
	private final Setting reverse = add(Setting.bool("Schuhe zuerst", false));

	public ArmorBarModule() {
		super("Rüstungsleiste", "Rüstung neben der Hotbar im Vanilla-Stil", Category.HUD);
	}

	private static ArmorBarModule get() {
		for (Module m : ModuleManager.all()) if (m instanceof ArmorBarModule a) return a;
		return null;
	}

	/** Wird aus dem HUD-Renderer aufgerufen. */
	public static void render(GuiGraphics g) {
		ArmorBarModule m = get();
		if (m != null && m.isEnabled()) m.draw(g);
	}

	private static int percent(ItemStack st) {
		int max = Math.max(1, st.getMaxDamage());
		return (max - st.getDamageValue()) * 100 / max;
	}

	private void draw(GuiGraphics g) {
		var p = mc.player;
		if (p == null || p.isSpectator()) return;
		ItemStack[] items = new ItemStack[4];
		boolean any = false;
		for (int i = 0; i < 4; i++) {
			items[i] = p.getItemBySlot(ARMOR[reverse.bool() ? 3 - i : i]);
			any |= !items[i].isEmpty();
		}
		if (!any) return;

		int sw = g.guiWidth(), sh = g.guiHeight(), center = sw / 2;
		boolean left = side.choice() == 0;
		// Das Vanilla-Feld der zweiten Hand liegt gegenüber der Haupthand: dann rücken wir weiter nach außen
		boolean offhandLeft = p.getMainArm() == HumanoidArm.RIGHT;
		boolean offhandHere = !p.getOffhandItem().isEmpty() && offhandLeft == left;
		int push = (int) gap.num() + (offhandHere ? OFFHAND_W : 0);
		int x0 = left ? center - 91 - push - STRIP_W : center + 91 + push;
		int y = sh - 23;

		boolean blink = (System.currentTimeMillis() / 400) % 2 == 0;
		RenderSystem.enableBlend();
		for (int i = 0; i < 4; i++) {
			ItemStack st = items[i];
			if (st.isEmpty() && !empty.bool()) continue;
			int sx = x0 + i * STEP;
			g.blit(WIDGETS, sx, y, 24, 22, OFFHAND_W, 24);
		}
		for (int i = 0; i < 4; i++) {
			ItemStack st = items[i];
			if (st.isEmpty()) continue;
			int ix = x0 + i * STEP + 3, iy = y + 4;
			boolean damageable = st.isDamageableItem();
			int pct = damageable ? percent(st) : 100;
			boolean low = warn.bool() && damageable && pct <= warnAt.num();
			if (low && blink) g.fill(ix, iy, ix + 16, iy + 16, 0x66FF3030);
			g.renderItem(st, ix, iy);
			g.renderItemDecorations(mc.font, st, ix, iy);
			if (low) g.drawString(mc.font, "!", ix + 13, iy - 1, 0xFFFF4040, true);
			if (numbers.choice() != 0 && damageable) {
				String t = numbers.choice() == 1 ? pct + "%" : String.valueOf(st.getMaxDamage() - st.getDamageValue());
				int c = pct > 60 ? 0xFF6BE38A : pct > 25 ? 0xFFFFE066 : 0xFFFF6B6B;
				// Breite Zahlen etwas kleiner, damit sie nicht in das Nachbarfeld ragen
				float k = mc.font.width(t) > 19 ? 0.75f : 1f;
				g.pose().pushPose();
				g.pose().translate(ix + 8f, y - 2f, 0);
				g.pose().scale(k, k, 1);
				g.drawString(mc.font, t, -mc.font.width(t) / 2, -8, c, true);
				g.pose().popPose();
			}
		}
	}
}
