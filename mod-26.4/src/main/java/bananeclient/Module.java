/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

public abstract class Module {
	protected static final Minecraft mc = Minecraft.getInstance();

	public final String name;
	public final String description;
	public final Category category;
	private final List<Setting> settings = new ArrayList<>();
	private boolean enabled;

	protected Module(String name, String description, Category category) {
		this.name = name;
		this.description = description;
		this.category = category;
	}

	public final Setting add(Setting s) {
		settings.add(s);
		return s;
	}

	public final List<Setting> settings() { return settings; }
	public final boolean isEnabled() { return enabled; }

	/** Standardmaessig aktiv (gilt nur, solange noch keine Config existiert). */
	public Module defaultOn() {
		enabled = true;
		return this;
	}

	public final void setEnabled(boolean value) {
		if (value == enabled) return;
		enabled = value;
		if (!ModuleManager.isStarted()) return;
		try {
			if (value) onEnable(); else onDisable();
		} catch (Exception e) {
			BananeClient.LOG.error("Fehler beim Umschalten von {}", name, e);
		}
	}

	public final void toggle() { setEnabled(!enabled); }

	public void onEnable() {}
	public void onDisable() {}
	public void onTick() {}
	/** Wird aufgerufen, nachdem eine Einstellung im Menue geaendert wurde. */
	public void onSettingChanged() {}
	/** Position/Extras auf Standard setzen (Einstellungen werden separat zurueckgesetzt). */
	public void resetExtra() {}

	public final void resetAll() {
		for (Setting s : settings) s.reset();
		resetExtra();
		onSettingChanged();
	}

	protected void saveExtra(JsonObject o) {}
	protected void loadExtra(JsonObject o) {}

	public final JsonObject save() {
		JsonObject o = new JsonObject();
		o.addProperty("enabled", enabled);
		JsonObject s = new JsonObject();
		for (Setting st : settings) if (st.type != Setting.Type.ACTION) s.add(st.name, st.save());
		o.add("settings", s);
		saveExtra(o);
		return o;
	}

	public final void load(JsonObject o) {
		try {
			if (o.has("enabled")) enabled = o.get("enabled").getAsBoolean();
			if (o.has("settings") && o.get("settings").isJsonObject()) {
				JsonObject s = o.getAsJsonObject("settings");
				for (Setting st : settings) {
					JsonElement e = s.get(st.name);
					if (e != null) st.load(e);
				}
			}
			loadExtra(o);
		} catch (Exception e) {
			BananeClient.LOG.warn("Config fuer {} ist fehlerhaft und wird ignoriert", name, e);
		}
	}
}
