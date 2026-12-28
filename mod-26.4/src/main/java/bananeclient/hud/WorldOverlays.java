/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient.hud;

import bananeclient.Palette;
import bananeclient.modules.ChunkBordersModule;
import bananeclient.modules.LightOverlayModule;
import bananeclient.modules.LyricsModule;
import bananeclient.modules.TntTimerModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Weitere Anzeigen "in der Welt" (gleiche Umrechnung wie bei den Wegpunkten):
 * Chunk-Grenzen, TNT-Countdown und Lichtlevel auf dem Boden.
 */
public final class WorldOverlays {
	private static final List<int[]> LIGHT = new ArrayList<>();
	private static long lightAt;
	private static BlockPos lightCenter;

	public static void render(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) return;
		ChunkBordersModule chunks = ChunkBordersModule.get();
		TntTimerModule tnt = TntTimerModule.get();
		LightOverlayModule light = LightOverlayModule.get();
		LyricsModule lyrics = LyricsModule.get();
		if (chunks == null && tnt == null && light == null && lyrics == null) return;

		Camera cam = mc.gameRenderer.mainCamera();
		Vec3 c = cam.position();
		WaypointRenderer.setup(c.x, c.y, c.z, cam.yRot(), cam.xRot(), g.guiWidth(), g.guiHeight());
		if (chunks != null) chunks(g, mc, chunks);
		if (light != null) light(g, mc, light);
		if (tnt != null) tnt(g, mc, tnt);
		if (lyrics != null) LyricsRenderer.render(g, mc, lyrics, c);
	}

	private static void chunks(GuiGraphicsExtractor g, Minecraft mc, ChunkBordersModule m) {
		BlockPos p = mc.player.blockPosition();
		int x0 = (p.getX() >> 4) << 4, z0 = (p.getZ() >> 4) << 4;
		int h = (int) m.height.num();
		int y0 = p.getY() - h, y1 = p.getY() + h;
		int strong = Palette.withAlpha(Palette.get(m.color.choice(), 0), 0xE0);
		int faint = Palette.withAlpha(Palette.get(m.color.choice(), 0), 0x60);
		// Ecken (kraeftig) und senkrechte Linien alle 4 Bloecke (schwach)
		for (int i = 0; i <= 16; i += m.grid.bool() ? 4 : 16) {
			int col = (i == 0 || i == 16) ? strong : faint;
			WaypointRenderer.edge(g, x0 + i, y0, z0, x0 + i, y1, z0, col);
			WaypointRenderer.edge(g, x0 + i, y0, z0 + 16, x0 + i, y1, z0 + 16, col);
			if (i != 0 && i != 16) {
				WaypointRenderer.edge(g, x0, y0, z0 + i, x0, y1, z0 + i, col);
				WaypointRenderer.edge(g, x0 + 16, y0, z0 + i, x0 + 16, y1, z0 + i, col);
			}
		}
		// Waagerechte Ringe alle 4 Bloecke, auf deiner Fusshoehe kraeftig
		int step = m.grid.bool() ? 4 : 8;
		for (int y = y0 - Math.floorMod(y0, step); y <= y1; y += step) {
			int col = y == p.getY() - Math.floorMod(p.getY(), step) ? strong : faint;
			WaypointRenderer.edge(g, x0, y, z0, x0 + 16, y, z0, col);
			WaypointRenderer.edge(g, x0 + 16, y, z0, x0 + 16, y, z0 + 16, col);
			WaypointRenderer.edge(g, x0 + 16, y, z0 + 16, x0, y, z0 + 16, col);
			WaypointRenderer.edge(g, x0, y, z0 + 16, x0, y, z0, col);
		}
	}

	private static void tnt(GuiGraphicsExtractor g, Minecraft mc, TntTimerModule m) {
		double max = m.range.num();
		Font font = mc.font;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof PrimedTnt t) || mc.player.distanceTo(e) > max) continue;
			double[] a = WaypointRenderer.project(e.getX(), e.getY() + 1.4, e.getZ());
			if (a == null) continue;
			float secs = Math.max(0, t.getFuse()) / 20f;
			String s = String.format(Locale.ROOT, "%.1fs", secs);
			int col = secs > 2.5f ? 0xFF6BE38A : secs > 1f ? 0xFFFFD93B : 0xFFFF5050;
			float scale = (float) Math.max(0.7, Math.min(2.0, 6.0 / Math.max(1.0, a[2])));
			g.pose().pushMatrix();
			g.pose().translate((float) a[0], (float) a[1]);
			g.pose().scale(scale, scale);
			int w = font.width(s);
			g.fill(-w / 2 - 3, -11, w / 2 + 3, 0, 0xA0000000);
			g.text(font, s, -w / 2, -9, col, false);
			g.pose().popMatrix();
		}
	}

	/** Lichtlevel: Liste der Bodenstellen alle 10 Ticks neu berechnen, gezeichnet wird jedes Bild. */
	private static void light(GuiGraphicsExtractor g, Minecraft mc, LightOverlayModule m) {
		BlockPos center = mc.player.blockPosition();
		long now = System.currentTimeMillis();
		if (now - lightAt > 500 || lightCenter == null || !lightCenter.equals(center)) {
			lightAt = now;
			lightCenter = center;
			LIGHT.clear();
			int r = (int) m.radius.num();
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					for (int dy = 3; dy >= -4; dy--) {
						pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
						BlockState below = mc.level.getBlockState(pos.below());
						if (!mc.level.getBlockState(pos).isAir() || below.isAir() || !below.isFaceSturdy(mc.level, pos.below(), Direction.UP)) continue;
						int block = mc.level.getBrightness(LightLayer.BLOCK, pos);
						if (m.onlyDanger.bool() && block > 0) break;
						LIGHT.add(new int[]{pos.getX(), pos.getY(), pos.getZ(), block});
						break;
					}
				}
			}
		}
		Font font = mc.font;
		for (int[] l : LIGHT) {
			double[] a = WaypointRenderer.project(l[0] + 0.5, l[1] + 0.05, l[2] + 0.5);
			if (a == null || a[2] > 24) continue;
			String s = String.valueOf(l[3]);
			int col = l[3] == 0 ? 0xFFFF4040 : l[3] < 8 ? 0xFFFFD93B : 0xFF6BE38A;
			float scale = (float) Math.max(0.5, Math.min(1.5, 4.0 / Math.max(1.0, a[2])));
			g.pose().pushMatrix();
			g.pose().translate((float) a[0], (float) a[1]);
			g.pose().scale(scale, scale);
			g.text(font, s, -font.width(s) / 2, -4, col, true);
			g.pose().popMatrix();
		}
	}

	private WorldOverlays() {}
}
