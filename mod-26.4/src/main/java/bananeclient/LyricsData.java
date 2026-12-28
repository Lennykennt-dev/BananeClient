/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Songtext vom Launcher (config/bananeclient-lyrics.json): Lied, Position und Zeilen mit Zeitangaben.
 * Der Launcher erkennt das laufende Lied und holt den Text von lrclib.net.
 */
public final class LyricsData {
	public static String title = "", artist = "";
	public static boolean playing, synced;
	private static long positionMs, at, lastModified, checkedAt;
	private static final List<long[]> TIMES = new ArrayList<>();
	private static final List<String> TEXTS = new ArrayList<>();

	/** Datei hoechstens alle 0,5 s pruefen und nur neu lesen, wenn sie sich geaendert hat. */
	public static void poll() {
		long now = System.currentTimeMillis();
		if (now - checkedAt < 500) return;
		checkedAt = now;
		try {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("bananeclient-lyrics.json");
			if (!Files.exists(file)) {
				title = "";
				return;
			}
			long mod = Files.getLastModifiedTime(file).toMillis();
			if (mod == lastModified) return;
			lastModified = mod;
			JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
			if (root == null || !root.isJsonObject()) return;
			JsonObject o = root.getAsJsonObject();
			title = str(o, "title");
			artist = str(o, "artist");
			playing = o.has("playing") && o.get("playing").getAsBoolean();
			synced = o.has("synced") && o.get("synced").getAsBoolean();
			positionMs = o.has("positionMs") ? o.get("positionMs").getAsLong() : 0;
			at = o.has("at") ? o.get("at").getAsLong() : now;
			TIMES.clear();
			TEXTS.clear();
			if (o.has("lines") && o.get("lines").isJsonArray()) {
				JsonArray arr = o.getAsJsonArray("lines");
				for (int i = 0; i < arr.size(); i++) {
					JsonArray l = arr.get(i).getAsJsonArray();
					TIMES.add(new long[]{l.get(0).getAsLong()});
					TEXTS.add(l.get(1).getAsString());
				}
			}
		} catch (Exception e) {
			// halb geschriebene Datei o. Ae.: beim naechsten Mal wieder versuchen
			lastModified = 0;
		}
	}

	private static String str(JsonObject o, String k) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
	}

	/** Aktiv, wenn ein Lied bekannt ist und der Launcher sich in den letzten 8 Sekunden gemeldet hat. */
	public static boolean active() {
		return !title.isEmpty() && System.currentTimeMillis() - at < 8000;
	}

	/** Aktuelle Position im Lied in ms (mit Versatz). */
	public static long position(long offsetMs) {
		long p = positionMs + (playing ? System.currentTimeMillis() - at : 0) + offsetMs;
		return Math.max(0, p);
	}

	/** Index der aktuellen Zeile oder -1 (vor der ersten Zeile oder ohne Zeitangaben). */
	public static int lineIndex(long pos) {
		if (!synced) return -1;
		int idx = -1;
		for (int i = 0; i < TIMES.size(); i++) {
			if (TIMES.get(i)[0] <= pos) idx = i;
			else break;
		}
		return idx;
	}

	public static String line(int i) {
		return i >= 0 && i < TEXTS.size() ? TEXTS.get(i) : "";
	}

	/** Seit wann die Zeile i laeuft (ms), fuer das Einblenden. */
	public static long lineAge(int i, long pos) {
		return i >= 0 && i < TIMES.size() ? pos - TIMES.get(i)[0] : 0;
	}

	/** Startzeit der Zeile nach i (ms) oder -1. */
	public static long nextStart(int i) {
		return i + 1 >= 0 && i + 1 < TIMES.size() ? TIMES.get(i + 1)[0] : -1;
	}

	public static int count() {
		return TEXTS.size();
	}

	private LyricsData() {}
}
