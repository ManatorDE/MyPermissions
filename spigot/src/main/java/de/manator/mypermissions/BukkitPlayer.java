package de.manator.mypermissions;

import java.util.UUID;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import de.manator.mypermissions.platform.PlatformPlayer;

/**
 * A player of a Bukkit server
 * @param player The player, online or offline
 */
record BukkitPlayer(OfflinePlayer player) implements PlatformPlayer {

	@Override
	public UUID getUniqueId() {
		return player.getUniqueId();
	}

	@Override
	public String getName() {
		return player.getName();
	}

	@Override
	public boolean isOnline() {
		return player.isOnline();
	}

	@Override
	public boolean hasPlayedBefore() {
		return player.hasPlayedBefore();
	}

	@Override
	public boolean isOp() {
		return player.isOp();
	}

	@Override
	public void setOp(boolean op) {
		player.setOp(op);
	}

	@Override
	public boolean hasPermission(String permission) {
		return player instanceof Player online && online.hasPermission(permission);
	}
}
