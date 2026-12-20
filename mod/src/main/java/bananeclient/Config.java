/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

/** Speichert alles in config/bananeclient.json (pro Launcher-Profil eigene Datei). */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("bananeclient.json");
	}

	public static void load() {
		Path p = file();
		if (!Files.exists(p)) return;
		try {
			JsonElement parsed = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
			if (!parsed.isJsonObject()) return;
			JsonObject root = parsed.getAsJsonObject();
			if (root.has("modules") && root.get("modules").isJsonObject()) {
				JsonObject mods = root.getAsJsonObject("modules");
				for (Module m : ModuleManager.all()) {
					JsonElement e = mods.get(m.name);
					if (e != null && e.isJsonObject()) m.load(e.getAsJsonObject());
				}
			}
			if (root.has("waypoints") && root.get("waypoints").isJsonObject()) {
				Waypoints.load(root.getAsJsonObject("waypoints"));
			}
		} catch (Exception e) {
			BananeClient.LOG.error("Config konnte nicht gelesen werden, Standardwerte werden genutzt", e);
			try {
				Files.copy(p, p.resolveSibling("bananeclient.defekt.json"), StandardCopyOption.REPLACE_EXISTING);
			} catch (Exception ignored) {
				// Sicherung optional
			}
		}
	}

	public static void save() {
		try {
			JsonObject root = new JsonObject();
			JsonObject mods = new JsonObject();
			for (Module m : ModuleManager.all()) mods.add(m.name, m.save());
			root.add("modules", mods);
			root.add("waypoints", Waypoints.save());
			Path p = file();
			Files.createDirectories(p.getParent());
			Path tmp = p.resolveSibling("bananeclient.json.tmp");
			Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			BananeClient.LOG.error("Config konnte nicht gespeichert werden", e);
		}
	}

	private Config() {}
}
