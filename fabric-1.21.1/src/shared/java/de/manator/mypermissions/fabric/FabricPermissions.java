package de.manator.mypermissions.fabric;

import java.util.Optional;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.AdminCheck;
import de.manator.mypermissions.mod.ModPermissions;
import de.manator.mypermissions.mod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fabric has no permission API for Minecraft 1.21, so all mods use the one in {@link LegacyPermissions}
 * @author ManatorDE
 */
public class FabricPermissions extends ModPermissions {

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
		if (hasLegacyApi()) {
			LegacyPermissions.register(this, mod);
		}
	}

	@Override
	protected Optional<Boolean> check(ServerPlayer player, String permission) {
		return hasLegacyApi() ? LegacyPermissions.check(player, permission) : get(getOnline(player.getUUID()), permission);
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return AdminCheck.create(this, dispatcher);
	}
}
