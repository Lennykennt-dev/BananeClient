/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import bananeclient.modules.BadgeModule;
import bananeclient.modules.NickHiderModule;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * Banana-Badges: Owner, Admin, Developer, Mod und Member neben den Namen anderer Banana-Client-Spieler.
 * Der Client meldet sich beim Badge-Server (Adresse schreibt der Launcher nach config/bananeclient-server.txt)
 * und fragt ab, wer von den Spielern in der Tab-Liste Banana Client benutzt. Nur Banana-Client-Spieler sehen
 * die Badges, denn sie sind eigene Schriftzeichen aus dieser Mod.
 */
public final class Badges {
	private static final Minecraft mc = Minecraft.getInstance();
	/** Schriftzeichen in assets/bananeclient/font/badges.json. */
	private static final Map<String, Character> GLYPH = Map.of("owner", '\uE001', "admin", '\uE002', "developer", '\uE003',
			"mod", '\uE004', "member", '\uE005');
	private static final long REFRESH_MS = 5 * 60_000L;
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	/** UUID ohne Bindestriche -> Rolle ("" = kein Banana-Client-Nutzer). */
	private static final Map<String, String> roles = new ConcurrentHashMap<>();
	private static final Map<String, Long> checked = new ConcurrentHashMap<>();
	private static String server;
	private static boolean helloSent, busy;
	private static long nextLookup;

	private Badges() {}

	private static String server() {
		if (server == null) {
			try {
				Path f = FabricLoader.getInstance().getConfigDir().resolve("bananeclient-server.txt");
				server = Files.exists(f) ? Files.readString(f).trim().replaceAll("/+$", "") : "";
			} catch (Exception e) {
				server = "";
			}
			if (!server.startsWith("https://")) server = "";
		}
		return server;
	}

	private static String key(UUID id) {
		return id == null ? "" : id.toString().replace("-", "").toLowerCase();
	}

	/** Jeden Tick: einmal pro Sitzung melden, alle paar Sekunden neue Spieler nachschlagen. */
	public static void tick() {
		if (mc.player == null || mc.getConnection() == null) {
			helloSent = false;
			return;
		}
		if (server().isEmpty() || !BadgeModule.active()) return;
		if (!helloSent && BadgeModule.share()) {
			helloSent = true;
			JsonObject b = new JsonObject();
			b.addProperty("uuid", key(mc.player.getUUID()));
			b.addProperty("name", mc.player.getName().getString());
			post("/hello", b, r -> {
				if (r.has("role")) roles.put(key(mc.player != null ? mc.player.getUUID() : null), r.get("role").getAsString());
			});
		}
		long now = System.currentTimeMillis();
		if (busy || now < nextLookup) return;
		nextLookup = now + 10_000L;
		List<String> wanted = new ArrayList<>();
		for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
			String k = key(info.getProfile().id());
			Long t = checked.get(k);
			if (!k.isEmpty() && (t == null || now - t > REFRESH_MS)) wanted.add(k);
			if (wanted.size() >= 100) break;
		}
		if (wanted.isEmpty()) return;
		JsonObject b = new JsonObject();
		JsonArray arr = new JsonArray();
		for (String k : wanted) arr.add(k);
		b.add("uuids", arr);
		busy = true;
		post("/lookup", b, r -> {
			JsonObject found = r.has("roles") ? r.getAsJsonObject("roles") : new JsonObject();
			for (String k : wanted) {
				roles.put(k, found.has(k) ? found.get(k).getAsString() : "");
				checked.put(k, now);
			}
		});
	}

	private static void post(String path, JsonObject body, java.util.function.Consumer<JsonObject> done) {
		HttpRequest req = HttpRequest.newBuilder(URI.create(server() + path)).timeout(Duration.ofSeconds(10))
				.header("content-type", "application/json").header("user-agent", "BananaClient/" + BananeClient.MC_VERSION)
				.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
		HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
			busy = false;
			if (err != null || res == null || res.statusCode() != 200) return;
			try {
				done.accept(JsonParser.parseString(res.body()).getAsJsonObject());
			} catch (Exception ignored) {
				// kaputte Antwort: einfach keine Badges
			}
		});
	}

	/** Rolle eines Spielers oder null, wenn er kein Banana-Client-Nutzer ist. */
	public static String role(UUID id) {
		String r = roles.get(key(id));
		return r == null || r.isEmpty() || !GLYPH.containsKey(r) ? null : r;
	}

	/** Badge-Zeichen als Text (eigene Schrift, weiss, damit Teamfarben es nicht einfaerben). */
	public static MutableComponent icon(String role) {
		Character c = GLYPH.get(role);
		FontDescription font = new FontDescription.Resource(Identifier.fromNamespaceAndPath(BananeClient.MOD_ID, "badges"));
		return Component.literal(String.valueOf(c)).withStyle(s -> s.withFont(font).withColor(0xFFFFFF));
	}

	/** Setzt das Badge vor einen Namen (fuer Namensschild oder Tab-Liste). */
	public static Component decorate(UUID id, Component name, boolean tabList) {
		name = NickHiderModule.apply(id, name);
		if (name == null || !(tabList ? BadgeModule.inTab() : BadgeModule.overHead())) return name;
		String r = role(id);
		if (r == null) return name;
		return Component.empty().append(icon(r)).append(" ").append(name);
	}
}
