/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import bananeclient.Category;
import bananeclient.Lang;
import bananeclient.Palette;
import bananeclient.modules.DesignModule;
import bananeclient.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** HUD-Element mit Text. Der Supplier liefert den Wert; Zeilenumbrueche erzeugen mehrere Zeilen. */
public class TextModule extends HudModule {
	private final String label;
	private Supplier<String> supplier;
	private final Setting color = add(Setting.choice("Farbe", 0, Palette.NAMES));
	private final Setting labelColor = add(Setting.choice("Beschriftungsfarbe", Palette.BANANA, Palette.NAMES));
	private final Setting shadow = add(Setting.bool("Textschatten", true));
	private final Setting showLabel;
	private final Setting brackets = add(Setting.bool("Klammern", false));
	private final Setting bold = add(Setting.bool("Fett", false));
	private final Setting padding = add(Setting.number("Innenabstand", 4, 0, 12, 1));
	private final Setting lineHeight = add(Setting.number("Zeilenabstand", 10, 8, 18, 1));
	private List<String[]> cached = List.of();

	public TextModule(String name, String description, Category category, String label, Supplier<String> supplier, double x, double y) {
		super(name, description, category, x, y);
		this.label = label;
		this.supplier = supplier;
		this.showLabel = label != null ? add(Setting.bool("Beschriftung", true)) : null;
	}

	public TextModule supply(Supplier<String> s) {
		this.supplier = s;
		return this;
	}

	/** Liefert Zeilen als {Beschriftung, Wert}. */
	private List<String[]> lines(boolean editor) {
		String value;
		try {
			value = (mc.player == null || mc.level == null || supplier == null) ? null : supplier.get();
		} catch (Exception e) {
			value = null;
		}
		if (value == null || value.isEmpty()) {
			return editor ? List.<String[]>of(new String[]{"", "[" + Lang.t(name) + "]"}) : List.of();
		}
		boolean withLabel = label != null && showLabel != null && showLabel.bool();
		String[] parts = value.split("\n");
		List<String[]> out = new ArrayList<>(parts.length);
		for (int i = 0; i < parts.length; i++) {
			String pre = withLabel && i == 0 ? Lang.t(label) + ": " : "";
			String v = parts[i];
			if (brackets.bool() && i == 0) {
				out.add(new String[]{"[" + pre, v + "]"});
			} else {
				out.add(new String[]{pre, v});
			}
		}
		return out;
	}

	@Override
	protected int[] measure(boolean editor) {
		cached = lines(editor);
		if (cached.isEmpty()) return new int[]{0, 0};
		int maxW = 0;
		for (String[] l : cached) maxW = Math.max(maxW, mc.font.width(fmt(l[0])) + mc.font.width(fmt(l[1])));
		int pad = (int) padding.num();
		return new int[]{maxW + 2 * pad, top() + cached.size() * (int) lineHeight.num() + Math.max(1, pad - 3)};
	}

	private int top() {
		return Math.max(0, (int) padding.num() - 1);
	}

	private String fmt(String s) {
		return bold.bool() && !s.isEmpty() ? "\u00a7l" + s : s;
	}

	@Override
	protected void render(GuiGraphicsExtractor g, boolean editor) {
		for (int i = 0; i < cached.size(); i++) {
			String[] l = cached.get(i);
			int y = top() + i * (int) lineHeight.num();
			int x = (int) padding.num();
			if (!l[0].isEmpty()) {
				g.text(mc.font, fmt(l[0]), x, y, DesignModule.hudLabel(Palette.get(labelColor.choice(), i), i), shadow.bool());
				x += mc.font.width(fmt(l[0]));
			}
			g.text(mc.font, fmt(l[1]), x, y, DesignModule.hudText(Palette.get(color.choice(), i + 3), i + 3), shadow.bool());
		}
	}
}
