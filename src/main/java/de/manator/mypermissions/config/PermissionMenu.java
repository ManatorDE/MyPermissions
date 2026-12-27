package de.manator.mypermissions.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PermissionResolver;
import net.md_5.bungee.api.ChatColor;

/**
 * The menu that grants and negates the permissions of a group
 * @author ManatorDE
 */
public class PermissionMenu extends ListMenu {

	private final Set<String> granted = new HashSet<>();
	private final Set<String> negated = new HashSet<>();

	/**
	 * The constructor of PermissionMenu
	 * @param main A reference to the Main object of MyPermissions
	 * @param group The group to be configured
	 */
	public PermissionMenu(Main main, Group group) {
		super(main, group, "Permissions", List.of("All permissions", "Granted", "Negated", "Not set"));
		updateEntries();
	}

	@Override
	protected void load() {
		granted.clear();
		granted.addAll(main.getGroupHandler().getPermissions(getGroup()));
		negated.clear();
		negated.addAll(main.getGroupHandler().getNegatedPermissions(getGroup()));
	}

	/**
	 * Gets all permissions that the server or a plugin knows and those that the group already has
	 */
	@Override
	protected List<String> getEntries() {
		Set<String> permissions = new TreeSet<>();
		for (Permission permission : Bukkit.getPluginManager().getPermissions()) {
			if (!permission.getName().startsWith(PermissionResolver.PLAYER_PERMISSION)) {
				permissions.add(permission.getName());
			}
		}
		for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
			for (Permission permission : plugin.getDescription().getPermissions()) {
				permissions.add(permission.getName());
			}
			for (Map<String, Object> command : plugin.getDescription().getCommands().values()) {
				if (command.get("permission") instanceof String permission) {
					// A command can have several permissions
					permissions.addAll(List.of(permission.split(";")));
				}
			}
		}
		permissions.addAll(granted);
		permissions.addAll(negated);
		permissions.removeIf(String::isBlank);
		return List.copyOf(permissions);
	}

	@Override
	protected boolean matches(String entry, int filter) {
		return switch (filter) {
			case 1 -> isGranted(entry);
			case 2 -> negated.contains(entry);
			default -> !granted.contains(entry) && !negated.contains(entry);
		};
	}

	@Override
	protected ItemStack icon(String entry) {
		Material material = Material.GRAY_DYE;
		ChatColor color = ChatColor.WHITE;
		String state = ChatColor.GRAY + "Not set";
		if (negated.contains(entry)) {
			material = Material.RED_DYE;
			color = ChatColor.RED;
			state = ChatColor.RED + "Negated";
		} else if (isGranted(entry)) {
			material = Material.LIME_DYE;
			color = ChatColor.GREEN;
			state = ChatColor.GREEN + "Granted";
		}

		List<String> lore = new ArrayList<>();
		lore.add(state);
		Permission permission = Bukkit.getPluginManager().getPermission(entry);
		if (permission != null && !permission.getDescription().isBlank()) {
			lore.add("");
			lore.addAll(describe(permission.getDescription()));
		}
		lore.add("");
		lore.add(hint("Left click", isGranted(entry) ? "remove" : "grant"));
		lore.add(hint("Right click", negated.contains(entry) ? "remove the negation" : "negate"));
		return item(material, color + entry, false, lore);
	}

	/**
	 * Left click grants and right click negates. The same click again removes it.
	 */
	@Override
	protected void change(String entry, ClickType click) {
		GroupHandler gh = main.getGroupHandler();
		Group g = getGroup();
		boolean grant = !click.isRightClick() && !isGranted(entry);
		boolean negate = click.isRightClick() && !negated.contains(entry);
		gh.removePermission(g, entry);
		gh.removeNegatedPermission(g, entry);
		if (grant) {
			gh.addPermission(g, entry);
		} else if (negate) {
			gh.negatePermission(g, entry);
		}
	}

	/**
	 * Checks if the group gives a permission. A negation is stronger than a granted permission.
	 */
	private boolean isGranted(String permission) {
		return granted.contains(permission) && !negated.contains(permission);
	}
}
