package de.manator.mypermissions.groups;

import java.util.LinkedList;
import java.util.List;
import java.util.function.Function;

import de.manator.mypermissions.storage.GroupData;

/**
 * A class used to represent a group
 * @author ManatorDE
 */
public class Group {
	/**
	 * The rank of the group
	 */
	private volatile int rank;
	
	/**
	 * The prefix of the group
	 */
	private volatile String prefix;
	
	/**
	 * The suffix of the group
	 */
	private volatile String suffix;
	
	/**
	 * The name of the group
	 */
	private volatile String name;
	
	/**
	 * The op state of the group
	 */
	private volatile boolean op;

	/**
	 * The permissions of the group. The list itself never changes, so every thread can read it.
	 */
	private volatile List<String> permissions = List.of();

	/**
	 * The negated permissions of the group
	 */
	private volatile List<String> negatedPermissions = List.of();

	/**
	 * The group from which this one inherits, or null
	 */
	private volatile Group parent;

	/**
	 * The name of the parent if it couldn't be loaded
	 */
	private volatile String missingParent;
	
	/**
	 * The constructor of Group
	 * @param name The name of the group
	 * @param rank The rank of the group
	 */
	public Group(String name, int rank) {
		this.setName(name);
		this.setRank(rank);
		this.prefix = null;
		this.suffix = null;
		this.op = false;
	}
	
	/**
	 * Creates a saved group. The parent is only known by name until all groups are read.
	 * @param data The saved values
	 */
	Group(GroupData data) {
		this(data.name(), data.rank());
		use(data);
	}

	/**
	 * Replaces all values
	 * @param data The saved values
	 */
	final void use(GroupData data) {
		rank = data.rank();
		prefix = data.prefix();
		suffix = data.suffix();
		op = data.op();
		permissions = data.permissions();
		negatedPermissions = data.negatedPermissions();
		parent = null;
		missingParent = data.parent();
	}

	/**
	 * Gets all values to save them
	 * @return The values
	 */
	GroupData toData() {
		return new GroupData(name, rank, prefix, suffix, op, getParentName(), permissions, negatedPermissions);
	}

	/**
	 * Gets the rank of the group
	 * @return The rank of the group
	 */
	public int getRank() {
		return rank;
	}

	/**
	 * Sets the rank of the group
	 * @param rank The new rank of the group
	 */
	public void setRank(int rank) {
		this.rank = rank;
	}

	/**
	 * Gets the prefix of the group
	 * @return The prefix of the group
	 */
	public String getPrefix() {
		return prefix;
	}

	/**
	 * Sets the prefix of the group
	 * @param prefix The new prefix of the group
	 */
	public void setPrefix(String prefix) {
		this.prefix = prefix;
	}
	
	/**
	 * Gets the suffix of the group
	 * @return The suffix of the group
	 */
	public String getSuffix() {
		return suffix;
	}
	
	/**
	 * Sets the suffix of the group
	 * @param suffix The new suffix of the group
	 */
	public void setSuffix(String suffix) {
		this.suffix = suffix;
	}
	
	/**
	 * Gets the name of the group
	 * @return The name of the group
	 */
	public String getName() {
		return name;
	}

	/**
	 * Sets the name of the group
	 * @param name The new name of the group
	 */
	public void setName(String name) {
		this.name = name;
	}
	
	/**
	 * Gets the op state of the group
	 * @return True if the group is opped, false if not
	 */
	public boolean isOp() {
		return op;
	}
	
	/**
	 * Sets the op state of the group
	 * @param op The new op state of the group
	 */
	public void setOp(boolean op) {
		this.op = op;
	}

	/**
	 * Gets the permissions of the group
	 * 
	 * @return A list that can't be changed
	 */
	public List<String> getPermissions() {
		return permissions;
	}

	void setPermissions(List<String> permissions) {
		this.permissions = List.copyOf(permissions);
	}

	/**
	 * Gets the negated permissions of the group
	 * 
	 * @return A list that can't be changed
	 */
	public List<String> getNegatedPermissions() {
		return negatedPermissions;
	}

	void setNegatedPermissions(List<String> negatedPermissions) {
		this.negatedPermissions = List.copyOf(negatedPermissions);
	}

	/**
	 * Gets the group from which this one inherits
	 * 
	 * @return The parent or null
	 */
	public Group getParent() {
		return parent;
	}

	/**
	 * Gets the name of the parent as it is saved
	 * 
	 * @return The name or null. The group could be missing, because its file has a mistake.
	 */
	String getParentName() {
		return parent == null ? missingParent : parent.getName();
	}

	void setParent(Group parent) {
		this.parent = parent;
		this.missingParent = null;
	}

	/**
	 * Gets this group and all groups from which it inherits
	 * 
	 * @return The groups, the oldest ancestor first and this group last
	 */
	public List<Group> getLineage() {
		LinkedList<Group> lineage = new LinkedList<>();
		for (Group g = this; g != null && !lineage.contains(g); g = g.parent) {
			lineage.addFirst(g);
		}
		return lineage;
	}

	/**
	 * Gets the prefix that is shown
	 * 
	 * @return The own prefix, the one of the closest ancestor that has one, or null
	 */
	public String getShownPrefix() {
		return getClosest(Group::getPrefix);
	}

	/**
	 * Gets the suffix that is shown
	 * 
	 * @return The own suffix, the one of the closest ancestor that has one, or null
	 */
	public String getShownSuffix() {
		return getClosest(Group::getSuffix);
	}

	private String getClosest(Function<Group, String> setting) {
		String closest = null;
		for (Group g : getLineage()) {
			String value = setting.apply(g);
			closest = value == null ? closest : value;
		}
		return closest;
	}
}
