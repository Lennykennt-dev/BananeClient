/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Setting;

/** Dauersprint beim Vorwaertslaufen (wie ToggleSprint bei Lunar/Badlion). */
public class ToggleSprintModule extends Module {
	private final Setting whileSneaking = add(Setting.bool("Auch beim Schleichen", false));

	public ToggleSprintModule() {
		super("Toggle Sprint", "Sprintet automatisch beim Vorwärtslaufen", Category.GAMEPLAY);
	}

	@Override
	public void onTick() {
		var p = mc.player;
		if (p == null || mc.gui.screen() != null) return;
		if (!mc.options.keyUp.isDown() || p.horizontalCollision || p.isUsingItem()) return;
		if (p.isShiftKeyDown() && !whileSneaking.bool()) return;
		if (p.getFoodData().getFoodLevel() <= 6 && !p.getAbilities().mayfly) return;
		if (!p.isSprinting()) p.setSprinting(true);
	}
}
