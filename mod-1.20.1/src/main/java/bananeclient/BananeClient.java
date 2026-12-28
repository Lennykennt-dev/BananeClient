/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.mojang.blaze3d.platform.InputConstants;
import bananeclient.gui.ClientGui;
import bananeclient.modules.FreecamModule;
import bananeclient.gui.WaypointEditScreen;
import bananeclient.gui.WaypointListScreen;
import bananeclient.gui.HudEditorScreen;
import bananeclient.hud.CrosshairModule;
import bananeclient.hud.VanillaMovable;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import bananeclient.modules.FoodInfoModule;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BananeClient implements ClientModInitializer {
	public static final String MOD_ID = "bananeclient";
	/** Minecraft-Version, in der die Mod gerade laeuft (fuer die Anzeige im Menue). */
	public static final String MC_VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft")
			.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
	public static final Logger LOG = LoggerFactory.getLogger("Banana Client");

	public static KeyMapping guiKey, zoomKey, waypointAddKey, waypointListKey, freecamKey, freelookKey;

	private static final VanillaMovable[] VANILLA = new VanillaMovable[VanillaMovable.Kind.values().length];
	private static CrosshairModule crosshair;

	@Override
	public void onInitializeClient() {
		Lang.load();
		Modules.registerAll();
		Config.load();
		if (FreecamModule.get() != null) FreecamModule.get().resetAfterLoad();

		for (Module m : ModuleManager.all()) {
			if (m instanceof VanillaMovable v) VANILLA[v.kind.ordinal()] = v;
			if (m instanceof CrosshairModule c) crosshair = c;
		}

		String category = "key.categories.bananeclient";
		guiKey = key("key.bananeclient.gui", GLFW.GLFW_KEY_RIGHT_SHIFT, category);
		zoomKey = key("key.bananeclient.zoom", GLFW.GLFW_KEY_C, category);
		waypointAddKey = key("key.bananeclient.wp_add", GLFW.GLFW_KEY_B, category);
		waypointListKey = key("key.bananeclient.wp_list", GLFW.GLFW_KEY_N, category);
		freecamKey = key("key.bananeclient.freecam", GLFW.GLFW_KEY_F4, category);
		freelookKey = key("key.bananeclient.freelook", GLFW.GLFW_KEY_LEFT_ALT, category);

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> ModuleManager.start());
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			ModuleManager.stop();
			Config.save();
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Badges.tick();
			while (guiKey.consumeClick()) {
				if (client.screen == null && client.player != null) client.setScreen(new ClientGui());
			}
			while (waypointAddKey.consumeClick()) {
				if (client.screen == null && client.player != null) client.setScreen(new WaypointEditScreen(null, Waypoints.draft(), true));
			}
			while (waypointListKey.consumeClick()) {
				if (client.screen == null && client.player != null) client.setScreen(new WaypointListScreen(null));
			}
			while (freecamKey.consumeClick()) {
				if (client.player != null && FreecamModule.get() != null) {
					FreecamModule.get().toggle();
					Config.save();
				}
			}
			Waypoints.tick();
			ModuleManager.tick();
		});

		WaypointCommand.register();

		// 1.20.1: eigenes HUD nach dem Vanilla-HUD; Vanilla-Elemente verschiebt der GuiMixin
		HudRenderCallback.EVENT.register((g, tickDelta) -> HudRenderer.render(g));
		ItemTooltipCallback.EVENT.register((stack, flag, lines) -> FoodInfoModule.addTooltip(stack, lines));

		LOG.info("Banana Client loaded: {} modules (language: {})", ModuleManager.all().size(), Lang.english() ? "en" : "de");
	}

	private static KeyMapping key(String id, int code, String category) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping(id, InputConstants.Type.KEYSYM, code, category));
	}

	/** Vanilla-Element dieser Art (fuer den GuiMixin), oder null. */
	public static VanillaMovable vanilla(VanillaMovable.Kind kind) {
		return VANILLA[kind.ordinal()];
	}

	/** Eigenes Fadenkreuz statt Vanilla? */
	public static boolean customCrosshair() {
		Minecraft mc = Minecraft.getInstance();
		return crosshair != null && crosshair.isEnabled() && mc.options.getCameraType().isFirstPerson()
				&& !(mc.screen instanceof HudEditorScreen);
	}

	public static void renderCrosshair(GuiGraphics g) {
		crosshair.render(g);
	}

	/**
	 * Vor dem Zeichnen eines Vanilla-Elements: verschieben/vergroessern. Gibt false zurueck,
	 * wenn das Element gar nicht gezeichnet werden soll (ausgeblendet oder Editor offen).
	 */
	public static boolean beginMoved(VanillaMovable.Kind kind, GuiGraphics g) {
		VanillaMovable m = VANILLA[kind.ordinal()];
		if (m == null || !m.isEnabled()) return true;
		if (m.hidden() || Minecraft.getInstance().screen instanceof HudEditorScreen) return false;
		float[] p = m.pivot(g.guiWidth(), g.guiHeight());
		float s = m.scaleValue();
		g.pose().pushPose();
		g.pose().translate(p[0] + m.offsetX(), p[1] + m.offsetY(), 0);
		g.pose().scale(s, s, 1);
		g.pose().translate(-p[0], -p[1], 0);
		return true;
	}

	/** Nach dem Zeichnen: Verschiebung zuruecknehmen (nur wenn beginMoved verschoben hat). */
	public static void endMoved(VanillaMovable.Kind kind, GuiGraphics g) {
		VanillaMovable m = VANILLA[kind.ordinal()];
		if (m == null || !m.isEnabled() || m.hidden() || Minecraft.getInstance().screen instanceof HudEditorScreen) return;
		g.pose().popPose();
	}
}
