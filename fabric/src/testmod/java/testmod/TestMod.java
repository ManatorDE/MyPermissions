package testmod;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * Has commands that need a permission, like any other mod. It knows nothing about MyPermissions.
 */
public class TestMod implements DedicatedServerModInitializer {

	private static final Logger LOGGER = LoggerFactory.getLogger("testmod");
	private static final Identifier HOME = Identifier.fromNamespaceAndPath("testmod", "command/home");
	private static final Identifier SPAWN = Identifier.fromNamespaceAndPath("testmod", "command/spawn");
	private static final Identifier CHECK = Identifier.fromNamespaceAndPath("testmod", "command/check");

	@Override
	public void onInitializeServer() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			// Nobody can use it without the permission
			dispatcher.register(Commands.literal("testhome").requires(PermissionPredicates.require(HOME, false)).executes(context -> {
				context.getSource().sendSystemMessage(Component.literal("Welcome home"));
				return 1;
			}));
			// Everybody can use it if it isn't negated
			dispatcher.register(Commands.literal("testspawn").requires(PermissionPredicates.require(SPAWN, true)).executes(context -> {
				context.getSource().sendSystemMessage(Component.literal("Welcome to the spawn"));
				return 1;
			}));
			// Asks for a permission of any player and shows the answer
			dispatcher.register(Commands.literal("testcheck").requires(PermissionPredicates.require(CHECK, PermissionLevel.OWNERS))
					.then(Commands.literal("Steve").executes(context -> {
						check(context.getSource().getServer(), "Steve");
						return 1;
					})));
		});
	}

	private static void check(MinecraftServer server, String name) {
		ServerPlayer online = server.getPlayerList().getPlayerByName(name);
		if (FabricLoader.getInstance().isModLoaded("fabric-permissions-api-v0")) {
			LegacyCheck.run(server, name);
		}
		if (online != null) {
			LOGGER.info("{} of {}: {}", HOME, name, online.checkPermission(HOME));
			return;
		}
		server.services().nameToIdCache().get(name).ifPresent(player -> PermissionContext.offlinePlayer(player, server)
				.thenAccept(offline -> LOGGER.info("{} of {}: {}", HOME, name, offline.checkPermission(HOME))));
	}

	/** Asks through the older API, only if it is there */
	private static final class LegacyCheck {
		private static final String PERMISSION = "testmod.legacy";

		static void run(MinecraftServer server, String name) {
			ServerPlayer online = server.getPlayerList().getPlayerByName(name);
			if (online != null) {
				LOGGER.info("{} of {}: {}", PERMISSION, name, Permissions.getPermissionValue(online, PERMISSION));
				return;
			}
			server.services().nameToIdCache().get(name).ifPresent(player -> Permissions.getPermissionValue(player.id(), PERMISSION)
					.thenAccept(value -> LOGGER.info("{} of {}: {}", PERMISSION, name, value)));
		}
	}
}
