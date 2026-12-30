package de.manator.mypermissions.neoforge;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.ServerMod;
import de.manator.mypermissions.mod.commands.AdminPermission;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode.PermissionResolver;

/**
 * What is different since Minecraft 1.21.11. Since 26.4.1, NeoForge doesn't ask for players anymore, but for everything
 * that can use commands. This class supports both.
 * @author ManatorDE
 */
public class GamePermissions extends NeoForgePermissions {

	private static final Identifier ID = Identifier.fromNamespaceAndPath("mypermissions", "permissions");

	/**
	 * Gets the default of a permission. The first parameter has another type before Minecraft 26.4.1.
	 */
	private static final Method RESOLVE = Stream.of(PermissionResolver.class.getMethods())
			.filter(method -> Modifier.isAbstract(method.getModifiers())).findAny().orElseThrow();

	@Override
	public void register(ServerMod mod) {
		super.register(mod);
		AdminPermission.register(this);
	}

	@Override
	public Identifier getIdentifier() {
		return ID;
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return AdminPermission.check();
	}

	@Override
	public <T> T getPermission(PermissionSetSupplier target, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		ServerPlayer player = target.player();
		return getPermission(target, player == null ? null : player.getUUID(), node, context);
	}

	/**
	 * NeoForge uses this method before Minecraft 26.4.1
	 * @param <T> What the permission has as value
	 * @param player The player who needs it
	 * @param node The permission
	 * @param context What the mod knows about the situation
	 * @return The value
	 */
	public <T> T getPermission(ServerPlayer player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		return getPermission(player, player.getUUID(), node, context);
	}

	private <T> T getPermission(Object target, UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		return getValue(player == null ? null : getOnline(player), node).orElseGet(() -> getDefault(target, player, node, context));
	}

	@Override
	@SuppressWarnings("unchecked") // It always returns the type of the permission
	protected <T> T getDefault(Object target, UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		try {
			return (T) RESOLVE.invoke(node.getDefaultResolver(), target, player, context);
		} catch (InvocationTargetException e) {
			throw new IllegalStateException("The default of " + node.getNodeName() + " doesn't work", e.getCause());
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}
}
