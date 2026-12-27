package de.manator.mypermissions.config;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.players.PlayerHandler;
import net.md_5.bungee.api.ChatColor;

/**
 * The menu that adds players to a group and removes them
 * @author ManatorDE
 */
public class PlayerMenu extends ListMenu {

	/**
	 * The longest name that Bukkit accepts for a player head
	 */
	private static final int MAX_NAME_LENGTH = 16;

	/**
	 * The names of the players in the group
	 */
	private final Set<String> members = new HashSet<>();

	/**
	 * The constructor of PlayerMenu
	 * @param main A reference to the Main object of MyPermissions
	 * @param group The group to be configured
	 */
	public PlayerMenu(Main main, Group group) {
		super(main, group, "Players", List.of("All players", "In this group", "Not in this group"));
		updateEntries();
	}

	@Override
	protected void load() {
		PlayerHandler ph = main.getPlayerHandler();
		Group g = getGroup();
		members.clear();
		for (String name : ph.getPlayers()) {
			if (ph.isInGroup(name, g)) {
				members.add(name);
			}
		}
	}

	@Override
	protected List<String> getEntries() {
		return main.getPlayerHandler().getPlayers().stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
	}

	@Override
	protected boolean matches(String entry, int filter) {
		return members.contains(entry) == (filter == 1);
	}

	@Override
	protected ItemStack icon(String entry) {
		boolean member = members.contains(entry);
		ItemStack item = item(Material.PLAYER_HEAD, (member ? ChatColor.GREEN : ChatColor.WHITE) + entry, member,
				List.of(member ? ChatColor.GREEN + "In this group" : ChatColor.GRAY + "Not in this group",
						"",
						hint("Click", member ? "remove" : "add")));
		if (entry.length() <= MAX_NAME_LENGTH && item.getItemMeta() instanceof SkullMeta meta) {
			meta.setOwnerProfile(Bukkit.createPlayerProfile(entry));
			item.setItemMeta(meta);
		}
		return item;
	}

	@Override
	protected void change(String entry, ClickType click) {
		if (members.contains(entry)) {
			main.getPlayerHandler().removeGroup(getGroup(), entry);
		} else {
			main.getPlayerHandler().addGroup(getGroup(), entry);
		}
	}
}
