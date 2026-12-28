package de.manator.mypermissions.fabric;

import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;

import de.manator.mypermissions.fabric.mixin.StoredUserEntryInvoker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.server.players.PlayerList;

/**
 * Everything in Minecraft that is different in other versions. Each module for Fabric has its own one.
 * @author ManatorDE
 */
final class Game extends GameCommands {

	private Game() {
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
