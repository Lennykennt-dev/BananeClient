/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import bananeclient.modules.HitSoundModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Sammelt PvP-Werte fuer die Anzeige-Module (Reach, Combo, Gegner-Info, Treffsicherheit, Perlen).
 * Reine Anzeige: liest nur, was dein eigener Client ohnehin weiss, und aendert nichts am Spiel.
 */
public final class PvpStats {
	private static final Minecraft mc = Minecraft.getInstance();

	/** Reichweite des letzten Treffers in Bloecken. */
	public static double lastReach = -1;
	public static long lastHitAt;
	public static int combo, bestCombo;
	private static long lastComboHit;
	public static LivingEntity target;
	public static long targetAt;
	public static int hits, clicks;
	/** Kills (Gegner stirbt bis 3 s nach deinem Treffer) und eigene Tode in dieser Sitzung. */
	public static int kills, deaths;
	private static LivingEntity killCounted;
	private static boolean wasDead;
	private static int prevHurt;
	private static int prevPearls = -1;
	public static long pearlReadyAt;

	/** Linksklick im Spiel (aus der Klickzaehlung). */
	public static void onLeftClick() {
		var p = mc.player;
		if (p == null || mc.gui.screen() != null) return;
		HitResult h = mc.hitResult;
		if (h != null && h.getType() == HitResult.Type.BLOCK) return; // Abbauen zaehlt nicht
		clicks++;
		if (!(h instanceof EntityHitResult e) || !(e.getEntity() instanceof LivingEntity t) || !t.isAlive()) return;
		long now = System.currentTimeMillis();
		hits++;
		// Abstand von deinen Augen bis zu der Stelle, an der du die Hitbox getroffen hast
		lastReach = p.getEyePosition().distanceTo(e.getLocation());
		lastHitAt = now;
		target = t;
		targetAt = now;
		combo = now - lastComboHit <= 2500 ? combo + 1 : 1;
		bestCombo = Math.max(bestCombo, combo);
		lastComboHit = now;
		HitSoundModule.play();
	}

	/** Jedes Bild: Combo endet, wenn du selbst getroffen wirst; Perlen-Abklingzeit erkennen. */
	public static void frame() {
		var p = mc.player;
		if (p == null) {
			combo = 0;
			target = null;
			prevPearls = -1;
			return;
		}
		if (target != null && target != killCounted && !target.isAlive() && System.currentTimeMillis() - targetAt < 3000) {
			kills++;
			killCounted = target;
		}
		boolean dead = p.isDeadOrDying();
		if (dead && !wasDead) deaths++;
		wasDead = dead;
		if (p.hurtTime > prevHurt) combo = 0;
		prevHurt = p.hurtTime;
		if (System.currentTimeMillis() - lastComboHit > 2500) combo = 0;
		int pearls = count("ender_pearl");
		// Eine Perle weniger als eben: geworfen, Minecraft wartet dann 1 Sekunde bis zur naechsten
		if (prevPearls >= 0 && pearls < prevPearls && mc.gui.screen() == null) pearlReadyAt = System.currentTimeMillis() + 1000;
		prevPearls = pearls;
	}

	/** Anzahl Items im Inventar, deren ID den Text enthaelt (z. B. "totem_of_undying"). */
	public static int count(String id) {
		var p = mc.player;
		if (p == null) return 0;
		var inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (!st.isEmpty() && st.getItem().toString().contains(id)) n += st.getCount();
		}
		return n;
	}

	public static void resetSession() {
		hits = 0;
		clicks = 0;
		kills = 0;
		deaths = 0;
		bestCombo = 0;
	}

	private PvpStats() {}
}
