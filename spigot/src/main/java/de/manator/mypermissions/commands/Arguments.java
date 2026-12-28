package de.manator.mypermissions.commands;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.permissions.KnownPermissions;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.text.ChatColor;

/**
 * The arguments that the commands of MyPermissions have in common
 * @author ManatorDE
 */
public class Arguments {

	private static final Duration MAX_DURATION = Duration.ofDays(365 * 100L);
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

	/**
	 * true or false. Everything else is refused, because a typo must not take OP away.
	 */
	public static final Argument<Boolean> BOOLEAN = new Argument<>("true|false", text -> switch (text.toLowerCase(Locale.ROOT)) {
		case "true", "yes", "on" -> true;
		case "false", "no", "off" -> false;
		default -> throw new CommandFailedException("%s is not possible here, use %s or %s!", text, "true", "false");
	}, before -> List.of("true", "false"));

	/**
	 * A whole number
	 */
	public static final Argument<Integer> NUMBER = new Argument<>("number", text -> {
		try {
			return Integer.valueOf(text);
		} catch (NumberFormatException e) {
			throw new CommandFailedException("%s is not a whole number!", text);
		}
	}, before -> List.of("<number>"));

	private static final Pattern DURATION_PART = Pattern.compile("(\\d{1,6})(mo|[smhdwy])");

	/**
	 * How long something lasts, for example 30d or 1d12h
	 */
	public static final Argument<Duration> DURATION = new Argument<>("duration", Arguments::parseDuration,
			before -> List.of("1h", "1d", "7d", "30d", "1y"));

	/**
	 * A color code
	 */
	public static final Argument<ChatColor> COLOR = new Argument<>("color", text -> {
		ChatColor color = text.length() == 2 ? ChatColor.getByChar(text.toLowerCase(Locale.ROOT).charAt(1)) : null;
		if (color == null || color.isFormat()) {
			throw new CommandFailedException("The color code must be a valid minecraft color code, for example %s!", "&b");
		}
		return color;
	}, before -> Arrays.stream(ChatColor.values()).filter(color -> !color.isFormat()).map(color -> "&" + color.getChar()).toList());

	/**
	 * A permission that doesn't have to exist
	 */
	public static final Argument<String> PERMISSION = new Argument<>("permission", text -> text, before -> KnownPermissions.get().keySet());

	private final GroupHandler gh;
	private final PlayerHandler ph;

	/**
	 * An existing group
	 */
	public final Argument<Group> group;

	/**
	 * A player that was on the server before
	 */
	public final Argument<String> player;

	/**
	 * The constructor of Arguments
	 * @param main A reference to the Main object of MyPermissions
	 */
	public Arguments(Main main) {
		gh = main.getGroupHandler();
		ph = main.getPlayerHandler();
		group = group("group", before -> groupNames());
		player = new Argument<>("player", this::parsePlayer, before -> ph.getPlayers());
	}

	private static Duration parseDuration(String text) throws CommandFailedException {
		Matcher part = DURATION_PART.matcher(text.toLowerCase(Locale.ROOT));
		Duration duration = Duration.ZERO;
		int end = 0;
		while (part.find() && part.start() == end) {
			long amount = Long.parseLong(part.group(1));
			duration = duration.plus(switch (part.group(2)) {
				case "s" -> Duration.ofSeconds(amount);
				case "m" -> Duration.ofMinutes(amount);
				case "h" -> Duration.ofHours(amount);
				case "d" -> Duration.ofDays(amount);
				case "w" -> Duration.ofDays(7 * amount);
				case "mo" -> Duration.ofDays(30 * amount);
				default -> Duration.ofDays(365 * amount);
			});
			end = part.end();
		}
		if (end != text.length() || duration.isZero() || duration.compareTo(MAX_DURATION) > 0) {
			throw new CommandFailedException("%s is not a duration! Use for example %s, %s, %s or %s.", text, "30m", "12h", "30d", "1d12h");
		}
		return duration;
	}

	/**
	 * Tells when something ends
	 * @param until The time or null
	 * @return For example " (until 2027-01-31 12:00, 29d 3h left)", empty if it is permanent
	 */
	public static String describeEnd(Instant until) {
		if (until == null) {
			return "";
		}
		Duration left = Duration.between(Instant.now(), until);
		String time = left.toDays() > 0 ? left.toDays() + "d " + left.toHoursPart() + "h"
				: left.toHours() > 0 ? left.toHours() + "h " + left.toMinutesPart() + "m" : left.toMinutes() + "m " + left.toSecondsPart() + "s";
		return " (until " + DATE.format(until.atZone(ZoneId.systemDefault())) + ", " + time + " left)";
	}

	/**
	 * Creates an argument for an existing group
	 * @param label The name for the usage of the command
	 * @param suggestions Gets the arguments before this one and returns the names of all possible groups
	 * @return The argument
	 */
	public Argument<Group> group(String label, Function<List<String>, Collection<String>> suggestions) {
		return new Argument<>(label, this::parseGroup, suggestions);
	}

	/**
	 * Creates an argument for a permission that has to be in a list
	 * @param permissions Gets the arguments before this one and returns the list
	 * @return The argument
	 */
	public static Argument<String> permissionOf(Function<List<String>, Collection<String>> permissions) {
		return new Argument<>("permission", text -> text, permissions);
	}

	/**
	 * Creates an argument for a text with spaces and color codes
	 * @param label The name for the usage of the command
	 * @return The argument
	 */
	public static Argument<String> text(String label) {
		return new Argument<>(label, text -> {
			String colored = ChatColor.translateAlternateColorCodes('&', unquote(text));
			if (colored.isBlank()) {
				throw new CommandFailedException("The " + label + " can't be empty!");
			}
			return colored;
		}, before -> List.of("<" + label + ">"), true);
	}

	/**
	 * Removes the quotes around a text. The game cuts off spaces at the start and end of messages.
	 * @param text The text
	 * @return The text without surrounding quotes
	 */
	public static String unquote(String text) {
		return text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"") ? text.substring(1, text.length() - 1) : text;
	}

	/**
	 * Gets the names of all groups
	 * @return The names
	 */
	public List<String> groupNames() {
		return gh.getGroups().stream().map(Group::getName).toList();
	}

	private Group parseGroup(String name) throws CommandFailedException {
		Group g = gh.getGroup(name);
		if (g != null) {
			return g;
		}
		String similar = closest(name, groupNames());
		if (similar == null) {
			throw new CommandFailedException("There is no group %s!", name);
		}
		throw new CommandFailedException("There is no group %s! Did you mean %s?", name, similar);
	}

	private String parsePlayer(String name) throws CommandFailedException {
		String known = ph.findPlayer(name);
		if (known == null) {
			throw new CommandFailedException("The player %s doesn't exist or was never on this server!", name);
		}
		return known;
	}

	/**
	 * Finds what somebody could have meant
	 * @param typed The typed text
	 * @param names All possible texts
	 * @return The most similar text, or null if there is none with at most two typos
	 */
	static String closest(String typed, Collection<String> names) {
		String best = null;
		int bestDistance = Math.min(3, typed.length());
		for (String name : names) {
			int distance = distance(typed.toLowerCase(Locale.ROOT), name.toLowerCase(Locale.ROOT));
			if (distance < bestDistance) {
				best = name;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** Counts how many letters have to be added, removed or changed */
	private static int distance(String a, String b) {
		List<Integer> row = new ArrayList<>();
		for (int j = 0; j <= b.length(); j++) {
			row.add(j);
		}
		for (int i = 1; i <= a.length(); i++) {
			int diagonal = row.getFirst();
			row.set(0, i);
			for (int j = 1; j <= b.length(); j++) {
				int changed = diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
				diagonal = row.get(j);
				row.set(j, Math.min(changed, Math.min(row.get(j - 1), diagonal) + 1));
			}
		}
		return row.getLast();
	}
}
