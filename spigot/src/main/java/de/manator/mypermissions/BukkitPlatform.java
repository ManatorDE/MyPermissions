package de.manator.mypermissions;

import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;

import de.manator.mypermissions.permissions.KnownPermissions;
import de.manator.mypermissions.platform.Platform;

/**
 * Connects the core with a Bukkit server
 * @param main A reference to the Main object of MyPermissions
 */
record BukkitPlatform(Main main) implements Platform {

	@Override
	public File getDataFolder() {
		return main.getDataFolder();
	}

	@Override
	public Logger getLogger() {
		return main.getLogger();
	}

	@Override
	public void runAsync(Runnable task) {
		Bukkit.getScheduler().runTaskAsynchronously(main, task);
	}

	@Override
	public void runOnMainThread(Runnable task) {
		if (main.isEnabled()) {
			Bukkit.getScheduler().runTask(main, task);
		}
	}

	@Override
	public void runLater(Runnable task, int ticks) {
		Bukkit.getScheduler().runTaskLater(main, task, ticks);
	}

	@Override
	public List<BukkitPlayer> getOnlinePlayers() {
		return Bukkit.getOnlinePlayers().stream().map(BukkitPlayer::new).toList();
	}

	@Override
	public int getMaxPlayers() {
		return Bukkit.getMaxPlayers();
	}

	@Override
	public BukkitPlayer getOnlinePlayer(String name) {
		Player player = Bukkit.getPlayerExact(name);
		return player == null ? null : new BukkitPlayer(player);
	}

	@Override
	public List<BukkitPlayer> getKnownPlayers() {
		return Arrays.stream(Bukkit.getOfflinePlayers()).map(BukkitPlayer::new).toList();
	}

	@Override
	public List<BukkitPlayer> getOperators() {
		return Bukkit.getOperators().stream().map(BukkitPlayer::new).toList();
	}

	@Override
	public String getName(UUID player) {
		return Bukkit.getOfflinePlayer(player).getName();
	}

	@Override
	public Map<String, String> getCommands() {
		Map<String, String> commands = new LinkedHashMap<>();
		main.getCommands().forEach(name -> commands.put(name, main.getCommand(name).getDescription()));
		return commands;
	}

	@Override
	public Map<String, String> getKnownPermissions() {
		return KnownPermissions.get();
	}

	@Override
	public Map<String, Boolean> getPermissionChildren(String permission) {
		Permission known = Bukkit.getPluginManager().getPermission(permission);
		return known == null ? Map.of() : known.getChildren();
	}

	@Override
	public void updatePlayer(String name) {
		runOnMainThread(() -> {
			Player player = Bukkit.getPlayerExact(name);
			if (player != null) {
				main.getPlayerUpdater().update(player);
			}
		});
	}

	@Override
	public void updateAllPlayers() {
		main.getPlayerUpdater().updateAll();
	}

	@Override
	public void groupsChanged() {
		main.getConfigs().updateGroups();
	}

	@Override
	public void groupRemoved(String group) {
		Main.removeTeam(group);
	}
}
