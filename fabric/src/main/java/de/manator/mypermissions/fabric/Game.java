package de.manator.mypermissions.fabric;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpListEntry;

/**
 * Everything in Minecraft that is different in other versions. Each module for Fabric has its own one.
 * @author ManatorDE
 */
final class Game {

	/**
	 * Since Minecraft 26.4, commands can't use the types of Brigadier directly. The classes for it don't
	 * exist before, so nothing else may use them.
	 */
	private static final class SinceMinecraft264 {
		static RequiredArgumentBuilder<CommandSourceStack, String> argument(String name, UnaryOperator<SuggestionsBuilder> suggest) {
			ServerOnlyCustomSuggestion suggestions = (server, context, builder) -> suggest.apply(builder).buildFuture();
			return Commands.argument(name, StringArgument.greedyString()).suggests(SuggestionProviders.serverOnly(suggestions));
		}
	}

	private Game() {
	}

	/**
	 * Creates an argument that takes the whole rest of a command
	 * @param name The name of the argument
	 * @param suggest Adds the tab completion
	 * @return The argument
	 */
	static RequiredArgumentBuilder<CommandSourceStack, String> argument(String name, UnaryOperator<SuggestionsBuilder> suggest) {
		return hasOwnTypes() ? SinceMinecraft264.argument(name, suggest)
				: Commands.argument(name, StringArgumentType.greedyString()).suggests((context, builder) -> suggest.apply(builder).buildFuture());
	}

	private static boolean hasOwnTypes() {
		try {
			Class.forName("net.minecraft.commands.arguments.StringArgument", false, Game.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException e) {
			return false;
		}
	}

	/**
	 * Gets who can use the commands of MyPermissions
	 * @param dispatcher All commands of the server
	 * @param permissions The permissions of the players
	 * @return The check
	 */
	static Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher, ModPermissions permissions) {
		return PermissionPredicates.require(FabricPermissions.ADMIN, PermissionLevel.ADMINS);
	}

	static PlayerId getId(ServerConfigurationPacketListenerImpl connection) {
		return new PlayerId(connection.getOwner().id(), connection.getOwner().name());
	}

	static boolean isOp(PlayerList players, PlayerId player) {
		return players.isOp(new NameAndId(player.id(), player.name()));
	}

	static void setOp(PlayerList players, PlayerId player, boolean op) {
		NameAndId id = new NameAndId(player.id(), player.name());
		if (op) {
			players.op(id);
		} else {
			players.deop(id);
		}
	}

	static Stream<PlayerId> getOperators(PlayerList players) {
		return players.getOps().getEntries().stream().map(ServerOpListEntry::getUser).filter(Objects::nonNull)
				.map(id -> new PlayerId(id.id(), id.name()));
	}

	/**
	 * Gets the name of a player who was on the server before
	 * @param server The server
	 * @param player The UUID
	 * @return The name, null if the server doesn't know it
	 */
	static String getCachedName(MinecraftServer server, UUID player) {
		return server.services().nameToIdCache().get(player).map(NameAndId::name).orElse(null);
	}
}
