package testmod;

import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode.PermissionResolver;

/**
 * Decides about a permission that isn't set. Usually, mods support only one version of Minecraft and need only one method.
 */
record Default(boolean value) implements PermissionResolver<Boolean> {

	@Override
	public Boolean resolve(PermissionSetSupplier target, UUID player, PermissionDynamicContext<?>... context) {
		return value;
	}

	/** NeoForge has this method before Minecraft 26.4.1 */
	public Object resolve(ServerPlayer target, UUID player, PermissionDynamicContext<?>... context) {
		return value;
	}
}
