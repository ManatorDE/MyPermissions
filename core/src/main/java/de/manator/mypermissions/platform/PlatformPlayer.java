package de.manator.mypermissions.platform;

import java.util.UUID;

/**
 * A player that the server knows. The player doesn't have to be online.
 * @author ManatorDE
 */
public interface PlatformPlayer {

	UUID getUniqueId();

	/**
	 * Gets the name of the player
	 * @return The name, null if the server only knows the UUID
	 */
	String getName();

	boolean isOnline();

	/**
	 * Checks if the player was on this server before the current login
	 * @return False for new players
	 */
	boolean hasPlayedBefore();

	boolean isOp();

	void setOp(boolean op);

	/**
	 * Asks the server for a permission, so other plugins and the default of the permission count as well
	 * @param permission The name of the permission
	 * @return True if the player has it, always false for players that are offline
	 */
	boolean hasPermission(String permission);
}
