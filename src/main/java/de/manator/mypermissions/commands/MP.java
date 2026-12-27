package de.manator.mypermissions.commands;

import java.io.File;
import java.io.IOException;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import com.earth2me.essentials.Essentials;

import de.manator.mypermissions.Main;

/**
 * The mp command
 * @author ManatorDE
 */
public class MP extends SubCommands {

	/**
	 * The constructor of MP
	 * @param main A reference to the Main object of MyPermissions
	 */
	public MP(Main main) {
		super(main, "mp");
		add("help", "Lists all commands", in -> sendHelp(in.sender()));
		add("reload", "Reads the config, groups and players again", in -> reload(in.sender()));
		addAlias("rl", "reload");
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
			CMD.sendMessage(sender, ChatColor.RED + "The groups were not reloaded, because these files have mistakes:");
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
