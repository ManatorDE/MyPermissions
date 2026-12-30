package de.manator.mypermissions.mod;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Answers other mods if a player has a permission. Everything that isn't set in MyPermissions is left to
 * the next mod and to the default of the permission. Can be asked from any thread. How mods ask depends on
 * the mod loader and the version of Minecraft.
 * @author ManatorDE
 */
public abstract class ModPermissions {

	/**
	 * The permission for the commands of MyPermissions
	 */
	public static final String ADMIN_NAME = "mypermissions.admin";

	/**
	 * How many permissions are remembered. Some mods could create new names all the time.
	 */
	private static final int MAX_KNOWN = 2000;

	/**
	 * All permissions that mods asked for
	 */
	private final Set<String> known = ConcurrentHashMap.newKeySet();

	private volatile Function<UUID, Map<String, Boolean>> online = player -> null;

	/**
	 * Tells where the permissions are
	 * @param online Gets the permissions of a player in lower case, null if the player isn't on the server
	 */
	final void connect(Function<UUID, Map<String, Boolean>> online) {
		this.online = online;
	}

	/**
	 * Gets everything that is set for somebody who needs a permission
	 * @param source Who it is
	 * @return The permissions in lower case, null if it isn't a player or nothing is known
	 */
	public Map<String, Boolean> find(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		return player == null ? null : getOnline(player.getUUID());
	}

	/**
	 * Gets who can use the commands of MyPermissions. If the permission isn't set, everybody who can give OP
	 * can use them. Asking for the level instead is different in every version of Minecraft. The permission
	 * of a player doesn't count for others who use /execute as.
	 * @param dispatcher All commands of the server
	 * @return The check
	 */
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return source -> get(CommandOwner.isPlayer(source) ? find(source) : null, ADMIN_NAME).orElseGet(() -> {
			CommandNode<CommandSourceStack> op = dispatcher.getRoot().getChild("op");
			return op != null && op.canUse(source);
		});
	}

	/**
	 * Checks a permission like a mod would do it
	 * @param player The player
	 * @param permission The name
	 * @return Empty if nobody decides
	 */
	protected abstract Optional<Boolean> check(ServerPlayer player, String permission);

	/**
	 * Gets everything that is set for a player on the server
	 * @param player The UUID
	 * @return The permissions in lower case, null if the player isn't on the server
	 */
	public final Map<String, Boolean> getOnline(UUID player) {
		return online.apply(player);
	}

	/**
	 * Gets a permission
	 * @param permissions The permissions of the player, null if they aren't known
	 * @param permission The name with dots
	 * @return Empty if it isn't set in MyPermissions
	 */
	public final Optional<Boolean> get(Map<String, Boolean> permissions, String permission) {
		String name = permission.toLowerCase(Locale.ROOT);
		remember(name);
		return permissions == null ? Optional.empty() : Optional.ofNullable(permissions.get(name));
	}

	/**
	 * Remembers that a mod uses a permission
	 * @param name The name in lower case
	 */
	public final void remember(String name) {
		if (known.size() < MAX_KNOWN) {
			known.add(name);
		}
	}

	/**
	 * Gets all permissions that mods asked for since the start
	 * @return The names
	 */
	protected final Map<String, String> getKnown() {
		Map<String, String> names = new TreeMap<>();
		known.forEach(name -> names.put(name, ""));
		names.put(ADMIN_NAME, "Gives access to all the MyPermissions Commands");
		return names;
	}
}
