package de.manator.mypermissions.fabric;

import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;

/**
 * Who a player is. Minecraft has different classes for it.
 * @param id The UUID
 * @param name The name. It is empty if the server doesn't know it.
 */
record PlayerId(UUID id, String name) {

	static PlayerId of(ServerPlayer player) {
		return new PlayerId(player.getUUID(), player.getScoreboardName());
	}
}
