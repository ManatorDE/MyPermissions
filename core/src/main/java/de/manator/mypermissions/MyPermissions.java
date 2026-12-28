package de.manator.mypermissions;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import de.manator.mypermissions.config.ConfigFile;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.platform.Platform;
import de.manator.mypermissions.platform.PlatformPlayer;
import de.manator.mypermissions.players.PermissionResolver;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.players.PlayerHandler.Connection;
import de.manator.mypermissions.storage.FileStorage;
import de.manator.mypermissions.storage.SqlStorage;
import de.manator.mypermissions.storage.Storage;

/**
 * The part of MyPermissions that is the same on every kind of server: it loads groups and players and
 * decides who gets the default group and OP. The {@link Platform} applies the results.
 * @author ManatorDE
 */
public class MyPermissions {

	/**
	 * The server
	 */
	private final Platform platform;

	/**
	 * A reference to the GroupHandler of MyPermissions
	 */
	private GroupHandler gh;

	/**
	 * The database, null if groups and players are saved in files
	 */
	private SqlStorage database;

	/**
	 * A reference to the PlayerHandler of MyPermissions
	 */
	private PlayerHandler ph;

	/**
	 * True while the files are read again
	 */
	private final AtomicBoolean reloading = new AtomicBoolean();

	/**
	 * A reference to the config file of MyPermissions
	 */
	private ConfigFile configFile;

	/**
	 * The constructor of MyPermissions
	 * @param platform The server
	 */
	public MyPermissions(Platform platform) {
		this.platform = platform;
	}

	/**
	 * Loads the config, groups and players
	 */
	public void start() {
		platform.getLogger().info("Loading files...");
		if (!platform.getDataFolder().exists()) {
			platform.getDataFolder().mkdirs();
		}
		configFile = new ConfigFile(platform.getDataFolder(), "config.yml");
		platform.getLogger().info("Files loaded!");
		if (configFile.isPasswordGenerated()) {
			platform.getLogger().warning("The web interface has a new random password. You can find and change it in the config.yml (Web-Password).");
		}

		platform.getLogger().info("Loading groups...");
		Storage storage = openStorage();
		gh = new GroupHandler(storage);
		if (gh.loadGroups()) {
			platform.getLogger().info("Loaded groups!");
		} else {
			platform.getLogger().severe(database != null ? "The groups can't be loaded. Nobody can join until it works:"
					: "Some groups have mistakes in their files and are missing until you fix them and run " + command("mp rl") + ":");
			gh.getLoadErrors().forEach(platform.getLogger()::severe);
		}

		platform.getLogger().info("Loading players...");
		ph = new PlayerHandler(storage);
		if (isReady()) {
			markManualOps();
		}
		platform.getLogger().info("Players loaded!");
		if (!configFile.isRankDecisive()) {
			platform.getLogger().warning("Since version 2.0.0, the group with the higher rank wins if two groups disagree about a permission. "
					+ "This server still uses the old rule. Run " + command("mp migrate") + " to see what would change.");
		}
	}

	/**
	 * Saves what isn't saved yet
	 */
	public void stop() {
		if (database != null) {
			platform.getLogger().info("Saving the last changes in the database...");
			database.stop();
		}
	}

	/**
	 * Gets the server
	 * @return The platform
	 */
	public Platform getPlatform() {
		return platform;
	}

	/**
	 * Gets a command as it has to be typed on this server
	 * @param text The usual command without the slash, for example {@code group info Admin}
	 * @return The command with the slash
	 */
	public String command(String text) {
		String[] parts = text.split(" ", 2);
		return "/" + platform.getCommandLabel(parts[0]) + (parts.length > 1 ? " " + parts[1] : "");
	}

	private Storage openStorage() {
		database = configFile.isDatabaseEnabled() ? connectDatabase() : null;
		if (database == null) {
			return new FileStorage(platform.getDataFolder());
		}
		database.start(new SqlStorage.Listener() {
			@Override
			public void playerChanged(String name, PlayerData data) {
				if (ph != null && ph.use(name, data)) {
					platform.updatePlayer(name);
				}
			}

			@Override
			public void groupsChanged() {
				platform.runOnMainThread(() -> reloadChanges(false));
			}

			@Override
			public void everythingChanged() {
				platform.runOnMainThread(() -> reloadChanges(true));
			}
		});
		return database;
	}

	/**
	 * Creates the connection to the database from the config file
	 *
	 * @return The database. It connects when it is used the first time.
	 */
	public SqlStorage connectDatabase() {
		return SqlStorage.connect(configFile.getDatabaseUrl(), configFile.getDatabaseUser(), configFile.getDatabasePassword(), platform.getLogger());
	}

	/**
	 * Reads what other servers changed
	 */
	private void reloadChanges(boolean players) {
		if (!reload(players, loaded -> { })) {
			// The running reload could have read the older state
			platform.runLater(() -> reloadChanges(players), 10);
		}
	}

	/**
	 * Checks if groups and players were loaded. While they are not, nobody can join and nothing can be changed.
	 *
	 * @return False if the storage couldn't be reached since the start
	 */
	public boolean isReady() {
		return ph != null && gh.isLoaded() && ph.isLoaded();
	}

	/**
	 * Gets the reference to the GroupHandler of MyPermissions
	 * 
	 * @return A reference to the GroupHandler
	 */
	public GroupHandler getGroupHandler() {
		return gh;
	}

	/**
	 * Gets the reference to the PlayerHandler of MyPermissions
	 * 
	 * @return A reference to the PlayerHandler
	 */
	public PlayerHandler getPlayerHandler() {
		return ph;
	}

	/**
	 * Gets the config file of my permissions
	 * 
	 * @return A reference to the ConfigFile object of MyPermissions
	 */
	public ConfigFile getConfigFile() {
		return configFile;
	}

	/**
	 * Reads the config, all groups and all players again without blocking the server, and applies them
	 * to the online players. Can be called from any thread.
	 * 
	 * @param done Runs afterwards on the main thread. It gets false if the groups have mistakes and
	 *             stayed as they were, see {@link GroupHandler#getLoadErrors()}.
	 * @return False if the last reload is still running, so nothing was started
	 */
	public boolean reload(Consumer<Boolean> done) {
		return reload(true, done);
	}

	private boolean reload(boolean players, Consumer<Boolean> done) {
		if (!reloading.compareAndSet(false, true)) {
			return false;
		}
		boolean wasReady = isReady();
		List<String> oldGroups = gh.getGroups().stream().map(Group::getName).toList();
		platform.runAsync(() -> {
			boolean loaded;
			try {
				if (players) {
					configFile.reload();
				}
				loaded = (!players || ph.reload()) & gh.loadGroups();
			} catch (RuntimeException e) {
				reloading.set(false);
				throw e;
			}
			platform.runOnMainThread(() -> {
				reloading.set(false);
				if (!wasReady && isReady()) {
					markManualOps();
				}
				oldGroups.stream().filter(name -> gh.getGroup(name) == null).forEach(platform::groupRemoved);
				platform.groupsChanged();
				reloadPlayers();
				done.accept(loaded);
			});
		});
		return true;
	}

	/**
	 * Checks if the files are being read again
	 * 
	 * @return True while a reload is running
	 */
	public boolean isReloading() {
		return reloading.get();
	}

	/**
	 * Applies changed permissions, groups, prefixes and suffixes to all online players in the next
	 * tick. Can be called from any thread.
	 */
	public void reloadPlayers() {
		if (isReady()) {
			platform.updateAllPlayers();
		}
	}

	/**
	 * Takes temporary groups and permissions away that ended
	 * 
	 * @param now The current time
	 */
	public void removeExpired(Instant now) {
		List<String> players = ph.removeExpired(now);
		if (!players.isEmpty()) {
			platform.getLogger().info("Temporary groups or permissions ended for " + String.join(", ", players));
			reloadPlayers();
		}
	}

	/**
	 * Gets the groups of a player
	 * 
	 * @param player The name of the player
	 * @return The groups, the one that decides about permissions comes last
	 */
	public List<Group> getGroups(String player) {
		return getGroups(player, configFile.isRankDecisive());
	}

	/**
	 * Gets the groups of a player
	 * 
	 * @param player      The name of the player
	 * @param rankDecides True for the rule of version 2.0.0, see {@link PermissionResolver#sort}
	 * @return The groups, the one that decides about permissions comes last
	 */
	public List<Group> getGroups(String player, boolean rankDecides) {
		return PermissionResolver.sort(ph.getGroups(player).stream().map(gh::getGroup).filter(Objects::nonNull).toList(), rankDecides);
	}

	/**
	 * Sets the default group and adds the players that are online. Everybody else gets it at the next join.
	 * 
	 * @param g The group
	 * @return True if it worked, false if the group doesn't exist or couldn't be saved
	 */
	public boolean setDefaultGroup(Group g) {
		if (!gh.setDefault(g)) {
			return false;
		}
		for (PlatformPlayer p : platform.getOnlinePlayers()) {
			if (!ph.isExcluded(p.getName())) {
				ph.addGroup(g, p.getName());
			}
		}
		reloadPlayers();
		return true;
	}

	private Connection connect(PlatformPlayer p) {
		String name = p.getName();
		if (!configFile.isUuidCheckEnabled()) {
			return ph.addPlayer(name) ? Connection.NEW : Connection.KNOWN;
		}
		Connection connection = ph.connect(p.getUniqueId(), name);
		if (connection == Connection.BOUND && !p.hasPlayedBefore()) {
			platform.getLogger().warning(name + " is new on this server, but got the groups and permissions that were already saved for this name.");
		} else if (connection == Connection.RENAMED) {
			platform.getLogger().info(name + " has a new name and keeps all groups and permissions.");
		} else if (connection == Connection.NAME_REUSED) {
			platform.getLogger().warning("The name " + name + " belonged to another player before (other UUID). The new player doesn't get "
					+ "the old groups and permissions, they are kept for the old player.");
		}
		return connection;
	}

	/**
	 * Adds a player to MyPermissions and the default group if needed
	 * 
	 * @param p The player that logs in or joins
	 * @return True if the permissions of the player can be applied now
	 */
	public boolean playerConnected(PlatformPlayer p) {
		if (!isReady()) {
			return false;
		}
		String name = p.getName();
		Connection connection = connect(p);
		if (connection == Connection.FAILED) {
			platform.getLogger().severe("The files of " + name + " can't be used, so the player gets no permissions. Check the folder players.");
			return false;
		}
		if ((connection == Connection.NEW || connection == Connection.NAME_REUSED) && p.isOp()) {
			// A new player can only have OP if it was given manually
			ph.setManualOp(name, true);
		}
		if (!ph.isExcluded(name)) {
			ph.addGroup(gh.getDefault(), name);
		}
		return true;
	}

	/**
	 * Checks if the player may get what is saved for the name now. Otherwise the player keeps everything.
	 * 
	 * @param uuid The UUID of the player
	 * @param name The name of the player
	 * @return False if it belongs to somebody else or can't be read at the moment
	 */
	public boolean canApply(UUID uuid, String name) {
		return ph.isKnown(name) && !(configFile.isUuidCheckEnabled() && ph.belongsToOther(uuid, name)) && ph.load(name);
	}

	/**
	 * Gives a player OP if one of the groups is opped and takes it away again if none is.
	 * Manually given OP is marked in the config file of the player and stays.
	 * 
	 * @param p The player
	 */
	public void updateOp(PlatformPlayer p) {
		boolean groupOp = isOpByGroup(p.getName());
		boolean manualOp = ph.isManualOp(p.getName());
		if (p.isOp()) {
			if (!groupOp && !manualOp && !isInBrokenGroup(p.getName())) {
				p.setOp(false);
			}
		} else {
			if (manualOp) {
				// The manual OP was taken away without /deop, for example while the server was stopped
				ph.setManualOp(p.getName(), false);
			}
			if (groupOp) {
				p.setOp(true);
			}
		}
	}

	/**
	 * Takes OP away from all offline players that only had it through a group. This has to
	 * happen before the server stops, see {@link #markManualOps()}.
	 */
	public void updateOfflineOps() {
		for (PlatformPlayer p : platform.getOperators()) {
			String name = getStoredName(p);
			if (!p.isOnline() && name != null && ph.isKnown(name) && ph.load(name) && !isOpByGroup(name) && !ph.isManualOp(name)
					&& !isInBrokenGroup(name)) {
				p.setOp(false);
			}
		}
	}

	/**
	 * Marks all operators without an opped group as manually opped. While the server is running
	 * such players lose their OP, so they were opped while it was stopped or before version 1.3.7.
	 */
	private void markManualOps() {
		for (PlatformPlayer p : platform.getOperators()) {
			String name = getStoredName(p);
			if (name != null && ph.isKnown(name) && ph.load(name) && !isOpByGroup(name) && !ph.isManualOp(name)
					&& !isInBrokenGroup(name)) {
				ph.setManualOp(name, true);
				platform.getLogger().info(name + " is OP without an opped group and was marked as manually opped.");
			}
		}
	}

	private String getStoredName(PlatformPlayer p) {
		String name = p.getName();
		return name == null ? null : ph.getStoredName(p.getUniqueId(), name);
	}

	/**
	 * Checks if at least one group of a player is opped
	 * 
	 * @param player The name of the player
	 * @return True if a group gives OP to the player
	 */
	private boolean isOpByGroup(String player) {
		for (String name : ph.getGroups(player)) {
			Group g = gh.getGroup(name);
			if (g != null && g.isOp()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Checks if a group of a player can't be read. Nobody knows if it has OP, so the player keeps it.
	 * 
	 * @param player The name of the player
	 * @return True if the files of a group have a mistake
	 */
	private boolean isInBrokenGroup(String player) {
		return ph.getGroups(player).stream().anyMatch(gh::isBroken);
	}

	/**
	 * Removes what the server has of a deleted group. Has to be
	 * called on the main thread.
	 * 
	 * @param g The deleted group
	 */
	public void groupDeleted(Group g) {
		platform.groupRemoved(g.getName());
		platform.groupsChanged();
		reloadPlayers();
	}
}
