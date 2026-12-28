package de.manator.mypermissions.commands;

import de.manator.mypermissions.Main;

/**
 * The excludefromdefault command
 * @author ManatorDE
 */
public class ExcludeFromDefaultCMD extends SubCommands {

	/**
	 * The constructor of ExcludeFromDefaultCMD
	 * @param main A reference to the Main object
	 */
	public ExcludeFromDefaultCMD(Main main) {
		super(main, "excludefromdefault");
		add("", "With true, the player is no longer added to the default group", this::exclude, arguments.player, Arguments.BOOLEAN);
	}

	private void exclude(Input in) throws CommandFailedException {
		String name = in.get(arguments.player);
		boolean excluded = in.get(Arguments.BOOLEAN);
		check(main.getPlayerHandler().excludeFromDefault(name, excluded));
		CMD.success(in.sender(), excluded ? "The player %s was excluded from the default group!"
				: "The player %s can join the default group now!", name);
	}
}
