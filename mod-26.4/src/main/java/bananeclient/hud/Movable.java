/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Module;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Alles, was im HUD-Editor frei verschoben werden kann. */
public interface Movable {
	Module module();

	/** x, y, Breite, Hoehe in GUI-Pixeln */
	int[] rect(int sw, int sh);

	void drag(double dx, double dy, int sw, int sh);

	/** Vorschau im HUD-Editor zeichnen */
	void preview(GuiGraphicsExtractor g, int sw, int sh);

	/** Mausrad im Editor (z. B. Groesse aendern). */
	default void scroll(double amount) {}
}
