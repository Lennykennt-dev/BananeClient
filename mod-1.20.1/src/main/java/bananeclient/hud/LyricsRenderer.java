/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.LyricsData;
import bananeclient.Palette;
import bananeclient.gui.Anim;
import bananeclient.modules.LyricsModule;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/**
 * Songtext schön und flüssig anzeigen:
 * - Zeilenwechsel gleitet: die alte Zeile schiebt sich nach oben weg, die neue kommt von unten (Standardkurve, 320 ms).
 * - Karaoke: Der gesungene Teil der Zeile füllt sich Buchstabe für Buchstabe in der Akzentfarbe.
 * - Alles hängt an der Kamera (jedes Bild neu berechnet) und folgt dem Blick weich gedämpft, darum ruckelt nichts.
 * - Die Uhr läuft gleichmäßig weiter und wird nur sanft an die Meldungen des Launchers angeglichen.
 */
public final class LyricsRenderer {
	private static final float SWITCH = 0.32f;
	private static final int WRAP = 230;

	private static int shownIdx = Integer.MIN_VALUE;
	private static String prevText = "", curText = "";
	private static long switchedAt;
	private static float yawSmooth = Float.NaN;
	private static float visible;
	private static long lastFrame = System.nanoTime();
	private static double clock = -1;
	private static long clockAt;

	/** Gleichmäßige Liedposition: eigene Uhr, die nur sanft nachgeführt wird (springt nur bei großen Abweichungen). */
	private static long smoothPosition(long reported) {
		long now = System.currentTimeMillis();
		if (clock < 0 || Math.abs(reported - (clock + (LyricsData.playing ? now - clockAt : 0))) > 1500) {
			clock = reported;
		} else {
			double running = clock + (LyricsData.playing ? now - clockAt : 0);
			clock = running + (reported - running) * 0.08;
		}
		clockAt = now;
		return Math.max(0, Math.round(clock));
	}

	private static List<String> wrap(Font font, String text) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String test = line.length() == 0 ? word : line + " " + word;
			if (font.width(test) > WRAP && line.length() > 0) {
				out.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(test);
			}
		}
		if (line.length() > 0) out.add(line.toString());
		if (out.isEmpty()) out.add("");
		return out;
	}

	private static int alpha(int argb, float a) {
		return Palette.withAlpha(argb, Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, a))));
	}

	public static void render(GuiGraphics g, Minecraft mc, LyricsModule m, Vec3 camPos) {
		LyricsData.poll();
		long nowNs = System.nanoTime();
		float dt = Math.min(0.1f, (nowNs - lastFrame) / 1_000_000_000f);
		lastFrame = nowNs;
		boolean active = LyricsData.active();
		// ganze Anzeige weich ein- und ausblenden (Lied startet/endet)
		visible = Anim.step(visible, active ? 1f : 0f, dt, 0.35f);
		if (visible <= 0.01f) {
			shownIdx = Integer.MIN_VALUE;
			return;
		}

		long pos = smoothPosition(LyricsData.position(0)) + Math.round(m.offset.num() * 1000);
		boolean synced = LyricsData.synced && LyricsData.count() > 0;
		int idx = synced ? LyricsData.lineIndex(pos) : -1;
		String now = synced ? (idx < 0 ? "♪" : LyricsData.line(idx)) : "♪ " + LyricsData.title;
		if (now.isBlank()) now = "♪";
		if (idx != shownIdx) {
			prevText = curText;
			curText = now;
			shownIdx = idx;
			switchedAt = System.nanoTime();
		}
		float t = Anim.ease(Anim.since(switchedAt) / SWITCH);
		// Fortschritt in der Zeile (für Karaoke): von Zeilenstart bis zum Start der nächsten Zeile
		float progress = 1f;
		if (synced && idx >= 0 && m.karaoke.bool()) {
			long start = pos - LyricsData.lineAge(idx, pos);
			long nextStart = LyricsData.nextStart(idx);
			long end = nextStart > start ? nextStart : start + 4000;
			progress = Math.max(0f, Math.min(1f, (pos - start) / (float) Math.max(1, Math.min(end - start, 8000))));
		}
		String next = m.next.bool() && synced ? LyricsData.line(idx + 1) : "";
		String head = m.showTitle.bool() ? (LyricsData.playing ? "♪ " : "❚❚ ") + LyricsData.title + (LyricsData.artist.isEmpty() ? "" : "  ·  " + LyricsData.artist) : "";

		Font font = mc.font;
		float size = (float) m.size.num();
		int accent = Palette.get(m.color.choice(), 0);

		if (m.mode.choice() == 2) {
			block(g, font, g.guiWidth() / 2f, g.guiHeight() - 78, size, head, next, accent, progress, t, m.background.bool());
			return;
		}
		// Blickrichtung weich verfolgen (Halbwertszeit ca. 0,25 s), damit der Text nicht am Fadenkreuz klebt
		Camera cam = mc.gameRenderer.getMainCamera();
		float camYaw = cam.getYRot();
		if (Float.isNaN(yawSmooth)) yawSmooth = camYaw;
		float diff = ((camYaw - yawSmooth) % 360f + 540f) % 360f - 180f;
		yawSmooth += diff * (1f - (float) Math.exp(-dt * 2.8f));
		double time = System.currentTimeMillis() / 1000.0;
		double r = m.radius.num();
		int copies = m.mode.choice() == 1 ? (int) m.copies.num() : 1;
		for (int i = 0; i < copies; i++) {
			double ang;
			if (m.mode.choice() == 1) {
				// rundherum: gleichmäßig verteilt, dreht sich langsam
				ang = Math.toRadians(yawSmooth) + time * 0.25 * m.speed.num() + i * (Math.PI * 2 / copies);
			} else {
				// vor dir: leicht hin und her schwebend
				ang = Math.toRadians(yawSmooth + Math.sin(time * 0.45) * 10.0 * m.speed.num());
			}
			double x = camPos.x - Math.sin(ang) * r;
			double z = camPos.z + Math.cos(ang) * r;
			double y = camPos.y + 0.25 + Math.sin(time * 0.8 + i * 1.7) * 0.08;
			double[] a = WaypointRenderer.project(x, y, z);
			if (a == null) continue;
			float scale = (float) (size * 3.0 / Math.max(1.0, a[2]));
			block(g, font, (float) a[0], (float) a[1], scale, head, next, accent, progress, t, m.background.bool());
		}
	}

	/** Ein Textblock: Titel (klein), aktuelle Zeile (Karaoke) mit Übergang, nächste Zeile (leise). */
	private static void block(GuiGraphics g, Font font, float x, float y, float scale, String head, String next, int accent, float progress, float t, boolean panel) {
		scale = Math.max(0.35f, Math.min(4f, scale));
		float fade = visible;
		List<String> cur = wrap(font, curText);
		List<String> prev = wrap(font, prevText);
		int lh = 11;
		int curH = cur.size() * lh;
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		int width = 0;
		for (String s : cur) width = Math.max(width, font.width(s));
		if (panel) {
			int pw = Math.max(width, Math.max(head.isEmpty() ? 0 : (int) (font.width(head) * 0.75f), next.isEmpty() ? 0 : (int) (font.width(next) * 0.85f))) + 16;
			int top = head.isEmpty() ? -6 : -16;
			int bottom = curH + (next.isEmpty() ? 4 : 14);
			g.fill(-pw / 2, top, pw / 2, bottom, alpha(0x70101014, fade));
			g.fill(-pw / 2, top, -pw / 2 + 2, bottom, alpha(0xFF000000 | (accent & 0xFFFFFF), fade));
		}
		// Titel klein und gedämpft
		if (!head.isEmpty()) {
			g.pose().pushPose();
			g.pose().translate(0f, -13f, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, head, -font.width(head) / 2, 0, alpha(0xFFBFBFC8, fade), true);
			g.pose().popPose();
		}
		// alte Zeile gleitet nach oben weg
		if (t < 1f && !prevText.isEmpty()) {
			float a = (1f - t) * fade;
			float off = -8f * t;
			for (int i = 0; i < prev.size(); i++) {
				String s = prev.get(i);
				if (a > 0.04f) g.drawString(font, s, -font.width(s) / 2, Math.round(off + i * lh), alpha(0xFFFFFFFF, a), true);
			}
		}
		// neue Zeile kommt von unten, Karaoke-Füllung von links nach rechts
		float a = t * fade;
		int off = Math.round(8f * (1f - t));
		int total = 0;
		for (String s : cur) total += s.length();
		float sung = progress * total;
		int done = 0;
		for (int i = 0; i < cur.size(); i++) {
			String s = cur.get(i);
			int x0 = -font.width(s) / 2;
			int yy = off + i * lh;
			int full = (int) Math.max(0, Math.min(s.length(), Math.floor(sung - done)));
			String left = s.substring(0, full), right = s.substring(full);
			if (a > 0.04f) {
				if (!left.isEmpty()) g.drawString(font, left, x0, yy, alpha(0xFF000000 | (accent & 0xFFFFFF), a), true);
				if (!right.isEmpty()) {
					int rx = x0 + font.width(left);
					// der Buchstabe, der gerade gesungen wird, blendet weich in die Akzentfarbe
					float part = (float) (sung - done - full);
					if (part > 0f && full < s.length()) {
						String ch = right.substring(0, 1);
						g.drawString(font, ch, rx, yy, alpha(Palette.lerp(0xFFFFFFFF, 0xFF000000 | (accent & 0xFFFFFF), part), a), true);
						rx += font.width(ch);
						right = right.substring(1);
					}
					if (!right.isEmpty()) g.drawString(font, right, rx, yy, alpha(0xFFF2F2F2, a), true);
				}
			}
			done += s.length();
		}
		// nächste Zeile leise darunter
		if (!next.isEmpty()) {
			g.pose().pushPose();
			g.pose().translate(0f, curH + 3f, 0);
			g.pose().scale(0.85f, 0.85f, 1);
			String n = font.plainSubstrByWidth(next, WRAP);
			g.drawString(font, n, -font.width(n) / 2, 0, alpha(0x9AFFFFFF, fade * t), true);
			g.pose().popPose();
		}
		g.pose().popPose();
	}

	private LyricsRenderer() {}
}
