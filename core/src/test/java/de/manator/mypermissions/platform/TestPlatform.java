package de.manator.mypermissions.platform;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Logger;

/**
 * A server for tests. Everything runs in the thread of the test, but not before {@link #runTasks()}.
 */
public class TestPlatform implements Platform {

	/** A player that only exists in the memory */
	public static class TestPlayer implements PlatformPlayer {
		private final UUID uuid;
		private final String name;
		public boolean online = true;
		public boolean playedBefore = false;
		public boolean op = false;

		public TestPlayer(UUID uuid, String name) {
			this.uuid = uuid;
			this.name = name;
		}

		@Override
		public UUID getUniqueId() {
			return uuid;
		}

		@Override
		public String getName() {
			return name;
		}

		@Override
		public boolean isOnline() {
			return online;
		}

		@Override
		public boolean hasPlayedBefore() {
			return playedBefore;
		}

		@Override
		public boolean isOp() {
			return op;
		}

		@Override
		public void setOp(boolean op) {
			this.op = op;
		}

		@Override
		public boolean hasPermission(String permission) {
			return online && op;
		}
	}

	private final File dataFolder;
	private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();

	/** All players that were ever on the server */
	public final List<TestPlayer> players = new ArrayList<>();

	/** All permissions with their descriptions */
	public final Map<String, String> knownPermissions = new TreeMap<>(Map.of("test.fly", "Allows to fly"));

	/** Names of all groups that the core reported as deleted */
	public final List<String> removedGroups = new ArrayList<>();

	/** How often all players should be updated */
	public int updates = 0;

	/** How often the groups changed */
	public int groupChanges = 0;

	public TestPlatform(File dataFolder) {
		this.dataFolder = dataFolder;
	}

	/** Adds a player that is online */
	public TestPlayer addPlayer(String name) {
		TestPlayer player = new TestPlayer(UUID.randomUUID(), name);
		players.add(player);
		return player;
	}

	/** Runs all tasks, also those that are started by other ones */
	public void runTasks() {
		for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
			task.run();
		}
	}

	@Override
	public File getDataFolder() {
		return dataFolder;
	}

	@Override
	public Logger getLogger() {
		return Logger.getLogger("TestPlatform");
	}

	@Override
	public void runAsync(Runnable task) {
		tasks.add(task);
	}

	@Override
	public void runOnMainThread(Runnable task) {
		tasks.add(task);
	}

	@Override
	public void runLater(Runnable task, int ticks) {
		tasks.add(task);
	}

	@Override
	public List<TestPlayer> getOnlinePlayers() {
		return players.stream().filter(TestPlayer::isOnline).toList();
	}

	@Override
	public int getMaxPlayers() {
		return 20;
	}

	@Override
	public TestPlayer getOnlinePlayer(String name) {
		return getOnlinePlayers().stream().filter(player -> player.getName().equals(name)).findAny().orElse(null);
	}

	@Override
	public List<TestPlayer> getKnownPlayers() {
		return List.copyOf(players);
	}

	@Override
	public List<TestPlayer> getOperators() {
		return players.stream().filter(TestPlayer::isOp).toList();
	}

	@Override
	public String getName(UUID player) {
		return players.stream().filter(known -> known.getUniqueId().equals(player)).map(TestPlayer::getName).findAny().orElse(null);
	}

	@Override
	public Map<String, String> getCommands() {
		return Map.of("mp", "The main command");
	}

	@Override
	public Map<String, String> getKnownPermissions() {
		return knownPermissions;
	}

	@Override
	public Map<String, Boolean> getPermissionChildren(String permission) {
		return permission.equals("test.all") ? Map.of("test.fly", true) : Map.of();
	}

	@Override
	public void updatePlayer(String player) {
		updates++;
	}

	@Override
	public void updateAllPlayers() {
		updates++;
	}

	@Override
	public void groupsChanged() {
		groupChanges++;
	}

	@Override
	public void groupRemoved(String group) {
		removedGroups.add(group);
	}
}
