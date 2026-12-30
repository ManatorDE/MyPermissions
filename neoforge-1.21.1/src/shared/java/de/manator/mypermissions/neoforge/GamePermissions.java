package de.manator.mypermissions.neoforge;

import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.AdminCheck;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

/**
 * What is different in Minecraft before 1.21.11
 * @author ManatorDE
 */
public class GamePermissions extends NeoForgePermissions {

	private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mypermissions", "permissions");

	@Override
	public ResourceLocation getIdentifier() {
		return ID;
	}

	@Override
	public <T> T getPermission(ServerPlayer player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		UUID id = player.getUUID();
		return getValue(getOnline(id), node).orElseGet(() -> getDefault(player, id, node, context));
	}

	@Override
	protected <T> T getDefault(Object target, UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		return node.getDefaultResolver().resolve((ServerPlayer) target, player, context);
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return AdminCheck.create(this, dispatcher);
	}
}
