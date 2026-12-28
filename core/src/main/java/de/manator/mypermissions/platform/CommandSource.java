package de.manator.mypermissions.platform;

/**
 * Somebody who types a command: a player, the console, a command block or RCON
 * @author ManatorDE
 */
public interface CommandSource {

	/**
	 * Checks who typed the command
	 * @return True for players
	 */
	boolean isPlayer();

	/**
	 * Sends a message
	 * @param message The message with color codes
	 */
	void sendMessage(String message);
}
