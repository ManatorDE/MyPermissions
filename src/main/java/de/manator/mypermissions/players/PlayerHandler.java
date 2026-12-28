package de.manator.mypermissions.players;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

import org.bukkit.ChatColor;

import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.io.FileHandler;

/**
 * A class used to handle all player files. The groups of all players stay in memory, everything
 * else is kept for the players that were used last. Only changes are written to the files.
 * @author ManatorDE
 */
public class PlayerHandler {

	private static final String GROUPS = "groups.yml";
	private static final String PERMISSIONS = "permissions.yml";
	private static final String NEGATED_PERMISSIONS = "negated_permissions.yml";
	private static final String CONFIG = "config.yml";

	/**
	 * How many players are kept in memory with all their data
	 */
	private static final int CACHE_SIZE = 5000;

	/**
	 * A reference to the folder to store all player data
	 */
	private final File playersFolder;

	/**
	 * The names of all known players with their groups
	 */
	private volatile Map<String, List<String>> index = new ConcurrentHashMap<>();

	/**
	 * Only one reload may run at the same time
	 */
	private final Object reloadLock = new Object();

	/**
	 * The players that changed since the last reload started. What the reload read about them could
	 * be outdated. Only used while holding the lock of this object.
	 */
	private final Set<String> changedWhileReading = new HashSet<>();

	/**
	 * The players that were used last. Only used while holding the lock of this object.
	 */
	private final Map<String, PlayerData> cache = new LinkedHashMap<>(16, 0.75f, true) {
		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(Map.Entry<String, PlayerData> eldest) {
			return size() > CACHE_SIZE;
		}
	};

	/**
	 * The constructor of the PlayerHandler
	 * @param dataFolder The plugins data folder
	 */
	public PlayerHandler(File dataFolder) {
		this.playersFolder = new File(dataFolder.getAbsolutePath() + "/players");
		if (!this.playersFolder.exists()) {
			this.playersFolder.mkdirs();
		}
		reload();
	}

	/**
	 * Reads all files again. This can take a while on servers with many players, so it shouldn't
	 * run on the main thread while players are online. Everything else can go on in the meantime.
	 */
	public final void reload() {
		synchronized (reloadLock) {
			synchronized (this) {
				changedWhileReading.clear();
				cache.clear();
			}
			Map<String, List<String>> players = readIndex();
			synchronized (this) {
				for (String name : changedWhileReading) {
					players.put(name, index.get(name));
				}
				index = players;
				changedWhileReading.clear();
				cache.clear();
			}
		}
	}

	private Map<String, List<String>> readIndex() {
		Map<String, List<String>> players = new ConcurrentHashMap<>();
		File[] folders = playersFolder.listFiles(File::isDirectory);
		if (folders != null) {
			// Most players have the same groups, so they share the same list
			Map<List<String>, List<String>> shared = new ConcurrentHashMap<>();
			for (File folder : folders) {
				List<String> groups = List.copyOf(readList(new File(folder, GROUPS)));
				players.put(folder.getName(), shared.computeIfAbsent(groups, list -> list));
			}
		}
		return players;
	}

	/**
	 * Adds the player files of a player for MyPermissions 
	 * @param name The name of the player
	 * @return True if files were added, false if not
	 */
	public synchronized boolean addPlayer(String name) {
		File folder = new File(playersFolder, name);
		if (isKnown(name)) {
			return false;
		}
		if (folder.isDirectory()) { // Somebody copied it there since the last reload
			setGroups(name, read(name).groups());
			return false;
		}
		if (!folder.mkdirs()) {
			return false;
		}
		Map<String, String> settings = new LinkedHashMap<>();
		settings.put("ExcludeFromDefault", "false");
		settings.put("NameColor", ChatColor.WHITE.name());
		PlayerData data = new PlayerData(List.of(), List.of(), List.of(), settings);
		boolean saved = FileHandler.writeLines(data.groups(), new File(folder, GROUPS))
				&& FileHandler.writeLines(data.permissions(), new File(folder, PERMISSIONS))
				&& FileHandler.writeLines(data.negatedPermissions(), new File(folder, NEGATED_PERMISSIONS))
				&& FileHandler.writeLines(toLines(settings), new File(folder, CONFIG));
		cache.put(name, data);
		setGroups(name, data.groups());
		return saved;
	}

	private void setGroups(String name, List<String> groups) {
		index.put(name, groups);
		changedWhileReading.add(name);
	}

	/**
	 * Checks if a player is known to MyPermissions
	 * @param name The name of the player
	 * @return True if the player was on the server before
	 */
	public boolean isKnown(String name) {
		return index.containsKey(name);
	}

	/**
	 * Gets all data of a player
	 * @param name The name of the player
	 * @return The data, empty if the player is unknown
	 */
	public synchronized PlayerData getData(String name) {
		if (!isKnown(name)) {
			return PlayerData.EMPTY;
		}
		return cache.computeIfAbsent(name, this::read);
	}

	private PlayerData read(String name) {
		File folder = new File(playersFolder, name);
		Map<String, String> settings = new LinkedHashMap<>();
		for (String line : readList(new File(folder, CONFIG))) {
			int colon = line.indexOf(':');
			if (colon > 0) {
				settings.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
			}
		}
		return new PlayerData(readList(new File(folder, GROUPS)), readList(new File(folder, PERMISSIONS)),
				readList(new File(folder, NEGATED_PERMISSIONS)), settings);
	}

	/**
	 * Reads a file with one value per line
	 */
	private static List<String> readList(File f) {
		if (!f.exists()) {
			return List.of();
		}
		return FileHandler.getLines(f).stream().map(String::trim).filter(line -> !line.isEmpty()).toList();
	}

	/**
	 * Changes the data of a player and saves it
	 * @param name The name of the player
	 * @param change Creates the new data from the old data
	 * @return True if something changed, false if not or if the player is unknown
	 */
	private synchronized boolean change(String name, UnaryOperator<PlayerData> change) {
		if (!isKnown(name)) {
			return false;
		}
		PlayerData old = getData(name);
		PlayerData data = change.apply(old);
		if (data.equals(old) || !save(name, old, data)) {
			return false;
		}
		cache.put(name, data);
		setGroups(name, data.groups());
		return true;
	}

	private boolean save(String name, PlayerData old, PlayerData data) {
		File folder = new File(playersFolder, name);
		return (data.groups().equals(old.groups())
						|| FileHandler.writeLines(data.groups(), new File(folder, GROUPS)))
				&& (data.permissions().equals(old.permissions())
						|| FileHandler.writeLines(data.permissions(), new File(folder, PERMISSIONS)))
				&& (data.negatedPermissions().equals(old.negatedPermissions())
						|| FileHandler.writeLines(data.negatedPermissions(), new File(folder, NEGATED_PERMISSIONS)))
				&& (data.settings().equals(old.settings())
						|| FileHandler.writeLines(toLines(data.settings()), new File(folder, CONFIG)));
	}

	private static List<String> toLines(Map<String, String> settings) {
		List<String> lines = new ArrayList<>();
		settings.forEach((key, value) -> lines.add(key + ": " + value));
		return lines;
	}

	/**
	 * Adds a group to a players group file
	 * @param g The name of the group
	 * @param player The name of the player
	 * @return True if it worked, false if not
	 */
	public boolean addGroup(Group g, String player) {
		return g != null && change(player, data -> data.withGroups(PlayerData.with(data.groups(), g.getName())));
	}

	/**
	 * Removes a group from a players group file
	 * @param g The name of the group
	 * @param player The name of the player
	 * @return True if it worked, false if not
	 */
	public boolean removeGroup(Group g, String player) {
		return g != null && change(player, data -> data.withGroups(PlayerData.without(data.groups(), g.getName())));
	}

	/**
	 * Gets a list of all groups from a players group file
	 * @param player The name of the player
	 * @return LinkedList with all group names as Strings
	 */
	public LinkedList<String> getGroups(String player) {
		return new LinkedList<>(index.getOrDefault(player, List.of()));
	}

	/**
	 * Gets a list of all players known to MyPermissions
	 * @return LinkedList with player names as Strings
	 */
	public LinkedList<String> getPlayers() {
		return new LinkedList<>(index.keySet());
	}

	/**
	 * Gets all players of a group without reading any files
	 * @param g The group
	 * @return The names of the players in alphabetical order
	 */
	public List<String> getPlayers(Group g) {
		if (g == null) {
			return List.of();
		}
		List<String> players = new ArrayList<>();
		index.forEach((name, groups) -> {
			if (groups.contains(g.getName())) {
				players.add(name);
			}
		});
		players.sort(String.CASE_INSENSITIVE_ORDER);
		return Collections.unmodifiableList(players);
	}

	/**
	 * Checks if a  player is in a specific group
	 * @param player The name of the player
	 * @param g The name of the group
	 * @return True if the player is in the group, false if not
	 */
	public boolean isInGroup(String player, Group g) {
		return g != null && index.getOrDefault(player, List.of()).contains(g.getName());
	}
	
	/**
	 * Adds a permission to the permissions file of a player
	 * @param player The name of the player
	 * @param perm The permission
	 * @return True if it worked, false if not
	 */
	public boolean addPermission(String player, String perm) {
		return change(player, data -> data.withPermissions(PlayerData.with(data.permissions(), perm)));
	}

	/**
	 * Gets a list of all permissions from the permissions file of a player
	 * @param player The name of the player
	 * @return LinkedList with the permissions of the player as Strings
	 */
	public LinkedList<String> getPermissions(String player) {
		return new LinkedList<>(getData(player).permissions());
    }

	/**
	 * Removes a permission from the permissions file of a player
	 * @param player The name of the player
	 * @param perm The permission
	 * @return True if it worked, false if not
	 */
	public boolean removePermission(String player, String perm) {
		return change(player, data -> data.withPermissions(PlayerData.without(data.permissions(), perm)));
	}
	
	/**
	 * Adds a permission to the negated permissions file of a player
	 * @param player The name of the player
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public boolean negatePermission(String player, String nperm) {
		return change(player, data -> data.withNegatedPermissions(PlayerData.with(data.negatedPermissions(), nperm)));
	}

	/**
	 * Removes a permission from the negated permissions file of a player
	 * @param player The name of the player
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public boolean removeNegatedPermission(String player, String nperm) {
		return change(player, data -> data.withNegatedPermissions(PlayerData.without(data.negatedPermissions(), nperm)));
	}
	
	/**
	 * Gets a list of all permissions from the negated permissions file of a player
	 * @param player The name of the player
	 * @return LinkedList with the permissions of the player as Strings
	 */
	public LinkedList<String> getNegatedPermissions(String player) {
		return new LinkedList<>(getData(player).negatedPermissions());
	}
	
	/**
	 * Excludes a player from being added to the default group
	 * @param player The name of the player
	 * @param excluded True if the player should be excluded, false if not
	 * @return True if it worked
	 */
	public boolean excludeFromDefault(String player, boolean excluded) {
		return setConfigValue(player, "ExcludeFromDefault", Boolean.toString(excluded));
	}

	/**
	 * Checks if a player is excluded from being added to the default group
	 * @param player The name of the player
	 * @return True if the player is excluded, false if not
	 */
	public boolean isExcluded(String player) {
		return Boolean.parseBoolean(getConfigValue(player, "ExcludeFromDefault"));
	}

	/**
	 * Marks if a player got OP manually. OP without this mark belongs to the groups of the player.
	 * @param player The name of the player
	 * @param manualOp True if the player was opped manually
	 * @return True if it worked, false if not
	 */
	public boolean setManualOp(String player, boolean manualOp) {
		return setConfigValue(player, "ManualOp", Boolean.toString(manualOp));
	}

	/**
	 * Checks if a player got OP manually
	 * @param player The name of the player
	 * @return True if the player was opped manually, false if not
	 */
	public boolean isManualOp(String player) {
		return Boolean.parseBoolean(getConfigValue(player, "ManualOp"));
	}

	/**
	 * Gets a value from the config file of a player
	 * @param player The name of the player
	 * @param key The name of the value
	 * @return The value or null if it isn't set
	 */
	private String getConfigValue(String player, String key) {
		return getData(player).settings().get(key);
	}

	/**
	 * Sets a value in the config file of a player and keeps all other values
	 * @param player The name of the player
	 * @param key The name of the value
	 * @param value The new value
	 * @return True if it worked, false if the player doesn't exist
	 */
	private synchronized boolean setConfigValue(String player, String key, String value) {
		return change(player, data -> data.withSetting(key, value)) || value.equals(getConfigValue(player, key));
	}

	/**
	 * Writes all permissions from the list into the player permission file
	 * @param perms A list of permissions
	 * @param name The name of the player
	 * @return True if it worked, false if the player doesn't exist
	 */
	public boolean setPermissions(List<String> perms, String name) {
		return perms != null && isKnown(name)
				&& (change(name, data -> data.withPermissions(perms)) || getData(name).permissions().equals(perms));
	}
	
	/**
	 * Writes all permissions from the list into the player negated permission file
	 * @param perms A list of permissions
	 * @param name The name of the player
	 * @return True if it worked, false if the player doesn't exist
	 */
	public boolean setNegatedPermissions(List<String> perms, String name) {
		return perms != null && isKnown(name) && (change(name, data -> data.withNegatedPermissions(perms))
				|| getData(name).negatedPermissions().equals(perms));
	}

	/**
	 * Sets the color of the name of a player
	 * @param name The name of the player
	 * @param color The color
	 * @return True if it worked, false if the player doesn't exist
	 */
    public boolean setPlayerNameColor(String name, ChatColor color) {
        return setConfigValue(name, "NameColor", color.name());
    }

	/**
	 * Gets the color of the name of a player
	 * @param name The name of the player
	 * @return The color, white if none is set
	 */
    public ChatColor getPlayerNameColor(String name) {
        String color = getConfigValue(name, "NameColor");
        try {
            return color == null ? ChatColor.WHITE : ChatColor.valueOf(color);
        } catch (IllegalArgumentException e) {
            // Somebody edited the file by hand
            return ChatColor.WHITE;
        }
    }
}
