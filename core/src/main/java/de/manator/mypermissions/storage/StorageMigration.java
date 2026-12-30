package de.manator.mypermissions.storage;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.text.ChatColor;

/**
 * Copies all groups and players from the files to the database or back. The old storage stays as it is.
 * @author ManatorDE
 */
public class StorageMigration {

	/**
	 * The groups, players and settings
	 */
	private final MyPermissions core;

	/**
	 * The constructor of StorageMigration
	 * @param core The groups, players and settings
	 */
	public StorageMigration(MyPermissions core) {
		this.core = core;
	}

	/**
	 * Copies everything in the background
	 * @param toDatabase True to copy from the files to the database, false for the other way
	 * @param done Gets the result on the main thread
	 */
	public void run(boolean toDatabase, Consumer<String> done) {
		core.getPlatform().runAsync(() -> {
			String result;
			SqlStorage database = core.connectDatabase();
			try {
				Storage files = new FileStorage(core.getPlatform().getDataFolder());
				result = toDatabase ? copy(files, database, true) : copy(database, files, false);
			} catch (IOException e) {
				result = ChatColor.RED + e.getMessage() + " This server still uses its old storage.";
			} finally {
				database.stop();
			}
			String message = result;
			core.getPlatform().runOnMainThread(() -> done.accept(message));
		});
	}

	private String copy(Storage from, Storage to, boolean toDatabase) throws IOException {
		if (core.getConfigFile().isDatabaseEnabled() == toDatabase) {
			throw new IOException(toDatabase ? "The config.yml already says that the database is used."
					: "The config.yml already says that files are used.");
		}
		if (!to.isEmpty()) {
			throw new IOException(toDatabase
					? "The database already has groups or players. To use them on this server too, set Storage: database in the config.yml and restart it."
					: "There are still files of groups or players. Move the folders groups and players out of " + core.getPlatform().getDataFolder() + " first.");
		}
		SavedGroups groups = from.readGroups();
		if (!groups.broken().isEmpty()) {
			throw new IOException("These groups have mistakes in their files: " + String.join(", ", groups.broken().keySet()) + ".");
		}
		Map<String, PlayerData> players = from.readCompletePlayers();
		to.addAll(groups, players);
		core.getConfigFile().setDatabaseEnabled(toDatabase);
		return ChatColor.GREEN + "Copied " + ChatColor.GOLD + groups.groups().size() + ChatColor.GREEN + " groups and " + ChatColor.GOLD
				+ players.size() + ChatColor.GREEN + " players. Restart the server now, changes until then are lost.";
	}
}
