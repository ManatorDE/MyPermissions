package de.manator.mypermissions;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Consumer;

import de.manator.mypermissions.web.WebServerHTTPD;
import org.bukkit.Bukkit;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Team;

import com.earth2me.essentials.Essentials;

import de.manator.mypermissions.commands.BukkitCommand;
import de.manator.mypermissions.commands.BukkitMP;
import de.manator.mypermissions.commands.BukkitSource;
import de.manator.mypermissions.commands.ExcludeFromDefaultCMD;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.commands.SubCommands;
import de.manator.mypermissions.config.ConfigFile;
import de.manator.mypermissions.events.ConfigEvents;
import de.manator.mypermissions.events.OpCommands;
import de.manator.mypermissions.events.PlayerEarlyJoin;
import de.manator.mypermissions.events.PlayerJoin;
import de.manator.mypermissions.events.PlayerLogin;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.platform.CommandSource;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.players.PlayerUpdater;
import de.manator.mypermissions.scheduler.FoliaScheduler;
import de.manator.mypermissions.scheduler.MainThreadScheduler;
import de.manator.mypermissions.scheduler.Scheduler;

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
	 * Groups, players and all rules that are the same on every kind of server
	 */
	private MyPermissions core;

	/**
	 * Runs tasks on the right thread
	 */
	private Scheduler scheduler;

	/**
	 * Applies all changes to the online players
	 */
	private PlayerUpdater updater;

	/**
	 * A reference to the events used for group configuration
	 */
	private ConfigEvents configs;

	/**
	 * A reference to the internal webserver
	 */
	private WebServerHTTPD server;

	/**
	 * A method called when the plugin gets enabled
	 */
	@Override
	public void onEnable() {
		scheduler = createScheduler();

		getLogger().info("Initializing bStats...");
		int pluginID = 16698;
		Metrics m = new Metrics(this, pluginID, scheduler::run);
		// Getting rid of the annoying warning
		m.toString();
		getLogger().info("Metrics initialized!");

		core = new MyPermissions(new BukkitPlatform(this));
		core.start();

		getLogger().info("Resetting scoreboard...");
		getGroupHandler().getGroups().forEach(group -> removeTeam(group.getName()));
		getLogger().info("Scoreboard reset!");

		getLogger().info("Loading commands...");
		registerCommands();
		getLogger().info("Commands loaded!");

		updater = new PlayerUpdater(this);

		getLogger().info("Registering listeners...");
		registerListeners();
		getLogger().info("Listeners registered!");
		scheduler.runTimer(() -> removeExpired(Instant.now()), 20);
		
		getLogger().info("Initializing webserver...");
		if(server == null) {
			if(getConfigFile().isWebServerEnabled()) {
                server = new WebServerHTTPD(core, getConfigFile().getWebserverPort());
            }
		}
		getLogger().info("Webserver initialized!");
		
		essentialsFix();
	}

	/**
	 * Finds the scheduler for this server. The tests replace it to behave like Folia.
	 * 
	 * @return The scheduler
	 */
	protected Scheduler createScheduler() {
		try {
			Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
			return new FoliaScheduler(this);
		} catch (ClassNotFoundException e) {
			return new MainThreadScheduler(this);
		}
	}

	/**
	 * Gets the scheduler of this server
	 * 
	 * @return The scheduler for all tasks of MyPermissions
	 */
	public Scheduler getScheduler() {
		return scheduler;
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
		if (core == null || getGroupHandler() == null) {
			return; // The plugin couldn't start, for example because the config.yml can't be read
		}
		getLogger().info("Resetting scoreboard...");
		getGroupHandler().getGroups().forEach(group -> removeTeam(group.getName()));
		getLogger().info("Scoreboard reset!");
		if(server != null) {
		    server.stop();
		    server = null; // Otherwise it would stay off when the plugin is enabled again
		}
		core.stop();
	}

	/**
	 * Checks if groups and players were loaded. While they are not, nobody can join and nothing can be changed.
	 *
	 * @return False if the storage couldn't be reached since the start
	 */
	public boolean isReady() {
		return core.isReady();
	}

	/**
	 * A method that is used to register all listeners of MyPermissions
	 */
	private void registerListeners() {
		Bukkit.getPluginManager().registerEvents(new PlayerJoin(this), this);
		Bukkit.getPluginManager().registerEvents(scheduler.hasRegions() ? new PlayerEarlyJoin(this) : new PlayerLogin(this), this);
		Bukkit.getPluginManager().registerEvents(new OpCommands(this), this);

		configs = new ConfigEvents(this);
		Bukkit.getPluginManager().registerEvents(configs, this);
	}

	/**
	 * A method that is used to register all commands of MyPermissions
	 */
	private void registerCommands() {
		commands = new LinkedList<>();

		registerCommand("mp", new BukkitMP(core));
		registerCommand("group", new GroupCMD(core, this::openMenu));
		registerCommand("permissions", new Permissions(core));
		registerCommand("excludefromdefault", new ExcludeFromDefaultCMD(core));
	}

	private void openMenu(CommandSource source, Group group) {
		if (source instanceof BukkitSource(Player player)) {
			player.openInventory(configs.getGroupConfig(group.getName()));
		}
	}

	private void registerCommand(String name, SubCommands command) {
		TabExecutor executor = new BukkitCommand(command);
		commands.add(name);
		getCommand(name).setExecutor(executor);
		getCommand(name).setTabCompleter(executor);
	}

	/**
	 * A method used to enable the essentials fix
	 */
	private void essentialsFix() {
		if (getConfigFile().getEssentialsDisplayNameDisabled()) {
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
					scheduler.runLater(new Runnable() {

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
	 * Gets everything that doesn't depend on the kind of server
	 * 
	 * @return A reference to the core
	 */
	public MyPermissions getCore() {
		return core;
	}

	/**
	 * Gets the reference to the GroupHandler of MyPermissions
	 * 
	 * @return A reference to the GroupHandler
	 */
	public GroupHandler getGroupHandler() {
		return core.getGroupHandler();
	}

	/**
	 * Gets the reference to the PlayerHandler of MyPermissions
	 * 
	 * @return A reference to the PlayerHandler
	 */
	public PlayerHandler getPlayerHandler() {
		return core.getPlayerHandler();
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
		return core.reload(done);
	}

	/**
	 * Checks if the files are being read again
	 * 
	 * @return True while a reload is running
	 */
	public boolean isReloading() {
		return core.isReloading();
	}

	/**
	 * Applies changed permissions, groups, prefixes and suffixes to all online players in the next
	 * tick. Can be called from any thread.
	 */
	public void reloadPlayers() {
		core.reloadPlayers();
	}

	/**
	 * Takes temporary groups and permissions away that ended
	 * 
	 * @param now The current time
	 */
	void removeExpired(Instant now) {
		core.removeExpired(now);
	}

	/**
	 * Gets the groups of a player
	 * 
	 * @param player The name of the player
	 * @return The groups, the one that decides about permissions comes last
	 */
	public List<Group> getGroups(String player) {
		return core.getGroups(player);
	}

	/**
	 * Sets the default group and adds the players that are online. Everybody else gets it at the next join.
	 * 
	 * @param g The group
	 * @return True if it worked, false if the group doesn't exist or couldn't be saved
	 */
	public boolean setDefaultGroup(Group g) {
		return core.setDefaultGroup(g);
	}

	/**
	 * Adds a player to MyPermissions and the default group if needed, and applies the permissions
	 * 
	 * @param p The player that logs in or joins
	 */
	public void playerConnected(Player p) {
		if (core.playerConnected(new BukkitPlayer(p))) {
			updater.update(p);
		}
	}

	/**
	 * Gives a player OP if one of the groups is opped and takes it away again if none is.
	 * Manually given OP is marked in the config file of the player and stays.
	 * 
	 * @param p The player
	 */
	public void updateOp(Player p) {
		core.updateOp(new BukkitPlayer(p));
	}

	/**
	 * Removes the scoreboard team and the config menu of a deleted group. Has to be
	 * called on the main thread.
	 * 
	 * @param g The deleted group
	 */
	public void groupDeleted(Group g) {
		core.groupDeleted(g);
	}

	/**
	 * Removes the scoreboard team of a group. Folia has no teams for plugins.
	 * 
	 * @param group The name of the group
	 */
	void removeTeam(String group) {
		if (scheduler.hasRegions()) {
			return;
		}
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
		return core.getConfigFile();
	}
}
