package de.manator.mypermissions.players;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.manator.mypermissions.groups.Group;

/**
 * Works out which permissions a player has. It doesn't need a running server.
 * @author ManatorDE
 */
public final class PermissionResolver {

	/**
	 * The start of the name of the permission that contains all permissions of a player
	 */
	public static final String PLAYER_PERMISSION = "mypermissions.player.";

	private PermissionResolver() {
	}

	/**
	 * Combines the permissions of the groups and of the player. The player beats the groups, a later
	 * group beats an earlier one, and inside of each of them a negated permission beats a granted one.
	 * @param groups The groups of the player
	 * @param player The data of the player
	 * @return The permissions in lower case in the order in which they have to be applied
	 */
	public static Map<String, Boolean> resolve(List<Group> groups, PlayerData player) {
		Map<String, Boolean> permissions = new LinkedHashMap<>();
		for (Group group : groups) {
			apply(permissions, group.getPermissions(), true);
			apply(permissions, group.getNegatedPermissions(), false);
		}
		apply(permissions, player.permissions(), true);
		apply(permissions, player.negatedPermissions(), false);
		return permissions;
	}

	private static void apply(Map<String, Boolean> permissions, List<String> names, boolean value) {
		for (String name : names) {
			String key = name.toLowerCase(Locale.ROOT);
			if (key.startsWith(PLAYER_PERMISSION)) {
				continue; // It would contain itself
			}
			// The last one has to stand at the end, because its children beat those before it
			permissions.remove(key);
			permissions.put(key, value);
		}
	}
}
