package de.manator.mypermissions.commands;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import de.manator.mypermissions.text.ChatColor;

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

	/**
	 * Tells a CommandSender that something worked
	 * @param p The CommandSender
	 * @param message The message with %s for each value
	 * @param values The values, they are highlighted
	 */
	public static void success(CommandSender p, String message, Object... values) {
		sendMessage(p, highlight(ChatColor.GREEN, message, values));
	}

	/**
	 * Tells a CommandSender that something didn't work
	 * @param p The CommandSender
	 * @param message The message with %s for each value
	 * @param values The values, they are highlighted
	 */
	public static void error(CommandSender p, String message, Object... values) {
		sendMessage(p, highlight(ChatColor.RED, message, values));
	}

	static String highlight(ChatColor color, String message, Object... values) {
		StringBuilder text = new StringBuilder(color.toString());
		int position = 0;
		for (Object value : values) {
			int next = message.indexOf("%s", position);
			text.append(message, position, next).append(ChatColor.GOLD).append(value).append(color);
			position = next + 2;
		}
		return text.append(message.substring(position)).toString();
	}
}
