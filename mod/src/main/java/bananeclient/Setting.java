/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Locale;

/** Eine Einstellung eines Moduls: Schalter, Zahl (Schieberegler), Auswahlliste oder Knopf (Aktion). */
public final class Setting {
	public enum Type { BOOL, NUMBER, CHOICE, ACTION }

	public final String name;
	public final Type type;
	private final double min, max, step;
	private final String[] options;
	private final boolean defBool;
	private final double defNum;
	private final int defChoice;
	private boolean boolValue;
	private double numValue;
	private int choiceValue;
	private Runnable action;

	private Setting(String name, Type type, boolean b, double n, double min, double max, double step, int c, String[] options) {
		this.name = name;
		this.type = type;
		this.min = min;
		this.max = max;
		this.step = step;
		this.options = options;
		this.defBool = this.boolValue = b;
		this.defNum = this.numValue = n;
		this.defChoice = this.choiceValue = c;
	}

	public static Setting bool(String name, boolean def) {
		return new Setting(name, Type.BOOL, def, 0, 0, 0, 0, 0, null);
	}

	public static Setting number(String name, double def, double min, double max, double step) {
		return new Setting(name, Type.NUMBER, false, def, min, max, step, 0, null);
	}

	public static Setting choice(String name, int def, String... options) {
		return new Setting(name, Type.CHOICE, false, 0, 0, 0, 0, def, options);
	}

	/** Knopf, der etwas oeffnet oder ausfuehrt (wird nicht gespeichert). */
	public static Setting action(String name, Runnable run) {
		Setting s = new Setting(name, Type.ACTION, false, 0, 0, 0, 0, 0, null);
		s.action = run;
		return s;
	}

	public void run() {
		if (action != null) action.run();
	}

	public boolean bool() { return boolValue; }
	public double num() { return numValue; }
	public int choice() { return choiceValue; }
	public String[] options() { return options; }

	public void toggle() { boolValue = !boolValue; }

	public void cycle(int dir) {
		if (type == Type.CHOICE) {
			choiceValue = Math.floorMod(choiceValue + dir, options.length);
		} else if (type == Type.NUMBER) {
			setNum(numValue + dir * step);
		} else {
			toggle();
		}
	}

	public void setNum(double v) {
		double snapped = Math.round((v - min) / step) * step + min;
		snapped = Math.round(snapped * 1000.0) / 1000.0;
		numValue = Math.max(min, Math.min(max, snapped));
	}

	/** 0..1 Position des Schiebereglers */
	public double fraction() {
		return max <= min ? 0 : (numValue - min) / (max - min);
	}

	public void setFraction(double f) {
		setNum(min + Math.max(0, Math.min(1, f)) * (max - min));
	}

	public void reset() {
		boolValue = defBool;
		numValue = defNum;
		choiceValue = defChoice;
	}

	public String display() {
		return switch (type) {
			case BOOL -> Lang.t(boolValue ? "An" : "Aus");
			case NUMBER -> {
				String fmt = step >= 1 ? "%.0f" : (step >= 0.1 ? "%.1f" : "%.2f");
				yield String.format(Locale.ROOT, fmt, numValue);
			}
			case CHOICE -> Lang.t(options[choiceValue]);
			case ACTION -> Lang.t("Öffnen");
		};
	}

	public JsonElement save() {
		return switch (type) {
			case BOOL -> new JsonPrimitive(boolValue);
			case NUMBER -> new JsonPrimitive(numValue);
			case CHOICE -> new JsonPrimitive(choiceValue);
			case ACTION -> null;
		};
	}

	public void load(JsonElement e) {
		try {
			switch (type) {
				case BOOL -> boolValue = e.getAsBoolean();
				case NUMBER -> setNum(e.getAsDouble());
				case CHOICE -> {
					int i = e.getAsInt();
					if (i >= 0 && i < options.length) choiceValue = i;
				}
				case ACTION -> {}
			}
		} catch (Exception ignored) {
			// ungueltiger Wert in der Config: Standard behalten
		}
	}
}
