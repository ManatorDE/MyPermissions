package de.manator.mypermissions.mod;

import java.io.File;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.platform.Platform;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Connects the core with a server with mods
 * @author ManatorDE
 */
class ModPlatform implements Platform {

	private static final int TICK = 50;

	private final File dataFolder;
	private final Logger logger = Logger.getLogger("MyPermissions");
	private final ExecutorService workers = Executors.newCachedThreadPool(threads("MyPermissions Worker"));

	/** An empty server pauses its ticks, but MyPermissions has to go on */
	private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(threads("MyPermissions Timer"));

	private final ModPermissions permissions;

	private MinecraftServer server;
	private volatile PlayerUpdater updater;
	private volatile boolean stopped;

	/** True while MyPermissions itself changes OP. Only used on the main thread. */
	private volatile boolean changingOp;

	/**
	 * The constructor of ModPlatform
	 * @param dataFolder The folder for the files
	 * @param permissions Answers other mods
	 */
	ModPlatform(File dataFolder, ModPermissions permissions) {
		this.dataFolder = dataFolder;
		this.permissions = permissions;
		permissions.connect(this::getPermissions);
	}

	private static ThreadFactory threads(String name) {
		return task -> {
			Thread thread = new Thread(task, name);
			thread.setDaemon(true);
			return thread;
		};
	}

	/**
	 * Sets the server. Nothing else works before.
	 * @param server The server
	 */
	void setServer(MinecraftServer server) {
		this.server = server;
	}

	MinecraftServer getServer() {
		return server;
	}

	/**
	 * Starts everything that needs loaded groups and players
	 * @param core The groups, players and settings
	 */
	void start(MyPermissions core) {
		updater = new PlayerUpdater(this, core);
		timer.scheduleWithFixedDelay(() -> runOnMainThread(() -> core.removeExpired(Instant.now())), 1, 1, TimeUnit.SECONDS);
		updateAllPlayers();
	}

	/**
	 * Takes everything away from the world and finishes the tasks that already started
	 */
	void stop() {
		stopped = true;
		if (updater != null) {
			updater.stop();
			updater = null;
		}
		timer.shutdownNow();
		workers.shutdown();
		try {
			if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
				logger.warning("A task of MyPermissions didn't end in time.");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private Map<String, Boolean> getPermissions(UUID player) {
		PlayerUpdater current = updater;
		return current == null ? null : current.getPermissions(player);
	}

	/**
	 * Gets what answers other mods
	 * @return The permissions of all players
	 */
	ModPermissions getPermissions() {
		return permissions;
	}

	/**
	 * Gets what players have from MyPermissions
	 * @return The updater, null while MyPermissions isn't running
	 */
	PlayerUpdater getUpdater() {
		return updater;
	}

	/**
	 * Gives or takes OP without marking it as manually given
	 * @param player The player
	 * @param op True to give it
	 */
	void setOp(PlayerId player, boolean op) {
		changingOp = true;
		try {
			Game.setOp(server.getPlayerList(), player, op);
		} finally {
			changingOp = false;
		}
	}

	/**
	 * Checks who changes OP at the moment
	 * @return False if it is a command or another mod
	 */
	boolean isChangingOp() {
		return changingOp;
	}

	/** An exception in a task would stop the server or end the task without a message */
	private Runnable guard(Runnable task) {
		return () -> {
			try {
				task.run();
			} catch (RuntimeException e) {
				logger.log(Level.SEVERE, "A task of MyPermissions failed", e);
			}
		};
	}

	@Override
	public File getDataFolder() {
		return dataFolder;
	}

	@Override
	public Logger getLogger() {
		return logger;
	}

	@Override
	public void runAsync(Runnable task) {
		if (!stopped) {
			workers.execute(guard(task));
		}
	}

	@Override
	public void runOnMainThread(Runnable task) {
		if (!stopped) {
			Runnable guarded = guard(() -> {
				if (!stopped) {
					task.run();
				}
			});
			// On the main thread, the server would run it immediately. The timer also keeps the order.
			timer.execute(() -> server.execute(guarded));
		}
	}

	@Override
	public void runLater(Runnable task, int ticks) {
		if (!stopped) {
			timer.schedule(() -> runOnMainThread(task), (long) ticks * TICK, TimeUnit.MILLISECONDS);
		}
	}

	private ModPlayer toPlayer(ServerPlayer player) {
		return new ModPlayer(this, PlayerId.of(player));
	}

	@Override
	public List<ModPlayer> getOnlinePlayers() {
		return List.copyOf(server.getPlayerList().getPlayers()).stream().map(this::toPlayer).toList();
	}

	@Override
	public int getMaxPlayers() {
		return server.getPlayerList().getMaxPlayers();
	}

	@Override
	public ModPlayer getOnlinePlayer(String name) {
		ServerPlayer player = server.getPlayerList().getPlayerByName(name);
		return player == null || !player.getScoreboardName().equals(name) ? null : toPlayer(player);
	}

	/** The world has a file for every player, the server remembers most of the names */
	@Override
	public List<ModPlayer> getKnownPlayers() {
		String[] files = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).toFile().list((folder, name) -> name.endsWith(".dat"));
		return Stream.of(files == null ? new String[0] : files).map(name -> toUuid(name.substring(0, name.length() - 4)))
				.filter(Objects::nonNull).map(uuid -> new ModPlayer(this, new PlayerId(uuid, Objects.requireNonNullElse(getName(uuid), ""))))
				.toList();
	}

	private static UUID toUuid(String text) {
		try {
			return UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	@Override
	public List<ModPlayer> getOperators() {
		return Game.getOperators(server.getPlayerList()).map(id -> new ModPlayer(this, id)).toList();
	}

	@Override
	public String getName(UUID player) {
		ServerPlayer online = server.getPlayerList().getPlayer(player);
		return online != null ? online.getScoreboardName() : Game.getCachedName(server, player);
	}

	@Override
	public Map<String, String> getCommands() {
		Map<String, String> commands = new LinkedHashMap<>();
		commands.put("mp", "The Base-Command for MyPermissions");
		commands.put("group", "The Base-Command for group handling");
		commands.put("permissions", "The Base-Command for managing player-permissions");
		commands.put("excludefromdefault", "Excludes a player from being added to the default group");
		return commands;
	}

	/** Not every mod loader knows all permissions, so some are missing until a mod asks for them */
	@Override
	public Map<String, String> getKnownPermissions() {
		return permissions.getKnown();
	}

	/** No permission of a mod contains others */
	@Override
	public Map<String, Boolean> getPermissionChildren(String permission) {
		return Map.of();
	}

	@Override
	public void updatePlayer(String player) {
		PlayerUpdater current = updater;
		if (current != null) {
			current.update(player);
		}
	}

	@Override
	public void updateAllPlayers() {
		PlayerUpdater current = updater;
		if (current != null) {
			current.updateAll();
		}
	}

	@Override
	public void groupsChanged() {
		// There are no menus on such a server
	}

	@Override
	public void groupRemoved(String group) {
		updater.removeTeam(group);
	}
}
