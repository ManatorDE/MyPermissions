package de.manator.mypermissions.events;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent.Result;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import de.manator.mypermissions.Main;

/**
 * A class used to handle players that join or leave the server
 * @author ManatorDE
 */
public class PlayerJoin implements Listener {

	/**
	 * A reference to the main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The constructor of PlayerJoin
	 * @param main A reference to the main object of MyPermissions
	 */
	public PlayerJoin(Main main) {
		this.main = main;
	}

	/**
	 * Reads the data of a player before the login reaches the main thread. Players without readable data
	 * can't join, because they would lose their permissions, prefixes and OP.
	 * @param e The event
	 */
	@EventHandler
	public void onPreLogin(AsyncPlayerPreLoginEvent e) {
		if (!main.isReady() || !main.getPlayerHandler().prepare(e.getUniqueId(), e.getName())) {
			e.disallow(Result.KICK_OTHER, "Your permissions can't be loaded at the moment. Please try again later.");
		}
	}

	/**
	 * A method that gets called, when a player joins the server
	 * @param e The event
	 */
	@EventHandler
	public void onPlayerJoin(PlayerJoinEvent e) {
		main.playerConnected(e.getPlayer());
	}

	/**
	 * A method that gets called, when a player leaves the server. It runs last, so that other plugins
	 * can still check permissions.
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onPlayerQuit(PlayerQuitEvent e) {
		main.getPlayerUpdater().remove(e.getPlayer());
	}
}
