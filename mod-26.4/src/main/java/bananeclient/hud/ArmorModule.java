/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import java.util.ArrayList;
import java.util.List;
import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class ArmorModule extends HudModule {
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private final Setting showHand = add(Setting.bool("Item in der Hand", true));
	private final Setting mode = add(Setting.choice("Anzeige", 0, "Prozent", "Zahl", "Nichts"));
	private final Setting horizontal = add(Setting.bool("Waagerecht", false));
	private final List<ItemStack> items = new ArrayList<>();

	public ArmorModule(double x, double y) {
		super("Rüstung", "Rüstung und Hand-Item mit Haltbarkeit", Category.HUD, x, y);
	}

	private String durability(ItemStack st) {
		if (!st.isDamageableItem() || mode.choice() == 2) return "";
		int max = Math.max(1, st.getMaxDamage());
		int left = max - st.getDamageValue();
		return mode.choice() == 0 ? (left * 100 / max) + "%" : String.valueOf(left);
	}

	private int textW() {
		if (mode.choice() == 2) return 0;
		int m = 0;
		for (ItemStack st : items) m = Math.max(m, mc.font.width(durability(st)));
		return m;
	}

	@Override
	protected int[] measure(boolean editor) {
		items.clear();
		if (mc.player != null) {
			for (EquipmentSlot s : ARMOR) {
				ItemStack st = mc.player.getItemBySlot(s);
				if (!st.isEmpty()) items.add(st);
			}
			if (showHand.bool()) {
				ItemStack hand = mc.player.getMainHandItem();
				if (!hand.isEmpty()) items.add(hand);
			}
		}
		if (items.isEmpty()) return editor ? new int[]{80, 18} : new int[]{0, 0};
		int tw = textW();
		if (horizontal.bool()) {
			int cell = 18 + (tw > 0 ? tw + 4 : 0);
			return new int[]{items.size() * cell + 2, 18};
		}
		return new int[]{20 + (tw > 0 ? tw + 4 : 0), items.size() * 17 + 2};
	}

	@Override
	protected void render(GuiGraphicsExtractor g, boolean editor) {
		if (items.isEmpty()) {
			g.text(mc.font, Lang.t("[Rüstung]"), 4, 5, 0xFFFFFFFF, true);
			return;
		}
		int tw = textW();
		int cell = 18 + (tw > 0 ? tw + 4 : 0);
		for (int i = 0; i < items.size(); i++) {
			ItemStack st = items.get(i);
			int x = horizontal.bool() ? 1 + i * cell : 1;
			int y = horizontal.bool() ? 1 : 1 + i * 17;
			g.item(st, x, y);
			g.itemDecorations(mc.font, st, x, y, null);
			String d = durability(st);
			if (!d.isEmpty()) {
				int max = Math.max(1, st.getMaxDamage());
				int pct = (max - st.getDamageValue()) * 100 / max;
				int c = pct > 60 ? 0xFF6BE38A : pct > 25 ? 0xFFFFE066 : 0xFFFF6B6B;
				g.text(mc.font, d, x + 19, y + 5, c, true);
			}
		}
	}
}
