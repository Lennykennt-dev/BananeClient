/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.mojang.blaze3d.platform.InputConstants;
import bananeclient.gui.ClientGui;
import bananeclient.modules.EffectStatusModule;
import bananeclient.modules.FreecamModule;
import bananeclient.gui.WaypointEditScreen;
import bananeclient.gui.WaypointListScreen;
import bananeclient.gui.HudEditorScreen;
import bananeclient.hud.CrosshairModule;
import bananeclient.hud.VanillaMovable;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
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

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		guiKey = key("key.bananeclient.gui", InputConstants.KEY_RSHIFT, category);
		zoomKey = key("key.bananeclient.zoom", InputConstants.KEY_C, category);
		waypointAddKey = key("key.bananeclient.wp_add", InputConstants.KEY_B, category);
		waypointListKey = key("key.bananeclient.wp_list", InputConstants.KEY_N, category);
		freecamKey = key("key.bananeclient.freecam", InputConstants.KEY_F4, category);
		freelookKey = key("key.bananeclient.freelook", InputConstants.KEY_LALT, category);

		ClientLifecycleEvents.CLIENT_STARTED.register(client -> ModuleManager.start());
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			ModuleManager.stop();
			Config.save();
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Badges.tick();
			while (guiKey.consumeClick()) {
				if (client.gui.screen() == null && client.player != null) client.gui.setScreen(new ClientGui());
			}
			while (waypointAddKey.consumeClick()) {
				if (client.gui.screen() == null && client.player != null) client.gui.setScreen(new WaypointEditScreen(null, Waypoints.draft(), true));
			}
			while (waypointListKey.consumeClick()) {
				if (client.gui.screen() == null && client.player != null) client.gui.setScreen(new WaypointListScreen(null));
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

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(MOD_ID, "hud"), HudRenderer::render);

		wrapVanilla(VanillaHudElements.BOSS_BAR, VanillaMovable.Kind.BOSSBAR);
		wrapVanilla(VanillaHudElements.SCOREBOARD, VanillaMovable.Kind.SCOREBOARD);
		wrapVanilla(VanillaHudElements.MOB_EFFECTS, VanillaMovable.Kind.EFFECTS);
		wrapVanilla(VanillaHudElements.OVERLAY_MESSAGE, VanillaMovable.Kind.ACTIONBAR);
		wrapVanilla(VanillaHudElements.TITLE_AND_SUBTITLE, VanillaMovable.Kind.TITLE);

		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> new Wrapped(original) {
			@Override
			public void extractRenderState(GuiGraphicsExtractor g) {
				Minecraft mc = Minecraft.getInstance();
				if (crosshair != null && crosshair.isEnabled() && mc.options.getCameraType().isFirstPerson()
						&& !(mc.gui.screen() instanceof HudEditorScreen)) {
					crosshair.render(g);
				} else {
					original.extractRenderState(g);
				}
			}
		});

		LOG.info("Banana Client loaded: {} modules (language: {})", ModuleManager.all().size(), Lang.english() ? "en" : "de");
	}

	private static KeyMapping key(String id, int code, KeyMapping.Category category) {
		// Ab 26.3 sind Tastencodes SDL-Scancodes, darum nur die Konstanten aus InputConstants verwenden
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(id, code, category));
	}

	/** Haelt das Vanilla-Element und gibt auch dessen update() weiter (ab 26.4 Teil von HudElement). */
	private abstract static class Wrapped implements HudElement {
		protected final HudElement original;

		Wrapped(HudElement original) {
			this.original = original;
		}

		@Override
		public void update(DeltaTracker deltaTracker) {
			original.update(deltaTracker);
		}
	}

	private static void wrapVanilla(Identifier id, VanillaMovable.Kind kind) {
		HudElementRegistry.replaceElement(id, original -> new Wrapped(original) {
			@Override
			public void extractRenderState(GuiGraphicsExtractor g) {
				renderMoved(VANILLA[kind.ordinal()], original, g);
			}
		});
	}

	private static void renderMoved(VanillaMovable m, HudElement original, GuiGraphicsExtractor g) {
		if (m == null || !m.isEnabled()) {
			original.extractRenderState(g);
			extra(m, g);
			return;
		}
		// Im Editor zeigt der Editor eine Vorschau an
		if (m.hidden() || Minecraft.getInstance().gui.screen() instanceof HudEditorScreen) return;
		float[] p = m.pivot(g.guiWidth(), g.guiHeight());
		float s = m.scaleValue();
		g.pose().pushMatrix();
		g.pose().translate(p[0] + m.offsetX(), p[1] + m.offsetY());
		g.pose().scale(s, s);
		g.pose().translate(-p[0], -p[1]);
		original.extractRenderState(g);
		extra(m, g);
		g.pose().popMatrix();
	}

	/** Eigene Zusaetze direkt nach einem Vanilla-Element, in derselben Verschiebung (z. B. Effekt-Restzeiten). */
	private static void extra(VanillaMovable m, GuiGraphicsExtractor g) {
		if (m != null && m.kind == VanillaMovable.Kind.EFFECTS) EffectStatusModule.render(g);
	}
}
