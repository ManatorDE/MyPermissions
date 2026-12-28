package de.manator.mypermissions.players;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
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
 * @param expiry When temporary entries of these lists end. Everything else is permanent.
 * @param settings The values of the config.yml of the player
 */
public record PlayerData(List<String> groups, List<String> permissions, List<String> negatedPermissions,
		Map<Entry, Instant> expiry, Map<String, String> settings) {

	/**
	 * The lists of a player
	 */
	public enum Kind {
		/** The groups */
		GROUP,
		/** The permissions */
		PERMISSION,
		/** The negated permissions */
		NEGATION
	}

	/**
	 * Something that a player has
	 * @param kind The list that contains it
	 * @param value The name of the group or permission
	 */
	public record Entry(Kind kind, String value) {
	}

	/**
	 * A player without groups, permissions and settings
	 */
	public static final PlayerData EMPTY = new PlayerData(List.of(), List.of(), List.of(), Map.of(), Map.of());

	/**
	 * Copies all values. The expiry of entries that don't exist anymore is forgotten.
	 */
	public PlayerData {
		groups = List.copyOf(groups);
		permissions = List.copyOf(permissions);
		negatedPermissions = List.copyOf(negatedPermissions);
		if (!expiry.isEmpty()) {
			Map<Kind, List<String>> lists = Map.of(Kind.GROUP, groups, Kind.PERMISSION, permissions, Kind.NEGATION, negatedPermissions);
			expiry = new HashMap<>(expiry);
			expiry.keySet().removeIf(entry -> !lists.get(entry.kind()).contains(entry.value()));
		}
		expiry = Map.copyOf(expiry);
		settings = Collections.unmodifiableMap(new LinkedHashMap<>(settings));
	}

	/**
	 * Gets one of the lists
	 * @param kind The kind of the list
	 * @return The list
	 */
	public List<String> get(Kind kind) {
		return switch (kind) {
			case GROUP -> groups;
			case PERMISSION -> permissions;
			case NEGATION -> negatedPermissions;
		};
	}

	/**
	 * Gets the end of an entry
	 * @param kind The list that contains it
	 * @param value The name of the group or permission
	 * @return The time, or null if it is permanent or doesn't exist
	 */
	public Instant getExpiry(Kind kind, String value) {
		return expiry.get(new Entry(kind, value));
	}

	/**
	 * Gets the time when the next entry ends
	 * @return The time, or null if everything is permanent
	 */
	Instant getNextExpiry() {
		return expiry.values().stream().min(Instant::compareTo).orElse(null);
	}

	PlayerData with(Kind kind, List<String> list) {
		return new PlayerData(kind == Kind.GROUP ? list : groups, kind == Kind.PERMISSION ? list : permissions,
				kind == Kind.NEGATION ? list : negatedPermissions, expiry, settings);
	}

	/**
	 * Adds an entry or changes its end
	 * @param until The end, null if it is permanent
	 */
	PlayerData with(Kind kind, String value, Instant until) {
		PlayerData added = with(kind, with(get(kind), value));
		Map<Entry, Instant> changed = new HashMap<>(added.expiry);
		if (until == null) {
			changed.remove(new Entry(kind, value));
		} else {
			changed.put(new Entry(kind, value), until);
		}
		return new PlayerData(added.groups, added.permissions, added.negatedPermissions, changed, settings);
	}

	/**
	 * Removes everything that ended
	 */
	PlayerData withoutExpired(Instant now) {
		PlayerData data = this;
		for (Map.Entry<Entry, Instant> entry : expiry.entrySet()) {
			if (!entry.getValue().isAfter(now)) {
				Kind kind = entry.getKey().kind();
				data = data.with(kind, without(data.get(kind), entry.getKey().value()));
			}
		}
		return data;
	}

	PlayerData withSetting(String key, String value) {
		Map<String, String> changed = new LinkedHashMap<>(settings);
		changed.put(key, value);
		return new PlayerData(groups, permissions, negatedPermissions, expiry, changed);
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
