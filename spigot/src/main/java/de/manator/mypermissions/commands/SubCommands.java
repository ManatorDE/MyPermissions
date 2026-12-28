package de.manator.mypermissions.commands;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.jetbrains.annotations.NotNull;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.text.ChatColor;

/**
 * A command with subcommands. It checks the arguments, explains mistakes, and creates the help and
 * the tab completion, so that a subcommand only has to describe itself.
 * @author ManatorDE
 */
public abstract class SubCommands implements TabExecutor {

	/**
	 * How many values are suggested. Large servers know more players than a client can show.
	 */
	private static final int MAX_SUGGESTIONS = 200;

	/**
	 * What a subcommand does
	 */
	@FunctionalInterface
	protected interface Action {
		/**
		 * @param in The sender and the arguments
		 * @throws CommandFailedException If the command isn't possible
		 */
		void run(Input in) throws CommandFailedException;
	}

	/**
	 * A command that somebody typed
	 */
	protected static final class Input {
		private final CommandSender sender;
		private final Map<Argument<?>, Object> values = new IdentityHashMap<>();

		private Input(CommandSender sender) {
			this.sender = sender;
		}

		/**
		 * @return Who typed the command
		 */
		public CommandSender sender() {
			return sender;
		}

		/**
		 * Gets the value of an argument
		 * @param <T> The type of the value
		 * @param argument The argument
		 * @return The value, null if it is optional and missing
		 */
		@SuppressWarnings("unchecked") // read() only stores what the parser of the same argument returned
		public <T> T get(Argument<T> argument) {
			return (T) values.get(argument);
		}
	}

	/**
	 * A subcommand
	 */
	private record SubCommand(String name, String description, int required, List<Argument<?>> arguments, Action action) {

		private String usage() {
			StringBuilder usage = new StringBuilder(name);
			for (int i = 0; i < arguments.size(); i++) {
				String label = arguments.get(i).label();
				usage.append(usage.isEmpty() ? "" : " ").append(i < required ? "<" + label + ">" : "[" + label + "]");
			}
			return usage.toString();
		}
	}

	/**
	 * A reference to the Main object of MyPermissions
	 */
	protected final Main main;

	/**
	 * The arguments that several commands use
	 */
	protected final Arguments arguments;

	private final String command;
	private final Map<String, SubCommand> subCommands = new LinkedHashMap<>();
	private final Map<String, String> aliases = new LinkedHashMap<>();

	/**
	 * The constructor of SubCommands
	 * @param main A reference to the Main object of MyPermissions
	 * @param command The name of the command
	 */
	protected SubCommands(Main main, String command) {
		this.main = main;
		this.command = command;
		this.arguments = new Arguments(main);
	}

	/**
	 * Adds a subcommand
	 * @param name The name. If it is empty, the command itself has the arguments and no subcommands.
	 * @param description What it does, for the help
	 * @param action What it does
	 * @param args The arguments, all of them are needed
	 */
	protected final void add(String name, String description, Action action, Argument<?>... args) {
		add(name, description, args.length, action, args);
	}

	/**
	 * Adds a subcommand with optional arguments
	 * @param name The name
	 * @param description What it does, for the help
	 * @param required How many arguments are needed
	 * @param action What it does
	 * @param args All arguments, the optional ones at the end
	 */
	protected final void add(String name, String description, int required, Action action, Argument<?>... args) {
		subCommands.put(name.toLowerCase(Locale.ROOT), new SubCommand(name, description, required, List.of(args), action));
	}

	/**
	 * Adds another name for a subcommand. It isn't shown in the help.
	 * @param alias The other name
	 * @param name The name of the subcommand
	 */
	protected final void addAlias(String alias, String name) {
		aliases.put(alias, name);
	}

	/**
	 * Stops the command if a change couldn't be saved. Everything else has to be checked before.
	 * @param saved The result of the change
	 * @throws CommandFailedException If the result is false
	 */
	protected static void check(boolean saved) throws CommandFailedException {
		if (!saved) {
			throw new CommandFailedException("The change couldn't be saved! The console shows the reason.");
		}
	}

	/**
	 * Sends one line of a list of settings
	 * @param in The input
	 * @param name The name of the setting
	 * @param value The value
	 */
	protected static void detail(Input in, String name, Object value) {
		CMD.sendMessage(in.sender(), ChatColor.GRAY + "- " + name + ": " + ChatColor.WHITE + value);
	}

	/**
	 * Gives something to a player for the optional time in {@link Arguments#DURATION}
	 * @param in The input
	 * @param player The name of the player
	 * @param kind What the player gets
	 * @param value The name of the group or permission
	 * @return When it ends as text for the answer, empty if it is permanent
	 * @throws CommandFailedException If the player already has it permanently or it couldn't be saved
	 */
	protected final String give(Input in, String player, Kind kind, String value) throws CommandFailedException {
		PlayerData data = main.getPlayerHandler().getData(player);
		if (data.get(kind).contains(value) && data.getExpiry(kind, value) == null) {
			throw new CommandFailedException(switch (kind) {
				case GROUP -> "%s is already in the group %s!";
				case PERMISSION -> "The player %s already has the permission %s!";
				case NEGATION -> "The player %s already has the negated permission %s!";
			}, player, value);
		}
		check(main.getPlayerHandler().give(player, kind, value, in.get(Arguments.DURATION)));
		return Arguments.describeEnd(main.getPlayerHandler().getData(player).getExpiry(kind, value));
	}

	/**
	 * Gets all subcommands as they are typed
	 * @return For example {@code create <group> [group to copy]}
	 */
	public List<String> getUsages() {
		return subCommands.values().stream().map(SubCommand::usage).toList();
	}

	/**
	 * Sends the help to somebody
	 * @param sender Who gets the help
	 */
	protected void sendHelp(CommandSender sender) {
		for (SubCommand sub : subCommands.values()) {
			CMD.sendMessage(sender, ChatColor.GOLD + "/" + (command + " " + sub.usage()).trim() + ChatColor.GRAY + " - " + sub.description());
		}
	}

	/**
	 * A method that gets called when a command was send
	 */
	@Override
	public final boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, String[] args) {
		try {
			execute(sender, args);
		} catch (CommandFailedException e) {
			CMD.sendMessage(sender, e.getMessage());
		}
		return true;
	}

	private void execute(CommandSender sender, String[] args) throws CommandFailedException {
		if (args.length == 0 || args[0].equalsIgnoreCase("help") && !subCommands.containsKey("help")) {
			sendHelp(sender);
			return;
		}
		SubCommand sub = find(args[0]);
		if (sub == null) {
			String similar = Arguments.closest(args[0], subCommands.keySet());
			if (similar == null) {
				throw new CommandFailedException("%s doesn't exist! Use %s for a list of all commands.",
						"/" + command + " " + args[0], "/" + command + " help");
			}
			throw new CommandFailedException("%s doesn't exist! Did you mean %s?", "/" + command + " " + args[0],
					"/" + command + " " + subCommands.get(similar).usage());
		}
		if (!main.isReady() && !sub.name().equals("reload")) {
			throw new CommandFailedException("The groups and players can't be loaded at the moment! The console shows the reason.");
		}
		sub.action().run(read(sender, sub, withoutName(sub, args)));
		main.reloadPlayers();
	}

	private SubCommand find(String name) {
		SubCommand only = subCommands.get("");
		String key = name.toLowerCase(Locale.ROOT);
		return only != null ? only : subCommands.get(aliases.getOrDefault(key, key));
	}

	private static List<String> withoutName(SubCommand sub, String[] args) {
		return List.of(args).subList(sub.name().isEmpty() ? 0 : 1, args.length);
	}

	private Input read(CommandSender sender, SubCommand sub, List<String> args) throws CommandFailedException {
		List<Argument<?>> expected = sub.arguments();
		boolean greedy = !expected.isEmpty() && expected.getLast().greedy();
		if (args.size() < sub.required() || args.size() > expected.size() && !greedy) {
			throw new CommandFailedException("Usage: %s", "/" + (command + " " + sub.usage()).trim());
		}
		Input input = new Input(sender);
		for (int i = 0; i < Math.min(args.size(), expected.size()); i++) {
			Argument<?> argument = expected.get(i);
			String text = argument.greedy() ? String.join(" ", args.subList(i, args.size())) : args.get(i);
			input.values.put(argument, argument.parser().parse(text));
		}
		return input;
	}

	/**
	 * A method used to get a list of possible tab completions
	 */
	@Override
	public final List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, String[] args) {
		if (args.length == 1 && !subCommands.containsKey("")) {
			List<String> names = new ArrayList<>(subCommands.values().stream().map(SubCommand::name).toList());
			names.add("help");
			return matching(names.stream().distinct().toList(), args[0]);
		}
		SubCommand sub = args.length == 0 ? null : find(args[0]);
		if (sub == null) {
			return List.of();
		}
		List<String> typed = withoutName(sub, args);
		if (typed.isEmpty() || typed.size() > sub.arguments().size()) {
			return List.of();
		}
		int last = typed.size() - 1;
		return matching(sub.arguments().get(last).suggestions().apply(typed.subList(0, last)), typed.get(last));
	}

	private static List<String> matching(Iterable<String> values, String start) {
		List<String> matching = new ArrayList<>();
		for (String value : values) {
			if (value.regionMatches(true, 0, start, 0, start.length())) {
				matching.add(value);
				if (matching.size() == MAX_SUGGESTIONS) {
					break;
				}
			}
		}
		return matching;
	}
}
