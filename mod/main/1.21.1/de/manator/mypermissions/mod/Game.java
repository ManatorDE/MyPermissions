package de.manator.mypermissions.mod;

import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import de.manator.mypermissions.mod.mixin.StoredUserEntryInvoker;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.server.players.PlayerList;

/**
 * Everything in Minecraft that is different in other versions. Every module takes the one for its version.
 * @author ManatorDE
 */
final class Game {

	private Game() {
	}

	/**
	 * Creates an argument that takes the whole rest of a command
	 * @param name The name of the argument
	 * @param suggest Adds the tab completion
	 * @return The argument
	 */
	static RequiredArgumentBuilder<CommandSourceStack, String> argument(String name, UnaryOperator<SuggestionsBuilder> suggest) {
		return Commands.argument(name, StringArgumentType.greedyString()).suggests((context, builder) -> suggest.apply(builder).buildFuture());
	}

	static PlayerId getId(ServerConfigurationPacketListenerImpl connection) {
		return new PlayerId(connection.getOwner().getId(), connection.getOwner().getName());
	}

	static boolean isOp(PlayerList players, PlayerId player) {
		return players.isOp(new GameProfile(player.id(), player.name()));
	}

	static void setOp(PlayerList players, PlayerId player, boolean op) {
		GameProfile id = new GameProfile(player.id(), player.name());
		if (op) {
			players.op(id);
		} else {
			players.deop(id);
		}
	}

	static Stream<PlayerId> getOperators(PlayerList players) {
		return players.getOps().getEntries().stream().map(entry -> (GameProfile) ((StoredUserEntryInvoker) entry).mypermissions$getUser())
				.filter(Objects::nonNull).map(id -> new PlayerId(id.getId(), id.getName()));
	}

	/**
	 * Gets the name of a player who was on the server before
	 * @param server The server
	 * @param player The UUID
	 * @return The name, null if the server doesn't know it
	 */
	static String getCachedName(MinecraftServer server, UUID player) {
		GameProfileCache cache = server.getProfileCache();
		return cache == null ? null : cache.get(player).map(GameProfile::getName).orElse(null);
	}
}
