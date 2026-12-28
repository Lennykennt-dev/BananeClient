/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import com.google.gson.JsonObject;
import bananeclient.Category;
import bananeclient.Config;
import bananeclient.Module;
import bananeclient.Setting;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.ParticleStatus;

/**
 * Senkt rechenintensive Grafikoptionen. Die Originalwerte werden in der Config gesichert
 * und beim Ausschalten exakt wiederhergestellt (auch nach einem Neustart).
 */
public class FpsBoostModule extends Module {
	private final Setting profile = add(Setting.choice("Profil", 1, "Leicht", "Stark", "Maximal"));
	private final Setting unlockFps = add(Setting.bool("FPS-Limit aufheben", true));
	private JsonObject originals;

	public FpsBoostModule() {
		super("FPS Boost", "Senkt Grafikoptionen für mehr FPS", Category.PERFORMANCE);
	}

	@Override
	public void onEnable() {
		Options o = mc.options;
		if (o == null) return;
		if (originals == null) {
			originals = new JsonObject();
			originals.addProperty("renderDistance", o.renderDistance().get());
			originals.addProperty("simulationDistance", o.simulationDistance().get());
			originals.addProperty("particles", o.particles().get().name());
			originals.addProperty("entityShadows", o.entityShadows().get());
			originals.addProperty("clouds", o.cloudStatus().get().name());
			originals.addProperty("biomeBlend", o.biomeBlendRadius().get());
			originals.addProperty("entityDistance", o.entityDistanceScaling().get());
			originals.addProperty("vsync", o.enableVsync().get());
			originals.addProperty("fpsLimit", o.framerateLimit().get());
			originals.addProperty("graphics", o.graphicsMode().get().name());
			Config.save();
		}
		apply();
	}

	@Override
	public void onSettingChanged() {
		if (isEnabled() && originals != null) apply();
	}

	private int origInt(String k, int fallback) {
		try { return originals.get(k).getAsInt(); } catch (Exception e) { return fallback; }
	}

	private double origDouble(String k, double fallback) {
		try { return originals.get(k).getAsDouble(); } catch (Exception e) { return fallback; }
	}

	private boolean origBool(String k, boolean fallback) {
		try { return originals.get(k).getAsBoolean(); } catch (Exception e) { return fallback; }
	}

	private <E extends Enum<E>> E origEnum(OptionInstance<E> opt, String k) {
		E cur = opt.get();
		try {
			return Enum.valueOf(cur.getDeclaringClass(), originals.get(k).getAsString());
		} catch (Exception e) {
			return cur;
		}
	}

	private static <T> void set(OptionInstance<T> opt, T value) {
		try {
			if (!opt.get().equals(value)) opt.set(value);
		} catch (Exception ignored) {
			// Wert ausserhalb des erlaubten Bereichs: Option unveraendert lassen
		}
	}

	private void apply() {
		Options o = mc.options;
		int p = profile.choice();
		int rd = origInt("renderDistance", 12);
		int sd = origInt("simulationDistance", 12);
		set(o.renderDistance(), Math.max(2, Math.min(rd, p == 0 ? 12 : p == 1 ? 8 : 6)));
		set(o.simulationDistance(), Math.max(5, Math.min(sd, p == 0 ? 10 : p == 1 ? 8 : 5)));
		set(o.particles(), p == 0 ? ParticleStatus.DECREASED : ParticleStatus.MINIMAL);
		set(o.entityShadows(), false);
		set(o.cloudStatus(), p == 0 ? CloudStatus.FAST : CloudStatus.OFF);
		set(o.biomeBlendRadius(), p == 0 ? Math.min(origInt("biomeBlend", 2), 2) : 0);
		set(o.entityDistanceScaling(), p == 0 ? origDouble("entityDistance", 1.0) : Math.min(origDouble("entityDistance", 1.0), p == 1 ? 0.75 : 0.5));
		// 1.20.1: "Fabelhaft" kostet viel; im starken Profil schnelle Grafik (einfache Blaetter)
		GraphicsStatus gfx = origEnum(o.graphicsMode(), "graphics");
		set(o.graphicsMode(), p == 2 ? GraphicsStatus.FAST : gfx == GraphicsStatus.FABULOUS ? GraphicsStatus.FANCY : gfx);
		if (unlockFps.bool()) {
			set(o.enableVsync(), false);
			set(o.framerateLimit(), 260);
		} else {
			set(o.enableVsync(), origBool("vsync", true));
			set(o.framerateLimit(), origInt("fpsLimit", 120));
		}
	}

	@Override
	public void onDisable() {
		if (originals == null || mc.options == null) return;
		Options o = mc.options;
		set(o.renderDistance(), origInt("renderDistance", 12));
		set(o.simulationDistance(), origInt("simulationDistance", 12));
		set(o.particles(), origEnum(o.particles(), "particles"));
		set(o.entityShadows(), origBool("entityShadows", true));
		set(o.cloudStatus(), origEnum(o.cloudStatus(), "clouds"));
		set(o.biomeBlendRadius(), origInt("biomeBlend", 2));
		set(o.entityDistanceScaling(), origDouble("entityDistance", 1.0));
		set(o.enableVsync(), origBool("vsync", true));
		set(o.framerateLimit(), origInt("fpsLimit", 120));
		set(o.graphicsMode(), origEnum(o.graphicsMode(), "graphics"));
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
