package de.manator.mypermissions.players;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything MyPermissions knows about a player. It never changes, a change creates a new object,
 * so every thread can read it at any time.
 * @author ManatorDE
 * @param groups The names of the groups of the player
 * @param permissions The permissions of the player
 * @param negatedPermissions The negated permissions of the player
 * @param settings The values of the config.yml of the player
 */
public record PlayerData(List<String> groups, List<String> permissions, List<String> negatedPermissions,
		Map<String, String> settings) {

	/**
	 * A player without groups, permissions and settings
	 */
	public static final PlayerData EMPTY = new PlayerData(List.of(), List.of(), List.of(), Map.of());

	/**
	 * Copies all values
	 */
	public PlayerData {
		groups = List.copyOf(groups);
		permissions = List.copyOf(permissions);
		negatedPermissions = List.copyOf(negatedPermissions);
		settings = Collections.unmodifiableMap(new LinkedHashMap<>(settings));
	}

	PlayerData withGroups(List<String> newGroups) {
		return new PlayerData(newGroups, permissions, negatedPermissions, settings);
	}

	PlayerData withPermissions(List<String> newPermissions) {
		return new PlayerData(groups, newPermissions, negatedPermissions, settings);
	}

	PlayerData withNegatedPermissions(List<String> newPermissions) {
		return new PlayerData(groups, permissions, newPermissions, settings);
	}

	PlayerData withSetting(String key, String value) {
		Map<String, String> changed = new LinkedHashMap<>(settings);
		changed.put(key, value);
		return new PlayerData(groups, permissions, negatedPermissions, changed);
	}

	/**
	 * Adds a value to the end of a list
	 * @return The new list, or the same list if it already has the value
	 */
	static List<String> with(List<String> list, String value) {
		if (list.contains(value)) {
			return list;
		}
		List<String> changed = new ArrayList<>(list);
		changed.add(value);
		return changed;
	}

	/**
	 * Removes a value from a list
	 * @return The new list, or the same list if it doesn't have the value
	 */
	static List<String> without(List<String> list, String value) {
		return list.contains(value) ? list.stream().filter(entry -> !entry.equals(value)).toList() : list;
	}
}
