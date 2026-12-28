/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import bananeclient.hud.TextModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.HitResult;

/** Weitere Anzeigen nach dem Vorbild von Lunar Client (Biom, Licht, Stoppuhr, Kills, Aufgesammelt ...). */
public final class ExtraModules {
	private static final Minecraft mc = Minecraft.getInstance();
	private static long watchStart, watchElapsed;
	private static boolean watchRunning;

	private static String f(String fmt, Object... args) {
		return String.format(Locale.ROOT, fmt, args);
	}

	public static void registerInfo() {
		Modules.text(Category.INFO, "Biom", "Name des Bioms, in dem du stehst", "Biom", () -> {
			BlockPos p = mc.player.blockPosition();
			String key = mc.level.getBiome(p).unwrapKey().map(Object::toString).orElse("");
			// "ResourceKey[minecraft:worldgen/biome / minecraft:plains]" -> biome.minecraft.plains
			int i = key.lastIndexOf("/ ");
			if (i < 0) return "?";
			String id = key.substring(i + 2).replace("]", "").trim();
			return Component.translatable("biome." + id.replace(':', '.')).getString();
		});

		TextModule light = Modules.text(Category.INFO, "Lichtlevel", "Licht an deinen Füßen (Block / Himmel)", "Licht", null);
		light.supply(() -> {
			BlockPos p = mc.player.blockPosition();
			int block = mc.level.getBrightness(LightLayer.BLOCK, p), sky = mc.level.getBrightness(LightLayer.SKY, p);
			return block + " / " + sky + (block == 0 ? "  ⚠" : "");
		});

		Modules.text(Category.INFO, "Blockabstand", "Wie weit der Block im Fadenkreuz weg ist (bis 64 Blöcke)", "Abstand", () -> {
			var camEntity = mc.getCameraEntity();
			if (camEntity == null) return "-";
			HitResult h = camEntity.pick(64.0, 1.0f, false);
			if (h == null || h.getType() != HitResult.Type.BLOCK) return "-";
			return f("%.1f", h.getLocation().distanceTo(camEntity.getEyePosition())) + " " + Lang.t("Blöcke");
		});

		Modules.text(Category.INFO, "Ressourcenpakete", "Welche Ressourcenpakete gerade aktiv sind", "Pakete", () -> {
			List<String> out = new ArrayList<>();
			for (var pack : mc.getResourcePackRepository().getSelectedPacks()) {
				if (pack.getId().startsWith("file/")) out.add(pack.getTitle().getString());
			}
			return out.isEmpty() ? Lang.t("Standard") : String.join(", ", out);
		});

		TextModule watch = Modules.text(Category.INFO, "Stoppuhr", "Stoppuhr mit Start/Stopp und Zurücksetzen in den Einstellungen", "Stoppuhr", null);
		watch.add(Setting.action("Start / Stopp", () -> {
			if (watchRunning) watchElapsed += System.currentTimeMillis() - watchStart;
			else watchStart = System.currentTimeMillis();
			watchRunning = !watchRunning;
		}));
		watch.add(Setting.action("Zurücksetzen", () -> {
			watchElapsed = 0;
			watchStart = System.currentTimeMillis();
		}));
		watch.supply(() -> {
			long ms = watchElapsed + (watchRunning ? System.currentTimeMillis() - watchStart : 0);
			return f("%d:%02d.%d", ms / 60000, (ms / 1000) % 60, (ms / 100) % 10) + (watchRunning ? "" : "  ❚❚");
		});

		TextModule pickups = Modules.text(Category.INFO, "Aufgesammelt", "Zeigt kurz, welche Items du gerade bekommen hast", null, null);
		Setting seconds = pickups.add(Setting.number("Anzeigedauer (Sek.)", 4, 1, 10, 0.5));
		Setting rows = pickups.add(Setting.number("Zeilen", 5, 1, 10, 1));
		pickups.supply(() -> String.join("\n", PickupTracker.lines(seconds.num(), (int) rows.num())));

		TextModule warn = Modules.text(Category.HUD, "Haltbarkeits-Warnung", "Warnt, wenn Rüstung oder Werkzeug fast kaputt ist", null, null);
		Setting limit = warn.add(Setting.number("Warnen unter (%)", 10, 2, 50, 1));
		warn.supply(() -> {
			List<String> out = new ArrayList<>();
			for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				ItemStack st = mc.player.getItemBySlot(s);
				if (st.isEmpty() || !st.isDamageableItem()) continue;
				int left = st.getMaxDamage() - st.getDamageValue();
				int pct = left * 100 / Math.max(1, st.getMaxDamage());
				if (pct < limit.num()) out.add("⚠ " + st.getHoverName().getString() + "  " + pct + "% (" + left + ")");
			}
			return out.isEmpty() ? null : String.join("\n", out);
		});
	}

	public static void registerPvp() {
		Modules.text(Category.PVP, "Kills", "Gegner, die kurz nach deinem Treffer gestorben sind (diese Sitzung)", "Kills",
				() -> PvpStats.kills + "  (" + Lang.t("Tode") + " " + PvpStats.deaths + ")");
		Modules.text(Category.PVP, "Beste Combo", "Deine längste Combo in dieser Sitzung", "Beste Combo", () -> String.valueOf(PvpStats.bestCombo));
	}

	private ExtraModules() {}
}
