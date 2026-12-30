package de.manator.mypermissions.events;

import java.util.LinkedList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.RemoteServerCommandEvent;
import org.bukkit.event.server.ServerCommandEvent;

import de.manator.mypermissions.Main;

/**
 * A class used to notice manually given OP. Players that are opped with /op get marked in
 * their config file, /deop removes the mark.
 * @author ManatorDE
 */
public class OpCommands implements Listener {

	/**
	 * A reference to the main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The constructor of OpCommands
	 * @param main A reference to the main object of MyPermissions
	 */
	public OpCommands(Main main) {
		this.main = main;
	}

	/**
	 * A method that gets called, when a player sends a command
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
		handle(e.getPlayer(), e.getMessage());
	}

	/**
	 * A method that gets called, when the console sends a command
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onServerCommand(ServerCommandEvent e) {
		handle(e.getSender(), e.getCommand());
	}

	/**
	 * A method that gets called, when a command is sent over RCON. This event has its own
	 * listeners, so it doesn't reach onServerCommand.
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onRemoteCommand(RemoteServerCommandEvent e) {
		handle(e.getSender(), e.getCommand());
	}

	/**
	 * Updates the mark of all players that are affected by an op or deop command
	 * @param sender The sender of the command
	 * @param message The whole command
	 */
	private void handle(CommandSender sender, String message) {
		String[] args = message.trim().split("\\s+");
		if (args.length != 2) {
			return;
		}
		String command = args[0].toLowerCase().replaceFirst("^/", "").replaceFirst("^(minecraft|bukkit):", "");
		if ((command.equals("reload") || command.equals("rl")) && args[1].equalsIgnoreCase("permissions")) {
			main.reloadPlayers(); // The server is about to forget all permissions that plugins registered
			return;
		}
		if (!command.equals("op") && !command.equals("deop")) {
			return;
		}
		if (!sender.hasPermission("minecraft.command." + command)) {
			return;
		}
		for (String name : getTargets(sender, args[1])) {
			main.getPlayerHandler().setManualOp(name, command.equals("op"));
		}
	}

	/**
	 * Gets the names of all known players a command is meant for. Players without a config file
	 * are left out, they get their mark when they join for the first time.
	 * @param sender The sender of the command
	 * @param target A player name or a selector like @a
	 * @return The names as they are written in the players folder
	 */
	private List<String> getTargets(CommandSender sender, String target) {
		List<String> names = new LinkedList<>();
		if (target.startsWith("@")) {
			try {
				for (Entity entity : Bukkit.selectEntities(sender, target)) {
					if (entity instanceof Player) {
						names.add(entity.getName());
					}
				}
			} catch (IllegalArgumentException ignored) {
				// The selector is invalid, so the command fails as well
			}
			return names;
		}
		for (String player : main.getPlayerHandler().getPlayers()) {
			if (player.equalsIgnoreCase(target)) {
				names.add(player);
			}
		}
		return names;
	}

}
