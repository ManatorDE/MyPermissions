package de.manator.mypermissions.players;

import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

import org.bukkit.ChatColor;

import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.io.FileHandler;
import de.manator.mypermissions.players.PlayerData.Entry;
import de.manator.mypermissions.players.PlayerData.Kind;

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
	private static final String UUID_KEY = "UUID";
	private static final String LAST_NAME = "LastName";

	/**
	 * Stands between the name of something temporary and its end
	 */
	private static final String UNTIL = " until ";

	/**
	 * How many players are kept in memory with all their data
	 */
	private static final int CACHE_SIZE = 5000;

	/**
	 * A reference to the folder to store all player data
	 */
	private final File playersFolder;

	/**
	 * What is always in memory
	 * @param groups The names of the groups of the player
	 * @param uuid The UUID of the player or null if the player didn't join since version 2.0.0
	 */
	private record Known(List<String> groups, UUID uuid) {
	}

	private static final Known UNKNOWN = new Known(List.of(), null);

	/**
	 * All known players by the name of their folder
	 */
	private volatile Map<String, Known> index = new ConcurrentHashMap<>();

	/**
	 * The name of the folder of each UUID
	 */
	private volatile Map<UUID, String> names = new ConcurrentHashMap<>();

	/**
	 * When the next group or permission of a player ends. Permissions are only included after they were
	 * read once, because nobody needs them before.
	 */
	private final Map<String, Instant> nextExpiry = new ConcurrentHashMap<>();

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
			Map<String, Known> players = readIndex();
			synchronized (this) {
				for (String name : changedWhileReading) {
					Known entry = index.get(name);
					if (entry == null) {
						players.remove(name);
					} else {
						players.put(name, entry);
					}
				}
				Map<UUID, String> newNames = new ConcurrentHashMap<>();
				players.forEach((name, entry) -> {
					if (entry.uuid() != null) {
						newNames.put(entry.uuid(), name);
					}
				});
				index = players;
				names = newNames;
				changedWhileReading.clear();
				cache.clear();
			}
		}
	}

	private Map<String, Known> readIndex() {
		Map<String, Known> players = new ConcurrentHashMap<>();
		File[] folders = playersFolder.listFiles(File::isDirectory);
		if (folders != null) {
			// Most players have the same groups, so they share the same list
			Map<List<String>, List<String>> shared = new ConcurrentHashMap<>();
			for (File folder : folders) {
				PlayerData data = readList(PlayerData.EMPTY, Kind.GROUP, folder).withoutExpired(Instant.now());
				if (data.getNextExpiry() != null) {
					nextExpiry.put(folder.getName(), data.getNextExpiry());
				}
				List<String> groups = data.groups();
				players.put(folder.getName(), new Known(shared.computeIfAbsent(groups, list -> list),
						getUuid(readSettings(folder))));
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
			setEntry(name, read(name));
			return false;
		}
		if (!folder.mkdirs()) {
			return false;
		}
		Map<String, String> settings = new LinkedHashMap<>();
		settings.put("ExcludeFromDefault", "false");
		settings.put("NameColor", ChatColor.WHITE.name());
		PlayerData data = new PlayerData(List.of(), List.of(), List.of(), Map.of(), settings);
		boolean saved = FileHandler.writeLines(data.groups(), new File(folder, GROUPS))
				&& FileHandler.writeLines(data.permissions(), new File(folder, PERMISSIONS))
				&& FileHandler.writeLines(data.negatedPermissions(), new File(folder, NEGATED_PERMISSIONS))
				&& FileHandler.writeLines(toLines(settings), new File(folder, CONFIG));
		cache.put(name, data);
		setEntry(name, data);
		return saved;
	}

	private void setEntry(String name, PlayerData data) {
		UUID uuid = getUuid(data.settings());
		index.put(name, new Known(data.groups(), uuid));
		if (uuid != null) {
			names.put(uuid, name);
		}
		changedWhileReading.add(name);
		updateNextExpiry(name, data);
	}

	private void updateNextExpiry(String name, PlayerData data) {
		Instant next = data.getNextExpiry();
		if (next == null) {
			nextExpiry.remove(name);
		} else {
			nextExpiry.put(name, next);
		}
	}

	/**
	 * Removes all groups and permissions that ended
	 * @param now The current time
	 * @return The names of the players that lost something
	 */
	public List<String> removeExpired(Instant now) {
		List<String> players = new ArrayList<>();
		nextExpiry.forEach((name, next) -> {
			if (!next.isAfter(now)) {
				if (!isKnown(name)) {
					nextExpiry.remove(name);
				} else if (change(name, data -> data.withoutExpired(now))) {
					players.add(name);
				}
			}
		});
		return players;
	}

	private static UUID getUuid(Map<String, String> settings) {
		String uuid = settings.get(UUID_KEY);
		try {
			return uuid == null ? null : UUID.fromString(uuid);
		} catch (IllegalArgumentException e) {
			return null; // Somebody edited the file by hand
		}
	}

	/**
	 * What happened when a player connected
	 */
	public enum Connection {
		/** The files already belong to the player */
		KNOWN,
		/** The player is on the server for the first time */
		NEW,
		/** The files existed without a UUID and now belong to the player */
		BOUND,
		/** The player has a new name and keeps everything */
		RENAMED,
		/** The name belonged to somebody else before. The new player starts without anything. */
		NAME_REUSED,
		/** The files couldn't be moved or saved, so nobody knows whose rights they contain */
		FAILED
	}

	/**
	 * Finds the files of a player by the UUID, because names can change and be reused. The folders are
	 * still named after the players. If the name of a folder belongs to somebody else now, the folder
	 * is named after the UUID until its owner comes back.
	 * @param uuid The UUID of the player
	 * @param name The current name of the player
	 * @return What happened
	 */
	public synchronized Connection connect(UUID uuid, String name) {
		Known current = index.get(name);
		if (current != null && uuid.equals(current.uuid())) {
			return Connection.KNOWN;
		}
		String oldName = names.get(uuid);
		if (current != null && oldName == null && (current.uuid() == null || isSwitchToOnlineMode(current.uuid(), uuid))) {
			return change(name, data -> data.withSetting(UUID_KEY, uuid.toString())) ? Connection.BOUND : Connection.FAILED;
		}
		if (current != null) {
			String newFolder = current.uuid() == null ? name + "-old" : current.uuid().toString();
			if (!change(name, data -> data.withSetting(LAST_NAME, name)) || !move(name, newFolder)) {
				return Connection.FAILED;
			}
		}
		if (oldName != null) {
			return move(oldName, name) ? Connection.RENAMED : Connection.FAILED;
		}
		if (!addPlayer(name) || !change(name, data -> data.withSetting(UUID_KEY, uuid.toString()))) {
			return Connection.FAILED;
		}
		return current == null ? Connection.NEW : Connection.NAME_REUSED;
	}

	/**
	 * Binds files from before version 2.0.0 to a player who isn't online
	 * @param uuid The UUID of the player
	 * @param name The name of the player
	 * @return True if it worked, false if the files or the player are already bound
	 */
	public synchronized boolean bind(UUID uuid, String name) {
		Known current = index.get(name);
		return current != null && current.uuid() == null && !names.containsKey(uuid)
				&& change(name, data -> data.withSetting(UUID_KEY, uuid.toString()));
	}

	/**
	 * Gets all players whose files are not bound to a UUID yet
	 * @return Their names
	 */
	public Set<String> getUnboundPlayers() {
		Set<String> players = new HashSet<>();
		index.forEach((name, entry) -> {
			if (entry.uuid() == null) {
				players.add(name);
			}
		});
		return players;
	}

	/**
	 * Servers in offline mode make up UUIDs of version 3 from the name, Mojang gives out version 4. Only
	 * the owner of the name can join with a UUID from Mojang. The other way round, anybody could claim the name.
	 */
	private static boolean isSwitchToOnlineMode(UUID old, UUID now) {
		return old.version() == 3 && now.version() == 4;
	}

	private boolean move(String oldName, String newName) {
		File target = new File(playersFolder, newName);
		if (isKnown(newName) || !new File(playersFolder, oldName).renameTo(target)) {
			return false;
		}
		cache.remove(oldName);
		index.remove(oldName);
		changedWhileReading.add(oldName);
		setEntry(newName, read(newName));
		return true;
	}

	/**
	 * Checks if the files with a name belong to another player
	 * @param uuid The UUID of the player
	 * @param name The name of the player
	 * @return True if the player must not get what is saved for the name
	 */
	public boolean belongsToOther(UUID uuid, String name) {
		UUID owner = index.getOrDefault(name, UNKNOWN).uuid();
		return owner != null && !owner.equals(uuid);
	}

	/**
	 * Gets the name under which the files of a player are stored
	 * @param uuid The UUID of the player
	 * @param name The name of the player, used if the UUID is unknown
	 * @return The name for all other methods
	 */
	public String getStoredName(UUID uuid, String name) {
		return names.getOrDefault(uuid, name);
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
	 * Finds a known player, even if upper and lower case are wrong
	 * @param name The typed name
	 * @return The name as it is stored, or null if the player is unknown
	 */
	public String findPlayer(String name) {
		if (isKnown(name)) {
			return name;
		}
		for (String known : index.keySet()) {
			if (known.equalsIgnoreCase(name)) {
				return known;
			}
		}
		return null;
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
		PlayerData data = cache.get(name);
		if (data == null) {
			PlayerData read = read(name);
			data = read.withoutExpired(Instant.now());
			if (!data.equals(read)) {
				save(name, read, data);
			}
			cache.put(name, data);
			updateNextExpiry(name, data);
		}
		return data;
	}

	private PlayerData read(String name) {
		File folder = new File(playersFolder, name);
		PlayerData data = new PlayerData(List.of(), List.of(), List.of(), Map.of(), readSettings(folder));
		for (Kind kind : Kind.values()) {
			data = readList(data, kind, folder);
		}
		return data;
	}

	private static String getFile(Kind kind) {
		return switch (kind) {
			case GROUP -> GROUPS;
			case PERMISSION -> PERMISSIONS;
			case NEGATION -> NEGATED_PERMISSIONS;
		};
	}

	/**
	 * Reads one list of a player. A line is a name, or for example "Vip until 2027-01-31T12:00:00Z".
	 */
	private static PlayerData readList(PlayerData data, Kind kind, File folder) {
		List<String> values = new ArrayList<>();
		Map<Entry, Instant> expiry = new HashMap<>(data.expiry());
		for (String line : readList(new File(folder, getFile(kind)))) {
			String value = line;
			int separator = line.lastIndexOf(UNTIL);
			if (separator > 0) {
				try {
					Instant until = Instant.parse(line.substring(separator + UNTIL.length()).trim());
					value = line.substring(0, separator).trim();
					expiry.put(new Entry(kind, value), until);
				} catch (DateTimeParseException e) {
					// Without a readable time the whole line stays the name, so nobody gets something forever by mistake
				}
			}
			values.add(value);
		}
		return new PlayerData(kind == Kind.GROUP ? values : data.groups(), kind == Kind.PERMISSION ? values : data.permissions(),
				kind == Kind.NEGATION ? values : data.negatedPermissions(), expiry, data.settings());
	}

	private static List<String> toLines(PlayerData data, Kind kind) {
		return data.get(kind).stream().map(value -> {
			Instant until = data.getExpiry(kind, value);
			return until == null ? value : value + UNTIL + until;
		}).toList();
	}

	private static Map<String, String> readSettings(File folder) {
		Map<String, String> settings = new LinkedHashMap<>();
		for (String line : readList(new File(folder, CONFIG))) {
			int colon = line.indexOf(':');
			if (colon > 0) {
				settings.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
			}
		}
		return settings;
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
		setEntry(name, data);
		return true;
	}

	private boolean save(String name, PlayerData old, PlayerData data) {
		File folder = new File(playersFolder, name);
		for (Kind kind : Kind.values()) {
			List<String> lines = toLines(data, kind);
			if (!lines.equals(toLines(old, kind)) && !FileHandler.writeLines(lines, new File(folder, getFile(kind)))) {
				return false;
			}
		}
		return data.settings().equals(old.settings())
				|| FileHandler.writeLines(toLines(data.settings()), new File(folder, CONFIG));
	}

	private static List<String> toLines(Map<String, String> settings) {
		List<String> lines = new ArrayList<>();
		settings.forEach((key, value) -> lines.add(key + ": " + value));
		return lines;
	}

	/**
	 * Gives something to a player for some time, or forever. If the player already has it for some time,
	 * the time is extended.
	 * @param player The name of the player
	 * @param kind What the player gets
	 * @param value The name of the group or permission
	 * @param duration How long the player has it, null if it is permanent
	 * @return True if it worked, false if the player is unknown or already has it permanently
	 */
	public boolean give(String player, Kind kind, String value, Duration duration) {
		return change(player, data -> {
			Instant until = data.getExpiry(kind, value);
			if (data.get(kind).contains(value) && until == null) {
				return data;
			}
			Instant start = until == null ? Instant.now().truncatedTo(ChronoUnit.SECONDS) : until;
			return data.with(kind, value, duration == null ? null : start.plus(duration));
		});
	}

	/**
	 * Adds a group to a players group file
	 * @param g The name of the group
	 * @param player The name of the player
	 * @return True if it worked, false if not
	 */
	public boolean addGroup(Group g, String player) {
		return g != null && change(player, data -> data.groups().contains(g.getName()) ? data : data.with(Kind.GROUP, g.getName(), null));
	}

	/**
	 * Removes a group from a players group file
	 * @param g The name of the group
	 * @param player The name of the player
	 * @return True if it worked, false if not
	 */
	public boolean removeGroup(Group g, String player) {
		return g != null && change(player, data -> data.with(Kind.GROUP, PlayerData.without(data.groups(), g.getName())));
	}

	/**
	 * Gets a list of all groups from a players group file
	 * @param player The name of the player
	 * @return LinkedList with all group names as Strings
	 */
	public LinkedList<String> getGroups(String player) {
		return new LinkedList<>(index.getOrDefault(player, UNKNOWN).groups());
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
		index.forEach((name, entry) -> {
			if (entry.groups().contains(g.getName())) {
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
		return g != null && index.getOrDefault(player, UNKNOWN).groups().contains(g.getName());
	}
	
	/**
	 * Adds a permission to the permissions file of a player
	 * @param player The name of the player
	 * @param perm The permission
	 * @return True if it worked, false if not
	 */
	public boolean addPermission(String player, String perm) {
		return change(player, data -> data.with(Kind.PERMISSION, PlayerData.with(data.permissions(), perm)));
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
		return change(player, data -> data.with(Kind.PERMISSION, PlayerData.without(data.permissions(), perm)));
	}
	
	/**
	 * Adds a permission to the negated permissions file of a player
	 * @param player The name of the player
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public boolean negatePermission(String player, String nperm) {
		return change(player, data -> data.with(Kind.NEGATION, PlayerData.with(data.negatedPermissions(), nperm)));
	}

	/**
	 * Removes a permission from the negated permissions file of a player
	 * @param player The name of the player
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public boolean removeNegatedPermission(String player, String nperm) {
		return change(player, data -> data.with(Kind.NEGATION, PlayerData.without(data.negatedPermissions(), nperm)));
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
				&& (change(name, data -> data.with(Kind.PERMISSION, perms)) || getData(name).permissions().equals(perms));
	}
	
	/**
	 * Writes all permissions from the list into the player negated permission file
	 * @param perms A list of permissions
	 * @param name The name of the player
	 * @return True if it worked, false if the player doesn't exist
	 */
	public boolean setNegatedPermissions(List<String> perms, String name) {
		return perms != null && isKnown(name) && (change(name, data -> data.with(Kind.NEGATION, perms))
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
