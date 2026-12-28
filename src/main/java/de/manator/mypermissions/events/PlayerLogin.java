package de.manator.mypermissions.events;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerLoginEvent.Result;

import de.manator.mypermissions.Main;

/**
 * Gives players their permissions before they join, so that other plugins can already check them.
 * Paper wants to remove this event. It has its own class, because then only this listener would be missing.
 * @author ManatorDE
 */
public class PlayerLogin implements Listener {

	/**
	 * A reference to the main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The constructor of PlayerLogin
	 * @param main A reference to the main object of MyPermissions
	 */
	public PlayerLogin(Main main) {
		this.main = main;
	}

	/**
	 * A method that gets called, when a player logs in to the server
	 * @param e The event
	 */
	@EventHandler
	public void onPlayerLogin(PlayerLoginEvent e) {
		main.playerConnected(e.getPlayer());
	}

	/**
	 * Forgets players that are not allowed to join, because they never leave the server
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onPlayerRefused(PlayerLoginEvent e) {
		if (e.getResult() != Result.ALLOWED) {
			main.getPlayerUpdater().remove(e.getPlayer());
		}
	}
}
