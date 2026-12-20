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
								.executes(ctx -> { Waypoints.add(null); return 1; })
								.then(argument("name", StringArgumentType.greedyString())
										.executes(ctx -> { Waypoints.add(StringArgumentType.getString(ctx, "name")); return 1; })))
						.then(literal("del")
								.then(argument("name", StringArgumentType.greedyString())
										.executes(ctx -> {
											String n = StringArgumentType.getString(ctx, "name");
											if (!Waypoints.remove(n)) ctx.getSource().sendFeedback(Component.literal(Lang.f("§cKein Wegpunkt namens %s", n)));
											return 1;
										})))
						.then(literal("clear").executes(ctx -> { Waypoints.clear(); return 1; }))
						.then(literal("list").executes(ctx -> {
							var list = Waypoints.current();
							if (list.isEmpty()) {
								ctx.getSource().sendFeedback(Component.literal(Lang.t("§7Keine Wegpunkte in dieser Welt. Setzen mit §f/wp add <Name>§7 oder Taste §fB")));
							}
							for (Waypoints.Waypoint w : list) {
								ctx.getSource().sendFeedback(Component.literal("§d" + w.name() + "§7: " + w.x() + " " + w.y() + " " + w.z() + "  (" + (int) Waypoints.dist(w) + "m)"));
							}
							return 1;
						}))
		));
	}

	private WaypointCommand() {}
}
