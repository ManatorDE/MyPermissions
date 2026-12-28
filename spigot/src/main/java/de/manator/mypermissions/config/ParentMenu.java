package de.manator.mypermissions.config;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import net.md_5.bungee.api.ChatColor;

/**
 * The menu that sets from which group a group inherits
 * @author ManatorDE
 */
public class ParentMenu extends ListMenu {

	/**
	 * The name of the current parent or null
	 */
	private String parent;

	/**
	 * The constructor of ParentMenu
	 * @param main A reference to the Main object of MyPermissions
	 * @param group The group to be configured
	 */
	public ParentMenu(Main main, Group group) {
		super(main, group, "Inherits from", List.of("All groups", "Parent"));
		updateEntries();
	}

	@Override
	protected void load() {
		Group g = getGroup().getParent();
		parent = g == null ? null : g.getName();
	}

	/**
	 * Gets all groups that don't inherit from this one themselves
	 */
	@Override
	protected List<String> getEntries() {
		return main.getGroupHandler().getGroups().stream().filter(g -> !g.getLineage().contains(getGroup()))
				.map(Group::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList();
	}

	@Override
	protected boolean matches(String entry, int filter) {
		return entry.equals(parent);
	}

	@Override
	protected ItemStack icon(String entry) {
		boolean current = entry.equals(parent);
		return item(Material.BOOKSHELF, (current ? ChatColor.GREEN : ChatColor.WHITE) + entry, current,
				List.of(current ? ChatColor.GREEN + "Parent of this group" : ChatColor.GRAY + "Not inherited",
						"",
						hint("Click", current ? "stop inheriting" : "inherit from it")));
	}

	@Override
	protected void change(String entry, ClickType click) {
		main.getGroupHandler().setParent(getGroup(), entry.equals(parent) ? null : main.getGroupHandler().getGroup(entry));
	}
}
