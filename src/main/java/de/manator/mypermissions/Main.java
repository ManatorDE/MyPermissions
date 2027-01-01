package de.manator.mypermissions;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import de.manator.mypermissions.web.WebServerHTTPD;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import com.earth2me.essentials.Essentials;

import de.manator.mypermissions.commands.ExcludeFromDefaultCMD;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.MP;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.config.ConfigFile;
import de.manator.mypermissions.events.ConfigEvents;
import de.manator.mypermissions.events.OpCommands;
import de.manator.mypermissions.events.PlayerJoin;
import de.manator.mypermissions.events.PlayerLogin;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PermissionResolver;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.players.PlayerHandler.Connection;
import de.manator.mypermissions.players.PlayerUpdater;
import de.manator.mypermissions.storage.FileStorage;
import de.manator.mypermissions.storage.SqlStorage;
import de.manator.mypermissions.storage.Storage;

/**
 * The main class of MyPermissions
 * 
 * @author ManatorDE
 */
public class Main extends JavaPlugin {

	// Add permission by given command

	/**
	 * A list of all MyPermissions commands
	 */
	private LinkedList<String> commands;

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
	 * Applies all changes to the online players
	 */
	private PlayerUpdater updater;

	/**
	 * True while the files are read again
	 */
	private final AtomicBoolean reloading = new AtomicBoolean();

	/**
	 * Only one thread may remove the players of deleted groups at the same time
	 */
	private final Object formerPlayersLock = new Object();

	/**
	 * A reference to the events used for group configuration
	 */
	private ConfigEvents configs;

	/**
	 * A reference to the config file of MyPermissions
	 */
	private ConfigFile configFile;
	
	/**
	 * A reference to the internal webserver
	 */
	private WebServerHTTPD server;

	/**
	 * A method called when the plugin gets enabled
	 */
	@Override
	public void onEnable() {
		getLogger().info("Initializing bStats...");
		int pluginID = 16698;
		Metrics m = new Metrics(this, pluginID);
		// Getting rid of the annoying warning
		m.toString();
		getLogger().info("Metrics initialized!");

		getLogger().info("Loading files...");
		if (!getDataFolder().exists()) {
			getDataFolder().mkdirs();
		}
		configFile = new ConfigFile(getDataFolder(), "config.yml");
		getLogger().info("Files loaded!");
		if (configFile.isPasswordGenerated()) {
			getLogger().warning("The web interface has a new random password. You can find and change it in the config.yml (Web-Password).");
		}

		getLogger().info("Loading groups...");
		Storage storage = openStorage();
		gh = new GroupHandler(storage);
		if (gh.loadGroups()) {
			getLogger().info("Loaded groups!");
		} else {
			getLogger().severe(database != null ? "The groups can't be loaded. Nobody can join until it works:"
					: "Some groups have mistakes in their files and are missing until you fix them and run /mp rl:");
			gh.getLoadErrors().forEach(getLogger()::severe);
		}

		getLogger().info("Resetting scoreboard...");
		Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
		for (Group g : gh.getGroups()) {
			if (g != null && sb.getTeam(g.getName()) != null) {
				sb.getTeam(g.getName()).unregister();
			}
		}
		getLogger().info("Scoreboard reset!");

		getLogger().info("Loading players...");
		ph = new PlayerHandler(storage);
		if (isReady()) {
			markManualOps();
		}
		getLogger().info("Players loaded!");
		if (!configFile.isRankDecisive()) {
			getLogger().warning("Since version 2.0.0, the group with the higher rank wins if two groups disagree about a permission. "
					+ "This server still uses the old rule. Run /mp migrate to see what would change.");
		}

		getLogger().info("Loading commands...");
		registerCommands();
		getLogger().info("Commands loaded!");

		updater = new PlayerUpdater(this);
		reloading.set(false); // A reload that was running when the plugin stopped never ended

		getLogger().info("Registering listeners...");
		registerListeners();
		getLogger().info("Listeners registered!");
		Bukkit.getScheduler().runTaskTimer(this, () -> removeExpired(Instant.now()), 20, 20);
		
		getLogger().info("Initializing webserver...");
		if(server == null) {
			if(configFile.isWebServerEnabled()) {
                server = new WebServerHTTPD(this, configFile.getWebserverPort());
            }
		}
		getLogger().info("Webserver initialized!");
		
		essentialsFix();
	}

	/**
	 * A method that gets called when the plugin gets disabled
	 */
	@Override
	public void onDisable() {
		if (configs != null) {
			configs.closeAll();
		}
		if (updater != null) {
			updater.stop();
		}
		if (gh == null) {
			return; // The plugin couldn't start, for example because the config.yml can't be read
		}
		getLogger().info("Resetting scoreboard...");
		Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
		for (Group g : gh.getGroups()) {
			if (g != null && sb.getTeam(g.getName()) != null) {
				sb.getTeam(g.getName()).unregister();
			}
		}
		getLogger().info("Scoreboard reset!");
		if(server != null) {
		    server.stop();
		    server = null; // Otherwise it would stay off when the plugin is enabled again
		}
		if (database != null) {
			getLogger().info("Saving the last changes in the database...");
			database.stop();
		}
	}

	private Storage openStorage() {
		database = configFile.isDatabaseEnabled() ? connectDatabase() : null;
		if (database == null) {
			return new FileStorage(getDataFolder());
		}
		database.start(new SqlStorage.Listener() {
			@Override
			public void playerChanged(String name, PlayerData data) {
				if (ph != null && ph.use(name, data)) {
					runOnMainThread(() -> {
						Player player = Bukkit.getPlayerExact(name);
						if (player != null) {
							updater.update(player);
						}
					});
				}
			}

			@Override
			public void groupsChanged() {
				runOnMainThread(() -> reloadChanges(false));
			}

			@Override
			public void everythingChanged() {
				runOnMainThread(() -> reloadChanges(true));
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
		return SqlStorage.connect(configFile.getDatabaseUrl(), configFile.getDatabaseUser(), configFile.getDatabasePassword(), getLogger());
	}

	private void runOnMainThread(Runnable task) {
		if (isEnabled()) {
			Bukkit.getScheduler().runTask(this, task);
		}
	}

	/**
	 * Reads what other servers changed
	 */
	private void reloadChanges(boolean players) {
		if (!reload(players, loaded -> { })) {
			// The running reload could have read the older state
			Bukkit.getScheduler().runTaskLater(this, () -> reloadChanges(players), 10);
		}
	}

	/**
	 * Checks if groups and players were loaded. While they are not, nobody can join and nothing can be changed.
	 *
	 * @return False if the storage couldn't be reached since the start
	 */
	public boolean isReady() {
		return gh.isLoaded() && ph.isLoaded();
	}

	/**
	 * A method that is used to register all listeners of MyPermissions
	 */
	private void registerListeners() {
		Bukkit.getPluginManager().registerEvents(new PlayerJoin(this), this);
		Bukkit.getPluginManager().registerEvents(new PlayerLogin(this), this);
		Bukkit.getPluginManager().registerEvents(new OpCommands(this), this);

		configs = new ConfigEvents(this);
		Bukkit.getPluginManager().registerEvents(configs, this);
	}

	/**
	 * A method that is used to register all commands of MyPermissions
	 */
	private void registerCommands() {
		commands = new LinkedList<>();

		registerCommand("mp", new MP(this));
		registerCommand("group", new GroupCMD(this));
		registerCommand("permissions", new Permissions(this));
		registerCommand("excludefromdefault", new ExcludeFromDefaultCMD(this));
	}

	private void registerCommand(String name, TabExecutor executor) {
		commands.add(name);
		getCommand(name).setExecutor(executor);
		getCommand(name).setTabCompleter(executor);
	}

	/**
	 * A method used to enable the essentials fix
	 */
	private void essentialsFix() {
		if (configFile.getEssentialsDisplayNameDisabled()) {
			getLogger().info("Checking for essentials...");
			Essentials ess = (Essentials) Bukkit.getPluginManager().getPlugin("Essentials");
			if (ess != null) {
				if (ess.isEnabled()) {
					getLogger().info("Essentials found...");
					ess.getConfig().set("change-displayname", false);
					try {
						ess.getConfig().save(new File(ess.getDataFolder() + "/config.yml"));
					} catch (IOException e) {
						e.printStackTrace();
					}
					getLogger().info("Essentials custom nickname disabled!");
				} else {
					Bukkit.getScheduler().runTaskLater(this, new Runnable() {

						@Override
						public void run() {
							getLogger().info("Essentials found...");
							ess.getConfig().set("change-displayname", false);
							try {
								ess.getConfig().save(new File(ess.getDataFolder() + "/config.yml"));
							} catch (IOException e) {
								e.printStackTrace();
							}
							ess.reloadConfig();
							getLogger().info("Essentials custom nickname disabled!");
						}
					}, 5000);
				}
				ess.reloadConfig();
			} else {
				getLogger().info("Essentials not found!");
			}
		}
	}

	/**
	 * Gets a list of all MyPermissions commands
	 * 
	 * @return LinkedList with all MyPermissions commands as Strings
	 */
	public LinkedList<String> getCommands() {
		return commands;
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
	 * Gets the reference to the PlayerUpdater of MyPermissions
	 * 
	 * @return A reference to the PlayerUpdater
	 */
	public PlayerUpdater getPlayerUpdater() {
		return updater;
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
		Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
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
			if (!isEnabled()) {
				return;
			}
			Bukkit.getScheduler().runTask(this, () -> {
				reloading.set(false);
				if (!wasReady && isReady()) {
					markManualOps();
				}
				oldGroups.stream().filter(name -> gh.getGroup(name) == null).forEach(Main::removeTeam);
				configs.updateGroups();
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
			updater.updateAll();
		}
	}

	/**
	 * Takes temporary groups and permissions away that ended
	 * 
	 * @param now The current time
	 */
	void removeExpired(Instant now) {
		List<String> players = ph.removeExpired(now);
		if (!players.isEmpty()) {
			getLogger().info("Temporary groups or permissions ended for " + String.join(", ", players));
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
		for (Player p : Bukkit.getOnlinePlayers()) {
			if (!ph.isExcluded(p.getName())) {
				ph.addGroup(g, p.getName());
			}
		}
		reloadPlayers();
		return true;
	}

	private Connection connect(Player p) {
		String name = p.getName();
		if (!configFile.isUuidCheckEnabled()) {
			return ph.addPlayer(name) ? Connection.NEW : Connection.KNOWN;
		}
		Connection connection = ph.connect(p.getUniqueId(), name);
		if (connection == Connection.BOUND && !p.hasPlayedBefore()) {
			getLogger().warning(name + " is new on this server, but got the groups and permissions that were already saved for this name.");
		} else if (connection == Connection.RENAMED) {
			getLogger().info(name + " has a new name and keeps all groups and permissions.");
		} else if (connection == Connection.NAME_REUSED) {
			getLogger().warning("The name " + name + " belonged to another player before (other UUID). The new player doesn't get "
					+ "the old groups and permissions, they are kept for the old player.");
		}
		return connection;
	}

	/**
	 * Adds a player to MyPermissions and the default group if needed, and applies the permissions
	 * 
	 * @param p The player that logs in or joins
	 */
	public void playerConnected(Player p) {
		if (!isReady()) {
			return;
		}
		String name = p.getName();
		Connection connection = connect(p);
		if (connection == Connection.FAILED) {
			getLogger().severe("The files of " + name + " can't be used, so the player gets no permissions. Check the folder players.");
			return;
		}
		if ((connection == Connection.NEW || connection == Connection.NAME_REUSED) && p.isOp()) {
			// A new player can only have OP if it was given manually
			ph.setManualOp(name, true);
		}
		if (!ph.isExcluded(name)) {
			ph.addGroup(gh.getDefault(), name);
		}
		updater.update(p);
	}

	/**
	 * Gives a player OP if one of the groups is opped and takes it away again if none is.
	 * Manually given OP is marked in the config file of the player and stays.
	 * 
	 * @param p The player
	 */
	public void updateOp(Player p) {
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
		for (OfflinePlayer p : Bukkit.getOperators()) {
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
		for (OfflinePlayer p : Bukkit.getOperators()) {
			String name = getStoredName(p);
			if (name != null && ph.isKnown(name) && ph.load(name) && !isOpByGroup(name) && !ph.isManualOp(name)
					&& !isInBrokenGroup(name)) {
				ph.setManualOp(name, true);
				getLogger().info(name + " is OP without an opped group and was marked as manually opped.");
			}
		}
	}

	private String getStoredName(OfflinePlayer p) {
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
	 * Removes the scoreboard team, the config menu and the players of a deleted group. Has to be
	 * called on the main thread.
	 * 
	 * @param g The deleted group
	 */
	public void groupDeleted(Group g) {
		removeTeam(g.getName());
		configs.updateGroups();
		reloadPlayers();
		clearDeletedGroup(g.getName());
	}

	/**
	 * Checks if players still belong to a deleted group. A new group with its name would give them its
	 * rights, so it must not be created yet. If there are some, they are removed in the background.
	 * 
	 * @param name The name of the deleted group
	 * @return How many players still belong to it
	 */
	public int clearDeletedGroup(String name) {
		int players = ph.getPlayers(new Group(name, 0)).size();
		if (players > 0) {
			Bukkit.getScheduler().runTaskAsynchronously(this, () -> removeFormerPlayers(name));
		}
		return players;
	}

	/**
	 * Removes all players from a deleted group. Their files are changed one after the other, which takes
	 * a while for large groups, so it must not run on the main thread.
	 * 
	 * @param name The name of the deleted group
	 * @return True if nobody belongs to it anymore
	 */
	public boolean removeFormerPlayers(String name) {
		Group deleted = new Group(name, 0);
		synchronized (formerPlayersLock) {
			for (String player : ph.getPlayers(deleted)) {
				if (!isEnabled() || gh.getGroup(name) != null) {
					return false; // Whoever is in a new group with this name has to stay there
				}
				ph.removeGroup(deleted, player);
			}
			int left = ph.getPlayers(deleted).size();
			if (left > 0) {
				getLogger().warning(left + " players could not be removed from the deleted group " + name + ".");
			}
			return left == 0;
		}
	}

	private static void removeTeam(String group) {
		Team t = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(group);
		if (t != null) {
			t.unregister();
		}
	}

	/**
	 * Gets a reference to MyPermissions group config events
	 * 
	 * @return A reference to the ConfigEvents
	 */
	public ConfigEvents getConfigs() {
		return configs;
	}

	/**
	 * Gets the config file of my permissions
	 * 
	 * @return A reference to the ConfigFile object of MyPermissions
	 */
	public ConfigFile getConfigFile() {
		return configFile;
	}
}
