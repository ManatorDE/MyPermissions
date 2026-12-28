package de.manator.mypermissions.commands;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;

import com.earth2me.essentials.Essentials;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.luckperms.LuckPermsImport;
import de.manator.mypermissions.players.Migration;
import de.manator.mypermissions.players.PermissionResolver;
import de.manator.mypermissions.players.PermissionResolver.Setting;
import de.manator.mypermissions.storage.StorageMigration;
import de.manator.mypermissions.text.ChatColor;

/**
 * The mp command
 * @author ManatorDE
 */
public class MP extends SubCommands {

	private static final String DATABASE = "database";
	private static final String FILES = "files";
	private static final List<String> MIGRATIONS = List.of("confirm", DATABASE, FILES);
	private static final Argument<String> MIGRATION = new Argument<>(String.join("|", MIGRATIONS), text -> {
		String migration = text.toLowerCase(Locale.ROOT);
		if (!MIGRATIONS.contains(migration)) {
			throw new CommandFailedException("Usage: %s", "/mp migrate [" + String.join("|", MIGRATIONS) + "]");
		}
		return migration;
	}, before -> MIGRATIONS);

	private static final Argument<Boolean> CONFIRM = new Argument<>("confirm", text -> {
		if (!text.equalsIgnoreCase("confirm")) {
			throw new CommandFailedException("Usage: %s", "/mp import <export> [confirm]");
		}
		return true;
	}, before -> List.of("confirm"));

	private final LuckPermsImport luckPerms;

	/**
	 * The constructor of MP
	 * @param main A reference to the Main object of MyPermissions
	 */
	public MP(Main main) {
		super(main, "mp");
		add("help", "Lists all commands", in -> sendHelp(in.sender()));
		add("reload", "Reads the config, groups and players again", in -> reload(in.sender()));
		addAlias("rl", "reload");
		add("check", "Shows why a player has a permission or not", this::checkPermission, arguments.player, Arguments.PERMISSION);
		add("migrate", "Shows what changes with the rules of version 2.0.0, applies them with confirm, or moves everything to a database or back to files", 0,
				this::migrate, MIGRATION);
		luckPerms = new LuckPermsImport(main.getCore());
		Argument<File> export = new Argument<>("export", this::parseExport,
				before -> luckPerms.getFiles().stream().map(LuckPermsImport::getName).toList());
		add("import", "Shows what an export of LuckPerms contains, and imports it with confirm", 1, in -> importLuckPerms(in, export), export, CONFIRM);
		add("setnamecolor", "Sets the name color of a player", this::setNameColor, arguments.player, Arguments.COLOR);
		add("setprefixspace", "Adds a space between prefix and name", in -> {
			main.getConfigFile().setPrefixSpaceEnabled(in.get(Arguments.BOOLEAN));
			CMD.success(in.sender(), "Prefix-Space was " + state(in) + "!");
		}, Arguments.BOOLEAN);
		add("setsuffixspace", "Adds a space between name and suffix", in -> {
			main.getConfigFile().setSuffixSpaceEnabled(in.get(Arguments.BOOLEAN));
			CMD.success(in.sender(), "Suffix-Space was " + state(in) + "!");
		}, Arguments.BOOLEAN);
		add("enableEssentialsFix", "Turns the display name of EssentialsX off", in -> setEssentialsFix(in, true));
		add("disableEssentialsFix", "Turns the display name of EssentialsX on again", in -> setEssentialsFix(in, false));
	}

	private static String state(Input in) {
		return in.get(Arguments.BOOLEAN) ? "enabled" : "disabled";
	}

	/**
	 * Also lists the other commands
	 */
	@Override
	protected void sendHelp(CommandSender sender) {
		for (String name : main.getCommands()) {
			CMD.sendMessage(sender, ChatColor.GOLD + "/" + name + ChatColor.GRAY + " - " + main.getCommand(name).getDescription());
		}
		super.sendHelp(sender);
		CMD.success(sender, "Use for example %s for all commands of a group. More information: %s", "/group help",
				"https://github.com/ManatorDE/MyPermissions");
	}

	private void checkPermission(Input in) {
		CommandSender sender = in.sender();
		String name = in.get(arguments.player);
		String permission = in.get(Arguments.PERMISSION);
		Player online = Bukkit.getPlayerExact(name);
		List<Setting> settings = PermissionResolver.settings(main.getGroups(name), main.getPlayerHandler().getData(name));
		List<Setting> matching = settings.stream().filter(setting -> effect(setting, permission) != null).toList();
		Boolean result = matching.isEmpty() ? null : effect(matching.getLast(), permission);

		boolean allowed = online != null ? online.hasPermission(permission) : Boolean.TRUE.equals(result);
		if (online == null && result == null) {
			CMD.success(sender, "Nothing is set about %s for %s. It depends on the plugin that uses it and on OP.", permission, name);
		} else {
			CMD.sendMessage(sender, CMD.highlight(allowed ? ChatColor.GREEN : ChatColor.RED,
					allowed ? "%s has the permission %s." : "%s doesn't have the permission %s.", name, permission));
		}
		for (int i = matching.size() - 1; i >= 0; i--) {
			Setting setting = matching.get(i);
			CMD.sendMessage(sender, ChatColor.GRAY + "- " + describe(setting, permission)
					+ (i == matching.size() - 1 ? ChatColor.GOLD + " (decides)" : ChatColor.DARK_GRAY + " (overruled)"));
		}
		if (online != null && (result == null || result != allowed)) {
			CMD.sendMessage(sender, ChatColor.GRAY + "- " + (online.isOp() ? "The player has OP. " : "")
					+ "The default of the permission or another plugin " + (allowed ? "grants" : "denies") + " it"
					+ ChatColor.GOLD + " (decides)");
		}
		if (result == null) {
			settings.stream().filter(setting -> setting.node().endsWith("*")
					&& permission.regionMatches(true, 0, setting.node(), 0, setting.node().length() - 1)).findFirst()
					.ifPresent(setting -> CMD.sendMessage(sender, ChatColor.GRAY + "- " + describe(setting, setting.node())
							+ ", but the plugin that uses this permission has to support the *"));
		}
	}

	private static String describe(Setting setting, String permission) {
		String origin = setting.group() == null ? "The player" : "The group " + setting.group().getName() + " (" + (setting.group() == setting.member() ? "" : "inherited by " + setting.member().getName() + ", ") + "rank "
				+ setting.member().getRank() + ")";
		String part = setting.node().equalsIgnoreCase(permission) ? "" : ", which contains it";
		return origin + " has " + (setting.value() ? "" : "negated ") + setting.node() + part;
	}

	private static Boolean effect(Setting setting, String permission) {
		return PermissionResolver.effect(setting, permission, node -> {
			Permission known = Bukkit.getPluginManager().getPermission(node);
			return known == null ? Map.of() : known.getChildren();
		});
	}

	private void migrate(Input in) {
		CommandSender sender = in.sender();
		String migration = in.get(MIGRATION);
		if (DATABASE.equals(migration) || FILES.equals(migration)) {
			CMD.success(sender, "Copying all groups and players...");
			new StorageMigration(main.getCore()).run(DATABASE.equals(migration), message -> CMD.sendMessage(sender, message));
			return;
		}
		boolean confirmed = migration != null;
		CMD.success(sender, "Checking all players...");
		new Migration(main.getCore()).run(confirmed, report -> report.forEach(line -> CMD.sendMessage(sender, line)));
	}

	private File parseExport(String name) throws CommandFailedException {
		List<File> files = luckPerms.getFiles();
		if (files.isEmpty()) {
			throw new CommandFailedException("There is no export of LuckPerms. Create one with %s while LuckPerms is installed.", "/lp export backup");
		}
		return files.stream().filter(file -> LuckPermsImport.getName(file).equalsIgnoreCase(name) || file.getName().equalsIgnoreCase(name))
				.findFirst().orElseThrow(() -> new CommandFailedException("The export %s doesn't exist! Possible are: %s", name,
						String.join(", ", files.stream().map(LuckPermsImport::getName).toList())));
	}

	private void importLuckPerms(Input in, Argument<File> export) {
		CommandSender sender = in.sender();
		boolean confirmed = in.get(CONFIRM) != null;
		CMD.success(sender, "Reading the export of LuckPerms...");
		luckPerms.run(in.get(export), confirmed, report -> report.forEach(line -> CMD.sendMessage(sender, line)));
	}

	private void setNameColor(Input in) throws CommandFailedException {
		ChatColor color = in.get(Arguments.COLOR);
		check(main.getPlayerHandler().setPlayerNameColor(in.get(arguments.player), color));
		CMD.sendMessage(in.sender(), ChatColor.GREEN + "Name color was set to " + color + "&" + color.getChar() + ChatColor.GREEN + "!");
	}

	private void setEssentialsFix(Input in, boolean enabled) {
		main.getConfigFile().setEssentialsDisplayNameDisabled(enabled);
		toggleFix(enabled);
		CMD.success(in.sender(), "Essentials fix was " + (enabled ? "enabled" : "disabled") + "!");
	}

	/**
	 * Reads all files again without blocking the server
	 */
	private void reload(CommandSender sender) {
		boolean started = main.reload(loaded -> {
			if (loaded) {
				CMD.sendMessage(sender, ChatColor.GREEN + "Plugin was reloaded!");
				return;
			}
			CMD.sendMessage(sender, ChatColor.RED + "The groups were not reloaded, because there are mistakes:");
			for (String error : main.getGroupHandler().getLoadErrors()) {
				CMD.sendMessage(sender, ChatColor.RED + "- " + error);
			}
		});
		if (!started) {
			CMD.sendMessage(sender, ChatColor.RED + "The last reload is still running!");
		}
	}

	/**
	 * A method used to toggle the essentials fix
	 * @param toggle boolean that determines if the fix should be activated or not
	 */
	private void toggleFix(boolean toggle) {
		Essentials ess = (Essentials) Bukkit.getPluginManager().getPlugin("Essentials");
		if (ess != null) {
			if(ess.isEnabled()) {
				ess.getConfig().set("change-displayname", !toggle);
				try {
					ess.getConfig().save(new File(ess.getDataFolder() + "/config.yml"));
				} catch (IOException e) {
					e.printStackTrace();
				}
				ess.reloadConfig();
			}
		}
	}
}
