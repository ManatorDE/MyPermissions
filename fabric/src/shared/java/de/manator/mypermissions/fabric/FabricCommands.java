package de.manator.mypermissions.fabric;

import java.util.List;
import java.util.Map;
import java.util.logging.Level;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.ExcludeFromDefaultCMD;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.MP;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.commands.SubCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * Registers the commands. Minecraft only gets the name and a single text, the core does the rest.
 * @author ManatorDE
 */
class FabricCommands {

	private static final String ARGUMENTS = "arguments";

	private final FabricPlatform platform;

	/**
	 * Empty until the groups are loaded. Minecraft wants to have the commands much earlier.
	 */
	private volatile Map<String, SubCommands> commands = Map.of();

	/**
	 * The constructor of FabricCommands
	 * @param platform The server
	 */
	FabricCommands(FabricPlatform platform) {
		this.platform = platform;
	}

	/**
	 * Makes the commands work
	 * @param core The loaded groups, players and settings
	 */
	void start(MyPermissions core) {
		commands = Map.of("mp", new MP(core), "group", new GroupCMD(core, null), "permissions", new Permissions(core),
				"excludefromdefault", new ExcludeFromDefaultCMD(core));
	}

	/**
	 * Adds the commands to the server. This also happens every time the data packs are loaded again.
	 * @param dispatcher The commands of the server
	 */
	void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		for (String name : platform.getCommands().keySet()) {
			dispatcher.register(Commands.literal(name)
					.requires(Game.isAdmin(dispatcher, platform.getPermissions()))
					.executes(context -> run(name, context, ""))
					.then(Game.argument(ARGUMENTS, builder -> suggest(name, builder))
							.executes(context -> run(name, context, context.getArgument(ARGUMENTS, String.class)))));
		}
	}

	private int run(String name, CommandContext<CommandSourceStack> context, String text) {
		SubCommands command = commands.get(name);
		if (command == null) {
			return 0;
		}
		String[] args = text.isBlank() ? new String[0] : text.trim().split("\\s+");
		try {
			command.run(new FabricSource(context.getSource()), args);
		} catch (RuntimeException e) {
			// Minecraft would only tell the player that something went wrong
			platform.getLogger().log(Level.SEVERE, "A command failed: " + context.getInput(), e);
			throw e;
		}
		return 1;
	}

	/** The core completes the last word, everything before it stays as it is */
	private SuggestionsBuilder suggest(String name, SuggestionsBuilder builder) {
		String text = builder.getRemaining();
		SubCommands command = commands.get(name);
		List<String> found = command == null ? List.of() : command.complete(text.split("\\s+", -1));
		SuggestionsBuilder lastWord = builder.createOffset(builder.getStart() + text.lastIndexOf(' ') + 1);
		found.forEach(lastWord::suggest);
		return lastWord;
	}
}
