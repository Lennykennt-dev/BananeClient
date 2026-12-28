/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Module;
import bananeclient.Setting;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.network.chat.Component;

/** Schleichen per Tastendruck an- und ausschalten (wie Toggle Sneak bei Lunar). */
public class ToggleSneakModule extends Module {
	private final Setting hint = add(Setting.bool("Hinweis anzeigen", true));
	private boolean sneaking;

	public ToggleSneakModule() {
		super("Toggle Sneak", "Schleich-Taste einmal drücken = Schleichen bleibt an", Category.GAMEPLAY);
	}

	private boolean hooked;

	/** Vor dem Spieler-Tick setzen, sonst wuerde das Loslassen der Taste kurz das Schleichen beenden. */
	private void hook() {
		if (hooked) return;
		hooked = true;
		ClientTickEvents.START_CLIENT_TICK.register(client -> startTick());
	}

	@Override
	public void onEnable() {
		hook();
	}

	@Override
	public void onTick() {
		hook(); // auch wenn das Modul schon beim Start an war
	}

	private void startTick() {
		if (!isEnabled() || mc.player == null) return;
		boolean pressed = false;
		while (mc.options.keyShift.consumeClick()) pressed = true;
		if (pressed && mc.screen == null) {
			sneaking = !sneaking;
			if (hint.bool()) mc.player.displayClientMessage(Component.literal("§e" + Lang.t(sneaking ? "Schleichen an" : "Schleichen aus")), true);
		}
		if (mc.player.getAbilities().flying || mc.player.isPassenger()) sneaking = false;
		if (sneaking) mc.options.keyShift.setDown(true);
	}

	@Override
	public void onDisable() {
		if (sneaking) mc.options.keyShift.setDown(false);
		sneaking = false;
	}
}
