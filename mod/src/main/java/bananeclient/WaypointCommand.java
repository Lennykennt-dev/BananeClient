/* Banane Client – Copyright (c) 2026 Lennykennt. Alle Rechte vorbehalten. Siehe LICENSE.txt. */
package bananeclient;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.network.chat.Component;

/** /wp add [Name], /wp del <Name>, /wp list, /wp clear */
public final class WaypointCommand {
	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
				literal("wp")
						.then(literal("add")
								.executes(ctx -> { Waypoints.addHere(null); return 1; })
								.then(argument("name", StringArgumentType.greedyString())
										.executes(ctx -> { Waypoints.addHere(StringArgumentType.getString(ctx, "name")); return 1; })))
						.then(literal("del")
								.then(argument("name", StringArgumentType.greedyString())
										.executes(ctx -> {
											String n = StringArgumentType.getString(ctx, "name");
											if (!Waypoints.remove(n)) ctx.getSource().sendFeedback(Component.literal(Lang.f("§cKein Wegpunkt namens %s", n)));
											return 1;
										})))
						.then(literal("clear").executes(ctx -> { Waypoints.clear(); return 1; }))
						.then(literal("list").executes(ctx -> {
							var list = Waypoints.all();
							if (list.isEmpty()) {
								ctx.getSource().sendFeedback(Component.literal(Lang.t("§7Keine Wegpunkte in dieser Welt. Neuer Wegpunkt mit Taste §fB§7, Liste mit §fN")));
							}
							for (Waypoints.Waypoint w : list) {
								String d = Waypoints.distText(w);
								ctx.getSource().sendFeedback(Component.literal("§e" + w.name + "§7: " + w.x + " " + w.y + " " + w.z + "  " + (d.isEmpty() ? Waypoints.dimName(w.dim) : "(" + d + ")")));
							}
							return 1;
						}))
		));
	}

	private WaypointCommand() {}
}
