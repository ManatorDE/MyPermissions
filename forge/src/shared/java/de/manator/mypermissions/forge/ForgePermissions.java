package de.manator.mypermissions.forge;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import de.manator.mypermissions.mod.ModPermissions;
import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.ForgeConfig;
import net.minecraftforge.server.permission.PermissionAPI;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.handler.DefaultPermissionHandler;
import net.minecraftforge.server.permission.handler.IPermissionHandler;
import net.minecraftforge.server.permission.nodes.PermissionDynamicContext;
import net.minecraftforge.server.permission.nodes.PermissionNode;
import net.minecraftforge.server.permission.nodes.PermissionTypes;

/**
 * Answers mods that use the permission API of Forge. Only one mod can do that, which is a setting of Forge.
 * @author ManatorDE
 */
abstract class ForgePermissions extends ModPermissions implements IPermissionHandler {

	private static final Logger LOGGER = Logger.getLogger("MyPermissions");

	private volatile Set<PermissionNode<?>> nodes = Set.of();
	private ServerMod mod;

	/**
	 * Sets what knows the permissions of players who are offline
	 * @param mod The mod
	 */
	public void register(ServerMod mod) {
		this.mod = mod;
	}

	/**
	 * Tells Forge that MyPermissions can answer. It gets chosen if the setting still has its default.
	 * @param event Collects everything that can answer
	 */
	public void offer(PermissionGatherEvent.Handler event) {
		event.addPermissionHandler(getIdentifier(), this::answer);
		String chosen = ForgeConfig.SERVER.permissionHandler.get();
		if (chosen.equals(DefaultPermissionHandler.IDENTIFIER.toString())) {
			ForgeConfig.SERVER.permissionHandler.set(getIdentifier().toString());
		} else if (!chosen.equals(getIdentifier().toString())) {
			LOGGER.warning(() -> "Other mods don't get their permissions from MyPermissions, because permissionHandler is set to " + chosen
					+ " in forge-server.toml. Change it to " + getIdentifier() + " to use MyPermissions.");
		}
	}

	/** Forge calls it with the permissions of all mods if MyPermissions is chosen */
	private IPermissionHandler answer(Collection<PermissionNode<?>> registered) {
		nodes = Set.copyOf(registered);
		nodes.stream().filter(ForgePermissions::isYesOrNo).forEach(node -> remember(node.getNodeName().toLowerCase(Locale.ROOT)));
		return this;
	}

	/** Others are for example numbers, which MyPermissions doesn't have */
	private static boolean isYesOrNo(PermissionNode<?> node) {
		return node.getType() == PermissionTypes.BOOLEAN;
	}

	@Override
	public Set<PermissionNode<?>> getRegisteredNodes() {
		return nodes;
	}

	@Override
	public <T> T getPermission(ServerPlayer player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		return getValue(getOnline(player.getUUID()), node)
				.orElseGet(() -> node.getDefaultResolver().resolve(player, player.getUUID(), context));
	}

	@Override
	public <T> T getOfflinePermission(UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		Map<String, Boolean> permissions = getOnline(player);
		if (permissions == null && isYesOrNo(node)) {
			permissions = mod.getPermissions(player, null);
		}
		return getValue(permissions, node).orElseGet(() -> node.getDefaultResolver().resolve(null, player, context));
	}

	private <T> Optional<T> getValue(Map<String, Boolean> permissions, PermissionNode<T> node) {
		return isYesOrNo(node) ? get(permissions, node.getNodeName()).map(node.getType().typeToken()::cast) : Optional.empty();
	}

	@Override
	protected Optional<Boolean> check(ServerPlayer player, String permission) {
		return nodes.stream().filter(node -> isYesOrNo(node) && node.getNodeName().equalsIgnoreCase(permission)).findAny()
				.map(node -> (Boolean) PermissionAPI.getPermission(player, node))
				.or(() -> get(getOnline(player.getUUID()), permission));
	}
}
