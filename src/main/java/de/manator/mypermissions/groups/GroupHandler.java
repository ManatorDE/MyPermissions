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
import java.util.regex.Pattern;

import de.manator.mypermissions.io.FileHandler;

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
	 * The folder to store all group data
	 */
	private File groupFolder;

	/**
	 * A list of all groups
	 */
	private volatile List<Group> groups;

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
	public boolean addGroup(String name, Group sg) {
		Group g = new Group(name, 0);
		if (!isValidName(name) || groupExists(g) || !groupExists(sg)) {
			return false;
		} else {
			LinkedList<String> permissions = getPermissions(sg);
			g.setRank(sg.getRank());
			if (!createGroupFile(g)) {
				return false;
			}
			groups.add(g);
			setPermissions(permissions, g);
			return true;
		}
	}

	/**
	 * Deletes the group files of a group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public boolean deleteGroup(Group g) {
		if (groupExists(g)) {
			Group defaultGroup = getDefault();
			if (defaultGroup != null && defaultGroup.getName().equalsIgnoreCase(g.getName())) {
				removeDefault();
			}
			File folder = new File(groupFolder.getAbsolutePath() + "/" + g.getName());
			deleteFiles(folder);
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

		loadErrors = List.copyOf(errors);
		brokenGroups = Set.copyOf(broken);
		if (errors.isEmpty() || !loaded) {
			groups = new CopyOnWriteArrayList<>(read);
			loaded = true;
		}
		return errors.isEmpty();
	}

	/**
	 * Reads the data.yml of a group
	 * @param folder The folder of the group
	 * @return The group
	 * @throws IOException If the file is missing or has a mistake, with a message for the admin
	 */
	private static Group readGroup(File folder) throws IOException {
		Map<String, String> data = new HashMap<>();
		try (InputStream in = new FileInputStream(new File(folder, "data.yml"))) {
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
		String op = data.get("OP");
		g.setOp(op != null && Boolean.parseBoolean(op.trim()));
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

	/**
	 * Sets the prefix of a group
	 * 
	 * @param g      The group
	 * @param prefix The new prefix
	 * @return True if it worked, false if not
	 */
	public boolean setPrefix(Group g, String prefix) {
		if (groupExists(g)) {
			getGroup(g.getName()).setPrefix(prefix);
			File groupDataFile = new File(groupFolder.getAbsolutePath() + "/" + g.getName() + "/data.yml");
			LinkedList<String> lines = FileHandler.getLines(groupDataFile);
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).startsWith("Prefix:")) {
					lines.set(i, "Prefix: " + prefix);
				}
			}
			FileHandler.writeLines(lines, groupDataFile);
			return true;
		} else {
			return false;
		}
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
		if (groupExists(g)) {
			File groupDataFile = new File(groupFolder.getAbsolutePath() + "/" + g.getName() + "/data.yml");
			getGroup(g.getName()).setPrefix(null);

			LinkedList<String> lines = FileHandler.getLines(groupDataFile);

			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).startsWith("Prefix:")) {
					lines.set(i, "Prefix:");
				}
			}

			FileHandler.writeLines(lines, groupDataFile);
			return true;
		} else {
			return false;
		}
	}

	/**
	 * Sets the suffix of a group
	 * 
	 * @param g      The group
	 * @param suffix The new prefix
	 * @return True if it worked, false if not
	 */
	public boolean setSuffix(Group g, String suffix) {
		if (groupExists(g)) {
			getGroup(g.getName()).setSuffix(suffix);
			File groupDataFile = new File(groupFolder.getAbsolutePath() + "/" + g.getName() + "/data.yml");
			LinkedList<String> lines = FileHandler.getLines(groupDataFile);
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).startsWith("Suffix:")) {
					lines.set(i, "Suffix: " + suffix);
				}
			}
			FileHandler.writeLines(lines, groupDataFile);
			return true;
		} else {
			return false;
		}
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
		if (groupExists(g)) {
			File groupDataFile = new File(groupFolder.getAbsolutePath() + "/" + g.getName() + "/data.yml");
			getGroup(g.getName()).setSuffix(null);

			LinkedList<String> lines = FileHandler.getLines(groupDataFile);

			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).startsWith("Suffix:")) {
					lines.set(i, "Suffix:");
				}
			}

			FileHandler.writeLines(lines, groupDataFile);
			return true;
		} else {
			return false;
		}
	}

	/**
	 * Sets the rank of a group
	 * 
	 * @param g    The group
	 * @param rank The new rank of the group
	 * @return True if it worked, false if not
	 */
	public boolean setRank(Group g, int rank) {
		if (groupExists(g)) {
			getGroup(g.getName()).setRank(rank);
			File groupDataFile = new File(groupFolder.getAbsolutePath() + "/" + g.getName() + "/data.yml");
			LinkedList<String> lines = FileHandler.getLines(groupDataFile);

			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).startsWith("Rank:")) {
					lines.set(i, "Rank: " + rank);
				}
			}

			FileHandler.writeLines(lines, groupDataFile);

			return true;
		} else {
			return false;
		}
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
	public boolean addPermission(Group g, String perm) {
		if (groupExists(g)) {
			File groupPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/permissions.yml");
			LinkedList<String> lines = FileHandler.getLines(groupPermissionsFile);
			if (!lines.contains(perm)) {
				lines.add(perm);
				FileHandler.writeLines(lines, groupPermissionsFile);
				return true;
			}
			return false;
		} else {
			return false;
		}
	}

	/**
	 * Removes a permission from a group
	 * 
	 * @param g    The group
	 * @param perm The permission
	 * @return True if it worked, false if not
	 */
	public boolean removePermission(Group g, String perm) {
		if (groupExists(g)) {
			File groupPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/permissions.yml");
			LinkedList<String> lines = FileHandler.getLines(groupPermissionsFile);
			if (lines.remove(perm)) {
				FileHandler.writeLines(lines, groupPermissionsFile);
				return true;
			}
			return false;
		} else {
			return false;
		}
	}

	/**
	 * Negates a permission for a group
	 * 
	 * @param g     The group
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public boolean negatePermission(Group g, String nperm) {
		if (groupExists(g)) {
			File groupNegatedPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/negated_permissions.yml");
			LinkedList<String> lines = FileHandler.getLines(groupNegatedPermissionsFile);
			if (!lines.contains(nperm)) {
				lines.add(nperm);
				FileHandler.writeLines(lines, groupNegatedPermissionsFile);
				return true;
			}
			return false;
		} else {
			return false;
		}
	}

	/**
	 * Removes a negation for a group
	 * 
	 * @param g     The group
	 * @param nperm The permission
	 * @return True if it worked, false if not
	 */
	public boolean removeNegatedPermission(Group g, String nperm) {
		if (groupExists(g)) {
			File groupNegatedPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/negated_permissions.yml");
			LinkedList<String> lines = FileHandler.getLines(groupNegatedPermissionsFile);

			if (lines.remove(nperm)) {
				FileHandler.writeLines(lines, groupNegatedPermissionsFile);
				return true;
			}
			return false;
		} else {
			return false;
		}
	}

	/**
	 * Gets the permissions of a group
	 * 
	 * @param g The group
	 * @return A LinkedList of all permissions of the group as Strings
	 */
	public LinkedList<String> getPermissions(Group g) {
		if (groupExists(g)) {
			File groupPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/permissions.yml");
			return FileHandler.getLines(groupPermissionsFile);
		}
		return new LinkedList<>();
	}

	/**
	 * Gets the negated permissions of a group
	 * 
	 * @param g The group
	 * @return A LinkedList of all negated permissions of the group as Strings
	 */
	public LinkedList<String> getNegatedPermissions(Group g) {
		if (groupExists(g)) {
			File groupNegatedPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/negated_permissions.yml");
			return FileHandler.getLines(groupNegatedPermissionsFile);
		}
		return new LinkedList<>();
	}

	/**
	 * Sets the op state of the group
	 * 
	 * @param g  The group
	 * @param op The new op state of the group
	 * @return True if it worked, false if not
	 */
	public boolean setOp(Group g, boolean op) {
		if (groupExists(g)) {
			File groupDataFile = new File(groupFolder.getAbsolutePath() + "/" + g.getName() + "/data.yml");
			LinkedList<String> lines = FileHandler.getLines(groupDataFile);
			for (int i = 0; i < lines.size(); i++) {
				if (lines.get(i).startsWith("OP:")) {
					if (op) {
						lines.set(i, "OP: true");
					} else {
						lines.set(i, "OP: false");
					}
				}
			}
			FileHandler.writeLines(lines, groupDataFile);
			getGroup(g.getName()).setOp(op);
			return true;
		} else {
			return false;
		}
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
		boolean exists = false;
		if (g != null) {
			for (Group gr : groups) {
				if (gr.getName().equalsIgnoreCase(g.getName())) {
					exists = true;
					break;
				}
			}
		}
		return exists;
	}

	/**
	 * A method used to create a groups files
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	private boolean createGroupFile(Group g) {
		File folder = new File(groupFolder.getAbsolutePath() + "/" + g.getName());
		File groupDataFile = new File(folder + "/data.yml");
		File groupPermissionsFile = new File(folder + "/permissions.yml");
		File groupNegatedPermissionsFile = new File(folder.getAbsolutePath() + "/negated_permissions.yml");
		if (folder.exists()) {
			return false;
		} else {
			folder.mkdirs();
			try {
				groupDataFile.createNewFile();
				groupPermissionsFile.createNewFile();
				groupNegatedPermissionsFile.createNewFile();

				if (g.getName() != null) {

					LinkedList<String> lines = new LinkedList<>();

					lines.add("Name: " + g.getName());
					lines.add("Rank: " + g.getRank());
					if (g.getPrefix() != null) {
						lines.add("Prefix: " + g.getPrefix());
					} else {
						lines.add("Prefix: ");
					}
					if (g.getSuffix() != null) {
						lines.add("Suffix: " + g.getSuffix());
					} else {
						lines.add("Suffix: ");
					}
					if (g.isOp()) {
						lines.add("OP: true");
					} else {
						lines.add("OP: false");
					}

					FileHandler.writeLines(lines, groupDataFile);

					return true;
				} else {
					return false;
				}
			} catch (IOException e) {
				e.printStackTrace();
				return false;
			}
		}
	}

	/**
	 * Gets a group object by its name
	 * 
	 * @param name The name of the group
	 * @return The group object
	 */
	public Group getGroup(String name) {
		Group g = null;
		for (Group gr : groups) {
			if (gr.getName().equalsIgnoreCase(name)) {
				g = gr;
				break;
			}
		}
		return g;
	}

	/**
	 * Setting a group as default group
	 * 
	 * @param g The group
	 * @return True if it worked, false if not
	 */
	public boolean setDefault(Group g) {
		if (groupExists(g)) {
			File defaultGroup = new File(groupFolder.getAbsolutePath() + "/default.yml");
			if (!defaultGroup.exists()) {
				try {
					defaultGroup.createNewFile();
				} catch (IOException e) {
					e.printStackTrace();
					return false;
				}
			}
			FileHandler.writeLine(g.getName(), defaultGroup);
			return true;
		} else {
			return false;
		}
	}
	
	/**
     * Deletes the default group
     * 
     * @return True, if the default group was deleted
     */
	public boolean removeDefault() {
	    if (groupExists(getDefault())) {
            File defaultGroup = new File(groupFolder.getAbsolutePath() + "/default.yml");
            if (!defaultGroup.exists()) {
                return false;
            }
            defaultGroup.delete();
            return true;
        } else {
            return false;
        }
	}

	/**
	 * Gets the default group
	 * 
	 * @return The default groups object
	 */
	public Group getDefault() {
		File defaultGroup = new File(groupFolder.getAbsolutePath() + "/default.yml");
		if (!defaultGroup.exists()) {
			try {
				defaultGroup.createNewFile();
				return null;
			} catch (IOException e) {
				e.printStackTrace();
				return null;
			}
		} else {
			LinkedList<String> def = FileHandler.getLines(defaultGroup);
			if (!def.isEmpty()) {
				return getGroup(def.get(0));
			}
			return null;
		}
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
		if (groupExists(g)) {
			File groupPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/permissions.yml");
			FileHandler.writeLines(perms, groupPermissionsFile);
			return true;
		} else {
			return false;
		}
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
		if (groupExists(g)) {
			File groupPermissionsFile = new File(
					groupFolder.getAbsolutePath() + "/" + g.getName() + "/negated_permissions.yml");
			FileHandler.writeLines(perms, groupPermissionsFile);
			return true;
		} else {
			return false;
		}
	}
}
