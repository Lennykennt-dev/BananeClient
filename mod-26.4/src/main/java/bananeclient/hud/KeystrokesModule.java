/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Category;
import bananeclient.Cps;
import bananeclient.Palette;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class KeystrokesModule extends HudModule {
	private final Setting showMouse = add(Setting.bool("Maustasten", true));
	private final Setting showCps = add(Setting.bool("CPS in Maustasten", true));
	private final Setting showSpace = add(Setting.bool("Leertaste", true));
	private final Setting pressColor = add(Setting.choice("Farbe gedrückt", 0, Palette.NAMES));

	public KeystrokesModule(double x, double y) {
		super("Keystrokes", "Zeigt WASD, Maustasten und Leertaste", Category.HUD, x, y);
	}

	@Override
	protected int[] measure(boolean editor) {
		int height = 42;
		if (showMouse.bool()) height += 22;
		if (showSpace.bool()) height += 14;
		return new int[]{70, height};
	}

	private void key(GuiGraphicsExtractor g, String label, int x, int y, int bw, int bh, boolean down) {
		int pressed = Palette.withAlpha(Palette.get(pressColor.choice(), 0), 0xD0);
		g.fill(x, y, x + bw, y + bh, down ? pressed : 0x99000000);
		int tc = down ? 0xFF111111 : 0xFFFFFFFF;
		g.text(mc.font, label, x + (bw - mc.font.width(label)) / 2, y + (bh - 8) / 2, tc, false);
	}

	@Override
	protected void render(GuiGraphicsExtractor g, boolean editor) {
		var o = mc.options;
		key(g, "W", 24, 0, 22, 20, o.keyUp.isDown());
		key(g, "A", 0, 22, 22, 20, o.keyLeft.isDown());
		key(g, "S", 24, 22, 22, 20, o.keyDown.isDown());
		key(g, "D", 48, 22, 22, 20, o.keyRight.isDown());
		int y = 44;
		if (showMouse.bool()) {
			boolean cps = showCps.bool();
			key(g, cps ? Cps.left() + " CPS" : "LMB", 0, y, 34, 20, o.keyAttack.isDown());
			key(g, cps ? Cps.right() + " CPS" : "RMB", 36, y, 34, 20, o.keyUse.isDown());
			y += 22;
		}
		if (showSpace.bool()) {
			boolean down = o.keyJump.isDown();
			int pressed = Palette.withAlpha(Palette.get(pressColor.choice(), 0), 0xD0);
			g.fill(0, y, 70, y + 12, down ? pressed : 0x99000000);
			g.fill(20, y + 5, 50, y + 7, down ? 0xFF111111 : 0xFFFFFFFF);
		}
	}
}
