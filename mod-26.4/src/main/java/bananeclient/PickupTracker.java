/* Banana Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Merkt sich, welche Items gerade ins Inventar gekommen sind ("+3 Erde"), wie die Item-Anzeige bei Lunar. */
public final class PickupTracker {
	private static final Minecraft mc = Minecraft.getInstance();
	private static Map<Item, Integer> last;
	private static final Map<Item, String> NAMES = new HashMap<>();
	private static final Deque<Entry> RECENT = new ArrayDeque<>();
	private static long checkedAt;

	private record Entry(Item item, int count, long at) {}

	private static Map<Item, Integer> snapshot() {
		Map<Item, Integer> m = new HashMap<>();
		var inv = mc.player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (st.isEmpty()) continue;
			m.merge(st.getItem(), st.getCount(), Integer::sum);
			NAMES.putIfAbsent(st.getItem(), st.getHoverName().getString());
		}
		return m;
	}

	/** Liste der letzten Zugaenge (neueste oben), aelter als `seconds` verschwindet. */
	public static List<String> lines(double seconds, int max) {
		long now = System.currentTimeMillis();
		if (mc.player == null) {
			last = null;
			RECENT.clear();
			return List.of();
		}
		if (now - checkedAt >= 100) {
			checkedAt = now;
			Map<Item, Integer> cur = snapshot();
			if (last != null) {
				for (var e : cur.entrySet()) {
					int diff = e.getValue() - last.getOrDefault(e.getKey(), 0);
					if (diff <= 0) continue;
					// gleiches Item kurz hintereinander zusammenfassen
					Entry top = RECENT.peekFirst();
					if (top != null && top.item == e.getKey() && now - top.at < 1500) {
						RECENT.pollFirst();
						RECENT.addFirst(new Entry(e.getKey(), top.count + diff, now));
					} else {
						RECENT.addFirst(new Entry(e.getKey(), diff, now));
					}
				}
			}
			last = cur;
		}
		RECENT.removeIf(e -> now - e.at > seconds * 1000);
		List<String> out = new ArrayList<>();
		for (Entry e : RECENT) {
			if (out.size() >= max) break;
			out.add("+" + e.count + " " + NAMES.getOrDefault(e.item, "?"));
		}
		return out;
	}

	private PickupTracker() {}
}
