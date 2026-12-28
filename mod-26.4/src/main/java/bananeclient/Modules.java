/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import bananeclient.hud.ArmorModule;
import bananeclient.hud.CompassModule;
import bananeclient.hud.CrosshairModule;
import bananeclient.hud.KeystrokesModule;
import bananeclient.hud.TextModule;
import bananeclient.hud.VanillaMovable;
import bananeclient.modules.FpsBoostModule;
import bananeclient.modules.FreecamModule;
import bananeclient.modules.FullbrightModule;
import bananeclient.modules.DesignModule;
import bananeclient.modules.CameraTweaksModule;
import bananeclient.modules.ChunkBordersModule;
import bananeclient.modules.FreelookModule;
import bananeclient.modules.LightOverlayModule;
import bananeclient.modules.NickHiderModule;
import bananeclient.modules.LyricsModule;
import bananeclient.modules.CustomSkyModule;
import bananeclient.modules.TntTimerModule;
import bananeclient.modules.ToggleSneakModule;
import bananeclient.modules.WeatherTimeModule;
import bananeclient.modules.MenuStyleModule;
import bananeclient.modules.ArmorBarModule;
import bananeclient.modules.DeathPointModule;
import bananeclient.modules.BadgeModule;
import bananeclient.modules.EffectStatusModule;
import bananeclient.modules.FoodInfoModule;
import bananeclient.modules.HitSoundModule;
import bananeclient.modules.HitboxModule;
import bananeclient.modules.LowHealthModule;
import bananeclient.modules.LowerModule;
import bananeclient.modules.ToggleSprintModule;
import bananeclient.modules.WaypointMarkerModule;
import bananeclient.modules.ZoomModule;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** Registriert alle Module (Reihenfolge = Reihenfolge im Menue). */
public final class Modules {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final long START = System.currentTimeMillis();
	private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
	private static int slot;

	private static String f(String fmt, Object... args) {
		return String.format(Locale.ROOT, fmt, args);
	}

	/** Standardposition: Spalten von links oben nach unten. */
	/** PvP-Anzeigen: zeigen nur Werte an, die dein Client sowieso kennt (keine Vorteile im Kampf). */
	private static void pvpModules() {
		TextModule reach = text(Category.PVP, "Reach-Anzeige", "Wie weit weg du den letzten Gegner getroffen hast", "Reach", null);
		Setting reset = reach.add(Setting.number("Zurücksetzen nach (Sek.)", 3, 1, 10, 0.5));
		reach.supply(() -> {
			if (PvpStats.lastReach < 0 || System.currentTimeMillis() - PvpStats.lastHitAt > reset.num() * 1000) return Lang.t("Kein Treffer");
			return f("%.2f", PvpStats.lastReach) + " " + Lang.t("Blöcke");
		});

		text(Category.PVP, "Combo-Zähler", "Treffer hintereinander, ohne selbst getroffen zu werden", "Combo",
				() -> PvpStats.combo > 0 ? String.valueOf(PvpStats.combo) : "0");

		TextModule enemy = text(Category.PVP, "Gegner-Info", "Name, Leben und Abstand des letzten getroffenen Gegners", "Gegner", null);
		Setting keep = enemy.add(Setting.number("Anzeigen für (Sek.)", 5, 1, 15, 0.5));
		enemy.supply(() -> {
			var t = PvpStats.target;
			if (t == null || t.isRemoved() || System.currentTimeMillis() - PvpStats.targetAt > keep.num() * 1000) return null;
			if (!t.isAlive()) return t.getName().getString() + "  \u2620";
			return f("%s  \u2764 %.1f/%.0f  %.1fm", t.getName().getString(), t.getHealth(), t.getMaxHealth(), mc.player.distanceTo(t));
		});

		TextModule acc = text(Category.PVP, "Treffsicherheit", "Wie viele deiner Klicks einen Gegner getroffen haben", "Treffer", null);
		acc.supply(() -> PvpStats.clicks == 0 ? "-" : f("%d%% (%d/%d)", Math.round(100.0 * PvpStats.hits / PvpStats.clicks), PvpStats.hits, PvpStats.clicks));

		text(Category.PVP, "Angriffs-Ladung", "Wie weit dein Schlag aufgeladen ist (100% = volle Stärke)", "Schlag",
				() -> Math.round(mc.player.getAttackStrengthScale(0f) * 100) + "%");
		text(Category.PVP, "Totem-Zähler", "Anzahl Totems im Inventar", "Totems", () -> String.valueOf(PvpStats.count("totem_of_undying")));
		text(Category.PVP, "Goldapfel-Zähler", "Anzahl Goldäpfel im Inventar", "Goldäpfel", () -> String.valueOf(PvpStats.count("golden_apple")));
		text(Category.PVP, "Perlen-Anzeige", "Enderperlen im Inventar und Wartezeit nach dem Werfen", "Perlen", () -> {
			int n = PvpStats.count("ender_pearl");
			long left = PvpStats.pearlReadyAt - System.currentTimeMillis();
			return left > 0 ? f("%d (%.1fs)", n, left / 1000.0) : String.valueOf(n);
		});
		text(Category.PVP, "Trank-Zähler", "Anzahl Wurftränke im Inventar", "Tränke", () -> String.valueOf(PvpStats.count("splash_potion")));
		ModuleManager.add(new LowHealthModule());
		ModuleManager.add(new HitSoundModule());
		ModuleManager.add(new HitboxModule());
		ExtraModules.registerPvp();
		ModuleManager.add(new BadgeModule().defaultOn());
	}

	private static TextModule text(String name, String desc, String label, Supplier<String> supplier) {
		return text(Category.INFO, name, desc, label, supplier);
	}

	static TextModule text(Category category, String name, String desc, String label, Supplier<String> supplier) {
		double x = 0.005 + (slot / 10) * 0.16;
		double y = 0.005 + (slot % 10) * 0.045;
		slot++;
		TextModule t = new TextModule(name, desc, category, label, supplier, x, y);
		ModuleManager.add(t);
		return t;
	}

	private static String roman(int n) {
		return n >= 0 && n < ROMAN.length ? ROMAN[n] : String.valueOf(n);
	}

	public static void registerAll() {
		// ---------- HUD ----------
		ModuleManager.add(new KeystrokesModule(0.005, 0.62).defaultOn());
		ModuleManager.add(new ArmorModule(0.90, 0.55));
		ModuleManager.add(new ArmorBarModule().defaultOn());
		ModuleManager.add(new CompassModule(0.31, 0.06));
		ModuleManager.add(new CrosshairModule());
		ModuleManager.add(new DesignModule());
		ModuleManager.add(new MenuStyleModule());
		ModuleManager.add(new VanillaMovable("Bossleiste", "Bossleiste verschieben, skalieren oder ausblenden", VanillaMovable.Kind.BOSSBAR));
		ModuleManager.add(new VanillaMovable("Scoreboard", "Scoreboard verschieben, skalieren oder ausblenden", VanillaMovable.Kind.SCOREBOARD));
		ModuleManager.add(new VanillaMovable("Effektsymbole", "Vanilla-Effektsymbole oben rechts verschieben", VanillaMovable.Kind.EFFECTS));
		ModuleManager.add(new EffectStatusModule().defaultOn());
		ModuleManager.add(new FoodInfoModule().defaultOn());
		pvpModules();
		ModuleManager.add(new LowerModule().defaultOn());
		ModuleManager.add(new VanillaMovable("Actionbar", "Text über der Hotbar verschieben", VanillaMovable.Kind.ACTIONBAR));
		ModuleManager.add(new VanillaMovable("Titel", "Titel und Untertitel verschieben", VanillaMovable.Kind.TITLE));

		// ---------- INFO (Standard: FPS, Ping, CPS, Koordinaten) ----------
		text("FPS", "Bilder pro Sekunde", "FPS", () -> String.valueOf(mc.getFps())).defaultOn();
		text("Ping", "Deine Latenz zum Server", "Ping", () -> {
			var con = mc.getConnection();
			if (con == null) return null;
			var info = con.getPlayerInfo(mc.player.getUUID());
			return info == null ? "0 ms" : info.getLatency() + " ms";
		}).defaultOn();
		text("CPS", "Klicks pro Sekunde (links | rechts)", "CPS", () -> Cps.left() + " | " + Cps.right()).defaultOn();

		TextModule coords = text("Koordinaten", "Deine aktuelle Position", "XYZ", null);
		Setting decimals = coords.add(Setting.number("Nachkommastellen", 0, 0, 3, 1));
		Setting withBiomeDir = coords.add(Setting.bool("Richtung anhängen", false));
		coords.supply(() -> {
			String p = "%." + (int) decimals.num() + "f";
			String s = f(p + " " + p + " " + p, mc.player.getX(), mc.player.getY(), mc.player.getZ());
			if (withBiomeDir.bool()) s += "  " + direction();
			return s;
		}).defaultOn();

		text("Richtung", "Himmelsrichtung, in die du schaust", "Richtung", Modules::direction);

		TextModule clock = text("Uhrzeit", "Echte Uhrzeit", "Zeit", null);
		Setting h24 = clock.add(Setting.bool("24-Stunden-Format", true));
		Setting secs = clock.add(Setting.bool("Sekunden", false));
		clock.supply(() -> LocalTime.now().format(DateTimeFormatter.ofPattern(
				h24.bool() ? (secs.bool() ? "HH:mm:ss" : "HH:mm") : (secs.bool() ? "hh:mm:ss a" : "hh:mm a"), Locale.ENGLISH)));

		TextModule speed = text("Tempo", "Deine Bewegungsgeschwindigkeit", "Speed", null);
		Setting unit = speed.add(Setting.choice("Einheit", 0, "Blöcke/s", "km/h"));
		speed.supply(() -> {
			double v = Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo) * 20.0;
			return unit.choice() == 0 ? f("%.2f B/s", v) : f("%.1f km/h", v * 3.6);
		});

		text("RAM", "Genutzter Arbeitsspeicher", "RAM", () -> {
			Runtime rt = Runtime.getRuntime();
			long used = (rt.totalMemory() - rt.freeMemory()) >> 20;
			long max = rt.maxMemory() >> 20;
			return used + " / " + max + " MB (" + (used * 100 / Math.max(1, max)) + "%)";
		});
		text("Sitzung", "Spielzeit seit dem Start", "Sitzung", () -> {
			long s = (System.currentTimeMillis() - START) / 1000L;
			return f("%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
		});
		text("Server", "Adresse des aktuellen Servers", "Server", () -> {
			var s = mc.getCurrentServer();
			return s == null ? Lang.t("Einzelspieler") : s.ip;
		});
		text("Spielerzahl", "Spieler auf dem Server", "Online", () -> {
			var con = mc.getConnection();
			return con == null ? null : String.valueOf(con.getOnlinePlayers().size());
		});
		text("Chunk", "Deine Chunk-Koordinaten", "Chunk", () -> {
			BlockPos p = mc.player.blockPosition();
			return (p.getX() >> 4) + " " + (p.getZ() >> 4) + "  (" + (p.getX() & 15) + " " + (p.getZ() & 15) + ")";
		});
		text("Nether-XYZ", "Position umgerechnet für Nether bzw. Oberwelt", "Umgerechnet", () -> {
			boolean nether = String.valueOf(mc.level.dimension()).contains("the_nether");
			double factor = nether ? 8.0 : 1.0 / 8.0;
			return f("%.0f %.0f", mc.player.getX() * factor, mc.player.getZ() * factor);
		});
		text("Blickwinkel", "Yaw und Pitch", "Winkel", () -> f("%.1f / %.1f", Mth.wrapDegrees(mc.player.getYRot()), mc.player.getXRot()));
		text("Untergrund", "Block, auf dem du stehst", "Boden", () -> mc.level.getBlockState(mc.player.blockPosition().below()).getBlock().getName().getString());
		text("Ziel", "Block oder Wesen im Fadenkreuz", "Ziel", () -> {
			HitResult hit = mc.hitResult;
			if (hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK) {
				return mc.level.getBlockState(b.getBlockPos()).getBlock().getName().getString();
			}
			if (hit instanceof EntityHitResult e) return e.getEntity().getName().getString();
			return "-";
		});
		text("Wetter", "Aktuelles Wetter", "Wetter", () -> Lang.t(mc.level.isThundering() ? "Gewitter" : mc.level.isRaining() ? "Regen" : "Klar"));
		text("Weltzeit", "Uhrzeit in der Minecraft-Welt", "Welt", () -> {
			long t = Math.floorMod(mc.level.getOverworldClockTime() + 6000L, 24000L);
			return f("%02d:%02d", t / 1000, (t % 1000) * 60 / 1000);
		});
		text("Tag", "Wie viele Tage die Welt alt ist", "Tag", () -> String.valueOf(mc.level.getOverworldClockTime() / 24000L + 1));
		text("Fallhöhe", "Aktuelle Fallstrecke", "Fall", () -> f("%.1f", (double) mc.player.fallDistance));
		text("Bewegung", "Gehen, Sprinten, Schleichen, Schwimmen", "Status", () -> {
			var p = mc.player;
			if (p.isSwimming()) return Lang.t("Schwimmen");
			if (p.isFallFlying()) return Lang.t("Gleiten");
			if (p.isShiftKeyDown()) return Lang.t("Schleichen");
			if (p.isSprinting()) return Lang.t("Sprinten");
			return Lang.t("Gehen");
		});
		text("Rüstungszustand", "Gesamthaltbarkeit deiner Rüstung", "Zustand", () -> {
			int cur = 0, max = 0;
			for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack st = mc.player.getItemBySlot(s);
				if (st.isDamageableItem()) {
					max += st.getMaxDamage();
					cur += st.getMaxDamage() - st.getDamageValue();
				}
			}
			return max == 0 ? "-" : (cur * 100 / max) + "%";
		});
		text("Haltbarkeit", "Haltbarkeit des Items in der Hand", "Haltbarkeit", () -> {
			ItemStack st = mc.player.getMainHandItem();
			if (!st.isDamageableItem()) return "-";
			return (st.getMaxDamage() - st.getDamageValue()) + " / " + st.getMaxDamage();
		});
		text("Itemanzahl", "Wie viele des Hand-Items du dabei hast", "Anzahl", () -> {
			ItemStack hand = mc.player.getMainHandItem();
			if (hand.isEmpty()) return "-";
			var inv = mc.player.getInventory();
			int n = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack st = inv.getItem(i);
				if (ItemStack.isSameItem(st, hand)) n += st.getCount();
			}
			return String.valueOf(n);
		});
		text("Pfeile", "Anzahl Pfeile im Inventar", "Pfeile", () -> {
			var inv = mc.player.getInventory();
			int n = 0;
			for (int i = 0; i < inv.getContainerSize(); i++) {
				ItemStack st = inv.getItem(i);
				if (st.getItem().toString().contains("arrow")) n += st.getCount();
			}
			return String.valueOf(n);
		});
		text("Freie Slots", "Freie Plätze im Inventar", "Frei", () -> {
			var inv = mc.player.getInventory();
			int free = 0;
			for (int i = 0; i < 36; i++) if (inv.getItem(i).isEmpty()) free++;
			return String.valueOf(free);
		});
		text("Entities", "Anzahl geladener Objekte und Wesen", "Entities", () -> {
			int n = 0;
			for (Entity ignored : mc.level.entitiesForRendering()) n++;
			return String.valueOf(n);
		});
		text("Frametime", "Dauer eines Bildes in Millisekunden", "Frame", () -> f("%.1f ms", 1000.0 / Math.max(1, mc.getFps())));
		text("Sichtweite", "Aktive Sichtweite", "Sicht", () -> mc.options.getEffectiveRenderDistance() + " " + Lang.t("Chunks"));
		text("Mods", "Anzahl geladener Mods", "Mods", () -> String.valueOf(FabricLoader.getInstance().getAllMods().size()));
		text("Java", "Verwendete Java-Version", "Java", () -> System.getProperty("java.version"));
		text("Version", "Gestartete Minecraft-Version", "Version", () ->
				FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?"));
		text("Datum", "Heutiges Datum", "Datum", () -> java.time.LocalDate.now().format(DateTimeFormatter.ofPattern(Lang.english() ? "MM/dd/yyyy" : "dd.MM.yyyy")));

		ExtraModules.registerInfo();

		text("Effektliste", "Aktive Effekte mit Restzeit als Text", null, () -> {
			List<String> out = new ArrayList<>();
			for (MobEffectInstance e : mc.player.getActiveEffects()) {
				String t = e.isInfiniteDuration() ? "∞" : f("%d:%02d", e.getDuration() / 1200, (e.getDuration() / 20) % 60);
				out.add(e.getEffect().value().getDisplayName().getString() + " " + roman(e.getAmplifier() + 1) + "  " + t);
			}
			return String.join("\n", out);
		});

		TextModule wp = new TextModule("Wegpunkte", "Liste der nächsten Wegpunkte mit Richtung", Category.HUD, null, null, 0.80, 0.30);
		Setting wpCount = wp.add(Setting.number("Anzahl", 3, 1, 8, 1));
		wp.supply(() -> {
			List<Waypoints.Waypoint> list = new ArrayList<>(Waypoints.shown());
			list.sort((a, b) -> Double.compare(Waypoints.dist(a), Waypoints.dist(b)));
			List<String> out = new ArrayList<>();
			for (int i = 0; i < Math.min(list.size(), (int) wpCount.num()); i++) {
				Waypoints.Waypoint w = list.get(i);
				out.add(Waypoints.arrow(w) + " " + w.name + "  " + Waypoints.distText(w));
			}
			return String.join("\n", out);
		});
		ModuleManager.add(wp.defaultOn());
		ModuleManager.add(new WaypointMarkerModule().defaultOn());

		// ---------- GAMEPLAY ----------
		ModuleManager.add(new ToggleSprintModule());
		ModuleManager.add(new ToggleSneakModule());
		ModuleManager.add(new FreelookModule());
		ModuleManager.add(new CameraTweaksModule());
		ModuleManager.add(new WeatherTimeModule());
		ModuleManager.add(new ChunkBordersModule());
		ModuleManager.add(new LightOverlayModule());
		ModuleManager.add(new TntTimerModule());
		ModuleManager.add(new NickHiderModule());
		ModuleManager.add(new LyricsModule());
		ModuleManager.add(new CustomSkyModule());
		ModuleManager.add(new DeathPointModule().defaultOn());
		ModuleManager.add(new FullbrightModule());
		ModuleManager.add(new FreecamModule());
		ModuleManager.add(new ZoomModule());

		// ---------- PERFORMANCE ----------
		ModuleManager.add(new FpsBoostModule());
	}

	private static String direction() {
		String[] n = {"Süden", "Südwesten", "Westen", "Nordwesten", "Norden", "Nordosten", "Osten", "Südosten"};
		float y = Mth.wrapDegrees(mc.player.getYRot());
		return Lang.t(n[Math.floorMod(Math.round(y / 45f), 8)]);
	}

	private Modules() {}
}
