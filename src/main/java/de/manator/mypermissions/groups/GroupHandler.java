package de.manator.mypermissions.groups;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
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
	private LinkedList<Group> groups;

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
		this.groups = new LinkedList<Group>();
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
			groups.add(g);
			return createGroupFile(g);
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
			groups.add(g);
			LinkedList<String> permissions = getPermissions(sg);
			g.setRank(sg.getRank());
			boolean created = createGroupFile(g);
			if (created) {
				for (String s : permissions) {
					addPermission(g, s);
				}
			}
			return created;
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
	 * Loads all group files
	 * 
	 * @return True if it worked, false if not
	 */
	public boolean loadGroups() {
		File[] groupFiles = groupFolder.listFiles();
		groups = new LinkedList<>();
        if (groupFiles != null) {
            for (File f : groupFiles) {
                if (!f.getName().equalsIgnoreCase("default.yml")) {
                    String[] data = new String[5];
                    try {
                        BufferedReader br = new BufferedReader(new FileReader(new File(f.getAbsolutePath() + "/data.yml")));
                        for (int i = 0; i < 5; i++) {
                            data[i] = readValue(br.readLine());
                        }
                        br.close();
                        if (data[0] != null && data[1] != null && !data[0].isEmpty() && !data[1].isEmpty()) {
                            Group g = new Group(data[0].trim(), Integer.parseInt(data[1].trim()));
                            if (data[2] != null && !data[2].equalsIgnoreCase("")) {
                                g.setPrefix(data[2]);
                            }
                            if (data[3] != null && !data[3].equalsIgnoreCase("")) {
                                g.setSuffix(data[3]);
                            }
                            g.setOp(data[4] != null && Boolean.parseBoolean(data[4].trim()));
                            groups.add(g);
                        } else {
                            return false;
                        }
                    } catch (IOException e) {
                        e.printStackTrace();
                        return false;
                    }
                }
            }
        }
        return true;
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
	public LinkedList<Group> getGroups() {
		if(groups.isEmpty())
			loadGroups();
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
