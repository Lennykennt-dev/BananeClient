/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.BananeClient;
import bananeclient.Module;
import bananeclient.Setting;

/** Zoom, solange die Zoom-Taste gehalten wird (Standard: C). Die FOV wird per Mixin geteilt. */
public class ZoomModule extends Module {
	private static ZoomModule instance;

	private final Setting strength = add(Setting.number("Zoomstärke", 4, 2, 10, 0.5));
	private final Setting smooth = add(Setting.bool("Weicher Zoom", true));
	private final Setting cinematic = add(Setting.bool("Kinokamera beim Zoom", true));

	private float current = 1f;
	private long lastFrame = System.nanoTime();
	private boolean zooming;
	private boolean oldSmoothCamera;

	public ZoomModule() {
		super("Zoom", "Taste halten zum Heranzoomen (Standard: C)", Category.GAMEPLAY);
		instance = this;
		defaultOn();
	}

	private boolean wantsZoom() {
		return isEnabled() && BananeClient.zoomKey != null && BananeClient.zoomKey.isDown() && mc.screen == null;
	}

	@Override
	public void onTick() {
		boolean want = wantsZoom();
		if (want && !zooming) {
			zooming = true;
			oldSmoothCamera = mc.options.smoothCamera;
			if (cinematic.bool()) mc.options.smoothCamera = true;
		} else if (!want && zooming) {
			zooming = false;
			mc.options.smoothCamera = oldSmoothCamera;
		}
	}

	@Override
	public void onDisable() {
		if (zooming) {
			zooming = false;
			mc.options.smoothCamera = oldSmoothCamera;
		}
		current = 1f;
	}

	/** Wird pro Frame vom GameRenderer-Mixin abgefragt. */
	public static float divisor() {
		ZoomModule z = instance;
		if (z == null) return 1f;
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - z.lastFrame) / 1_000_000_000f);
		z.lastFrame = now;
		float target = z.wantsZoom() ? (float) z.strength.num() : 1f;
		if (!z.smooth.bool()) {
			z.current = target;
		} else {
			float k = 1f - (float) Math.exp(-dt * 14f);
			z.current += (target - z.current) * k;
			if (Math.abs(z.current - target) < 0.005f) z.current = target;
		}
		return Math.max(1f, z.current);
	}
}
