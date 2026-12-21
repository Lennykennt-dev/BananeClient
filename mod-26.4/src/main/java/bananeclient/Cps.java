/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;

/** Zaehlt Mausklicks der letzten Sekunde. Wird jeden Frame abgefragt. */
public final class Cps {
	private static final Deque<Long> LEFT = new ArrayDeque<>();
	private static final Deque<Long> RIGHT = new ArrayDeque<>();
	private static boolean leftDown, rightDown;

	public static void poll() {
		// Ab 26.3 laeuft die Eingabe ueber SDL statt GLFW: darum die Angriffs- und Benutzen-Taste abfragen
		Minecraft mc = Minecraft.getInstance();
		if (mc.options == null) return;
		boolean l = mc.options.keyAttack.isDown();
		boolean r = mc.options.keyUse.isDown();
		long now = System.currentTimeMillis();
		if (l && !leftDown) {
			LEFT.addLast(now);
			PvpStats.onLeftClick();
		}
		if (r && !rightDown) RIGHT.addLast(now);
		leftDown = l;
		rightDown = r;
		prune(LEFT, now);
		prune(RIGHT, now);
	}

	private static void prune(Deque<Long> q, long now) {
		while (!q.isEmpty() && now - q.peekFirst() > 1000L) q.pollFirst();
	}

	public static int left() { return LEFT.size(); }
	public static int right() { return RIGHT.size(); }

	private Cps() {}
}
