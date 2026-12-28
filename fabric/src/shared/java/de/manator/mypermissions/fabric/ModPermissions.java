package de.manator.mypermissions.fabric;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Answers other mods if a player has a permission. Everything that isn't set in MyPermissions is left to
 * the next mod and to the default of the permission. Can be asked from any thread. How mods ask depends on
 * the version of Minecraft, so every version has its own subclass.
 * @author ManatorDE
 */
abstract class ModPermissions {

	/**
	 * The permission for the commands of MyPermissions
	 */
	static final String ADMIN_NAME = "mypermissions.admin";

	/**
	 * How many permissions are remembered. Some mods could create new names all the time.
	 */
	private static final int MAX_KNOWN = 2000;

	/**
	 * All permissions that mods asked for
	 */
	private final Set<String> known = ConcurrentHashMap.newKeySet();

	private final Function<UUID, Map<String, Boolean>> online;

	/**
	 * The constructor of ModPermissions
	 * @param online Gets the permissions of a player in lower case, null if the player isn't on the server
	 */
	ModPermissions(Function<UUID, Map<String, Boolean>> online) {
		this.online = online;
	}

	/**
	 * Starts to answer
	 * @param mod Knows all players
	 */
	abstract void register(FabricMod mod);

	/**
	 * Gets everything that is set for somebody who needs a permission
	 * @param source Who it is
	 * @return The permissions in lower case, null if it isn't a player or nothing is known
	 */
	abstract Map<String, Boolean> find(CommandSourceStack source);

	/**
	 * Checks a permission like a mod would do it
	 * @param player The player
	 * @param permission The name
	 * @return DEFAULT if nobody decides
	 */
	abstract TriState check(ServerPlayer player, String permission);

	/**
	 * Gets everything that is set for a player on the server
	 * @param player The UUID
	 * @return The permissions in lower case, null if the player isn't on the server
	 */
	final Map<String, Boolean> getOnline(UUID player) {
		return online.apply(player);
	}

	/**
	 * Gets a permission
	 * @param permissions The permissions of the player, null if they aren't known
	 * @param permission The name with dots
	 * @return DEFAULT if it isn't set in MyPermissions
	 */
	final TriState get(Map<String, Boolean> permissions, String permission) {
		String name = permission.toLowerCase(Locale.ROOT);
		remember(name);
		return permissions == null ? TriState.DEFAULT : TriState.of(permissions.get(name));
	}

	/**
	 * Remembers that a mod uses a permission
	 * @param name The name in lower case
	 */
	final void remember(String name) {
		if (known.size() < MAX_KNOWN) {
			known.add(name);
		}
	}

	/**
	 * Gets all permissions that mods asked for since the start
	 * @return The names
	 */
	final Map<String, String> getKnown() {
		Map<String, String> names = new TreeMap<>();
		known.forEach(name -> names.put(name, ""));
		names.put(ADMIN_NAME, "Gives access to all the MyPermissions Commands");
		return names;
	}
}
