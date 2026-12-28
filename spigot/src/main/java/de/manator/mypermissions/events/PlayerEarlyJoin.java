package de.manator.mypermissions.events;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import de.manator.mypermissions.Main;

/**
 * Gives players their permissions before other plugins handle the join. Folia needs it instead of
 * {@link PlayerLogin}, because the login there doesn't run on the thread of the player.
 * @author ManatorDE
 */
public class PlayerEarlyJoin implements Listener {

	/**
	 * A reference to the main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The constructor of PlayerEarlyJoin
	 * @param main A reference to the main object of MyPermissions
	 */
	public PlayerEarlyJoin(Main main) {
		this.main = main;
	}

	/**
	 * A method that gets called, when a player joins the server
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onPlayerJoin(PlayerJoinEvent e) {
		main.playerConnected(e.getPlayer());
	}
}
