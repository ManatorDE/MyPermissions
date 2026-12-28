package de.manator.mypermissions.fabric;

import java.util.List;
import java.util.Map;
import java.util.logging.Level;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.ExcludeFromDefaultCMD;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.MP;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.commands.SubCommands;
import de.manator.mypermissions.platform.Platform;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * Registers the commands. Minecraft only gets the name and a single text, the core does the rest.
 * @author ManatorDE
 */
class FabricCommands {

	/**
	 * How the version of Minecraft wants to have the text behind the command
	 * @param type The type of the text
	 * @param suggestions The tab completion
	 */
	private record Text(ArgumentType<String> type, SuggestionProvider<CommandSourceStack> suggestions) {
	}

	/**
	 * Since Minecraft 26.4, commands can't use the types of Brigadier directly. The classes for it don't
	 * exist before, so nothing else may use them.
	 */
	private static final class SinceMinecraft264 {
		static Text create(FabricCommands commands, String name) {
			ServerOnlyCustomSuggestion suggestions = (server, context, builder) -> commands.suggest(name, builder).buildFuture();
			return new Text(StringArgument.greedyString(), SuggestionProviders.serverOnly(suggestions));
		}
	}

	private static final String ARGUMENTS = "arguments";

	private final Platform platform;

	/**
	 * Empty until the groups are loaded. Minecraft wants to have the commands much earlier.
	 */
	private volatile Map<String, SubCommands> commands = Map.of();

	/**
	 * The constructor of FabricCommands
	 * @param platform The server
	 */
	FabricCommands(Platform platform) {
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
			Text text = createText(name);
			dispatcher.register(Commands.literal(name)
					.requires(PermissionPredicates.require(FabricPermissions.ADMIN, PermissionLevel.ADMINS))
					.executes(context -> run(name, context, ""))
					.then(Commands.argument(ARGUMENTS, text.type()).suggests(text.suggestions())
							.executes(context -> run(name, context, context.getArgument(ARGUMENTS, String.class)))));
		}
	}

	private Text createText(String name) {
		return hasOwnTypes() ? SinceMinecraft264.create(this, name)
				: new Text(StringArgumentType.greedyString(), (context, builder) -> suggest(name, builder).buildFuture());
	}

	private static boolean hasOwnTypes() {
		try {
			Class.forName("net.minecraft.commands.arguments.StringArgument", false, FabricCommands.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException e) {
			return false;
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
