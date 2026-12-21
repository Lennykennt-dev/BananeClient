/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import java.util.ArrayDeque;
import java.util.Deque;
import org.lwjgl.glfw.GLFW;

/** Zaehlt Mausklicks der letzten Sekunde. Wird jeden Frame abgefragt. */
public final class Cps {
	private static final Deque<Long> LEFT = new ArrayDeque<>();
	private static final Deque<Long> RIGHT = new ArrayDeque<>();
	private static boolean leftDown, rightDown;

	public static void poll() {
		long window = GLFW.glfwGetCurrentContext();
		if (window == 0L) return;
		boolean l = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
		boolean r = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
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
