package de.manator.mypermissions.events;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.commands.BukkitSource;
import de.manator.mypermissions.commands.CMD;
import de.manator.mypermissions.config.ConfigMenu;
import de.manator.mypermissions.config.GroupConfig;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.scheduler.Scheduler.Task;
import net.md_5.bungee.api.ChatColor;

/**
 * A class used to handle the events of the menus of /group config
 * @author ManatorDE
 */
public class ConfigEvents implements Listener {

	/**
	 * The time a player has to type a text, in ticks
	 */
	private static final long INPUT_TIMEOUT = 60 * 20L;

	/**
	 * A text that a player should type into the chat
	 * @param menu The menu that opens afterwards
	 * @param action Gets the typed text
	 * @param timeout The task that stops waiting for the text
	 */
	private record Input(ConfigMenu menu, Consumer<String> action, Task timeout) {
	}

	/**
	 * A reference to the Main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The players that should type a text. The chat uses it from other threads.
	 */
	private final Map<UUID, Input> inputs = new ConcurrentHashMap<>();

	/**
	 * The constructor of ConfigEvents
	 * @param plugin A reference to the Main object of MyPermissions
	 */
	public ConfigEvents(Main plugin) {
		main = plugin;
	}

	/**
	 * A method that gets called, when someone clicked an inventory
	 * @param e The event
	 */
	@EventHandler
	public void inventoryClicked(InventoryClickEvent e) {
		if (!(e.getInventory().getHolder() instanceof ConfigMenu menu)) {
			return;
		}
		// Also in the inventory of the player, because a shift click would move items into the menu
		e.setCancelled(true);
		Player p = (Player) e.getWhoClicked();
		boolean insideMenu = e.getRawSlot() >= 0 && e.getRawSlot() < e.getInventory().getSize();
		if (!insideMenu || !isMouseClick(e.getClick()) || !checkAccess(p, menu)) {
			return;
		}
		// The name of the sound, because the class Sound differs between the supported versions
		p.playSound(p.getLocation(), "minecraft:ui.button.click", SoundCategory.MASTER, 0.4f, 1f);
		menu.clicked(p, e.getRawSlot(), e.getClick());
	}

	/**
	 * A method that gets called, when someone spreads items over an inventory
	 * @param e The event
	 */
	@EventHandler
	public void inventoryDragged(InventoryDragEvent e) {
		if (e.getInventory().getHolder() instanceof ConfigMenu) {
			e.setCancelled(true);
		}
	}

	/**
	 * A method that gets called, when someone opens an inventory. Whoever opens a menu no longer
	 * wants to type a text.
	 * @param e The event
	 */
	@EventHandler
	public void inventoryOpened(InventoryOpenEvent e) {
		if (e.getInventory().getHolder() instanceof ConfigMenu) {
			stopInput(e.getPlayer().getUniqueId());
		}
	}

	/**
	 * A method that gets called, when someone writes into the chat. It runs before other plugins,
	 * so that they don't show or change a text for a menu.
	 * @param e The event
	 */
	@EventHandler(priority = EventPriority.LOWEST)
	public void chat(AsyncPlayerChatEvent e) {
		Input input = stopInput(e.getPlayer().getUniqueId());
		if (input == null) {
			return;
		}
		e.setCancelled(true);
		Player p = e.getPlayer();
		String text = e.getMessage();
		main.getScheduler().run(p, () -> {
			if (!p.isOnline() || !checkAccess(p, input.menu())) {
				return;
			}
			if (!text.trim().equalsIgnoreCase("cancel")) {
				input.action().accept(text);
			}
			input.menu().open(p);
		});
	}

	/**
	 * A method that gets called, when someone leaves the server
	 * @param e The event
	 */
	@EventHandler
	public void playerQuit(PlayerQuitEvent e) {
		stopInput(e.getPlayer().getUniqueId());
	}

	/**
	 * Closes the menu of a player and uses the next chat message as input. The menu opens again afterwards.
	 * @param p The player
	 * @param menu The menu
	 * @param action Gets the typed text. It isn't called if the player cancels.
	 */
	public void askForText(Player p, ConfigMenu menu, Consumer<String> action) {
		CMD.sendMessage(new BukkitSource(p), ChatColor.GRAY + "Type " + ChatColor.GOLD + "cancel" + ChatColor.GRAY + " to go back.");
		stopInput(p.getUniqueId());
		Task timeout = main.getScheduler().runLater(p, () -> {
			if (inputs.remove(p.getUniqueId()) != null) {
				CMD.sendMessage(new BukkitSource(p), ChatColor.RED + "Nothing was changed, because you didn't type anything for a minute.");
			}
		}, INPUT_TIMEOUT);
		inputs.put(p.getUniqueId(), new Input(menu, action, timeout));
		close(p);
	}

	/**
	 * Closes the menu of a player in the next tick, because Bukkit doesn't allow it while a click is handled
	 * @param p The player
	 */
	public void close(Player p) {
		main.getScheduler().run(p, () -> {
			if (getOpenMenu(p) != null) {
				p.closeInventory();
			}
		});
	}

	/**
	 * Closes all menus. Without the plugin, players could take the items out of them.
	 */
	public void closeAll() {
		for (Player p : Bukkit.getOnlinePlayers()) {
			if (getOpenMenu(p) != null) {
				p.closeInventory();
			}
		}
	}

	/**
	 * Closes the menus of deleted groups
	 */
	public void updateGroups() {
		for (Player p : Bukkit.getOnlinePlayers()) {
			main.getScheduler().execute(p, () -> {
				ConfigMenu menu = getOpenMenu(p);
				if (menu != null) {
					checkAccess(p, menu);
				}
			});
		}
	}

	/**
	 * Creates the menu of a group
	 * @param group The name of the group
	 * @return The inventory of the menu or null if the group doesn't exist
	 */
	public Inventory getGroupConfig(String group) {
		Group g = main.getGroupHandler().getGroup(group);
		return g == null ? null : new GroupConfig(main, g).getInventory();
	}

	/**
	 * Checks if a player may still use a menu and closes it if not
	 * @param p The player
	 * @param menu The menu
	 * @return True if the group exists and the player has the permission for /group
	 */
	private boolean checkAccess(Player p, ConfigMenu menu) {
		if (menu.getGroup() == null) {
			CMD.sendMessage(new BukkitSource(p), ChatColor.RED + "The group doesn't exist anymore!");
		} else if (!main.getCommand("group").testPermissionSilent(p)) {
			CMD.sendMessage(new BukkitSource(p), ChatColor.RED + "You no longer have the permission to configure groups!");
		} else {
			return true;
		}
		close(p);
		return false;
	}

	/**
	 * Stops waiting for a text of a player
	 * @param player The UUID of the player
	 * @return The expected text or null if there was none
	 */
	private Input stopInput(UUID player) {
		Input input = inputs.remove(player);
		if (input != null) {
			input.timeout().cancel();
		}
		return input;
	}

	private static ConfigMenu getOpenMenu(Player p) {
		Inventory top = p.getOpenInventory().getTopInventory();
		return top != null && top.getHolder() instanceof ConfigMenu menu ? menu : null;
	}

	/**
	 * Checks for normal clicks. A fast second click also sends a double click, which must not count again.
	 */
	private static boolean isMouseClick(ClickType click) {
		return switch (click) {
			case LEFT, RIGHT, SHIFT_LEFT, SHIFT_RIGHT -> true;
			default -> false;
		};
	}
}
