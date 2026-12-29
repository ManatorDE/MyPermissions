package de.manator.mypermissions.fabric;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.ModPermissions;
import de.manator.mypermissions.mod.ServerMod;
import net.fabricmc.fabric.api.permission.v1.MutablePermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * Answers mods that use the permission API of Fabric
 * @author ManatorDE
 */
public class FabricPermissions extends ModPermissions implements PermissionEvents.OnRequest {

	/**
	 * The permission for the commands of MyPermissions
	 */
	static final Identifier ADMIN = Identifier.fromNamespaceAndPath("mypermissions", "admin");

	/**
	 * The permissions of a player who is offline, in the context that a mod prepared
	 */
	static final PermissionContext.Key<Map<String, Boolean>> OFFLINE = PermissionContext.key(
			Identifier.fromNamespaceAndPath("mypermissions", "permissions"));

	private static final int MAX_KEYS = 2000;

	/**
	 * The keys of the permissions that mods asked for, by the name they have in MyPermissions
	 */
	private final Map<String, Identifier> keys = new ConcurrentHashMap<>();

	/**
	 * The constructor of FabricPermissions
	 */
	public FabricPermissions() {
		keys.put(ADMIN_NAME, ADMIN);
	}

	/**
	 * Checks if a mod brings the older API
	 * @return True if {@link LegacyPermissions} can be used
	 */
	static boolean hasLegacyApi() {
		return FabricLoader.getInstance().isModLoaded("fabric-permissions-api-v0");
	}

	/**
	 * Starts to answer
	 * @param mod Knows all players
	 */
	public void register(ServerMod mod) {
		PermissionEvents.ON_REQUEST.register(this);
		PermissionEvents.PREPARE_OFFLINE_PLAYER.register((context, server) -> prepareOffline(mod, context));
		if (hasLegacyApi()) {
			LegacyPermissions.register(this, mod);
		}
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return PermissionPredicates.require(ADMIN, PermissionLevel.ADMINS);
	}

	/** A mod is about to ask for the permissions of a player who is offline */
	private static CompletableFuture<Consumer<MutablePermissionContext>> prepareOffline(ServerMod mod, PermissionContext context) {
		return mod.loadPermissions(context.uuid(), context.get(PermissionContext.NAME))
				.thenApply(found -> found == null ? null : target -> target.set(OFFLINE, found));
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
		remember(name);
		if (keys.size() < MAX_KEYS) {
			keys.putIfAbsent(name, permission.key());
		}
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

	@Override
	public Map<String, Boolean> find(CommandSourceStack source) {
		return find(source.getPermissionContext());
	}

	private Map<String, Boolean> find(PermissionContext context) {
		if (context.type() != PermissionContext.Type.PLAYER) {
			return null;
		}
		Map<String, Boolean> permissions = getOnline(context.uuid());
		return permissions == null ? context.get(OFFLINE) : permissions;
	}

	/** The name can have dots or look like on Fabric */
	@Override
	protected Optional<Boolean> check(ServerPlayer player, String permission) {
		String name = permission.toLowerCase(Locale.ROOT);
		Identifier key = keys.get(name);
		if (key == null) {
			if (getKnown().containsKey(name) && hasLegacyApi()) {
				return LegacyPermissions.check(player, name);
			}
			key = Identifier.tryParse(name.indexOf(':') < 0 ? name.replaceFirst("\\.", ":") : name);
		}
		TriState result = key == null ? TriState.DEFAULT : player.checkPermission(key);
		return result == TriState.DEFAULT ? Optional.empty() : Optional.of(result.get());
	}
}
