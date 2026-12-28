package de.manator.mypermissions.groups;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import de.manator.mypermissions.storage.FileStorage;
import de.manator.mypermissions.storage.GroupData;
import de.manator.mypermissions.storage.SavedGroups;
import de.manator.mypermissions.storage.Storage;

/**
 * A class used to handle all groups
 * 
 * @author ManatorDE
 */
public class GroupHandler {

	/**
	 * The allowed names for new groups. The name is used as folder name and in the web interface.
	 */
	private static final Pattern VALID_NAME = Pattern.compile("[\\p{L}\\p{N}_-]+");

	/**
	 * The place where the groups are saved
	 */
	private final Storage storage;

	/**
	 * A list of all groups
	 */
	private volatile List<Group> groups;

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
	private volatile boolean loaded = false;

	/**
	 * Counts all changes, so that loading the groups notices them
	 */
	private final AtomicInteger modifications = new AtomicInteger();

	/**
	 * The constructor of GroupHandler
	 * 
	 * @param dataFolder The dataFolder of the plugin
	 */
	public GroupHandler(File dataFolder) {
		this(new FileStorage(dataFolder));
	}

	/**
	 * The constructor of GroupHandler
	 * 
	 * @param storage The place where the groups are saved
	 */
	public GroupHandler(Storage storage) {
		this.storage = storage;
		this.groups = new CopyOnWriteArrayList<>();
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
	public boolean addGroup(String name) {
		return addNewGroup(name, new Group(name, 0));
	}

	/**
	 * Adds a group with all its settings except the parent
	 * 
	 * @param data The settings
	 * @return True if it worked, false if the name isn't possible, already exists or couldn't be saved
	 */
	public boolean addGroup(GroupData data) {
		Group g = new Group(data);
		g.setParent(null);
		return addNewGroup(data.name(), g);
	}

	private synchronized boolean addNewGroup(String name, Group g) {
		if (!isValidName(name) || groupExists(g) || isBroken(name) || !storage.saveGroup(g.toData())) {
			return false;
		}
		groups.add(g);
		modifications.incrementAndGet();
		return true;
	}

	/**
	 * Adds the group files of a group based of a super group
	 * 
	 * @param name The name of the group
	 * @param sg   The super group
	 * @return True if it worked, false if not
	 */
	public synchronized boolean addGroup(String name, Group sg) {
		if (!groupExists(sg)) {
			return false;
		}
		Group template = getGroup(sg.getName());
		Group g = new Group(name, template.getRank());
		g.setPermissions(template.getPermissions());
		g.setNegatedPermissions(template.getNegatedPermissions());
		return addNewGroup(name, g);
	}

	/**
	 * Deletes the group files of a group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public synchronized boolean deleteGroup(Group g) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		if (group.equals(getDefault())) {
			removeDefault();
		}
		for (Group child : getChildren(group)) {
			setParent(child, null);
		}
		if (!storage.deleteGroup(group.getName())) {
			return false;
		}
		groups.remove(group);
		modifications.incrementAndGet();
		return true;
	}

	/**
	 * Loads all groups from their files. If a file has a mistake, the groups stay as they were. Only
	 * when the server starts there is nothing to keep, then all other groups are loaded.
	 * @return True if all files were read, false if not. {@link #getLoadErrors()} tells the reasons.
	 */
	public boolean loadGroups() {
		while (true) {
			int before = modifications.get();
			SavedGroups saved;
			try {
				saved = storage.readGroups();
			} catch (IOException e) {
				loadErrors = List.of(e.getMessage());
				return false;
			}
			synchronized (this) {
				// A change during the reading could be missing in what was read
				if (before == modifications.get()) {
					return use(saved);
				}
			}
		}
	}

	private boolean use(SavedGroups saved) {
		List<String> errors = new ArrayList<>();
		Set<String> broken = new HashSet<>();
		saved.broken().forEach((name, reason) -> {
			errors.add("groups/" + name + "/data.yml: " + reason);
			broken.add(name.toLowerCase(Locale.ROOT));
		});
		List<Group> read = new ArrayList<>(saved.groups().stream().map(Group::new).toList());
		linkParents(read, errors);

		loadErrors = List.copyOf(errors);
		brokenGroups = Set.copyOf(broken);
		if (errors.isEmpty() || !loaded) {
			groups = new CopyOnWriteArrayList<>(read);
			defaultGroup = saved.defaultGroup();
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
	 * Tells what went wrong when the groups were loaded the last time
	 * @return One message for each file with a mistake, empty if there was none
	 */
	public List<String> getLoadErrors() {
		return loadErrors;
	}

	/**
	 * Checks if the groups were read at least once
	 * @return False if the storage couldn't be reached since the start
	 */
	public boolean isLoaded() {
		return loaded;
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
	 * Changes the settings of a group and saves them
	 */
	private synchronized boolean change(Group g, Consumer<Group> change) {
		if (!groupExists(g)) {
			return false;
		}
		Group group = getGroup(g.getName());
		GroupData old = group.toData();
		Group oldParent = group.getParent();
		change.accept(group);
		modifications.incrementAndGet();
		if (storage.saveGroup(group.toData())) {
			return true;
		}
		group.use(old);
		if (oldParent != null) {
			group.setParent(oldParent);
		}
		return false;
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
		return !group.getPermissions().contains(perm) && change(group, target -> target.setPermissions(with(group.getPermissions(), perm)));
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
		return group.getPermissions().contains(perm) && change(group, target -> target.setPermissions(without(group.getPermissions(), perm)));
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
		return !group.getNegatedPermissions().contains(nperm) && change(group, target -> target.setNegatedPermissions(with(group.getNegatedPermissions(), nperm)));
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
		return group.getNegatedPermissions().contains(nperm) && change(group, target -> target.setNegatedPermissions(without(group.getNegatedPermissions(), nperm)));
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
		if (!storage.saveDefaultGroup(g.getName())) {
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
		if (getDefault() == null || !storage.saveDefaultGroup(null)) {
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
		return change(g, group -> group.setPermissions(perms));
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
		return change(g, group -> group.setNegatedPermissions(perms));
	}
}
