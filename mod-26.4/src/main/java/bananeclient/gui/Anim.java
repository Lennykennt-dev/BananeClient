/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.gui;

/** Hilfen fuer bildratenunabhaengige, weiche Animationen. */
public final class Anim {
	/** Bewegt cur weich Richtung target (exponentielles Glaetten, unabhaengig von den FPS). */
	public static float approach(float cur, float target, float dt, float speed) {
		float next = cur + (target - cur) * (1f - (float) Math.exp(-dt * speed));
		return Math.abs(target - next) < 0.001f ? target : next;
	}

	public static float clamp01(float t) {
		return Math.max(0f, Math.min(1f, t));
	}

	public static float easeOut(float t) {
		t = clamp01(t);
		float u = 1f - t;
		return 1f - u * u * u;
	}

	public static float easeIn(float t) {
		t = clamp01(t);
		return t * t * t;
	}

	/** Sekunden seit einem System.nanoTime()-Zeitpunkt. */
	public static float since(long nanos) {
		return (System.nanoTime() - nanos) / 1_000_000_000f;
	}

	private Anim() {}
}
