package de.manator.mypermissions.luckperms;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Entry;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.storage.GroupData;
import de.manator.mypermissions.text.ChatColor;

/**
 * The content of a file that {@code /lp export} created, translated for MyPermissions
 * @author ManatorDE
 */
final class LuckPermsExport {

	/**
	 * A player of LuckPerms
	 * @param uuid The UUID
	 * @param name The name in lower case, or null if LuckPerms doesn't know it
	 * @param data The groups and permissions
	 */
	record Player(UUID uuid, String name, PlayerData data) {
	}

	/**
	 * The name of the group that LuckPerms gives to everybody
	 */
	static final String DEFAULT_GROUP = "default";

	private static final Pattern INVALID_IN_NAME = Pattern.compile("[^\\p{L}\\p{N}_-]");
	private static final Pattern ESCAPED = Pattern.compile("\\\\([^\\p{L}\\p{N}\\\\])");

	/**
	 * LuckPerms understands several permissions in one, for example {@code a.{b,c}} or {@code r=a\..*}
	 */
	private static final Pattern SEVERAL = Pattern.compile("(?i)r=.*|.*[{}()|].*");

	/**
	 * Something that a group or player has
	 */
	private record Node(String key, boolean value, Instant expiry) {

		/** Gets the text behind the start of the key, or null if the key starts differently */
		private String after(String start) {
			return key.regionMatches(true, 0, start, 0, start.length()) ? key.substring(start.length()) : null;
		}
	}

	/**
	 * A group while it is translated
	 */
	private static final class Group {
		private final String name;
		private final Map<String, Boolean> permissions = new LinkedHashMap<>();
		private final List<String> parents = new ArrayList<>();
		private final TreeMap<Integer, String> prefixes = new TreeMap<>();
		private final TreeMap<Integer, String> suffixes = new TreeMap<>();
		private int weight = 0;

		private Group(String name) {
			this.name = name;
		}
	}

	private final Instant now;
	private final Map<String, Group> read = new LinkedHashMap<>();
	private final Map<String, String> names = new HashMap<>();
	private final Map<String, Integer> skipped = new TreeMap<>();
	private final List<String> notes = new ArrayList<>();
	private final List<GroupData> groups = new ArrayList<>();
	private final List<Player> players = new ArrayList<>();

	private LuckPermsExport(Instant now) {
		this.now = now;
	}

	/**
	 * Reads a file
	 * @param file The file, usually from the folder plugins/LuckPerms
	 * @param now The current time, everything that ended before is left out
	 * @return The content
	 * @throws IOException If the file can't be read, with a message for the admin
	 */
	static LuckPermsExport read(Path file, Instant now) throws IOException {
		LuckPermsExport export = new LuckPermsExport(now);
		try (Reader reader = new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8)) {
			JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
			export.readGroups(json.has("groups") ? json.getAsJsonObject("groups") : new JsonObject());
			export.readPlayers(json.has("users") ? json.getAsJsonObject("users") : new JsonObject());
		} catch (JsonParseException | IllegalStateException | ClassCastException | UnsupportedOperationException
				| IllegalArgumentException | DateTimeException e) {
			throw new IOException("The file isn't an export of LuckPerms 5 or is damaged.", e);
		}
		return export;
	}

	/**
	 * @return The groups. Their parents can come later in the list.
	 */
	List<GroupData> getGroups() {
		return groups;
	}

	/**
	 * @return The players
	 */
	List<Player> getPlayers() {
		return players;
	}

	/**
	 * @return What MyPermissions handles in a different way, for the admin
	 */
	List<String> getNotes() {
		return notes;
	}

	/**
	 * @return What MyPermissions doesn't support, with the number of entries
	 */
	Map<String, Integer> getSkipped() {
		return skipped;
	}

	private void skip(String reason) {
		skipped.merge(reason, 1, Integer::sum);
	}

	/**
	 * Reads the entries of a group or player that MyPermissions can use
	 */
	private List<Node> readNodes(JsonObject holder) {
		List<Node> nodes = new ArrayList<>();
		JsonArray array = holder.has("nodes") ? holder.getAsJsonArray("nodes") : new JsonArray();
		for (JsonElement element : array) {
			JsonObject node = element.getAsJsonObject();
			if (!node.has("key") || !node.has("value")) {
				throw new JsonParseException("An entry has no key or value");
			}
			String key = node.get("key").getAsString();
			Instant expiry = node.has("expiry") ? Instant.ofEpochSecond(node.get("expiry").getAsLong()) : null;
			if (expiry != null && !expiry.isAfter(now)) {
				continue;
			}
			if (node.has("context") && !node.getAsJsonObject("context").isEmpty()) {
				skip("entries that only apply to one server, world or other context");
			} else if (key.isBlank() || key.contains("\n")) {
				skip("empty entries");
			} else {
				Node raw = new Node(key, true, null);
				boolean text = raw.after("prefix.") != null || raw.after("suffix.") != null; // Can end with a space
				nodes.add(new Node(text ? key : key.trim(), node.get("value").getAsBoolean(), expiry));
			}
		}
		return nodes;
	}

	/**
	 * Translates everything that is neither a group nor a permission
	 * @return False if the entry is a permission
	 */
	private boolean isSpecial(Node node) {
		if (node.after("meta.") != null) {
			skip("meta values");
		} else if (node.after("displayname.") != null) {
			skip("display names of groups");
		} else if (SEVERAL.matcher(node.key()).matches()) {
			skip("entries for several permissions at once, like a.{b,c} or r=a.*");
		} else {
			return false;
		}
		return true;
	}

	private void readGroups(JsonObject json) {
		Set<String> used = new HashSet<>();
		for (String name : json.keySet()) {
			String valid = INVALID_IN_NAME.matcher(name).replaceAll("_");
			while (!used.add(valid.toLowerCase(Locale.ROOT))) {
				valid += "_";
			}
			if (!valid.equals(name)) {
				notes.add("The group " + name + " gets the name " + valid + ", because only letters, digits, _ and - are possible.");
			}
			names.put(name.toLowerCase(Locale.ROOT), valid);
		}
		json.entrySet().forEach(entry -> read.put(entry.getKey().toLowerCase(Locale.ROOT),
				readGroup(names.get(entry.getKey().toLowerCase(Locale.ROOT)), entry.getValue().getAsJsonObject())));
		read.values().forEach(group -> groups.add(translate(group)));
	}

	private Group readGroup(String name, JsonObject json) {
		Group group = new Group(name);
		for (Node node : readNodes(json)) {
			String parent = node.after("group.");
			if (node.expiry() != null) {
				skip("temporary entries of groups");
			} else if (parent != null) {
				if (node.value()) {
					group.parents.add(parent.toLowerCase(Locale.ROOT));
				}
			} else if (node.after("weight.") != null) {
				group.weight = Math.max(group.weight, Integer.parseInt(node.after("weight.")));
			} else if (node.after("prefix.") != null) {
				addText(group.prefixes, node.after("prefix."), node.value());
			} else if (node.after("suffix.") != null) {
				addText(group.suffixes, node.after("suffix."), node.value());
			} else if (!isSpecial(node)) {
				group.permissions.put(node.key(), node.value());
			}
		}
		if (Boolean.TRUE.equals(group.permissions.get("*"))) {
			notes.add("The group " + name + " has *. LuckPerms grants every permission with it, MyPermissions doesn't. "
					+ "Use /group setop " + name + " true if the group should have OP.");
		}
		return group;
	}

	/**
	 * Reads a prefix or suffix like {@code 100.&c[Admin] }, the number is the priority
	 */
	private static void addText(Map<Integer, String> texts, String text, boolean value) {
		int dot = text.indexOf('.');
		if (value && dot > 0) {
			texts.put(Integer.parseInt(text.substring(0, dot)),
					ChatColor.translateAlternateColorCodes('&', ESCAPED.matcher(text.substring(dot + 1)).replaceAll("$1")));
		}
	}

	private GroupData translate(Group group) {
		List<Group> parents = getParents(group);
		Map<String, Boolean> permissions = new LinkedHashMap<>(group.permissions);
		if (parents.size() > 1) {
			// MyPermissions only has one parent, so the group gets the permissions of the others itself
			Map<String, Boolean> inherited = getEffective(parents.getFirst(), new HashSet<>());
			for (Group parent : parents.subList(1, parents.size())) {
				getEffective(parent, new HashSet<>()).forEach((permission, value) -> {
					if (!inherited.containsKey(permission)) {
						permissions.putIfAbsent(permission, value);
					}
				});
			}
			notes.add("The group " + group.name + " inherits from " + parents.getFirst().name + " and gets a copy of the permissions of "
					+ String.join(", ", parents.stream().skip(1).map(parent -> parent.name).toList())
					+ ", because a group can only inherit from one other group.");
		}
		return new GroupData(group.name, group.weight, group.prefixes.isEmpty() ? null : group.prefixes.lastEntry().getValue(),
				group.suffixes.isEmpty() ? null : group.suffixes.lastEntry().getValue(), false,
				parents.isEmpty() ? null : parents.getFirst().name, getPermissions(permissions, true), getPermissions(permissions, false));
	}

	/**
	 * Gets the groups from which a group inherits, the one that decides comes first
	 */
	private List<Group> getParents(Group group) {
		return group.parents.stream().distinct().map(read::get).filter(parent -> parent != null && parent != group)
				.sorted(Comparator.comparingInt((Group parent) -> parent.weight).reversed()).toList();
	}

	private Map<String, Boolean> getEffective(Group group, Set<Group> visited) {
		Map<String, Boolean> permissions = new LinkedHashMap<>();
		if (visited.add(group)) {
			getParents(group).reversed().forEach(parent -> permissions.putAll(getEffective(parent, visited)));
			permissions.putAll(group.permissions);
		}
		return permissions;
	}

	private static List<String> getPermissions(Map<String, Boolean> permissions, boolean value) {
		return permissions.entrySet().stream().filter(entry -> entry.getValue() == value).map(Map.Entry::getKey).toList();
	}

	private void readPlayers(JsonObject json) {
		for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
			JsonObject player = entry.getValue().getAsJsonObject();
			String name = player.has("username") ? player.get("username").getAsString() : null;
			players.add(new Player(UUID.fromString(entry.getKey()), name == null || name.equals("null") || !isUsable(name) ? null : name,
					readPlayer(player)));
		}
	}

	private static boolean isUsable(String name) {
		return !name.isBlank() && !name.contains("/") && !name.contains("\\") && !name.contains("..");
	}

	private PlayerData readPlayer(JsonObject json) {
		Map<Kind, Set<String>> lists = new HashMap<>();
		for (Kind kind : Kind.values()) {
			lists.put(kind, new LinkedHashSet<>());
		}
		Map<Entry, Instant> expiry = new HashMap<>();
		for (Node node : readNodes(json)) {
			String group = node.after("group.");
			Kind kind = node.value() ? Kind.PERMISSION : Kind.NEGATION;
			String value = node.key();
			if (group != null) {
				value = names.get(group.toLowerCase(Locale.ROOT));
				if (value == null || !node.value()) {
					skip("groups of players that don't exist or are negated");
					continue;
				}
				kind = Kind.GROUP;
			} else if (node.after("prefix.") != null || node.after("suffix.") != null) {
				skip("prefixes and suffixes of single players");
				continue;
			} else if (isSpecial(node)) {
				continue;
			}
			Entry entry = new Entry(kind, value);
			if (!lists.get(kind).add(value)) {
				// The same entry can exist temporarily and permanently
				Instant other = expiry.get(entry);
				if (other == null || node.expiry() == null) {
					expiry.remove(entry);
				} else if (node.expiry().isAfter(other)) {
					expiry.put(entry, node.expiry());
				}
			} else if (node.expiry() != null) {
				expiry.put(entry, node.expiry());
			}
		}
		return new PlayerData(List.copyOf(lists.get(Kind.GROUP)), List.copyOf(lists.get(Kind.PERMISSION)),
				List.copyOf(lists.get(Kind.NEGATION)), expiry, Map.of());
	}
}
