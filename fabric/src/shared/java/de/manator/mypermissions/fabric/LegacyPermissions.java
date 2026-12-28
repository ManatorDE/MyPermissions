package de.manator.mypermissions.fabric;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import me.lucko.fabric.api.permissions.v0.OfflinePermissionCheckEvent;
import me.lucko.fabric.api.permissions.v0.PermissionCheckEvent;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Answers mods that use fabric-permissions-api, which existed before Fabric had an API for it. The mods
 * bring it, so this class must only be used if it is loaded.
 * @author ManatorDE
 */
final class LegacyPermissions {

	/**
	 * The id of the older API
	 */
	static final String MOD = "fabric-permissions-api-v0";

	private LegacyPermissions() {
	}

	/**
	 * Starts to answer
	 * @param mod Knows all players
	 */
	static void register(FabricMod mod) {
		ModPermissions permissions = mod.getPermissions();
		PermissionCheckEvent.EVENT.register((source, permission) -> source instanceof CommandSourceStack stack
				? permissions.get(permissions.find(stack), permission) : TriState.DEFAULT);
		OfflinePermissionCheckEvent.EVENT.register((player, permission) -> checkOffline(mod, player, permission));
	}

	private static CompletableFuture<TriState> checkOffline(FabricMod mod, UUID player, String permission) {
		return mod.loadPermissions(player, null).thenApply(found -> mod.getPermissions().get(found, permission));
	}

	/**
	 * Asks like a mod
	 * @param player The player
	 * @param permission The name
	 * @return DEFAULT if nobody decides
	 */
	static TriState check(ServerPlayer player, String permission) {
		return Permissions.getPermissionValue(player, permission);
	}
}
