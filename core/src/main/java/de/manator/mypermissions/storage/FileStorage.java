package de.manator.mypermissions.storage;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

import de.manator.mypermissions.io.FileHandler;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;

/**
 * Saves groups and players as text files, one folder for each of them
 * @author ManatorDE
 */
public class FileStorage implements Storage {

	private static final Logger LOGGER = Logger.getLogger("MyPermissions");
	private static final String DATA = "data.yml";
	private static final String CONFIG = "config.yml";
	private static final String GROUPS = "groups.yml";
	private static final String PERMISSIONS = "permissions.yml";
	private static final String NEGATED_PERMISSIONS = "negated_permissions.yml";

	private final File groupFolder;
	private final File defaultFile;
	private final File playersFolder;

	/**
	 * The constructor of FileStorage
	 * @param dataFolder The data folder of the plugin
	 */
	public FileStorage(File dataFolder) {
		groupFolder = new File(dataFolder, "groups");
		defaultFile = new File(groupFolder, "default.yml");
		playersFolder = new File(dataFolder, "players");
		groupFolder.mkdirs();
		playersFolder.mkdirs();
	}

	@Override
	public SavedGroups readGroups() throws IOException {
		File[] folders = groupFolder.listFiles(File::isDirectory);
		if (folders == null) {
			throw new IOException("The folder " + groupFolder + " can't be read.");
		}
		Arrays.sort(folders);
		List<GroupData> groups = new ArrayList<>();
		Map<String, String> broken = new TreeMap<>();
		for (File folder : folders) {
			try {
				groups.add(readGroup(folder));
			} catch (IOException e) {
				broken.put(folder.getName(), e.getMessage());
			}
		}
		List<String> lines = readLines(defaultFile);
		return new SavedGroups(groups, broken, lines.isEmpty() ? null : lines.getFirst());
	}

	/**
	 * Reads the files of a group
	 * @throws IOException If the data.yml is missing or has a mistake, with a message for the admin
	 */
	private static GroupData readGroup(File folder) throws IOException {
		Map<String, String> data = new HashMap<>();
		try (InputStream in = new FileInputStream(new File(folder, DATA))) {
			String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(in.readAllBytes())).toString();
			for (String line : text.lines().toList()) {
				int colon = line.indexOf(':');
				if (colon > 0) {
					data.put(line.substring(0, colon).trim(), readValue(line));
				}
			}
		} catch (FileNotFoundException e) {
			throw new IOException("The file is missing or can't be opened.", e);
		} catch (CharacterCodingException e) {
			throw new IOException("The file isn't saved as UTF-8.", e);
		}

		String name = data.get("Name");
		if (name == null) {
			throw new IOException("The name is missing.");
		}
		if (!new File(folder.getParentFile(), name.trim() + "/data.yml").exists()) {
			throw new IOException("The name " + name.trim() + " differs from the name of the folder.");
		}
		String rank = data.get("Rank");
		if (rank == null) {
			throw new IOException("The rank is missing.");
		}
		int number;
		try {
			number = Integer.parseInt(rank.trim());
		} catch (NumberFormatException e) {
			throw new IOException("The rank has to be a whole number, but is \"" + rank.trim() + "\".", e);
		}
		String parent = data.get("Parent");
		return new GroupData(name.trim(), number, data.get("Prefix"), data.get("Suffix"),
				Boolean.parseBoolean(data.getOrDefault("OP", "false").trim()), parent == null ? null : parent.trim(),
				readLines(new File(folder, PERMISSIONS)), readLines(new File(folder, NEGATED_PERMISSIONS)));
	}

	/**
	 * Gets the value of a line like "Prefix: [Admin] ". Spaces inside and behind the value are kept.
	 */
	private static String readValue(String line) {
		if (line == null) {
			return null;
		}
		String value = line.substring(line.indexOf(':') + 1);
		if (value.isBlank()) {
			return null;
		}
		return value.startsWith(" ") ? value.substring(1) : value;
	}

	@Override
	public boolean saveGroup(GroupData group) {
		File folder = new File(groupFolder, group.name());
		if (!folder.isDirectory() && !folder.mkdirs() || !writeIfChanged(group.permissions(), new File(folder, PERMISSIONS))
				|| !writeIfChanged(group.negatedPermissions(), new File(folder, NEGATED_PERMISSIONS))) {
			return false;
		}
		List<String> data = new ArrayList<>(List.of(
						"Name: " + group.name(),
						"Rank: " + group.rank(),
						"Prefix: " + (group.prefix() == null ? "" : group.prefix()),
						"Suffix: " + (group.suffix() == null ? "" : group.suffix()),
						"OP: " + group.op()));
		if (group.parent() != null) {
			data.add("Parent: " + group.parent());
		}
		return writeIfChanged(data, new File(folder, DATA));
	}

	private static boolean writeIfChanged(List<String> lines, File file) {
		try {
			if (file.exists() && FileHandler.readLines(file).equals(lines)) {
				return true;
			}
		} catch (IOException e) {
			LOGGER.log(Level.WARNING, "{0} It is written again.", e.getMessage());
		}
		return FileHandler.writeLines(lines, file);
	}

	@Override
	public boolean deleteGroup(String name) {
		File folder = new File(groupFolder, name);
		FileHandler.removeRecursive(folder);
		return !folder.exists();
	}

	@Override
	public boolean saveDefaultGroup(String name) {
		return name == null ? !defaultFile.exists() || defaultFile.delete() : FileHandler.writeLine(name, defaultFile);
	}

	private File[] getPlayerFolders() throws IOException {
		File[] folders = playersFolder.listFiles(File::isDirectory);
		if (folders == null) {
			throw new IOException("The folder " + playersFolder + " can't be read.");
		}
		return folders;
	}

	/**
	 * Leaves out players whose files can't be read. As long as nobody knows them, nothing overwrites their files.
	 */
	@Override
	public Map<String, PlayerData> readPlayers() throws IOException {
		Map<String, PlayerData> players = new HashMap<>();
		for (File folder : getPlayerFolders()) {
			try {
				players.put(folder.getName(), PlayerFormat.parse(Map.of(Kind.GROUP, readLines(new File(folder, GROUPS))),
						readLines(new File(folder, CONFIG))));
			} catch (IOException e) {
				LOGGER.log(Level.SEVERE, "The player {0} is left out until the files are fixed. {1}",
						new Object[] { folder.getName(), e.getMessage() });
			}
		}
		return players;
	}

	@Override
	public Map<String, PlayerData> readCompletePlayers() throws IOException {
		Map<String, PlayerData> players = new HashMap<>();
		for (File folder : getPlayerFolders()) {
			try {
				players.put(folder.getName(), readPlayer(folder.getName()));
			} catch (IOException e) {
				throw new IOException("The player " + folder.getName() + " can't be read. " + e.getMessage(), e);
			}
		}
		return players;
	}

	@Override
	public PlayerData readPlayer(String name) throws IOException {
		File folder = new File(playersFolder, name);
		if (!folder.isDirectory()) {
			return null;
		}
		Map<Kind, List<String>> lists = new HashMap<>();
		for (Kind kind : Kind.values()) {
			lists.put(kind, readLines(getFile(folder, kind)));
		}
		return PlayerFormat.parse(lists, readLines(new File(folder, CONFIG)));
	}

	private static File getFile(File folder, Kind kind) {
		return new File(folder, switch (kind) {
			case GROUP -> GROUPS;
			case PERMISSION -> PERMISSIONS;
			case NEGATION -> NEGATED_PERMISSIONS;
		});
	}

	private static List<String> readLines(File file) throws IOException {
		return PlayerFormat.clean(FileHandler.readLines(file));
	}

	@Override
	public boolean createPlayer(String name, PlayerData data) {
		return new File(playersFolder, name).mkdirs() && save(name, null, data);
	}

	@Override
	public boolean changePlayer(String name, PlayerData old, PlayerData changed, UnaryOperator<PlayerData> change) {
		return save(name, old, changed);
	}

	private boolean save(String name, PlayerData old, PlayerData data) {
		File folder = new File(playersFolder, name);
		for (Kind kind : Kind.values()) {
			List<String> lines = PlayerFormat.toLines(data, kind);
			if ((old == null || !lines.equals(PlayerFormat.toLines(old, kind)))
					&& !FileHandler.writeLines(lines, getFile(folder, kind))) {
				return false;
			}
		}
		return old != null && data.settings().equals(old.settings())
				|| FileHandler.writeLines(PlayerFormat.toLines(data.settings()), new File(folder, CONFIG));
	}

	@Override
	public boolean movePlayer(String oldName, String newName) {
		File target = new File(playersFolder, newName);
		// On Windows, a name that only differs in upper and lower case is the same folder
		return (!target.exists() || oldName.equalsIgnoreCase(newName)) && new File(playersFolder, oldName).renameTo(target);
	}

	@Override
	public boolean isEmpty() {
		return isEmpty(groupFolder) && isEmpty(playersFolder);
	}

	private static boolean isEmpty(File folder) {
		File[] folders = folder.listFiles(File::isDirectory);
		return folders != null && folders.length == 0;
	}

	@Override
	public void addAll(SavedGroups groups, Map<String, PlayerData> players) throws IOException {
		for (GroupData group : groups.groups()) {
			check(saveGroup(group), group.name());
		}
		check(saveDefaultGroup(groups.defaultGroup()), "default.yml");
		for (Map.Entry<String, PlayerData> player : players.entrySet()) {
			check(createPlayer(player.getKey(), player.getValue()), player.getKey());
		}
	}

	private static void check(boolean saved, String name) throws IOException {
		if (!saved) {
			throw new IOException("The files of " + name + " couldn't be saved.");
		}
	}
}
