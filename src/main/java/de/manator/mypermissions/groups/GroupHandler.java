package de.manator.mypermissions.groups;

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
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import de.manator.mypermissions.io.FileHandler;

/**
 * A class used to handle all groups
 * 
 * @author ManatorDE
 */
public class GroupHandler {

	private static final String DATA = "data.yml";
	private static final String PERMISSIONS = "permissions.yml";
	private static final String NEGATED_PERMISSIONS = "negated_permissions.yml";

	/**
	 * The allowed names for new groups. The name is used as folder name and in the web interface.
	 */
	private static final Pattern VALID_NAME = Pattern.compile("[\\p{L}\\p{N}_-]+");

	/**
	 * The folder to store all group data
	 */
	private final File groupFolder;

	/**
	 * A list of all groups
	 */
	private volatile List<Group> groups;

	/**
	 * The file with the name of the default group
	 */
	private final File defaultFile;

	/**
	 * The name of the default group or null
	 */
	private volatile String defaultGroup;

	/**
	 * What went wrong when the groups were loaded the last time
	 */
	private volatile List<String> loadErrors = List.of();

	/**
	 * The lower case names of all groups whose files can't be read
	 */
	private volatile Set<String> brokenGroups = Set.of();

	/**
	 * True as soon as the groups were loaded once
	 */
	private boolean loaded = false;

	/**
	 * The constructor of GroupHandler
	 * 
	 * @param dataFolder The dataFolder of the plugin
	 */
	public GroupHandler(File dataFolder) {
		this.groupFolder = new File(dataFolder.getAbsolutePath() + "/groups");
		if (!this.groupFolder.exists()) {
			this.groupFolder.mkdirs();
		}
		this.groups = new CopyOnWriteArrayList<>();
		this.defaultFile = new File(groupFolder, "default.yml");
	}

	/**
	 * Checks if a name can be used for a new group
	 * 
	 * @param name The name of the group
	 * @return True if the name only contains letters, digits, _ and -
	 */
	public static boolean isValidName(String name) {
		return name != null && VALID_NAME.matcher(name).matches();
	}

	/**
	 * Adds the group files of a group
	 * 
	 * @param name The name of the group
	 * @return True if it worked, false if not
	 */
	public synchronized boolean addGroup(String name) {
		Group g = new Group(name, 0);
		if (!isValidName(name) || groupExists(g)) {
			return false;
		} else {
			if (!createGroupFile(g)) {
				return false;
			}
			groups.add(g);
			return true;
		}
	}

	/**
	 * Adds the group files of a group based of a super group
	 * 
	 * @param name The name of the group
	 * @param sg   The super group
	 * @return True if it worked, false if not
	 */
	public synchronized boolean addGroup(String name, Group sg) {
		Group g = new Group(name, 0);
		if (!isValidName(name) || groupExists(g) || !groupExists(sg)) {
			return false;
		} else {
			LinkedList<String> permissions = getPermissions(sg);
			LinkedList<String> negatedPermissions = getNegatedPermissions(sg);
			g.setRank(sg.getRank());
			if (!createGroupFile(g)) {
				return false;
			}
			groups.add(g);
			return setPermissions(permissions, g) && setNegatedPermissions(negatedPermissions, g);
		}
	}

	/**
	 * Deletes the group files of a group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public synchronized boolean deleteGroup(Group g) {
		if (groupExists(g)) {
			Group defaultGroup = getDefault();
			if (defaultGroup != null && defaultGroup.getName().equalsIgnoreCase(g.getName())) {
				removeDefault();
			}
			File folder = new File(groupFolder.getAbsolutePath() + "/" + g.getName());
			deleteFiles(folder);
			for (Group child : getChildren(g)) {
				setParent(child, null);
			}
			groups.remove(getGroup(g.getName()));
			return true;
		}
		return false;
	}
	
	private void deleteFiles(File f) {
		if(f.isDirectory() && Objects.requireNonNull(f.listFiles()).length != 0) {
			for(File file : Objects.requireNonNull(f.listFiles())) {
				deleteFiles(file);
			}
			f.delete();
		} else {
			f.delete();
		}
	}

	/**
	 * Loads all groups from their files. If a file has a mistake, the groups stay as they were. Only
	 * when the server starts there is nothing to keep, then all other groups are loaded.
	 * @return True if all files were read, false if not. {@link #getLoadErrors()} tells the reasons.
	 */
	public synchronized boolean loadGroups() {
		List<Group> read = new ArrayList<>();
		List<String> errors = new ArrayList<>();
		Set<String> broken = new HashSet<>();
		File[] folders = groupFolder.listFiles(File::isDirectory);
		if (folders == null) {
			errors.add("The folder " + groupFolder + " can't be read.");
		} else {
			Arrays.sort(folders);
			for (File folder : folders) {
				try {
					read.add(readGroup(folder));
				} catch (IOException e) {
					errors.add("groups/" + folder.getName() + "/data.yml: " + e.getMessage());
					broken.add(folder.getName().toLowerCase(Locale.ROOT));
				}
			}
		}

		linkParents(read, errors);

		loadErrors = List.copyOf(errors);
		brokenGroups = Set.copyOf(broken);
		if (errors.isEmpty() || !loaded) {
			groups = new CopyOnWriteArrayList<>(read);
			List<String> lines = defaultFile.exists() ? FileHandler.getLines(defaultFile) : List.of();
			defaultGroup = lines.isEmpty() ? null : lines.getFirst().trim();
			loaded = true;
		}
		return errors.isEmpty();
	}

	/**
	 * Replaces the names of the parents by the groups
	 */
	private static void linkParents(List<Group> read, List<String> errors) {
		for (Group g : read) {
			String name = g.getParentName();
			if (name == null) {
				continue;
			}
			Group parent = read.stream().filter(other -> other.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
			if (parent == null) {
				errors.add("groups/" + g.getName() + "/data.yml: The parent " + name + " doesn't exist or has a mistake.");
			} else if (parent.getLineage().contains(g)) {
				errors.add("groups/" + g.getName() + "/data.yml: The group can't inherit from " + name + ", because " + name
						+ " already inherits from it.");
			} else {
				g.setParent(parent);
			}
		}
	}

	/**
	 * Reads the data.yml of a group
	 * @param folder The folder of the group
	 * @return The group
	 * @throws IOException If the file is missing or has a mistake, with a message for the admin
	 */
	private static Group readGroup(File folder) throws IOException {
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
		Group g;
		try {
			g = new Group(name.trim(), Integer.parseInt(rank.trim()));
		} catch (NumberFormatException e) {
			throw new IOException("The rank has to be a whole number, but is \"" + rank.trim() + "\".", e);
		}
		g.setPrefix(data.get("Prefix"));
		g.setSuffix(data.get("Suffix"));
		String parent = data.get("Parent");
		g.setMissingParent(parent == null ? null : parent.trim());
		String op = data.get("OP");
		g.setOp(op != null && Boolean.parseBoolean(op.trim()));
		g.setPermissions(readPermissions(new File(folder, PERMISSIONS)));
		g.setNegatedPermissions(readPermissions(new File(folder, NEGATED_PERMISSIONS)));
		return g;
	}

	/**
	 * Tells what went wrong when the groups were loaded the last time
	 * @return One message for each file with a mistake, empty if there was none
	 */
	public List<String> getLoadErrors() {
		return loadErrors;
	}

	/**
	 * Checks if the files of a group exist but can't be read
	 * @param name The name of the group
	 * @return True if the group is broken, false if it is fine or doesn't exist
	 */
	public boolean isBroken(String name) {
		return brokenGroups.contains(name.toLowerCase(Locale.ROOT));
	}

	/**
	 * Gets the value of a line like "Prefix: [Admin] ". Spaces inside and behind the value are kept.
	 * 
	 * @param line The line of the data file
	 * @return The value or null if there is none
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

	private static List<String> readPermissions(File f) {
		if (!f.exists()) {
			return List.of();
		}
		return FileHandler.getLines(f).stream().map(String::trim).filter(line -> !line.isEmpty()).toList();
	}

	/**
	 * Changes the settings of a group and saves them
	 */
	private synchronized boolean change(Group g, Consumer<Group> change) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		change.accept(group);
		return saveData(group);
	}

	private boolean saveData(Group g) {
		return FileHandler.writeLines(List.of(
				"Name: " + g.getName(),
				"Rank: " + g.getRank(),
				"Prefix: " + (g.getPrefix() == null ? "" : g.getPrefix()),
				"Suffix: " + (g.getSuffix() == null ? "" : g.getSuffix()),
				"OP: " + g.isOp(),
				"Parent: " + (g.getParentName() == null ? "" : g.getParentName())), getFile(g, DATA));
	}

	private synchronized boolean savePermissions(Group g, List<String> permissions) {
		if (!FileHandler.writeLines(permissions, getFile(g, PERMISSIONS))) {
			return false;
		}
		g.setPermissions(permissions);
		return true;
	}

	private synchronized boolean saveNegatedPermissions(Group g, List<String> permissions) {
		if (!FileHandler.writeLines(permissions, getFile(g, NEGATED_PERMISSIONS))) {
			return false;
		}
		g.setNegatedPermissions(permissions);
		return true;
	}

	private File getFile(Group g, String name) {
		return new File(groupFolder, g.getName() + "/" + name);
	}

	private static List<String> with(List<String> list, String value) {
		List<String> changed = new ArrayList<>(list);
		changed.add(value);
		return changed;
	}

	private static List<String> without(List<String> list, String value) {
		return list.stream().filter(entry -> !entry.equals(value)).toList();
	}

	/**
	 * Sets the prefix of a group
	 * 
	 * @param g      The group
	 * @param prefix The new prefix
	 * @return True if it worked, false if not
	 */
	public boolean setPrefix(Group g, String prefix) {
		return change(g, group -> group.setPrefix(prefix));
	}

	/**
	 * Gets the prefix of a group
	 * 
	 * @param g The group
	 * @return The prefix as String
	 */
	public String getPrefix(Group g) {
		if (groupExists(g)) {
			return getGroup(g.getName()).getPrefix();
		} else {
			return null;
		}
	}

	/**
	 * Deletes the prefix of a group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public boolean deletePrefix(Group g) {
		return change(g, group -> group.setPrefix(null));
	}

	/**
	 * Sets the suffix of a group
	 * 
	 * @param g      The group
	 * @param suffix The new prefix
	 * @return True if it worked, false if not
	 */
	public boolean setSuffix(Group g, String suffix) {
		return change(g, group -> group.setSuffix(suffix));
	}

	/**
	 * Gets the suffix of a group
	 * 
	 * @param g The group
	 * @return The suffix as String
	 */
	public String getSuffix(Group g) {
		if (groupExists(g)) {
			return getGroup(g.getName()).getSuffix();
		} else {
			return null;
		}
	}

	/**
	 * Deletes the suffix of a group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public boolean deleteSuffix(Group g) {
		return change(g, group -> group.setSuffix(null));
	}

	/**
	 * Sets the rank of a group
	 * 
	 * @param g    The group
	 * @param rank The new rank of the group
	 * @return True if it worked, false if not
	 */
	public boolean setRank(Group g, int rank) {
		return change(g, group -> group.setRank(rank));
	}

	/**
	 * Sets the group from which a group inherits permissions, prefix and suffix. Rank and OP are not inherited.
	 * 
	 * @param g      The group
	 * @param parent The other group or null
	 * @return True if it worked, false if the parent doesn't exist or already inherits from the group
	 */
	public synchronized boolean setParent(Group g, Group parent) {
		Group other = parent == null ? null : getGroup(parent.getName());
		if (parent != null && (other == null || !groupExists(g) || other.getLineage().contains(getGroup(g.getName())))) {
			return false;
		}
		return change(g, group -> group.setParent(other));
	}

	/**
	 * Gets all groups that inherit directly from a group
	 * 
	 * @param g The group
	 * @return The groups
	 */
	public List<Group> getChildren(Group g) {
		return groups.stream().filter(other -> g != null && other.getParent() != null
				&& other.getParent().getName().equalsIgnoreCase(g.getName())).toList();
	}

	/**
	 * Gets the rank of a group
	 * 
	 * @param g The group
	 * @return The rank of a group
	 */
	public int getRank(Group g) {
		if (groupExists(g)) {
			return getGroup(g.getName()).getRank();
		} else {
			return -1;
		}
	}

	/**
	 * Adds a permission to a group
	 * 
	 * @param g    The group
	 * @param perm The permission
	 * @return True if it worked, false if not
	 */
	public synchronized boolean addPermission(Group g, String perm) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		return !group.getPermissions().contains(perm) && savePermissions(group, with(group.getPermissions(), perm));
	}

	/**
	 * Removes a permission from a group
	 * 
	 * @param g    The group
	 * @param perm The permission
	 * @return True if it worked, false if not
	 */
	public synchronized boolean removePermission(Group g, String perm) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		return group.getPermissions().contains(perm) && savePermissions(group, without(group.getPermissions(), perm));
	}

	/**
	 * Negates a permission for a group
	 * 
	 * @param g     The group
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public synchronized boolean negatePermission(Group g, String nperm) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		return !group.getNegatedPermissions().contains(nperm) && saveNegatedPermissions(group, with(group.getNegatedPermissions(), nperm));
	}

	/**
	 * Removes a negation for a group
	 * 
	 * @param g     The group
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public synchronized boolean removeNegatedPermission(Group g, String nperm) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		return group.getNegatedPermissions().contains(nperm) && saveNegatedPermissions(group, without(group.getNegatedPermissions(), nperm));
	}

	/**
	 * Gets the permissions of a group
	 * 
	 * @param g The group
	 * @return A LinkedList of all permissions of the group as Strings
	 */
	public LinkedList<String> getPermissions(Group g) {
		return groupExists(g) ? new LinkedList<>(getGroup(g.getName()).getPermissions()) : new LinkedList<>();
	}

	/**
	 * Gets the negated permissions of a group
	 * 
	 * @param g The group
	 * @return A LinkedList of all negated permissions of the group as Strings
	 */
	public LinkedList<String> getNegatedPermissions(Group g) {
		return groupExists(g) ? new LinkedList<>(getGroup(g.getName()).getNegatedPermissions()) : new LinkedList<>();
	}

	/**
	 * Sets the op state of the group
	 * 
	 * @param g  The group
	 * @param op The new op state of the group
	 * @return True if it worked, false if not
	 */
	public boolean setOp(Group g, boolean op) {
		return change(g, group -> group.setOp(op));
	}

	/**
	 * gets the op state of a group
	 * 
	 * @param g The group
	 * @return The op state of a group
	 */
	public boolean isOP(Group g) {
		if (groupExists(g)) {
			return getGroup(g.getName()).isOp();
		} else {
			return false;
		}
	}

	/**
	 * Checks if a group exists
	 * 
	 * @param g The group
	 * @return True if the group exists, false if not
	 */
	private boolean groupExists(Group g) {
		return g != null && getGroup(g.getName()) != null;
	}

	/**
	 * A method used to create a groups files
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	private boolean createGroupFile(Group g) {
		return new File(groupFolder, g.getName()).mkdirs() && saveData(g) && savePermissions(g, List.of())
				&& saveNegatedPermissions(g, List.of());
	}

	/**
	 * Gets a group object by its name
	 * 
	 * @param name The name of the group
	 * @return The group object
	 */
	public Group getGroup(String name) {
		for (Group group : groups) {
			if (group.getName().equalsIgnoreCase(name)) {
				return group;
			}
		}
		return null;
	}

	/**
	 * Setting a group as default group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public boolean setDefault(Group g) {
		return groupExists(g) && saveDefault(getGroup(g.getName()));
	}

	private synchronized boolean saveDefault(Group g) {
		if (!FileHandler.writeLine(g.getName(), defaultFile)) {
			return false;
		}
		defaultGroup = g.getName();
		return true;
	}
	
	/**
     * Deletes the default group
     * 
     * @return True, if the default group was deleted
     */
	public synchronized boolean removeDefault() {
		if (getDefault() == null || !defaultFile.delete()) {
			return false;
		}
		defaultGroup = null;
		return true;
	}

	/**
	 * Gets the default group
	 * 
	 * @return The default groups object
	 */
	public Group getDefault() {
		String name = defaultGroup;
		return name == null ? null : getGroup(name);
	}

	/**
	 * Gets a list of all groups
	 * 
	 * @return A LinkedList of all group objects
	 */
	public List<Group> getGroups() {
		return groups;
	}
	
	/**
	 * 
	 * Writes all given permissions into the permissions file
	 * 
	 * @param perms A list containing the permissions 
	 * @param g The group
	 * @return true, if it was successful
	 */
	public boolean setPermissions(List<String> perms, Group g) {
		return groupExists(g) && savePermissions(getGroup(g.getName()), perms);
	}
	
	
	/**
	 * 
	 * Writes all given permissions into the negated permissions file
	 * 
	 * @param perms A list containing the permissions 
	 * @param g The group
	 * @return true, if it was successful
	 */
	public boolean setNegatedPermissions(List<String> perms, Group g) {
		return groupExists(g) && saveNegatedPermissions(getGroup(g.getName()), perms);
	}
}
