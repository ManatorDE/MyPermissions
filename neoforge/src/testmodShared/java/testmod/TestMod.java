package testmod;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * Has commands that need a permission, like any other mod. It knows nothing about MyPermissions.
 */
@Mod("testmod")
public class TestMod {

	private static final Logger LOGGER = LoggerFactory.getLogger("testmod");

	/** Nobody can use it without the permission */
	private static final PermissionNode<Boolean> HOME = new PermissionNode<>("testmod", "command.home", PermissionTypes.BOOLEAN, new Default(false));
	/** Everybody can use it if it isn't negated */
	private static final PermissionNode<Boolean> SPAWN = new PermissionNode<>("testmod", "command.spawn", PermissionTypes.BOOLEAN, new Default(true));

	public TestMod() {
		NeoForge.EVENT_BUS.addListener(PermissionGatherEvent.Nodes.class, event -> event.addNodes(HOME, SPAWN));
		NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> addCommands(event.getDispatcher()));
	}

	private static void addCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("testhome").executes(context -> answer(context.getSource(), HOME, "Welcome home")));
		dispatcher.register(Commands.literal("testspawn").executes(context -> answer(context.getSource(), SPAWN, "Welcome to the spawn")));
		// Asks for the permissions of any player and shows the answers
		dispatcher.register(Commands.literal("testcheck").then(Commands.literal("Steve").executes(context -> {
			check(context.getSource().getServer(), "Steve");
			return 1;
		})));
	}

	private static int answer(CommandSourceStack source, PermissionNode<Boolean> permission, String text) throws CommandSyntaxException {
		boolean allowed = PermissionAPI.getPermission(source.getPlayerOrException(), permission);
		source.sendSystemMessage(Component.literal(allowed ? text : "You are not allowed to do that"));
		return 1;
	}

	private static void check(MinecraftServer server, String name) {
		ServerPlayer online = server.getPlayerList().getPlayerByName(name);
		// The UUID of a player on a server in offline mode
		UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
		for (PermissionNode<Boolean> permission : List.of(HOME, SPAWN)) {
			boolean value = online == null ? PermissionAPI.getOfflinePermission(uuid, permission) : PermissionAPI.getPermission(online, permission);
			LOGGER.info("{} of {}: {}", permission.getNodeName(), name, String.valueOf(value).toUpperCase(Locale.ROOT));
		}
	}
}
