package de.manator.mypermissions.commands;

import de.manator.mypermissions.platform.CommandSource;
import de.manator.mypermissions.text.ChatColor;

/**
 * A class used to send uniform messages to a CommandSource
 * @author ManatorDE
 */
public class CMD {
	/**
	 * Sends a message to a CommandSource
	 * @param p The CommandSource
	 * @param message The message
	 */
	public static void sendMessage(CommandSource p, String message) {
		if (p.isPlayer()) {
			p.sendMessage(ChatColor.AQUA + "[" + ChatColor.GREEN + "MyPermissions" + ChatColor.AQUA + "] " + ChatColor.RESET + message);
		} else {
			// Console, command blocks and RCON
			p.sendMessage(message);
		}
	}

	/**
	 * Tells a CommandSource that something worked
	 * @param p The CommandSource
	 * @param message The message with %s for each value
	 * @param values The values, they are highlighted
	 */
	public static void success(CommandSource p, String message, Object... values) {
		sendMessage(p, highlight(ChatColor.GREEN, message, values));
	}

	/**
	 * Tells a CommandSource that something didn't work
	 * @param p The CommandSource
	 * @param message The message with %s for each value
	 * @param values The values, they are highlighted
	 */
	public static void error(CommandSource p, String message, Object... values) {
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
