package de.manator.mypermissions.fabric;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fabric has no permission API for Minecraft 1.21, so all mods use the one in {@link LegacyPermissions}
 * @author ManatorDE
 */
class FabricPermissions extends ModPermissions {

	/**
	 * The constructor of FabricPermissions
	 * @param online Gets the permissions of a player in lower case, null if the player isn't on the server
	 */
	FabricPermissions(Function<UUID, Map<String, Boolean>> online) {
		super(online);
	}

	@Override
	void register(FabricMod mod) {
		// FabricMod already connects the only API that exists
	}

	@Override
	Map<String, Boolean> find(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		return player == null ? null : getOnline(player.getUUID());
	}

	@Override
	TriState check(ServerPlayer player, String permission) {
		return FabricLoader.getInstance().isModLoaded(LegacyPermissions.MOD) ? LegacyPermissions.check(player, permission)
				: get(getOnline(player.getUUID()), permission);
	}
}
