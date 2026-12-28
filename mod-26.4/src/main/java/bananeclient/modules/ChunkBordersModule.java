/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.modules;

import bananeclient.Category;
import bananeclient.Module;
import bananeclient.Palette;
import bananeclient.Setting;

/** Chunk-Grenzen anzeigen (wie F3 + G, aber schöner und einstellbar). */
public class ChunkBordersModule extends Module {
	private static ChunkBordersModule instance;

	public final Setting color = add(Setting.choice("Farbe", Palette.THEME, Palette.NAMES));
	public final Setting height = add(Setting.number("Höhe über/unter dir", 12, 4, 32, 2));
	public final Setting grid = add(Setting.bool("Raster alle 4 Blöcke", true));

	public ChunkBordersModule() {
		super("Chunk-Grenzen", "Zeigt die Grenzen des Chunks, in dem du stehst", Category.GAMEPLAY);
		instance = this;
	}

	public static ChunkBordersModule get() {
		return instance != null && instance.isEnabled() ? instance : null;
	}
}
