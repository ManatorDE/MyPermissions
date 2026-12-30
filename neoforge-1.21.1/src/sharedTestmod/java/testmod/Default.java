package testmod;

import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode.PermissionResolver;

/**
 * Decides about a permission that isn't set
 */
record Default(boolean value) implements PermissionResolver<Boolean> {

	@Override
	public Boolean resolve(ServerPlayer target, UUID player, PermissionDynamicContext<?>... context) {
		return value;
	}
}
