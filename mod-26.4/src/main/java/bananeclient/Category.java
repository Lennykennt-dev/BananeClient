/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

public enum Category {
	HUD("HUD"),
	INFO("Info"),
	GAMEPLAY("Gameplay"),
	PERFORMANCE("Performance");

	public final String label;

	Category(String label) {
		this.label = label;
	}
}
