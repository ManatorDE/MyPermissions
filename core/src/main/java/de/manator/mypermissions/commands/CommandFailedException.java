package de.manator.mypermissions.commands;

import de.manator.mypermissions.text.ChatColor;

/**
 * Stops a command and tells the sender why
 * @author ManatorDE
 */
public class CommandFailedException extends Exception {

	private static final long serialVersionUID = 1L;

	/**
	 * The constructor of CommandFailedException
	 * @param message The message for the sender with %s for each value
	 * @param values The values, they are highlighted
	 */
	public CommandFailedException(String message, Object... values) {
		super(CMD.highlight(ChatColor.RED, message, values));
	}
}
