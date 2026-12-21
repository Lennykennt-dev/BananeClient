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

	/** Kann im HUD-Editor an Kanten/Ecke in die Laenge gezogen werden? */
	default boolean resizable() { return false; }

	/** Groesse aendern: edge 1 = rechte Kante (Breite), 2 = untere Kante (Hoehe), 3 = Ecke (Groesse). mx/my = Mausposition. */
	default void resize(int edge, double mx, double my, int sw, int sh) {}
}
