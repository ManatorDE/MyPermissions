package testmod;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Has commands that need a permission, like any other mod. It knows nothing about MyPermissions.
 */
public class TestMod implements DedicatedServerModInitializer {

	private static final Logger LOGGER = LoggerFactory.getLogger("testmod");
	private static final String HOME = "testmod.command.home";

	@Override
	public void onInitializeServer() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			// Nobody can use it without the permission
			dispatcher.register(Commands.literal("testhome").requires(source -> Permissions.check(source, HOME, false)).executes(context -> {
				context.getSource().sendSystemMessage(Component.literal("Welcome home"));
				return 1;
			}));
			// Everybody can use it if it isn't negated
			dispatcher.register(Commands.literal("testspawn").requires(source -> Permissions.check(source, "testmod.command.spawn", true))
					.executes(context -> {
						context.getSource().sendSystemMessage(Component.literal("Welcome to the spawn"));
						return 1;
					}));
			// Asks for a permission of any player and shows the answer
			dispatcher.register(Commands.literal("testcheck").requires(source -> Permissions.check(source, "testmod.command.check", !source.isPlayer()))
					.then(Commands.literal("Steve").executes(context -> {
						check(context.getSource().getServer(), "Steve");
						return 1;
					})));
		});
	}

	private static void check(MinecraftServer server, String name) {
		ServerPlayer online = server.getPlayerList().getPlayerByName(name);
		if (online != null) {
			LOGGER.info("{} of {}: {}", HOME, name, Permissions.getPermissionValue(online, HOME));
			return;
		}
		// The UUID of a player on a server in offline mode
		UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
		Permissions.getPermissionValue(uuid, HOME).thenAccept(value -> LOGGER.info("{} of {}: {}", HOME, name, value));
	}
}
