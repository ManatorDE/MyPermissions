package de.manator.mypermissions.commands;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.players.PlayerData;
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
	 * @param main A reference to the Main object of MyPermissions
	 */
	public Permissions(Main main) {
		super(main, "permissions");
		ph = main.getPlayerHandler();
		player = arguments.player;
		granted = Arguments.permissionOf(ofPlayer(PlayerData::permissions));
		negated = Arguments.permissionOf(ofPlayer(PlayerData::negatedPermissions));

		add("add", "Gives a permission to a player", this::addPermission, player, Arguments.PERMISSION);
		add("remove", "Removes a permission from a player", this::removePermission, player, granted);
		add("negate", "Forbids a permission for a player", this::negate, player, Arguments.PERMISSION);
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
		String permission = in.get(Arguments.PERMISSION);
		if (ph.getData(name).permissions().contains(permission)) {
			throw new CommandFailedException("The player %s already has the permission %s!", name, permission);
		}
		check(ph.addPermission(name, permission));
		CMD.success(in.sender(), "The permission %s was given to the player %s!", permission, name);
		if (ph.getData(name).negatedPermissions().contains(permission)) {
			CMD.error(in.sender(), "It has no effect yet, because it is also negated. Use %s to change that.",
					"/permissions removenegation " + name + " " + permission);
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
		String permission = in.get(Arguments.PERMISSION);
		if (ph.getData(name).negatedPermissions().contains(permission)) {
			throw new CommandFailedException("The permission %s is already negated for the player %s!", permission, name);
		}
		check(ph.negatePermission(name, permission));
		CMD.success(in.sender(), "The permission %s was negated for the player %s!", permission, name);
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
