package de.manator.mypermissions.velocity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.velocitypowered.api.command.SimpleCommand;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.ExcludeFromDefaultCMD;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.MP;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.commands.SubCommands;

/**
 * All commands of MyPermissions in a single one. A command of the proxy hides those of the servers
 * with the same name, so /mp and /group have to stay free.
 * @author ManatorDE
 */
class VelocityCommand implements SimpleCommand {

	/**
	 * The name of the command
	 */
	static final String NAME = "mpv";

	/**
	 * The permission for everything
	 */
	static final String PERMISSION = "mypermissions.admin";

	private final SubCommands main;
	private final Map<String, SubCommands> others = new LinkedHashMap<>();

	/**
	 * The constructor of VelocityCommand
	 * @param core The groups, players and settings
	 */
	VelocityCommand(MyPermissions core) {
		main = new MP(core);
		others.put("group", new GroupCMD(core, null));
		others.put("permissions", new Permissions(core));
		others.put("excludefromdefault", new ExcludeFromDefaultCMD(core));
	}

	/**
	 * Gets how a command is called on the proxy
	 * @param command The name on a server
	 * @return The name on the proxy
	 */
	static String getLabel(String command) {
		return command.equals("mp") ? NAME : NAME + " " + command;
	}

	private SubCommands find(String[] args) {
		return args.length == 0 ? null : others.get(args[0].toLowerCase(Locale.ROOT));
	}

	private static String[] withoutFirst(String[] args) {
		return Arrays.copyOfRange(args, 1, args.length);
	}

	@Override
	public void execute(Invocation invocation) {
		String[] args = invocation.arguments();
		VelocitySource source = new VelocitySource(invocation.source());
		SubCommands other = find(args);
		if (other == null) {
			main.run(source, args);
		} else {
			other.run(source, withoutFirst(args));
		}
	}

	@Override
	public List<String> suggest(Invocation invocation) {
		String[] args = invocation.arguments();
		if (args.length > 1) {
			SubCommands other = find(args);
			return other == null ? main.complete(args) : other.complete(withoutFirst(args));
		}
		String start = args.length == 0 ? "" : args[0];
		List<String> names = new ArrayList<>(others.keySet());
		names.removeIf(name -> !name.regionMatches(true, 0, start, 0, start.length()));
		names.addAll(main.complete(new String[] { start }));
		return names;
	}

	@Override
	public boolean hasPermission(Invocation invocation) {
		return invocation.source().hasPermission(PERMISSION);
	}
}
