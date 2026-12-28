package de.manator.mypermissions.commands;

import de.manator.mypermissions.MyPermissions;

/**
 * The excludefromdefault command
 * @author ManatorDE
 */
public class ExcludeFromDefaultCMD extends SubCommands {

	/**
	 * The constructor of ExcludeFromDefaultCMD
	 * @param core The groups, players and settings
	 */
	public ExcludeFromDefaultCMD(MyPermissions core) {
		super(core, "excludefromdefault");
		add("", "With true, the player is no longer added to the default group", this::exclude, arguments.player, Arguments.BOOLEAN);
	}

	private void exclude(Input in) throws CommandFailedException {
		String name = in.get(arguments.player);
		boolean excluded = in.get(Arguments.BOOLEAN);
		check(core.getPlayerHandler().excludeFromDefault(name, excluded));
		CMD.success(in.sender(), excluded ? "The player %s was excluded from the default group!"
				: "The player %s can join the default group now!", name);
	}
}
