package de.manator.mypermissions.players;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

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
	 * A permission or negation that somebody set
	 * @param group The group that contains it, or null if it is set for the player directly
	 * @param member The group of the player that is this group or inherits from it, or null
	 * @param node The permission as it was typed
	 * @param value True if it is granted, false if it is negated
	 */
	public record Setting(Group group, Group member, String node, boolean value) {
	}

	/**
	 * Sorts the groups of a player, so that the one that decides comes last
	 * @param groups The groups in the order in which they are saved
	 * @param rankDecides True if a higher rank beats a lower one. Between equal ranks, and if this is
	 *                    false, the group that is saved later wins.
	 * @return The sorted groups
	 */
	public static List<Group> sort(List<Group> groups, boolean rankDecides) {
		return rankDecides ? groups.stream().sorted(Comparator.comparingInt(Group::getRank)).toList() : groups;
	}

	/**
	 * Lists all permissions and negations of a player. Later ones beat earlier ones: the player beats the
	 * groups, a later group beats an earlier one and also what it inherits, and inside of each of them a negation beats a permission.
	 * @param groups The sorted groups of the player
	 * @param player The data of the player
	 * @return All settings in the order in which they have to be applied
	 */
	public static List<Setting> settings(List<Group> groups, PlayerData player) {
		List<Setting> settings = new ArrayList<>();
		for (Group member : groups) {
			for (Group group : member.getLineage()) {
				add(settings, group, member, group.getPermissions(), true);
				add(settings, group, member, group.getNegatedPermissions(), false);
			}
		}
		add(settings, null, null, player.permissions(), true);
		add(settings, null, null, player.negatedPermissions(), false);
		return settings;
	}

	private static void add(List<Setting> settings, Group group, Group member, List<String> nodes, boolean value) {
		for (String node : nodes) {
			if (!key(node).startsWith(PLAYER_PERMISSION)) { // It would contain itself
				settings.add(new Setting(group, member, node, value));
			}
		}
	}

	private static String key(String node) {
		return node.toLowerCase(Locale.ROOT);
	}

	/**
	 * Works out the result of all settings
	 * @param groups The sorted groups of the player
	 * @param player The data of the player
	 * @return The permissions in lower case in the order in which they have to be applied
	 */
	public static Map<String, Boolean> resolve(List<Group> groups, PlayerData player) {
		Map<String, Boolean> permissions = new LinkedHashMap<>();
		for (Setting setting : settings(groups, player)) {
			// The last one has to stand at the end, because its children beat those before it
			permissions.remove(key(setting.node()));
			permissions.put(key(setting.node()), setting.value());
		}
		return permissions;
	}

	/**
	 * Works out what a setting means for a permission
	 * @param setting The setting
	 * @param permission The permission
	 * @param children Gets the permissions that a permission contains
	 * @return True or false if the setting grants or negates the permission, null if it has nothing to do with it
	 */
	public static Boolean effect(Setting setting, String permission, Function<String, Map<String, Boolean>> children) {
		return effect(key(setting.node()), setting.value(), key(permission), children, new HashSet<>());
	}

	private static Boolean effect(String node, boolean value, String permission, Function<String, Map<String, Boolean>> children,
			Set<String> visited) {
		Boolean result = node.equals(permission) ? value : null;
		if (visited.add(node)) {
			for (Map.Entry<String, Boolean> child : children.apply(node).entrySet()) {
				// A negated permission also turns its children around, like on the server
				Boolean inherited = effect(key(child.getKey()), child.getValue() == value, permission, children, visited);
				if (inherited != null) {
					result = inherited;
				}
			}
		}
		return result;
	}
}
