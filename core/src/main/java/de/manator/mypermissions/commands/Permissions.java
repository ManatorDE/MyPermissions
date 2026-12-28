package de.manator.mypermissions.commands;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.players.PlayerHandler;

/**
 * The permissions command
 * @author ManatorDE
 */
public class Permissions extends SubCommands {

	/**
	 * A reference to the PlayerHandler object of MyPermissions
	 */
	private final PlayerHandler ph;

	private final Argument<String> player;
	private final Argument<String> granted;
	private final Argument<String> negated;

	/**
	 * The constructor of Permissions
	 * @param core The groups, players and settings
	 */
	public Permissions(MyPermissions core) {
		super(core, "permissions");
		ph = core.getPlayerHandler();
		player = arguments.player;
		granted = Arguments.permissionOf(ofPlayer(PlayerData::permissions));
		negated = Arguments.permissionOf(ofPlayer(PlayerData::negatedPermissions));

		add("add", "Gives a permission to a player, optionally only for some time", 2, this::addPermission, player, arguments.permission, Arguments.DURATION);
		add("remove", "Removes a permission from a player", this::removePermission, player, granted);
		add("negate", "Forbids a permission for a player, optionally only for some time", 2, this::negate, player, arguments.permission, Arguments.DURATION);
		add("info", "Shows the groups, permissions and settings of a player", this::info, player);
		add("removenegation", "Removes a negated permission from a player", this::removeNegation, player, negated);
	}

	private Function<List<String>, Collection<String>> ofPlayer(Function<PlayerData, List<String>> permissions) {
		return before -> {
			String name = ph.findPlayer(before.getFirst());
			return name == null ? List.of() : permissions.apply(ph.getData(name));
		};
	}

	private void addPermission(Input in) throws CommandFailedException {
		String name = in.get(player);
		String permission = in.get(arguments.permission);
		String end = give(in, name, Kind.PERMISSION, permission);
		CMD.success(in.sender(), "The permission %s was given to the player %s!" + end, permission, name);
		if (ph.getData(name).negatedPermissions().contains(permission)) {
			CMD.error(in.sender(), "It has no effect yet, because it is also negated. Use %s to change that.",
					core.command("permissions removenegation " + name + " " + permission));
		}
	}

	private void removePermission(Input in) throws CommandFailedException {
		String name = in.get(player);
		String permission = in.get(granted);
		if (!ph.getData(name).permissions().contains(permission)) {
			throw new CommandFailedException("The player %s doesn't have the permission %s directly, it can still come from a group!",
					name, permission);
		}
		check(ph.removePermission(name, permission));
		CMD.success(in.sender(), "The permission %s was removed from the player %s!", permission, name);
	}

	private void negate(Input in) throws CommandFailedException {
		String name = in.get(player);
		String permission = in.get(arguments.permission);
		String end = give(in, name, Kind.NEGATION, permission);
		CMD.success(in.sender(), "The permission %s was negated for the player %s!" + end, permission, name);
	}

	private void info(Input in) {
		String name = in.get(player);
		PlayerData data = ph.getData(name);
		CMD.success(in.sender(), "The player %s:", name);
		detail(in, "UUID", data.settings().getOrDefault("UUID", "unknown until the next join"));
		detail(in, "Groups", describe(data, Kind.GROUP));
		detail(in, "Permissions", describe(data, Kind.PERMISSION));
		detail(in, "Negated", describe(data, Kind.NEGATION));
		detail(in, "Excluded from the default group", ph.isExcluded(name) ? "yes" : "no");
	}

	private static String describe(PlayerData data, Kind kind) {
		return data.get(kind).isEmpty() ? "-" : String.join(", ",
				data.get(kind).stream().map(value -> value + Arguments.describeEnd(data.getExpiry(kind, value))).toList());
	}

	private void removeNegation(Input in) throws CommandFailedException {
		String name = in.get(player);
		String permission = in.get(negated);
		if (!ph.getData(name).negatedPermissions().contains(permission)) {
			throw new CommandFailedException("The permission %s isn't negated for the player %s!", permission, name);
		}
		check(ph.removeNegatedPermission(name, permission));
		CMD.success(in.sender(), "The permission %s is no longer negated for the player %s!", permission, name);
	}
}
