package de.manator.mypermissions.storage;

import java.io.IOException;
import java.util.Map;
import java.util.function.UnaryOperator;

import de.manator.mypermissions.players.PlayerData;

/**
 * The place where groups and players are saved. {@code GroupHandler} and {@code PlayerHandler} keep
 * them in memory and check all changes, a storage only reads and writes.
 * @author ManatorDE
 */
public interface Storage {

	/**
	 * Reads all groups
	 * @return The groups, also if some of them have mistakes
	 * @throws IOException If the storage can't be reached at all, with a message for the admin
	 */
	SavedGroups readGroups() throws IOException;

	/**
	 * Creates or replaces a group
	 * @param group The group
	 * @return True if it worked
	 */
	boolean saveGroup(GroupData group);

	/**
	 * Deletes a group
	 * @param name The name of the group
	 * @return True if it worked
	 */
	boolean deleteGroup(String name);

	/**
	 * Sets the default group
	 * @param name The name of the group, null if there is none
	 * @return True if it worked
	 */
	boolean saveDefaultGroup(String name);

	/**
	 * Reads the groups and settings of all players
	 * @return The players by name. Their permissions are missing, because reading them would take longer.
	 * @throws IOException If the storage can't be reached, with a message for the admin
	 */
	Map<String, PlayerData> readPlayers() throws IOException;

	/**
	 * Reads everything about a player
	 * @param name The name of the player
	 * @return The data, or null if the player isn't saved
	 * @throws IOException If the storage can't be reached, with a message for the admin
	 */
	PlayerData readPlayer(String name) throws IOException;

	/**
	 * Adds a new player
	 * @param name The name of the player
	 * @param data The data
	 * @return True if it worked
	 */
	boolean createPlayer(String name, PlayerData data);

	/**
	 * Saves a change of a player
	 * @param name The name of the player
	 * @param old The data before the change
	 * @param changed The data after the change
	 * @param change The change itself. If somebody else changed the player in the meantime, it can be
	 *               applied to the newer data instead of overwriting it.
	 * @return True if it worked
	 */
	boolean changePlayer(String name, PlayerData old, PlayerData changed, UnaryOperator<PlayerData> change);

	/**
	 * Saves a player under another name
	 * @param oldName The old name
	 * @param newName The new name, it has to be unused
	 * @return True if it worked
	 */
	boolean movePlayer(String oldName, String newName);
}
