package de.manator.mypermissions.velocity;

import java.util.UUID;

import com.velocitypowered.api.proxy.Player;

import de.manator.mypermissions.platform.PlatformPlayer;

/**
 * A player on the proxy. The proxy only knows players that are online, and nobody has OP.
 * @param player The player
 */
record VelocityPlayer(Player player) implements PlatformPlayer {

	@Override
	public UUID getUniqueId() {
		return player.getUniqueId();
	}

	@Override
	public String getName() {
		return player.getUsername();
	}

	@Override
	public boolean isOnline() {
		return player.isActive();
	}

	/** The proxy doesn't remember it, and a warning about every unknown player would help nobody */
	@Override
	public boolean hasPlayedBefore() {
		return true;
	}

	@Override
	public boolean isOp() {
		return false;
	}

	@Override
	public void setOp(boolean op) {
		// Only the servers behind the proxy have OP
	}

	@Override
	public boolean hasPermission(String permission) {
		return player.hasPermission(permission);
	}
}
