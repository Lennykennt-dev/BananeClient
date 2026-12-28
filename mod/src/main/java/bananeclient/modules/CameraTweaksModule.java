/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Config;
import bananeclient.Module;
import bananeclient.Setting;
import com.google.gson.JsonObject;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;

/**
 * Bildschirm-Effekte abschalten (wie "No Hurt Cam", "No Bobbing" und "FOV Changer" bei Lunar).
 * Nutzt nur die Minecraft-Einstellungen; die alten Werte kommen beim Ausschalten zurueck.
 */
public class CameraTweaksModule extends Module {
	private final Setting hurtCam = add(Setting.bool("Kein Wackeln bei Schaden", true));
	private final Setting bobbing = add(Setting.bool("Kein Kopfwippen beim Laufen", false));
	private final Setting sprintFov = add(Setting.bool("Kein Zoom beim Sprinten", true));
	private final Setting nausea = add(Setting.bool("Kein Übelkeit-Wabern", true));
	private final Setting darkness = add(Setting.bool("Kein Dunkelheit-Pulsieren", true));
	private final Setting lightning = add(Setting.bool("Kein Blitz-Flackern", true));
	private final Setting glint = add(Setting.number("Verzauberungs-Glanz (%)", 100, 0, 100, 5));
	private JsonObject originals;

	public CameraTweaksModule() {
		super("Kamera-Effekte", "Wackeln bei Schaden, Kopfwippen, Sprint-Zoom und Bildeffekte abschalten", Category.GAMEPLAY);
	}

	private static <T> void set(OptionInstance<T> opt, T value) {
		try {
			if (!opt.get().equals(value)) opt.set(value);
		} catch (Exception ignored) {
			// Wert nicht erlaubt: unveraendert lassen
		}
	}

	private double orig(String k, double fallback) {
		try { return originals.get(k).getAsDouble(); } catch (Exception e) { return fallback; }
	}

	private boolean origBool(String k, boolean fallback) {
		try { return originals.get(k).getAsBoolean(); } catch (Exception e) { return fallback; }
	}

	@Override
	public void onEnable() {
		Options o = mc.options;
		if (o == null) return;
		if (originals == null) {
			originals = new JsonObject();
			originals.addProperty("damageTilt", o.damageTiltStrength().get());
			originals.addProperty("bob", o.bobView().get());
			originals.addProperty("fovEffect", o.fovEffectScale().get());
			originals.addProperty("screenEffect", o.screenEffectScale().get());
			originals.addProperty("darkness", o.darknessEffectScale().get());
			originals.addProperty("lightning", o.hideLightningFlash().get());
			originals.addProperty("glint", o.glintStrength().get());
			Config.save();
		}
		apply();
	}

	@Override
	public void onSettingChanged() {
		if (isEnabled() && originals != null) apply();
	}

	private void apply() {
		Options o = mc.options;
		set(o.damageTiltStrength(), hurtCam.bool() ? 0.0 : orig("damageTilt", 1.0));
		set(o.bobView(), bobbing.bool() ? Boolean.FALSE : (Boolean) origBool("bob", true));
		set(o.fovEffectScale(), sprintFov.bool() ? 0.0 : orig("fovEffect", 1.0));
		set(o.screenEffectScale(), nausea.bool() ? 0.0 : orig("screenEffect", 1.0));
		set(o.darknessEffectScale(), darkness.bool() ? 0.0 : orig("darkness", 1.0));
		set(o.hideLightningFlash(), lightning.bool() ? Boolean.TRUE : (Boolean) origBool("lightning", false));
		set(o.glintStrength(), glint.num() / 100.0);
	}

	@Override
	public void onDisable() {
		if (originals == null || mc.options == null) return;
		Options o = mc.options;
		set(o.damageTiltStrength(), orig("damageTilt", 1.0));
		set(o.bobView(), (Boolean) origBool("bob", true));
		set(o.fovEffectScale(), orig("fovEffect", 1.0));
		set(o.screenEffectScale(), orig("screenEffect", 1.0));
		set(o.darknessEffectScale(), orig("darkness", 1.0));
		set(o.hideLightningFlash(), (Boolean) origBool("lightning", false));
		set(o.glintStrength(), orig("glint", 0.75));
		originals = null;
		Config.save();
	}

	@Override
	protected void saveExtra(JsonObject o) {
		if (originals != null) o.add("originals", originals);
	}

	@Override
	protected void loadExtra(JsonObject o) {
		if (o.has("originals") && o.get("originals").isJsonObject()) originals = o.getAsJsonObject("originals");
	}
}
