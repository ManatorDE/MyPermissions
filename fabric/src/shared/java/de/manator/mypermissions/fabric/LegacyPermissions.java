package de.manator.mypermissions.fabric;

import java.util.Map;
import java.util.Optional;

import de.manator.mypermissions.mod.ModPermissions;
import de.manator.mypermissions.mod.ServerMod;
import me.lucko.fabric.api.permissions.v0.OfflinePermissionCheckEvent;
import me.lucko.fabric.api.permissions.v0.PermissionCheckEvent;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Answers mods that use fabric-permissions-api, which existed before Fabric had an API for it. The mods
 * bring it, so this class must only be used if {@link FabricPermissions#hasLegacyApi()} says so.
 * @author ManatorDE
 */
final class LegacyPermissions {

	private LegacyPermissions() {
	}

	/**
	 * Starts to answer
	 * @param permissions The permissions
	 * @param mod Knows all players
	 */
	static void register(ModPermissions permissions, ServerMod mod) {
		PermissionCheckEvent.EVENT.register((source, permission) -> source instanceof CommandSourceStack stack
				? get(permissions, permissions.find(stack), permission) : TriState.DEFAULT);
		OfflinePermissionCheckEvent.EVENT.register((player, permission) -> mod.loadPermissions(player, null)
				.thenApply(found -> get(permissions, found, permission)));
	}

	private static TriState get(ModPermissions permissions, Map<String, Boolean> player, String permission) {
		return permissions.get(player, permission).map(TriState::of).orElse(TriState.DEFAULT);
	}

	/**
	 * Asks like a mod
	 * @param player The player
	 * @param permission The name
	 * @return Empty if nobody decides
	 */
	static Optional<Boolean> check(ServerPlayer player, String permission) {
		TriState result = Permissions.getPermissionValue(player, permission);
		return result == TriState.DEFAULT ? Optional.empty() : Optional.of(result.get());
	}
}
