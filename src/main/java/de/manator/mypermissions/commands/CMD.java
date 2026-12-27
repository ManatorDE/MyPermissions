package de.manator.mypermissions.commands;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * A class used to send uniform messages to a CommandSender
 * @author ManatorDE
 */
public class CMD {
	/**
	 * Sends a message to a CommandSender
	 * @param p The CommandSender
	 * @param message The message
	 */
	public static void sendMessage(CommandSender p, String message) {
		if (p instanceof Player) {
			p.sendMessage(ChatColor.AQUA + "[" + ChatColor.GREEN + "MyPermissions" + ChatColor.AQUA + "] " + ChatColor.RESET + message);
		} else {
			// Console, command blocks and RCON
			p.sendMessage(message);
		}
	}
}
