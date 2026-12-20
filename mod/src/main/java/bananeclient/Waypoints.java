/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import bananeclient.modules.WaypointMarkerModule;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * Wegpunkte pro Server bzw. Einzelspielerwelt. Jeder Wegpunkt merkt sich seine Dimension;
 * zwischen Oberwelt und Nether werden die Koordinaten auf Wunsch umgerechnet (1 : 8).
 */
public final class Waypoints {
	/** Auswahlfarben im Wegpunkt-Fenster. */
	public static final int[] COLORS = {0xFFFFD93B, 0xFFFF8FAB, 0xFF6FCB6A, 0xFF6EA8FF, 0xFFB18CFF, 0xFFFFAA5C, 0xFFFF5C5C, 0xFFFFFFFF};
	public static final String OVERWORLD = "overworld", NETHER = "the_nether", END = "the_end";

	public static final class Waypoint {
		public String name;
		public int x, y, z;
		public String dim;
		public int color;
		public boolean visible = true;
		/** Automatisch beim Tod gesetzt (es gibt pro Welt nur einen). */
		public boolean death;

		public Waypoint(String name, int x, int y, int z, String dim, int color) {
			this.name = name;
			this.x = x;
			this.y = y;
			this.z = z;
			this.dim = dim;
			this.color = Math.floorMod(color, COLORS.length);
		}

		public int argb() {
			return COLORS[Math.floorMod(color, COLORS.length)];
		}

		/** Anfangsbuchstabe fuer die Markierung. */
		public String initial() {
			String n = name == null ? "" : name.trim();
			return n.isEmpty() ? "?" : n.substring(0, n.offsetByCodePoints(0, 1)).toUpperCase();
		}
	}

	private static final Map<String, List<Waypoint>> ALL = new LinkedHashMap<>();
	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
	private static boolean wasDead;

	private static Minecraft mc() { return Minecraft.getInstance(); }

	/** Schluessel fuer den aktuellen Server oder die aktuelle Einzelspielerwelt. */
	public static String world() {
		Minecraft mc = mc();
		var server = mc.getCurrentServer();
		if (server != null) return server.ip.toLowerCase();
		try {
			var sp = mc.getSingleplayerServer();
			if (sp != null) return "welt:" + sp.getWorldData().getLevelName();
		} catch (Throwable ignored) {
			// aeltere Weltdaten: gemeinsamer Einzelspieler-Schluessel
		}
		return "einzelspieler";
	}

	public static String dimId(ResourceKey<Level> key) {
		if (key == Level.OVERWORLD) return OVERWORLD;
		if (key == Level.NETHER) return NETHER;
		if (key == Level.END) return END;
		return String.valueOf(key);
	}

	public static String dim() {
		return mc().level == null ? "" : dimId(mc().level.dimension());
	}

	public static String dimName(String dim) {
		return switch (dim) {
			case OVERWORLD -> Lang.t("Oberwelt");
			case NETHER -> Lang.t("Nether");
			case END -> Lang.t("End");
			default -> dim;
		};
	}

	/** Alle Wegpunkte dieser Welt (alle Dimensionen). */
	public static List<Waypoint> all() {
		return ALL.computeIfAbsent(world(), k -> new ArrayList<>());
	}

	/** Position in der aktuellen Dimension (Blockmitte unten) oder null, wenn er hier nicht vorkommt. */
	public static double[] pos(Waypoint w) {
		String here = dim();
		if (w.dim.equals(here)) return new double[] {w.x + 0.5, w.y, w.z + 0.5};
		if (!WaypointMarkerModule.convert()) return null;
		if (w.dim.equals(OVERWORLD) && here.equals(NETHER)) return new double[] {Math.floor(w.x / 8.0) + 0.5, w.y, Math.floor(w.z / 8.0) + 0.5};
		if (w.dim.equals(NETHER) && here.equals(OVERWORLD)) return new double[] {w.x * 8 + 0.5, w.y, w.z * 8 + 0.5};
		return null;
	}

	/** Sichtbare Wegpunkte in der aktuellen Dimension. */
	public static List<Waypoint> shown() {
		List<Waypoint> out = new ArrayList<>();
		for (Waypoint w : all()) if (w.visible && pos(w) != null) out.add(w);
		return out;
	}

	public static double dist(Waypoint w) {
		var p = mc().player;
		double[] q = pos(w);
		if (p == null || q == null) return -1;
		double dx = q[0] - p.getX(), dy = q[1] - p.getY(), dz = q[2] - p.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public static String distText(Waypoint w) {
		double d = dist(w);
		if (d < 0) return "";
		return d >= 1000 ? String.format(java.util.Locale.ROOT, "%.1fk", d / 1000.0) + "m" : (int) d + "m";
	}

	/** Pfeil relativ zur Blickrichtung. */
	public static String arrow(Waypoint w) {
		var p = mc().player;
		double[] q = pos(w);
		if (p == null || q == null) return "•";
		double target = Math.toDegrees(Math.atan2(-(q[0] - p.getX()), q[2] - p.getZ()));
		double rel = Mth.wrapDegrees(target - p.getYRot());
		return ARROWS[Math.floorMod((int) Math.round(rel / 45.0), 8)];
	}

	public static String nextName() {
		int n = 1;
		while (true) {
			String candidate = Lang.t("Wegpunkt") + " " + n;
			boolean used = false;
			for (Waypoint w : all()) if (w.name.equalsIgnoreCase(candidate)) used = true;
			if (!used) return candidate;
			n++;
		}
	}

	/** Neuer Wegpunkt am Block, auf den du schaust (bis 16 Bloecke), sonst an deiner Position. */
	public static Waypoint draft() {
		Minecraft mc = mc();
		BlockPos p = mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
		if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
				&& mc.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
				&& mc.player != null && hit.getBlockPos().distSqr(mc.player.blockPosition()) <= 16 * 16) {
			p = hit.getBlockPos().above();
		}
		int color = all().size() % (COLORS.length - 1);
		return new Waypoint(nextName(), p.getX(), p.getY(), p.getZ(), dim(), color);
	}

	public static void add(Waypoint w) {
		all().add(w);
		Config.save();
	}

	/** Schneller Weg fuer /wp add. */
	public static void addHere(String name) {
		if (mc().player == null || mc().level == null) return;
		Waypoint w = draft();
		BlockPos p = mc().player.blockPosition();
		w.x = p.getX();
		w.y = p.getY();
		w.z = p.getZ();
		if (name != null && !name.isBlank()) w.name = name.trim();
		add(w);
		msg(Lang.f("Wegpunkt §f%s§r gesetzt bei %d %d %d", w.name, w.x, w.y, w.z));
	}

	public static void remove(Waypoint w) {
		all().remove(w);
		Config.save();
	}

	public static boolean remove(String name) {
		boolean removed = all().removeIf(w -> w.name.equalsIgnoreCase(name.trim()));
		if (removed) {
			msg(Lang.f("Wegpunkt §f%s§r gelöscht", name));
			Config.save();
		}
		return removed;
	}

	public static void clear() {
		all().clear();
		msg(Lang.t("Alle Wegpunkte dieser Welt gelöscht"));
		Config.save();
	}

	static void msg(String text) {
		if (mc().player != null) mc().player.displayClientMessage(Component.literal("§e[Banane Client]§r " + text), false);
	}

	/** Setzt beim Tod automatisch einen Todespunkt (ersetzt den vorherigen). */
	public static void tick() {
		var p = mc().player;
		if (p == null || mc().level == null) {
			wasDead = false;
			return;
		}
		boolean dead = p.isDeadOrDying();
		if (dead && !wasDead && WaypointMarkerModule.deathPoints()) {
			all().removeIf(w -> w.death);
			BlockPos b = p.blockPosition();
			Waypoint w = new Waypoint(Lang.t("Tod"), b.getX(), b.getY(), b.getZ(), dim(), 6);
			w.death = true;
			all().add(w);
			Config.save();
		}
		wasDead = dead;
	}

	public static JsonObject save() {
		JsonObject root = new JsonObject();
		root.addProperty("version", 2);
		JsonObject worlds = new JsonObject();
		for (var e : ALL.entrySet()) {
			if (e.getValue().isEmpty()) continue;
			JsonArray arr = new JsonArray();
			for (Waypoint w : e.getValue()) {
				JsonObject j = new JsonObject();
				j.addProperty("name", w.name);
				j.addProperty("x", w.x);
				j.addProperty("y", w.y);
				j.addProperty("z", w.z);
				j.addProperty("dim", w.dim);
				j.addProperty("color", w.color);
				j.addProperty("visible", w.visible);
				if (w.death) j.addProperty("death", true);
				arr.add(j);
			}
			worlds.add(e.getKey(), arr);
		}
		root.add("worlds", worlds);
		return root;
	}

	public static void load(JsonObject o) {
		ALL.clear();
		if (o.has("version") && o.has("worlds") && o.get("worlds").isJsonObject()) {
			for (var e : o.getAsJsonObject("worlds").entrySet()) {
				if (!e.getValue().isJsonArray()) continue;
				List<Waypoint> list = new ArrayList<>();
				for (JsonElement el : e.getValue().getAsJsonArray()) {
					try {
						JsonObject j = el.getAsJsonObject();
						Waypoint w = new Waypoint(j.get("name").getAsString(), j.get("x").getAsInt(), j.get("y").getAsInt(), j.get("z").getAsInt(),
								j.has("dim") ? j.get("dim").getAsString() : OVERWORLD, j.has("color") ? j.get("color").getAsInt() : 0);
						if (j.has("visible")) w.visible = j.get("visible").getAsBoolean();
						if (j.has("death")) w.death = j.get("death").getAsBoolean();
						list.add(w);
					} catch (Exception ignored) {
						// defekten Eintrag ueberspringen
					}
				}
				ALL.put(e.getKey(), list);
			}
			return;
		}
		// Altes Format: "server|ResourceKey[... / minecraft:overworld]" -> Liste
		for (var e : o.entrySet()) {
			if (!e.getValue().isJsonArray()) continue;
			String key = e.getKey();
			int bar = key.lastIndexOf('|');
			String world = bar < 0 ? key : key.substring(0, bar);
			String rawDim = bar < 0 ? "" : key.substring(bar + 1);
			String dim = rawDim.contains("the_nether") ? NETHER : rawDim.contains("the_end") ? END : OVERWORLD;
			List<Waypoint> list = ALL.computeIfAbsent(world, k -> new ArrayList<>());
			int i = 0;
			for (JsonElement el : e.getValue().getAsJsonArray()) {
				try {
					JsonObject j = el.getAsJsonObject();
					list.add(new Waypoint(j.get("name").getAsString(), j.get("x").getAsInt(), j.get("y").getAsInt(), j.get("z").getAsInt(), dim, i++));
				} catch (Exception ignored) {
					// defekten Eintrag ueberspringen
				}
			}
		}
	}

	private Waypoints() {}
}
