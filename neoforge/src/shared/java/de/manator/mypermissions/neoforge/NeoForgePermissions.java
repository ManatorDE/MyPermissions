package de.manator.mypermissions.neoforge;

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
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.handler.DefaultPermissionHandler;
import net.neoforged.neoforge.server.permission.handler.IPermissionHandler;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * Answers mods that use the permission API of NeoForge. Only one mod can do that, which is a setting of NeoForge.
 * @author ManatorDE
 */
abstract class NeoForgePermissions extends ModPermissions implements IPermissionHandler {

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
	 * Tells NeoForge that MyPermissions can answer. It gets chosen if the setting still has its default.
	 * @param event Collects everything that can answer
	 */
	public void offer(PermissionGatherEvent.Handler event) {
		event.addPermissionHandler(getIdentifier(), this::answer);
		ModConfigs.getModConfigs("neoforge").forEach(this::choose);
	}

	/** The class with the settings of NeoForge has another name in every few versions, so it gets searched */
	private void choose(ModConfig file) {
		if (file.getSpec() instanceof ModConfigSpec settings && settings.isLoaded()
				&& settings.getValues().get("permissionHandler") instanceof ModConfigSpec.ConfigValue<?> setting) {
			String chosen = String.valueOf(setting.get());
			// The file stays as it is. NeoForge would notice a change, and on Minecraft 1.21.2 the server can't stop after that.
			if (chosen.equals(DefaultPermissionHandler.IDENTIFIER.toString())) {
				@SuppressWarnings("unchecked") // It is a name
				ModConfigSpec.ConfigValue<String> name = (ModConfigSpec.ConfigValue<String>) setting;
				name.set(getIdentifier().toString());
			} else if (!chosen.equals(getIdentifier().toString())) {
				LOGGER.warning(() -> "Other mods don't get their permissions from MyPermissions, because permissionHandler is set to " + chosen
						+ " in " + file.getFileName() + ". Change it to " + getIdentifier() + " to use MyPermissions.");
			}
		}
	}

	/** NeoForge calls it with the permissions of all mods if MyPermissions is chosen */
	private IPermissionHandler answer(Collection<PermissionNode<?>> registered) {
		nodes = Set.copyOf(registered);
		nodes.stream().filter(NeoForgePermissions::isYesOrNo).forEach(node -> remember(node.getNodeName().toLowerCase(Locale.ROOT)));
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
	public <T> T getOfflinePermission(UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context) {
		Map<String, Boolean> permissions = getOnline(player);
		if (permissions == null && isYesOrNo(node)) {
			permissions = mod.getPermissions(player, null);
		}
		return getValue(permissions, node).orElseGet(() -> getDefault(null, player, node, context));
	}

	/**
	 * Asks the mod with the permission, because it isn't set in MyPermissions
	 * @param <T> What the permission has as value
	 * @param target Who needs it, null for players who are offline
	 * @param player The UUID, null if it isn't a player
	 * @param node The permission
	 * @param context What the mod knows about the situation
	 * @return The value
	 */
	protected abstract <T> T getDefault(Object target, UUID player, PermissionNode<T> node, PermissionDynamicContext<?>... context);

	/**
	 * Gets a permission from MyPermissions
	 * @param <T> What the permission has as value
	 * @param permissions All permissions of the player, null if they aren't known
	 * @param node The permission
	 * @return Empty if it isn't set
	 */
	protected final <T> Optional<T> getValue(Map<String, Boolean> permissions, PermissionNode<T> node) {
		return isYesOrNo(node) ? get(permissions, node.getNodeName()).map(node.getType().typeToken()::cast) : Optional.empty();
	}

	@Override
	protected Optional<Boolean> check(ServerPlayer player, String permission) {
		return nodes.stream().filter(node -> isYesOrNo(node) && node.getNodeName().equalsIgnoreCase(permission)).findAny()
				.map(node -> (Boolean) PermissionAPI.getPermission(player, node))
				.or(() -> get(getOnline(player.getUUID()), permission));
	}
}
