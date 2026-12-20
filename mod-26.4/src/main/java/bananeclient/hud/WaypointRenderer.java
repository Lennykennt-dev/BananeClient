/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Palette;
import bananeclient.Waypoints;
import bananeclient.Waypoints.Waypoint;
import bananeclient.gui.Ui;
import bananeclient.modules.WaypointMarkerModule;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;

/**
 * Zeichnet Wegpunkte "in der Welt": Die Weltposition wird mit Kamera und Sichtfeld auf den Bildschirm
 * umgerechnet. So braucht es keinen eigenen Welt-Renderer und funktioniert mit jedem Grafikmodus.
 */
public final class WaypointRenderer {
	/** Aktuelles Sichtfeld der Welt (wird vom Mixin jedes Bild gesetzt, inklusive Zoom). */
	public static volatile float fov = 70f;

	private static double cx, cy, cz, fx, fy, fz, rx, rz, ux, uy, uz, tanHalf, aspect;
	private static int sw, sh;

	public static void render(GuiGraphicsExtractor g) {
		WaypointMarkerModule m = WaypointMarkerModule.get();
		Minecraft mc = Minecraft.getInstance();
		if (m == null || !m.isEnabled() || mc.player == null || mc.level == null) return;
		List<Waypoint> list = new ArrayList<>(Waypoints.shown());
		if (list.isEmpty()) return;

		Camera cam = mc.gameRenderer.mainCamera();
		Vec3 c = cam.position();
		setup(c.x, c.y, c.z, cam.yRot(), cam.xRot(), g.guiWidth(), g.guiHeight());

		double max = m.maxDistance.num();
		boolean outline = m.outline.bool();
		boolean namesAlways = m.labels.choice() == 0;
		float scale = (float) m.size.num();
		Font font = mc.font;

		// Beschriftungen von nah nach fern planen: verdeckte werden kompakt oder ruecken nach oben
		list.sort((a, b) -> Double.compare(Waypoints.dist(a), Waypoints.dist(b)));
		List<Label> labels = new ArrayList<>();
		List<float[]> taken = new ArrayList<>();
		for (Waypoint w : list) {
			double d = Waypoints.dist(w);
			if (d < 0 || (max < 10000 && d > max)) continue;
			double[] q = Waypoints.pos(w);
			double[] a = project(q[0], q[1] + (d < 48 ? 1.35 : 0.5), q[2]);
			if (a == null) {
				labels.add(new Label(w, d, q, Float.NaN, 0, false));
				continue;
			}
			boolean looking = Math.abs(a[0] - sw / 2.0) < 40 && Math.abs(a[1] - sh / 2.0) < 40;
			boolean full = namesAlways || looking;
			float x = (float) a[0], y = (float) a[1];
			float[] r = rect(font, w, x, y, scale, full);
			if (overlaps(r, taken) && full) {
				full = false;
				r = rect(font, w, x, y, scale, false);
			}
			for (int i = 0; i < 4 && overlaps(r, taken); i++) {
				y -= 17 * scale;
				r = rect(font, w, x, y, scale, full);
			}
			taken.add(r);
			labels.add(new Label(w, d, q, x, y, full));
		}

		// Zeichnen von fern nach nah, damit nahe Markierungen oben liegen
		for (int i = labels.size() - 1; i >= 0; i--) {
			Label l = labels.get(i);
			if (outline && l.dist < 48) drawBlock(g, l.pos[0] - 0.5, l.pos[1], l.pos[2] - 0.5, Palette.withAlpha(l.wp.argb(), 0xD0));
			if (Float.isNaN(l.x)) continue;
			// ganz nah wird die Beschriftung durchsichtig, damit sie nicht im Weg ist
			int alpha = l.dist < 2 ? 0x55 : l.dist < 4 ? 0x99 : 0xFF;
			label(g, font, l.wp, l.x, l.y, scale, alpha, l.full);
		}
	}

	private record Label(Waypoint wp, double dist, double[] pos, float x, float y, boolean full) {}

	private static String text(Waypoint w, boolean full) {
		String dist = Waypoints.distText(w);
		return full ? w.name + "  " + dist : dist;
	}

	private static int width(Font font, Waypoint w, boolean full) {
		return 11 + 4 + font.width(text(w, full)) + 4 + 2;
	}

	private static float[] rect(Font font, Waypoint w, float x, float y, float scale, boolean full) {
		float half = width(font, w, full) * scale / 2f;
		return new float[] {x - half, y - 15 * scale, x + half, y};
	}

	private static boolean overlaps(float[] r, List<float[]> taken) {
		for (float[] t : taken) {
			if (r[0] < t[2] && r[2] > t[0] && r[1] < t[3] && r[3] > t[1]) return true;
		}
		return false;
	}

	static void setup(double x, double y, double z, float yaw, float pitch, int width, int height) {
		cx = x;
		cy = y;
		cz = z;
		sw = width;
		sh = height;
		double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
		fx = -Math.sin(yr) * Math.cos(pr);
		fy = -Math.sin(pr);
		fz = Math.cos(yr) * Math.cos(pr);
		rx = -Math.cos(yr);
		rz = -Math.sin(yr);
		// oben = rechts x vorne
		ux = -rz * fy;
		uy = rz * fx - rx * fz;
		uz = rx * fy;
		tanHalf = Math.tan(Math.toRadians(Math.max(1f, Math.min(179f, fov))) / 2.0);
		aspect = (double) width / Math.max(1, height);
	}

	/** Bildschirmposition {x, y, Tiefe} oder null, wenn der Punkt hinter der Kamera liegt. */
	static double[] project(double x, double y, double z) {
		double dx = x - cx, dy = y - cy, dz = z - cz;
		double depth = dx * fx + dy * fy + dz * fz;
		if (depth < 0.05) return null;
		double px = (dx * rx + dz * rz) / (depth * tanHalf * aspect);
		double py = (dx * ux + dy * uy + dz * uz) / (depth * tanHalf);
		return new double[] {sw / 2.0 * (1 + px), sh / 2.0 * (1 - py), depth};
	}

	private static final int[][] EDGES = {{0, 1}, {1, 3}, {3, 2}, {2, 0}, {4, 5}, {5, 7}, {7, 6}, {6, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

	private static void drawBlock(GuiGraphicsExtractor g, double x, double y, double z, int color) {
		double[][] p = new double[8][];
		for (int i = 0; i < 8; i++) {
			p[i] = project(x + (i & 1), y + ((i >> 2) & 1), z + ((i >> 1) & 1));
			if (p[i] == null) return;
		}
		for (int[] e : EDGES) line(g, p[e[0]][0], p[e[0]][1], p[e[1]][0], p[e[1]][1], color);
	}

	private static void line(GuiGraphicsExtractor g, double x0, double y0, double x1, double y1, int color) {
		double dx = x1 - x0, dy = y1 - y0;
		int steps = (int) Math.min(900, Math.max(Math.abs(dx), Math.abs(dy)));
		if (steps <= 0) return;
		for (int i = 0; i <= steps; i++) {
			int x = (int) Math.round(x0 + dx * i / steps), y = (int) Math.round(y0 + dy * i / steps);
			if (x < -1 || y < -1 || x > sw || y > sh) continue;
			g.fill(x, y, x + 1, y + 1, color);
		}
	}

	private static void label(GuiGraphicsExtractor g, Font font, Waypoint w, float x, float y, float scale, int alpha, boolean withName) {
		String text = text(w, withName);
		int badge = 11, pad = 4;
		int width = width(font, w, withName);
		int height = 15;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		int left = -width / 2, top = -height;
		Ui.round(g, left, top, left + width, 0, Palette.withAlpha(0x201409, alpha * 0xB8 / 0xFF), 5);
		Ui.round(g, left + 2, top + 2, left + 2 + badge, top + 2 + badge, Palette.withAlpha(w.argb(), alpha), 4);
		String initial = w.death ? "✖" : w.initial();
		g.text(font, initial, left + 2 + (badge - font.width(initial)) / 2 + 1, top + 4, Palette.withAlpha(0x2C1C0E, alpha), false);
		g.text(font, text, left + 2 + badge + pad, top + 4, Palette.withAlpha(0xFFF6DC, alpha), false);
		// kleine Spitze unter der Beschriftung zeigt auf den Punkt
		g.fill(-1, 0, 2, 1, Palette.withAlpha(0x201409, alpha * 0xB8 / 0xFF));
		g.fill(0, 1, 1, 2, Palette.withAlpha(0x201409, alpha * 0xB8 / 0xFF));
		g.pose().popMatrix();
	}

	private WaypointRenderer() {}
}
