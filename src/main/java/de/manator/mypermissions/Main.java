package de.manator.mypermissions;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.UUID;

import de.manator.mypermissions.web.WebServerHTTPD;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import com.earth2me.essentials.Essentials;

import de.manator.mypermissions.commands.ExcludeFromDefaultCMD;
import de.manator.mypermissions.commands.ExcludeTab;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.GroupTab;
import de.manator.mypermissions.commands.MP;
import de.manator.mypermissions.commands.MPTab;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.commands.PermissionsTab;
import de.manator.mypermissions.config.ConfigFile;
import de.manator.mypermissions.events.ConfigEvents;
import de.manator.mypermissions.events.OpCommands;
import de.manator.mypermissions.events.PlayerJoin;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.players.PlayerUpdater;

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
	 * A reference to the PlayerHandler of MyPermissions
	 */
	private PlayerHandler ph;

	/**
	 * A map storing all permission nodes of all players
	 */
	private HashMap<UUID, PermissionAttachment> perms;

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
		gh = new GroupHandler(getDataFolder());
		if (gh.loadGroups()) {
			getLogger().info("Loaded groups!");
		} else {
			getLogger().severe("Some groups have mistakes in their files and are missing until you fix them and run /mp rl:");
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
		ph = new PlayerHandler(getDataFolder());
		markManualOps();
		getLogger().info("Players loaded!");

		getLogger().info("Loading commands...");
		registerCommands();
		getLogger().info("Commands loaded!");

		perms = new HashMap<>();

		getLogger().info("Registering listeners...");
		registerListeners();
		getLogger().info("Listeners registered!");
		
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
		}
	}

	/**
	 * A method that is used to register all listeners of MyPermissions
	 */
	private void registerListeners() {
		Bukkit.getPluginManager().registerEvents(new PlayerJoin(this), this);
		Bukkit.getPluginManager().registerEvents(new OpCommands(this), this);

		configs = new ConfigEvents(this);
		Bukkit.getPluginManager().registerEvents(configs, this);
	}

	/**
	 * A method that is used to register all commands of MyPermissions
	 */
	private void registerCommands() {
		commands = new LinkedList<>();

		commands.add("mp");
		getCommand("mp").setExecutor(new MP(this));
		getCommand("mp").setTabCompleter(new MPTab(this));

		commands.add("group");
		getCommand("group").setExecutor(new GroupCMD(this));
		getCommand("group").setTabCompleter(new GroupTab(this));

		commands.add("permissions");
		getCommand("permissions").setExecutor(new Permissions(this));
		getCommand("permissions").setTabCompleter(new PermissionsTab(this));

		commands.add("excludefromdefault");
		getCommand("excludefromdefault").setExecutor(new ExcludeFromDefaultCMD(this));
		getCommand("excludefromdefault").setTabCompleter(new ExcludeTab(this));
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
	 * A method used to reload the player data - Permissions - Grouos - Prefixes and
	 * suffixes
	 */
	public void reloadPlayers() {
		Bukkit.getScheduler().runTaskAsynchronously(this, new PlayerUpdater(this));
	}

	/**
	 * A method used to reload the player data of a single player
	 * 
	 * @param p The player that should be reloaded
	 */
	public void reloadPlayer(Player p) {
		// Every reload starts with an empty attachment, otherwise removed permissions would stay active
		PermissionAttachment old = getPerms().remove(p.getUniqueId());
		if (old != null) {
			try {
				old.remove();
			} catch (IllegalArgumentException e) {
				// The attachment belongs to an earlier connection of the player and is already gone
			}
		}
		PermissionAttachment attachment = p.addAttachment(this);
		getPerms().put(p.getUniqueId(), attachment);
		if (ph.getPlayers().contains(p.getName())) {
			Group prefix = null;
			for (String gr : ph.getGroups(p.getName())) {
				Group g = gh.getGroup(gr);
				if (g != null) {
					if (prefix == null || prefix.getRank() < g.getRank()) {
						prefix = g;
					}
					for (String perm : gh.getPermissions(gh.getGroup(gr))) {
						attachment.setPermission(perm, true);
					}
					for (String nperm : gh.getNegatedPermissions(gh.getGroup(gr))) {
						attachment.setPermission(nperm, false);
					}
				}
			}

			updateOp(p);

			for (String perm : ph.getPermissions(p.getName())) {
				attachment.setPermission(perm, true);
			}
			for (String nperm : ph.getNegatedPermissions(p.getName())) {
				attachment.setPermission(nperm, false);
			}
			String name = "";
			Team t = null;
			if (prefix != null) {
				Scoreboard s = Bukkit.getScoreboardManager().getMainScoreboard();

				if (s.getTeam(prefix.getName()) == null) {
					t = Bukkit.getScoreboardManager().getMainScoreboard().registerNewTeam(prefix.getName());
				} else {
					t = s.getTeam(prefix.getName());
				}
				t.setPrefix(prefix.getPrefix() != null ? prefix.getPrefix() : "");
				t.setSuffix(prefix.getSuffix() != null ? prefix.getSuffix() : "");
				if (prefix.getPrefix() != null) {
                    if(configFile.isPrefixSpaceEnabled()) {
                        name += prefix.getPrefix() + " ";
                    } else {
                        name += prefix.getPrefix();
                    }
                }
                name += ph.getPlayerNameColor(p.getName()) + p.getName() + ChatColor.WHITE;
                if (prefix.getSuffix() != null) {
                    if(configFile.isSuffixSpaceEnabled()) {
                        name += " " + prefix.getSuffix();
                    } else {
                        name += prefix.getSuffix();
                    }
                }
			}

			if (t != null) {
				t.addEntry(p.getName());
				p.setCustomName(name);
				p.setDisplayName(name);
				p.setPlayerListName(name);
				p.setCustomNameVisible(true);
			}
			p.updateCommands();
		}
	}

	/**
	 * Gives a player OP if one of the groups is opped and takes it away again if none is.
	 * Manually given OP is marked in the config file of the player and stays.
	 * 
	 * @param p The player
	 */
	private void updateOp(Player p) {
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
		LinkedList<String> players = ph.getPlayers();
		for (OfflinePlayer p : Bukkit.getOperators()) {
			String name = p.getName();
			if (!p.isOnline() && name != null && players.contains(name) && !isOpByGroup(name) && !ph.isManualOp(name)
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
		LinkedList<String> players = ph.getPlayers();
		for (OfflinePlayer p : Bukkit.getOperators()) {
			String name = p.getName();
			if (name != null && players.contains(name) && !isOpByGroup(name) && !ph.isManualOp(name)
					&& !isInBrokenGroup(name)) {
				ph.setManualOp(name, true);
				getLogger().info(name + " is OP without an opped group and was marked as manually opped.");
			}
		}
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
	 * Removes the scoreboard team and the config menu of a deleted group. Has to be
	 * called on the main thread.
	 * 
	 * @param g The deleted group
	 */
	public void groupDeleted(Group g) {
		Team t = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(g.getName());
		if (t != null) {
			t.unregister();
		}
		configs.updateGroups();
		reloadPlayers();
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
	 * Gets the perms HashMap
	 * 
	 * @return A HashMap of all permissions of all player
	 */
	public HashMap<UUID, PermissionAttachment> getPerms() {
		return perms;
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
