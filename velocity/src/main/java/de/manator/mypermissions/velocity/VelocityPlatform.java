package de.manator.mypermissions.velocity;

import java.io.File;
import java.time.Instant;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.velocitypowered.api.permission.PermissionFunction;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.platform.Platform;
import de.manator.mypermissions.players.PermissionResolver;

/**
 * Connects the core with the proxy. A proxy has no main thread, so MyPermissions brings its own one.
 * @author ManatorDE
 */
class VelocityPlatform implements Platform {

	private static final int TICK = 50;

	private final Object plugin;
	private final ProxyServer proxy;
	private final File dataFolder;
	/** Velocity itself sends this kind of logger to its log */
	private final Logger logger = Logger.getLogger("MyPermissions");

	private final ScheduledExecutorService mainThread = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "MyPermissions");
		thread.setDaemon(true);
		return thread;
	});

	/**
	 * The permissions of all connections. Two connections can belong to the same player for a moment.
	 */
	private final Map<Player, PlayerPermissions> players = Collections.synchronizedMap(new IdentityHashMap<>());

	/**
	 * True if an update is about to start, so more requests don't have to start another one
	 */
	private final AtomicBoolean requested = new AtomicBoolean();

	private MyPermissions core;

	/**
	 * The groups with OP that were already reported. Only used on the main thread.
	 */
	private List<String> reportedOps = List.of();

	VelocityPlatform(Object plugin, ProxyServer proxy, File dataFolder) {
		this.plugin = plugin;
		this.proxy = proxy;
		this.dataFolder = dataFolder;
	}

	/**
	 * Starts everything that needs loaded groups and players
	 * @param core The groups, players and settings
	 */
	void start(MyPermissions core) {
		this.core = core;
		mainThread.scheduleWithFixedDelay(guard(() -> {
			core.removeExpired(Instant.now());
			// Somebody can leave so early that the event for it comes before the player was added
			players.keySet().removeIf(player -> !player.isActive());
		}), 1, 1, TimeUnit.SECONDS);
		updateAllPlayers();
	}

	/**
	 * Finishes the tasks that already started
	 */
	void stop() {
		mainThread.shutdownNow();
		try {
			if (!mainThread.awaitTermination(5, TimeUnit.SECONDS)) {
				logger.warning("A task of MyPermissions didn't end in time.");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** An exception would end repeated tasks without a message */
	private Runnable guard(Runnable task) {
		return () -> {
			try {
				task.run();
			} catch (RuntimeException e) {
				logger.log(Level.SEVERE, "A task of MyPermissions failed", e);
			}
		};
	}

	/**
	 * Adds a player who is about to join
	 * @param player The player
	 * @param fallback Decides about everything that isn't set in MyPermissions
	 * @return The permissions of the player. They stay up to date until the player leaves.
	 */
	PlayerPermissions addPlayer(Player player, PermissionFunction fallback) {
		PlayerPermissions permissions = new PlayerPermissions(fallback);
		players.put(player, permissions);
		if (core.playerConnected(new VelocityPlayer(player))) {
			update(player, permissions);
		}
		return permissions;
	}

	/**
	 * Checks if the data of a player could be read
	 * @param player The player
	 * @return False if the player must not join
	 */
	boolean hasPermissions(Player player) {
		return players.containsKey(player);
	}

	/**
	 * Forgets a player
	 * @param player The player
	 */
	void removePlayer(Player player) {
		players.remove(player);
	}

	private void update(Player player, PlayerPermissions permissions) {
		String name = player.getUsername();
		// The login has its own thread and must not overwrite a newer result
		synchronized (permissions) {
			if (core.canApply(player.getUniqueId(), name)) {
				permissions.set(PermissionResolver.resolve(core.getGroups(name), core.getPlayerHandler().getData(name)));
			}
		}
	}

	private Map<Player, PlayerPermissions> getPlayers() {
		synchronized (players) {
			return new IdentityHashMap<>(players);
		}
	}

	private void reportOps() {
		List<String> ops = core.getGroupHandler().getGroups().stream().filter(Group::isOp).map(Group::getName).sorted().toList();
		if (!ops.isEmpty() && !ops.equals(reportedOps)) {
			logger.info("A proxy has no OP, so it is ignored for these groups: " + String.join(", ", ops)
					+ ". Give them the permissions that they need on the proxy.");
		}
		reportedOps = ops;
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
		proxy.getScheduler().buildTask(plugin, task).schedule();
	}

	@Override
	public void runOnMainThread(Runnable task) {
		if (!mainThread.isShutdown()) {
			mainThread.execute(guard(task));
		}
	}

	@Override
	public void runLater(Runnable task, int ticks) {
		if (!mainThread.isShutdown()) {
			mainThread.schedule(guard(task), (long) ticks * TICK, TimeUnit.MILLISECONDS);
		}
	}

	@Override
	public List<VelocityPlayer> getOnlinePlayers() {
		return proxy.getAllPlayers().stream().map(VelocityPlayer::new).toList();
	}

	@Override
	public int getMaxPlayers() {
		return proxy.getConfiguration().getShowMaxPlayers();
	}

	@Override
	public VelocityPlayer getOnlinePlayer(String name) {
		return proxy.getPlayer(name).filter(player -> player.getUsername().equals(name)).map(VelocityPlayer::new).orElse(null);
	}

	@Override
	public List<VelocityPlayer> getKnownPlayers() {
		return getOnlinePlayers();
	}

	@Override
	public List<VelocityPlayer> getOperators() {
		return List.of();
	}

	@Override
	public String getName(UUID player) {
		return proxy.getPlayer(player).map(Player::getUsername).orElse(null);
	}

	@Override
	public String getCommandLabel(String command) {
		return VelocityCommand.getLabel(command);
	}

	@Override
	public Map<String, String> getCommands() {
		Map<String, String> commands = new LinkedHashMap<>();
		commands.put(VelocityCommand.getLabel("group"), "The Base-Command for group handling");
		commands.put(VelocityCommand.getLabel("permissions"), "The Base-Command for managing player-permissions");
		commands.put(VelocityCommand.getLabel("excludefromdefault"), "Excludes a player from being added to the default group");
		return commands;
	}

	/** Plugins of a proxy don't register their permissions, so only these are known */
	@Override
	public Map<String, String> getKnownPermissions() {
		Map<String, String> permissions = new TreeMap<>();
		permissions.put(VelocityCommand.PERMISSION, "Gives access to all the MyPermissions Commands");
		permissions.put("velocity.command.server", "Allows /server, everybody has it if it isn't negated");
		permissions.put("velocity.command.glist", "Allows /glist to see how many players are online");
		permissions.put("velocity.command.send", "Allows /send to move players to another server");
		permissions.put("velocity.command.info", "Allows /velocity info");
		permissions.put("velocity.command.plugins", "Allows /velocity plugins");
		permissions.put("velocity.command.reload", "Allows /velocity reload");
		permissions.put("velocity.command.dump", "Allows /velocity dump");
		permissions.put("velocity.command.heap", "Allows /velocity heap");
		return permissions;
	}

	/** On a proxy, no permission contains others */
	@Override
	public Map<String, Boolean> getPermissionChildren(String permission) {
		return Map.of();
	}

	@Override
	public void updatePlayer(String name) {
		runOnMainThread(() -> getPlayers().forEach((player, permissions) -> {
			if (player.getUsername().equals(name)) {
				update(player, permissions);
			}
		}));
	}

	@Override
	public void updateAllPlayers() {
		if (requested.compareAndSet(false, true)) {
			runOnMainThread(() -> {
				requested.set(false);
				getPlayers().forEach(this::update);
				reportOps();
			});
		}
	}

	@Override
	public void groupsChanged() {
		// The proxy has no menus
	}

	@Override
	public void groupRemoved(String group) {
		// The proxy has no teams
	}
}
