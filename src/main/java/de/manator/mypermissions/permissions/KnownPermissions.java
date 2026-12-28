package de.manator.mypermissions.permissions;

import java.util.Map;
import java.util.TreeMap;

import org.bukkit.Bukkit;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;

import de.manator.mypermissions.players.PermissionResolver;

/**
 * Collects the permissions that the server and its plugins know
 * @author ManatorDE
 */
public final class KnownPermissions {

	private KnownPermissions() {
	}

	/**
	 * Gets all permissions that are registered or mentioned in the plugin.yml of a plugin
	 * @return The names in alphabetical order with their descriptions, which can be empty
	 */
	public static Map<String, String> get() {
		Map<String, String> permissions = new TreeMap<>();
		for (Permission permission : Bukkit.getPluginManager().getPermissions()) {
			permissions.put(permission.getName(), permission.getDescription());
		}
		for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
			for (Permission permission : plugin.getDescription().getPermissions()) {
				permissions.putIfAbsent(permission.getName(), permission.getDescription());
			}
			for (Map<String, Object> command : plugin.getDescription().getCommands().values()) {
				if (command.get("permission") instanceof String names) {
					// A command can have several permissions
					for (String name : names.split(";")) {
						permissions.putIfAbsent(name, "");
					}
				}
			}
		}
		// The plugin registers a permission for each player, which is of no use for anyone else
		permissions.keySet().removeIf(name -> name.isBlank() || name.startsWith(PermissionResolver.PLAYER_PERMISSION));
		return permissions;
	}
}
