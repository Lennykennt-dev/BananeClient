/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.BananeClient;
import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Eigener Himmel: Himmel fügst du im Launcher hinzu (Seite „Himmel“: Bilder, Panoramen, animierte GIFs, Vorlagen).
 * Der Launcher legt alle als kleine Zusatz-Mod ins Profil, gezeichnet werden sie von der Himmels-Mod Nuit
 * (bzw. FabricSkyBoxes in 1.20.1). Hier wählst du im Spiel, welcher Himmel zu sehen ist, ganz ohne Neuladen.
 */
public class CustomSkyModule extends Module {
	private static final String[] MANAGERS = {"me.flashyreese.mods.nuit.SkyboxManager", "io.github.amerebagatelle.fabricskyboxes.SkyboxManager"};

	private record Sky(String id, String name, String key, String dekoKey) {}

	private final List<Sky> skies = new ArrayList<>();
	private String launcherSelected = "";
	private final Setting sky;
	private final Setting deko = add(Setting.bool("Sonne, Mond & Sterne", true));
	/** Vom Launcher zuletzt gemeldete Auswahl (wechselt sie, übernimmt das Modul sie). */
	private String seenLauncherChoice = "";
	private String wantedId = "";
	private int timer;

	// Verbindung zur Himmels-Mod (per Reflection, damit der Client auch ohne sie startet)
	private Object manager;
	private boolean nuitApi, bridgeTried;
	private final Map<String, Object[]> cache = new HashMap<>();

	public CustomSkyModule() {
		super("Eigener Himmel", "Dein Himmel aus dem Launcher (Seite „Himmel“), auch animiert", Category.HUD);
		readList();
		String[] names = skies.isEmpty() ? new String[]{"Keiner (im Launcher hinzufügen)"} : skies.stream().map(Sky::name).toArray(String[]::new);
		int def = 0;
		for (int i = 0; i < skies.size(); i++) if (skies.get(i).id.equals(launcherSelected)) def = i;
		sky = add(Setting.choice("Himmel", def, names));
		seenLauncherChoice = launcherSelected;
		defaultOn();
		try {
			ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
		} catch (Throwable ignored) {
			// nur in Testumgebungen ohne Fabric
		}
	}

	private void readList() {
		try {
			Path file = FabricLoader.getInstance().getConfigDir().resolve("bananeclient-skies.json");
			if (!Files.exists(file)) return;
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			launcherSelected = root.has("selected") ? root.get("selected").getAsString() : "";
			JsonArray arr = root.getAsJsonArray("skies");
			for (JsonElement e : arr) {
				JsonObject o = e.getAsJsonObject();
				skies.add(new Sky(o.get("id").getAsString(), o.get("name").getAsString(), o.get("key").getAsString(), o.get("dekoKey").getAsString()));
			}
		} catch (Throwable e) {
			// Liste fehlt oder ist kaputt: Modul zeigt dann „Keiner“
			skies.clear();
		}
	}

	private Sky current() {
		if (skies.isEmpty()) return null;
		return skies.get(Math.min(sky.choice(), skies.size() - 1));
	}

	@Override
	protected void saveExtra(JsonObject o) {
		Sky s = current();
		if (s != null) o.addProperty("skyId", s.id);
		o.addProperty("launcherChoice", seenLauncherChoice);
	}

	@Override
	protected void loadExtra(JsonObject o) {
		String saved = o.has("skyId") ? o.get("skyId").getAsString() : "";
		String launcherBefore = o.has("launcherChoice") ? o.get("launcherChoice").getAsString() : "";
		// Im Launcher neu gewählt? Dann gilt das. Sonst die eigene Wahl aus dem Spiel behalten.
		wantedId = !launcherSelected.equals(launcherBefore) ? launcherSelected : saved;
		selectById(wantedId);
		seenLauncherChoice = launcherSelected;
	}

	private void selectById(String id) {
		for (int i = 0; i < skies.size(); i++) {
			if (skies.get(i).id.equals(id)) {
				for (int n = 0; n < skies.size() && sky.choice() != i; n++) sky.cycle(1);
				return;
			}
		}
	}

	@Override
	public void onSettingChanged() {
		apply();
	}

	@Override
	public void onEnable() {
		apply();
	}

	@Override
	public void onDisable() {
		apply();
	}

	/** Läuft auch bei ausgeschaltetem Modul: Nach dem Neuladen von Ressourcen sind wieder alle Himmel da. */
	private void tick() {
		if (++timer >= 10) {
			timer = 0;
			apply();
		}
	}

	private boolean bridge() {
		if (manager != null) return true;
		if (bridgeTried) return false;
		bridgeTried = true;
		for (String cn : MANAGERS) {
			try {
				Class<?> c = Class.forName(cn);
				manager = c.getMethod("getInstance").invoke(null);
				nuitApi = cn.startsWith("me.");
				return true;
			} catch (Throwable ignored) {
				// Himmels-Mod nicht da oder andere Version
			}
		}
		return false;
	}

	@SuppressWarnings("unchecked")
	private Map<Object, Object> skyboxMap() throws Exception {
		Method m = manager.getClass().getMethod(nuitApi ? "getSkyboxes" : "getSkyboxMap");
		return (Map<Object, Object>) m.invoke(manager);
	}

	private static Method find(Class<?> c, String name, Object... args) {
		for (Method m : c.getMethods()) {
			if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
			Class<?>[] p = m.getParameterTypes();
			boolean fits = true;
			for (int i = 0; i < p.length; i++) if (!p[i].isInstance(args[i]) || p[i] == JsonObject.class) fits = false;
			if (fits) return m;
		}
		return null;
	}

	private void remove(Object key, Object skybox) throws Exception {
		if (nuitApi) {
			Method m = find(manager.getClass(), "removeSkybox", key);
			if (m != null) m.invoke(manager, key);
		} else {
			skyboxMap().remove(key);
			Object active = manager.getClass().getMethod("getActiveSkyboxes").invoke(manager);
			if (active instanceof List<?> list) list.remove(skybox);
		}
	}

	private void addBack(Object key, Object skybox) throws Exception {
		Method m = find(manager.getClass(), "addSkybox", key, skybox);
		if (m != null) m.invoke(manager, key, skybox);
	}

	/** Nur den gewählten Himmel (und auf Wunsch Sonne/Mond/Sterne) aktiv lassen, die anderen ausblenden. */
	private void apply() {
		if (skies.isEmpty() || !bridge()) return;
		try {
			Set<String> ours = new HashSet<>();
			for (Sky s : skies) {
				ours.add(s.key);
				ours.add(s.dekoKey);
			}
			Set<String> wanted = new HashSet<>();
			Sky cur = current();
			if (isEnabled() && cur != null) {
				wanted.add(cur.key);
				if (deko.bool()) wanted.add(cur.dekoKey);
			}
			Map<Object, Object> map = skyboxMap();
			Set<String> present = new HashSet<>();
			for (Map.Entry<Object, Object> e : new ArrayList<>(map.entrySet())) {
				String k = String.valueOf(e.getKey());
				if (!ours.contains(k)) continue;
				cache.put(k, new Object[]{e.getKey(), e.getValue()});
				if (wanted.contains(k)) present.add(k);
				else remove(e.getKey(), e.getValue());
			}
			for (String k : wanted) {
				Object[] c = cache.get(k);
				if (!present.contains(k) && c != null) addBack(c[0], c[1]);
			}
		} catch (Throwable t) {
			BananeClient.LOG.debug("Himmel konnte nicht umgeschaltet werden", t);
		}
	}
}
