/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.ModuleManager;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * Effekt-Status: schreibt die Restzeit und die Stufe direkt auf die Vanilla-Effektsymbole oben rechts.
 * Wird zusammen mit den Symbolen gezeichnet, wandert also mit, wenn du die Symbole im HUD-Editor verschiebst.
 */
public class EffectStatusModule extends Module {
	private final Setting time = add(Setting.bool("Restzeit", true));
	private final Setting level = add(Setting.bool("Stufe", true));
	private final Setting warn = add(Setting.bool("Rot kurz vor Ende", true));
	private final Setting size = add(Setting.number("Schriftgröße", 0.75, 0.5, 1.0, 0.05));

	public EffectStatusModule() {
		super("Effekt-Status", "Restzeit und Stufe auf den Effektsymbolen oben rechts", Category.HUD);
	}

	private static EffectStatusModule get() {
		for (Module m : ModuleManager.all()) if (m instanceof EffectStatusModule e) return e;
		return null;
	}

	/** Wird direkt nach den Vanilla-Effektsymbolen aufgerufen (gleiche Verschiebung und Größe). */
	public static void render(GuiGraphicsExtractor g) {
		EffectStatusModule m = get();
		if (m == null || !m.isEnabled()) return;
		try {
			m.draw(g);
		} catch (Exception ignored) {
			// Anzeige ist nur Zusatz, Fehler duerfen das HUD nie stoeren
		}
	}

	private static String roman(int n) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}

	private static String duration(MobEffectInstance e) {
		if (e.isInfiniteDuration()) return "∞";
		int s = Math.max(0, e.getDuration() / 20);
		if (s >= 3600) return (s / 3600) + "h";
		return (s / 60) + ":" + String.format("%02d", s % 60);
	}

	private void draw(GuiGraphicsExtractor g) {
		var p = mc.player;
		if (p == null) return;
		// Vanilla zeigt die Symbole nur ohne offenes Menue (Chat ausgenommen)
		if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen)) return;
		List<MobEffectInstance> list = new ArrayList<>(p.getActiveEffects());
		if (list.isEmpty()) return;
		list.sort(Comparator.reverseOrder());
		float k = (float) size.num();
		int good = 0, bad = 0;
		for (MobEffectInstance e : list) {
			if (!e.showIcon()) continue;
			// Gleiche Anordnung wie Minecraft: nuetzliche Effekte oben, schaedliche darunter, von rechts nach links
			int x = g.guiWidth(), y = 1;
			if (mc.isDemo()) y += 15;
			if (e.getEffect().value().isBeneficial()) {
				good++;
				x -= 25 * good;
			} else {
				bad++;
				x -= 25 * bad;
				y += 26;
			}
			if (time.bool()) {
				String t = duration(e);
				boolean ending = warn.bool() && !e.isInfiniteDuration() && e.getDuration() <= 200;
				g.pose().pushMatrix();
				g.pose().translate(x + 12f, y + 23f - 9 * k);
				g.pose().scale(k, k);
				g.text(mc.font, t, -mc.font.width(t) / 2, 0, ending ? 0xFFFF6B6B : 0xFFFFFFFF, true);
				g.pose().popMatrix();
			}
			if (level.bool() && e.getAmplifier() > 0) {
				String l = roman(e.getAmplifier() + 1);
				g.pose().pushMatrix();
				g.pose().translate(x + 22f, y + 2f);
				g.pose().scale(k, k);
				g.text(mc.font, l, -mc.font.width(l), 0, 0xFFFFE066, true);
				g.pose().popMatrix();
			}
		}
	}
}
