/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

/**
 * Bewegungen im Menue: praezise und mechanisch. Nur lineare Uebergaenge oder die leichte Standardkurve
 * cubic-bezier(0.4, 0, 0.2, 1), Dauer 180-260 ms. Kein Nachfedern, kein Ueberschwingen, keine weiche Skalierung.
 */
public final class Anim {
	/** Standard-Dauer fuer Hover, Schalter und Marker. */
	public static final float FAST = 0.18f;
	/** Standard-Dauer fuer Fenster und Listen. */
	public static final float SLOW = 0.24f;

	/** cubic-bezier(0.4, 0, 0.2, 1) fuer t in 0..1 (Newton-Verfahren, wie im Browser). */
	public static float ease(float t) {
		t = clamp01(t);
		if (t == 0f || t == 1f) return t;
		final double x1 = 0.4, y1 = 0.0, x2 = 0.2, y2 = 1.0;
		double u = t;
		for (int i = 0; i < 8; i++) {
			double x = bez(u, x1, x2) - t;
			if (Math.abs(x) < 1e-5) break;
			double d = dbez(u, x1, x2);
			if (Math.abs(d) < 1e-6) break;
			u = Math.max(0, Math.min(1, u - x / d));
		}
		return (float) bez(u, y1, y2);
	}

	private static double bez(double u, double p1, double p2) {
		double v = 1 - u;
		return 3 * v * v * u * p1 + 3 * v * u * u * p2 + u * u * u;
	}

	private static double dbez(double u, double p1, double p2) {
		double v = 1 - u;
		return 3 * v * v * p1 + 6 * v * u * (p2 - p1) + 3 * u * u * (1 - p2);
	}

	/** Linear in fester Zeit von 0 nach 1 (oder zurueck): ein ganzer Wechsel dauert `seconds`. */
	public static float step(float cur, float target, float dt, float seconds) {
		float d = dt / seconds;
		return cur < target ? Math.min(target, cur + d) : Math.max(target, cur - d);
	}

	public static float clamp01(float t) {
		return Math.max(0f, Math.min(1f, t));
	}

	/** Sekunden seit einem System.nanoTime()-Zeitpunkt. */
	public static float since(long nanos) {
		return (System.nanoTime() - nanos) / 1_000_000_000f;
	}

	/** Uebergang eines Werts (z. B. Position) mit fester Dauer und der Standardkurve. */
	public static final class Tween {
		private final float duration;
		private float from, to, value;
		private long start;
		private boolean init;

		public Tween(float duration) {
			this.duration = duration;
		}

		/** Aktueller Wert; aendert sich das Ziel, startet ein neuer Uebergang vom aktuellen Wert aus. */
		public float get(float target) {
			if (!init) {
				init = true;
				from = to = value = target;
				start = System.nanoTime();
			} else if (target != to) {
				from = value;
				to = target;
				start = System.nanoTime();
			}
			value = from + (to - from) * ease(since(start) / duration);
			return value;
		}

		/** Sofort auf einen Wert springen (z. B. beim Ziehen der Scrollleiste). */
		public void snap(float v) {
			init = true;
			from = to = value = v;
		}
	}

	private Anim() {}
}
