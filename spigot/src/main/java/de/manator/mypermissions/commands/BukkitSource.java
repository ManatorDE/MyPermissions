package de.manator.mypermissions.commands;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import de.manator.mypermissions.platform.CommandSource;

/**
 * Somebody who types a command on a Bukkit server
 * @param sender The sender
 */
public record BukkitSource(CommandSender sender) implements CommandSource {

	@Override
	public boolean isPlayer() {
		return sender instanceof Player;
	}

	@Override
	public void sendMessage(String message) {
		sender.sendMessage(message);
	}
}
