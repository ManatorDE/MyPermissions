package de.manator.mypermissions.storage;

import java.util.List;

/**
 * A group as it is saved
 * @author ManatorDE
 * @param name The name
 * @param rank The rank
 * @param prefix The prefix or null
 * @param suffix The suffix or null
 * @param op True if the players of the group get OP
 * @param parent The name of the group from which it inherits, or null
 * @param permissions The permissions
 * @param negatedPermissions The negated permissions
 */
public record GroupData(String name, int rank, String prefix, String suffix, boolean op, String parent,
		List<String> permissions, List<String> negatedPermissions) {

	/**
	 * Copies the lists
	 */
	public GroupData {
		permissions = List.copyOf(permissions);
		negatedPermissions = List.copyOf(negatedPermissions);
	}
}
