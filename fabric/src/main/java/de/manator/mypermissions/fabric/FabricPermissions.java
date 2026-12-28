package de.manator.mypermissions.fabric;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * Answers other mods if a player has a permission. Everything that isn't set in MyPermissions is left to
 * the next mod and to the default of the permission. Can be asked from any thread.
 * @author ManatorDE
 */
class FabricPermissions implements PermissionEvents.OnRequest {

	/**
	 * The permission for the commands of MyPermissions
	 */
	static final Identifier ADMIN = Identifier.fromNamespaceAndPath("mypermissions", "admin");

	/**
	 * The permissions of a player who is offline, in the context that a mod prepared
	 */
	static final PermissionContext.Key<Map<String, Boolean>> OFFLINE = PermissionContext.key(
			Identifier.fromNamespaceAndPath("mypermissions", "permissions"));

	/**
	 * How many permissions are remembered. Some mods could create new names all the time.
	 */
	private static final int MAX_KNOWN = 2000;

	private static final Identifier NO_KEY = Identifier.fromNamespaceAndPath("mypermissions", "no_key");

	/**
	 * All permissions that mods asked for, by the name they have in MyPermissions. The key is {@link #NO_KEY}
	 * if a mod only used the older API.
	 */
	private final Map<String, Identifier> known = new ConcurrentHashMap<>();

	private final Function<UUID, Map<String, Boolean>> online;

	/**
	 * The constructor of FabricPermissions
	 * @param online Gets the permissions of a player in lower case, null if the player isn't on the server
	 */
	FabricPermissions(Function<UUID, Map<String, Boolean>> online) {
		this.online = online;
		known.put(getName(ADMIN), ADMIN);
	}

	/**
	 * Gets the usual name of a permission. Fabric writes {@code mymod:command/home}, but other servers and
	 * most documentations use {@code mymod.command.home}.
	 * @param key The key on Fabric
	 * @return The name with dots
	 */
	static String getName(Identifier key) {
		return key.toString().replace(':', '.').replace('/', '.');
	}

	@Override
	public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> permission) {
		String name = getName(permission.key());
		remember(name, permission.key());
		Map<String, Boolean> permissions = find(context);
		if (permissions == null) {
			return null;
		}
		Boolean value = permissions.get(permission.key().toString());
		if (value == null) {
			value = permissions.get(name);
		}
		if (value == null) {
			return null;
		}
		try {
			return permission.cast(value);
		} catch (IllegalArgumentException e) {
			// The mod wants to have a number or a text, which MyPermissions doesn't have
			return null;
		}
	}

	/**
	 * Gets a permission for the older API, where mods use names with dots
	 * @param permissions The permissions of the player, null if they aren't known
	 * @param permission The name
	 * @return DEFAULT if it isn't set in MyPermissions
	 */
	TriState get(Map<String, Boolean> permissions, String permission) {
		String name = permission.toLowerCase(Locale.ROOT);
		remember(name, NO_KEY);
		return permissions == null ? TriState.DEFAULT : TriState.of(permissions.get(name));
	}

	private void remember(String name, Identifier key) {
		if (known.size() < MAX_KNOWN) {
			known.merge(name, key, (before, now) -> before == NO_KEY ? now : before);
		}
	}

	/**
	 * Gets everything that is set for somebody who needs a permission
	 * @param context Who it is
	 * @return The permissions in lower case, null if it isn't a player or nothing is known
	 */
	Map<String, Boolean> find(PermissionContext context) {
		if (context.type() != PermissionContext.Type.PLAYER) {
			return null;
		}
		Map<String, Boolean> permissions = online.apply(context.uuid());
		return permissions == null ? context.get(OFFLINE) : permissions;
	}

	/**
	 * Checks a permission like a mod would do it
	 * @param player The player
	 * @param permission The name, with dots or like on Fabric
	 * @return True if the player has it. If nobody decides, it depends on OP, because only the mod knows its default.
	 */
	boolean check(ServerPlayer player, String permission) {
		String name = permission.toLowerCase(Locale.ROOT);
		Identifier key = known.get(name);
		if (key == null) {
			key = Identifier.tryParse(name.indexOf(':') < 0 ? name.replaceFirst("\\.", ":") : name);
		}
		TriState result = key == NO_KEY ? LegacyPermissions.check(player, name) : key == null ? TriState.DEFAULT : player.checkPermission(key);
		return result.orElseGet(() -> player.level().getServer().getPlayerList().isOp(player.nameAndId()));
	}

	/**
	 * Gets all permissions that mods asked for since the start
	 * @return The names
	 */
	Map<String, String> getKnown() {
		Map<String, String> names = new TreeMap<>();
		known.keySet().forEach(name -> names.put(name, ""));
		names.put(getName(ADMIN), "Gives access to all the MyPermissions Commands");
		return names;
	}
}
