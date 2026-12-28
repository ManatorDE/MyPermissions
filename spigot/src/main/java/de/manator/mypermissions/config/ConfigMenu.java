package de.manator.mypermissions.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import net.md_5.bungee.api.ChatColor;

/**
 * The base of all menus of /group config. Every opened menu has its own inventory, so several
 * players can configure groups at the same time.
 * @author ManatorDE
 */
public abstract class ConfigMenu implements InventoryHolder {

	/**
	 * The number of characters after which a description continues in the next line
	 */
	private static final int LINE_LENGTH = 40;

	/**
	 * A reference to the Main object of MyPermissions
	 */
	protected final Main main;

	/**
	 * The name of the group that gets edited
	 */
	protected final String groupName;

	/**
	 * The inventory that shows this menu
	 */
	protected final Inventory inv;

	/**
	 * The constructor of ConfigMenu
	 * @param main A reference to the Main object of MyPermissions
	 * @param group The group to be configured
	 * @param size The number of slots
	 * @param section The name of the menu, shown behind the name of the group
	 */
	protected ConfigMenu(Main main, Group group, int size, String section) {
		this.main = main;
		this.groupName = group.getName();
		this.inv = Bukkit.createInventory(this, size,
				ChatColor.DARK_AQUA + groupName + ChatColor.DARK_GRAY + " \u00bb " + section);
	}

	/**
	 * Fills the inventory with the current values of the group
	 */
	public abstract void render();

	/**
	 * Handles the click on a slot of this menu
	 * @param p The player who clicked
	 * @param slot The slot
	 * @param click The type of the click
	 */
	public abstract void clicked(Player p, int slot, ClickType click);

	/**
	 * Gets the group of this menu
	 * @return The group or null if it was deleted
	 */
	public Group getGroup() {
		return main.getGroupHandler().getGroup(groupName);
	}

	/**
	 * Gets the inventory of this menu
	 * @return The inventory
	 */
	@Override
	public Inventory getInventory() {
		return inv;
	}

	/**
	 * Updates this menu and shows it to a player. The inventory opens in the next tick, because
	 * Bukkit doesn't allow to open one while a click is handled.
	 * @param p The player
	 */
	public void open(Player p) {
		Bukkit.getScheduler().runTask(main, () -> {
			if (p.isOnline() && getGroup() != null) {
				render();
				p.openInventory(inv);
			}
		});
	}

	/**
	 * Applies a change to the online players and shows it in this menu
	 */
	protected void changed() {
		main.reloadPlayers();
		render();
	}

	/**
	 * Fills slots with panes without a function
	 * @param from The first slot
	 * @param to The slot behind the last one
	 */
	protected void fill(int from, int to) {
		ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
		ItemMeta meta = pane.getItemMeta();
		if (meta != null) {
			meta.setDisplayName(" ");
			meta.setHideTooltip(true);
			pane.setItemMeta(meta);
		}
		for (int slot = from; slot < to; slot++) {
			inv.setItem(slot, pane);
		}
	}

	/**
	 * Creates an item of a menu
	 * @param material The material
	 * @param name The name, including its color
	 * @param lore The lines below the name
	 * @return The item
	 */
	protected static ItemStack item(Material material, String name, String... lore) {
		return item(material, name, false, Arrays.asList(lore));
	}

	/**
	 * Creates an item of a menu
	 * @param material The material
	 * @param name The name, including its color
	 * @param glowing True if the item should glow
	 * @param lore The lines below the name
	 * @return The item
	 */
	protected static ItemStack item(Material material, String name, boolean glowing, List<String> lore) {
		ItemStack item = new ItemStack(material);
		ItemMeta meta = item.getItemMeta();
		if (meta != null) {
			meta.setDisplayName(name);
			meta.setLore(lore);
			if (glowing) {
				meta.setEnchantmentGlintOverride(true);
			}
			item.setItemMeta(meta);
		}
		return item;
	}

	/**
	 * Creates a line that shows a value
	 * @param label The label
	 * @param value The value
	 * @return The line
	 */
	protected static String value(String label, Object value) {
		return ChatColor.GRAY + label + ": " + ChatColor.WHITE + value;
	}

	/**
	 * Creates a line that explains a click
	 * @param click The click
	 * @param action What it does
	 * @return The line
	 */
	protected static String hint(String click, String action) {
		return ChatColor.YELLOW + click + ChatColor.GRAY + " to " + action;
	}

	/**
	 * Splits a description into short gray lines
	 * @param text The description
	 * @return The lines
	 */
	protected static List<String> describe(String text) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.trim().split("\\s+")) {
			if (!line.isEmpty() && line.length() + word.length() >= LINE_LENGTH) {
				lines.add(ChatColor.GRAY + line.toString());
				line.setLength(0);
			}
			line.append(line.isEmpty() ? "" : " ").append(word);
		}
		if (!line.isEmpty()) {
			lines.add(ChatColor.GRAY + line.toString());
		}
		return lines;
	}
}
