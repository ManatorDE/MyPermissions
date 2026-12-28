package de.manator.mypermissions.platform;

import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Everything that the core needs from the server. Every kind of server has its own implementation.
 * @author ManatorDE
 */
public interface Platform {

	/**
	 * Gets the folder with the config.yml, the groups and the players
	 * @return The folder
	 */
	File getDataFolder();

	Logger getLogger();

	/**
	 * Runs something that takes longer without blocking the server
	 * @param task The task
	 */
	void runAsync(Runnable task);

	/**
	 * Runs something in the next tick on the main thread. Can be called from any thread. Nothing happens
	 * if MyPermissions was stopped.
	 * @param task The task
	 */
	void runOnMainThread(Runnable task);

	/**
	 * Runs something later on the main thread
	 * @param task The task
	 * @param ticks After how many ticks
	 */
	void runLater(Runnable task, int ticks);

	/**
	 * Gets all players that are on the server
	 * @return The players
	 */
	List<? extends PlatformPlayer> getOnlinePlayers();

	/**
	 * Gets all players that were on the server before. This can take long.
	 * @return The players
	 */
	List<? extends PlatformPlayer> getKnownPlayers();

	/**
	 * Gets all players with OP
	 * @return The players, also those that are offline
	 */
	List<? extends PlatformPlayer> getOperators();

	/**
	 * Finds the name that belongs to a UUID
	 * @param player The UUID
	 * @return The name or null if the server doesn't know the player
	 */
	String getName(UUID player);

	/**
	 * Applies changed permissions, groups, prefixes and suffixes to a player who is online. Can be
	 * called from any thread.
	 * @param player The name of the player
	 */
	void updatePlayer(String player);

	/**
	 * Applies changed permissions, groups, prefixes and suffixes to all players that are online. Can be
	 * called from any thread and as often as needed.
	 */
	void updateAllPlayers();

	/**
	 * Gets called on the main thread after groups were added, removed or loaded again, for example to
	 * update open menus
	 */
	void groupsChanged();

	/**
	 * Gets called on the main thread after a group was deleted, to remove what the server has of it
	 * @param group The name of the group
	 */
	void groupRemoved(String group);
}
