/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Wegpunkte, getrennt nach Server/Welt und Dimension. */
public final class Waypoints {
	public record Waypoint(String name, int x, int y, int z) {}

	private static final Map<String, List<Waypoint>> ALL = new HashMap<>();
	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

	private static Minecraft mc() { return Minecraft.getInstance(); }

	public static String key() {
		Minecraft mc = mc();
		var server = mc.getCurrentServer();
		String world = server != null ? server.ip : "einzelspieler";
		String dim = mc.level != null ? String.valueOf(mc.level.dimension()) : "keine";
		return world + "|" + dim;
	}

	public static List<Waypoint> current() {
		return ALL.computeIfAbsent(key(), k -> new ArrayList<>());
	}

	private static void msg(String text) {
		if (mc().player != null) mc().player.displayClientMessage(Component.literal("§d[Banane Client]§r " + text), false);
	}

	public static void add(String name) {
		Minecraft mc = mc();
		if (mc.player == null || mc.level == null) return;
		List<Waypoint> list = current();
		String n = (name == null || name.isBlank()) ? Lang.t("Wegpunkt") + " " + (list.size() + 1) : name.trim();
		list.removeIf(w -> w.name().equalsIgnoreCase(n));
		BlockPos p = mc.player.blockPosition();
		list.add(new Waypoint(n, p.getX(), p.getY(), p.getZ()));
		msg(Lang.f("Wegpunkt §f%s§r gesetzt bei %d %d %d", n, p.getX(), p.getY(), p.getZ()));
		Config.save();
	}

	public static boolean remove(String name) {
		boolean removed = current().removeIf(w -> w.name().equalsIgnoreCase(name.trim()));
		if (removed) {
			msg(Lang.f("Wegpunkt §f%s§r gelöscht", name));
			Config.save();
		}
		return removed;
	}

	public static void removeNearest() {
		if (mc().player == null) return;
		List<Waypoint> list = current();
		if (list.isEmpty()) {
			msg(Lang.t("Keine Wegpunkte in dieser Welt"));
			return;
		}
		Waypoint best = list.get(0);
		for (Waypoint w : list) if (dist(w) < dist(best)) best = w;
		remove(best.name());
	}

	public static void clear() {
		current().clear();
		msg(Lang.t("Alle Wegpunkte dieser Welt gelöscht"));
		Config.save();
	}

	public static double dist(Waypoint w) {
		var p = mc().player;
		if (p == null) return 0;
		double dx = w.x() + 0.5 - p.getX(), dy = w.y() - p.getY(), dz = w.z() + 0.5 - p.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Pfeil relativ zur Blickrichtung. */
	public static String arrow(Waypoint w) {
		var p = mc().player;
		if (p == null) return "•";
		double dx = w.x() + 0.5 - p.getX(), dz = w.z() + 0.5 - p.getZ();
		double target = Math.toDegrees(Math.atan2(-dx, dz));
		double rel = Mth.wrapDegrees(target - p.getYRot());
		return ARROWS[Math.floorMod((int) Math.round(rel / 45.0), 8)];
	}

	public static JsonObject save() {
		JsonObject o = new JsonObject();
		for (var e : ALL.entrySet()) {
			if (e.getValue().isEmpty()) continue;
			JsonArray arr = new JsonArray();
			for (Waypoint w : e.getValue()) {
				JsonObject j = new JsonObject();
				j.addProperty("name", w.name());
				j.addProperty("x", w.x());
				j.addProperty("y", w.y());
				j.addProperty("z", w.z());
				arr.add(j);
			}
			o.add(e.getKey(), arr);
		}
		return o;
	}

	public static void load(JsonObject o) {
		ALL.clear();
		for (var e : o.entrySet()) {
			if (!e.getValue().isJsonArray()) continue;
			List<Waypoint> list = new ArrayList<>();
			for (JsonElement el : e.getValue().getAsJsonArray()) {
				try {
					JsonObject j = el.getAsJsonObject();
					list.add(new Waypoint(j.get("name").getAsString(), j.get("x").getAsInt(), j.get("y").getAsInt(), j.get("z").getAsInt()));
				} catch (Exception ignored) {
					// defekten Eintrag ueberspringen
				}
			}
			ALL.put(e.getKey(), list);
		}
	}

	private Waypoints() {}
}
