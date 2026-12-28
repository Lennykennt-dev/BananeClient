/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import java.util.List;
import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * Essens-Info (Idee wie die Mod "AppleSkin", eigener Code):
 * goldener Rahmen um die Hunger-Keulen zeigt die Saettigung, beim Halten von Essen blinkt eine Vorschau,
 * wie viel Hunger und Saettigung du bekommst, und im Tooltip stehen die Werte.
 */
public class FoodInfoModule extends Module {
	/** 1.20.1: Hunger-Keulen liegen in der Bildtafel icons.png (leer 16/27, voll 52/27, halb 61/27). */
	private static final ResourceLocation ICONS = new ResourceLocation("textures/gui/icons.png");
	private static final int GOLD = 0xFFFFC21A;
	private static FoodInfoModule instance;

	private final Setting saturation = add(Setting.bool("Sättigung anzeigen", true));
	private final Setting preview = add(Setting.bool("Vorschau beim Halten von Essen", true));
	private final Setting tooltip = add(Setting.bool("Werte im Tooltip", true));

	public FoodInfoModule() {
		super("Essens-Info", "Sättigung, Essens-Vorschau und Werte im Tooltip (wie AppleSkin)", Category.HUD);
		instance = this;
	}

	/** Wird aus dem HUD-Renderer aufgerufen, nach der Vanilla-Hungerleiste. */
	public static void render(GuiGraphics g) {
		if (instance == null || !instance.isEnabled()) return;
		try {
			instance.draw(g);
		} catch (Exception ignored) {
			// nur Zusatzanzeige
		}
	}

	private static FoodProperties food(ItemStack st) {
		return st == null || st.isEmpty() || !st.isEdible() ? null : st.getItem().getFoodProperties();
	}

	private void draw(GuiGraphics g) {
		var p = mc.player;
		if (p == null || p.isCreative() || p.isSpectator()) return;
		// Beim Reiten auf einem Tier zeigt Minecraft statt Hunger die Tier-Herzen
		if (p.getVehicle() instanceof LivingEntity) return;
		FoodData data = p.getFoodData();
		int foodLevel = data.getFoodLevel();
		float sat = data.getSaturationLevel();
		int right = g.guiWidth() / 2 + 91, top = g.guiHeight() - 39;

		FoodProperties held = food(p.getMainHandItem());
		if (held == null) held = food(p.getOffhandItem());
		// sanftes Blinken wie bei AppleSkin
		double t = (System.currentTimeMillis() % 1600L) / 1600.0;
		float alpha = (float) (0.2 + 0.6 * (0.5 - 0.5 * Math.cos(t * Math.PI * 2)));

		if (saturation.bool()) drawSaturation(g, right, top, 0, sat, 1f);
		if (preview.bool() && held != null) {
			int newFood = Math.min(20, foodLevel + held.getNutrition());
			RenderSystem.enableBlend();
			for (int i = foodLevel / 2; i < (newFood + 1) / 2; i++) {
				int x = right - i * 8 - 9;
				g.setColor(1f, 1f, 1f, alpha * 0.3f);
				g.blit(ICONS, x, top, 16, 27, 9, 9);
				g.setColor(1f, 1f, 1f, alpha);
				g.blit(ICONS, x, top, i * 2 + 1 == newFood ? 61 : 52, 27, 9, 9);
			}
			g.setColor(1f, 1f, 1f, 1f);
			float newSat = Math.min(newFood, sat + saturationOf(held));
			if (saturation.bool() && newSat > sat) drawSaturation(g, right, top, sat, newSat, alpha);
		}
	}

	/** 1.20.1 speichert einen Faktor: Saettigung = Hunger x Faktor x 2. */
	private static float saturationOf(FoodProperties fp) {
		return fp.getNutrition() * fp.getSaturationModifier() * 2f;
	}

	private static int argb(float alpha, int rgb) {
		int a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	/** Goldener Rahmen um die Keulen: pro Keule 2 Saettigungspunkte, Teilwerte zeigen weniger Seiten. */
	private static void drawSaturation(GuiGraphics g, int right, int top, float from, float to, float alpha) {
		to = Math.min(20f, to);
		int color = argb(alpha, GOLD);
		for (int i = (int) (from / 2); i < Math.ceil(to / 2.0); i++) {
			float part = Math.min(1f, to / 2f - i);
			if (part <= 0) continue;
			int x = right - i * 8 - 9, y = top;
			int sides = part >= 1f ? 4 : part > 0.5f ? 3 : part > 0.25f ? 2 : 1;
			// unten, links, oben, rechts
			g.fill(x, y + 8, x + 9, y + 9, color);
			if (sides >= 2) g.fill(x, y, x + 1, y + 8, color);
			if (sides >= 3) g.fill(x + 1, y, x + 9, y + 1, color);
			if (sides >= 4) g.fill(x + 8, y + 1, x + 9, y + 8, color);
		}
	}

	/** Fuegt Hunger und Saettigung in den Tooltip von Essen ein (ueber das Tooltip-Ereignis von Fabric). */
	public static void addTooltip(ItemStack stack, List<Component> lines) {
		if (instance == null || !instance.isEnabled() || !instance.tooltip.bool() || lines == null) return;
		FoodProperties fp = food(stack);
		if (fp == null) return;
		String sat = String.format(java.util.Locale.ROOT, "%.1f", saturationOf(fp));
		Component line = Component.literal(Lang.f("§6+%d Hunger  §e+%s Sättigung", fp.getNutrition(), sat));
		lines.add(Math.min(1, lines.size()), line);
	}
}
