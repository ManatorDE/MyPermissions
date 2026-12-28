package de.manator.mypermissions.fabric;

import java.nio.file.Files;
import java.util.UUID;

import de.manator.mypermissions.platform.PlatformPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * A player that a Fabric server knows
 * @param platform The server
 * @param id The UUID and the name. The name is empty if the server doesn't know it.
 */
record FabricPlayer(FabricPlatform platform, PlayerId id) implements PlatformPlayer {

	private ServerPlayer online() {
		return platform.getServer().getPlayerList().getPlayer(id.id());
	}

	@Override
	public UUID getUniqueId() {
		return id.id();
	}

	@Override
	public String getName() {
		return id.name() == null || id.name().isEmpty() ? null : id.name();
	}

	@Override
	public boolean isOnline() {
		return online() != null;
	}

	/** The server saves a new player the first time after the login */
	@Override
	public boolean hasPlayedBefore() {
		return Files.exists(platform.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id.id() + ".dat"));
	}

	@Override
	public boolean isOp() {
		return Game.isOp(platform.getServer().getPlayerList(), id);
	}

	@Override
	public void setOp(boolean op) {
		platform.setOp(id, op);
	}

	@Override
	public boolean hasPermission(String permission) {
		ServerPlayer player = online();
		// If nobody decides, it depends on OP, because only the mod knows its default
		return player != null && platform.getPermissions().check(player, permission).orElseGet(this::isOp);
	}
}
