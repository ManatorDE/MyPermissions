package de.manator.mypermissions.storage;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Entry;
import de.manator.mypermissions.players.PlayerData.Kind;

/**
 * Turns the data of players into lines of text and back
 * @author ManatorDE
 */
final class PlayerFormat {

	/**
	 * Stands between the name of something temporary and its end
	 */
	private static final String UNTIL = " until ";

	private PlayerFormat() {
	}

	/**
	 * Writes one list of a player
	 * @param data The data of the player
	 * @param kind The list
	 * @return One line for each entry, for example "Admin" or "Vip until 2027-01-31T12:00:00Z"
	 */
	static List<String> toLines(PlayerData data, Kind kind) {
		return data.get(kind).stream().map(value -> {
			Instant until = data.getExpiry(kind, value);
			return until == null ? value : value + UNTIL + until;
		}).toList();
	}

	static List<String> toLines(Map<String, String> settings) {
		List<String> lines = new ArrayList<>();
		settings.forEach((key, value) -> lines.add(key + ": " + value));
		return lines;
	}

	/**
	 * Reads the lists of a player
	 * @param lines The lines of each list, a list can be missing
	 * @param settings The lines of the settings
	 * @return The data
	 */
	static PlayerData parse(Map<Kind, List<String>> lines, List<String> settings) {
		Map<Kind, List<String>> lists = new HashMap<>();
		Map<Entry, Instant> expiry = new HashMap<>();
		lines.forEach((kind, list) -> lists.put(kind, clean(list).stream().map(line -> parse(kind, line, expiry)).toList()));
		return new PlayerData(lists.getOrDefault(Kind.GROUP, List.of()), lists.getOrDefault(Kind.PERMISSION, List.of()),
				lists.getOrDefault(Kind.NEGATION, List.of()), expiry, parseSettings(settings));
	}

	private static String parse(Kind kind, String line, Map<Entry, Instant> expiry) {
		int separator = line.lastIndexOf(UNTIL);
		if (separator > 0) {
			try {
				Instant until = Instant.parse(line.substring(separator + UNTIL.length()).trim());
				String value = line.substring(0, separator).trim();
				expiry.put(new Entry(kind, value), until);
				return value;
			} catch (DateTimeParseException e) {
				// Without a readable time the whole line stays the name, so nobody gets something forever by mistake
			}
		}
		return line;
	}

	private static Map<String, String> parseSettings(List<String> lines) {
		Map<String, String> settings = new LinkedHashMap<>();
		for (String line : lines) {
			int colon = line.indexOf(':');
			if (colon > 0) {
				settings.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
			}
		}
		return settings;
	}

	/**
	 * Removes empty lines and spaces around the others
	 */
	static List<String> clean(List<String> lines) {
		return lines.stream().map(String::trim).filter(line -> !line.isEmpty()).toList();
	}
}
