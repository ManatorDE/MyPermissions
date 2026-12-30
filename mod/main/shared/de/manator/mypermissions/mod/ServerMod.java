package de.manator.mypermissions.mod;

import java.io.File;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.players.PermissionResolver;
import de.manator.mypermissions.web.WebServerHTTPD;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * MyPermissions for servers with mods. The mod loader tells it what happens on the server.
 * @author ManatorDE
 */
public final class ServerMod {

	/**
	 * The name of the step in the login that waits for {@link #login}
	 */
	public static final String LOGIN_STEP = "mypermissions:load";

	/**
	 * The running mod, for the mixins. Minecraft creates those itself.
	 */
	private static final AtomicReference<ServerMod> RUNNING = new AtomicReference<>();

	private final ModPlatform platform;
	private final MyPermissions core;
	private final ModCommands commands;
	private WebServerHTTPD webServer;

	/**
	 * The constructor of ServerMod
	 * @param dataFolder The folder for the files
	 * @param permissions Answers other mods
	 */
	public ServerMod(File dataFolder, ModPermissions permissions) {
		this(new ModPlatform(dataFolder, permissions));
	}

	ServerMod(ModPlatform platform) {
		this.platform = platform;
		ServerLog.connect(platform.getLogger());
		core = new MyPermissions(platform);
		commands = new ModCommands(platform);
	}

	/**
	 * Adds the commands to the server. This also happens every time the data packs are loaded again.
	 * @param dispatcher The commands of the server
	 */
	public void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		commands.register(dispatcher);
	}

	/**
	 * Loads everything before players can join
	 * @param server The server
	 */
	public void start(MinecraftServer server) {
		platform.setServer(server);
		core.start();
		platform.start(core);
		commands.start(core);
		RUNNING.set(this);
		if (core.getConfigFile().isWebServerEnabled()) {
			webServer = new WebServerHTTPD(core, core.getConfigFile().getWebserverPort());
		}
	}

	/**
	 * Saves what isn't saved yet
	 */
	public void stop() {
		RUNNING.compareAndSet(this, null);
		if (webServer != null) {
			webServer.stop();
		}
		platform.stop();
		core.stop();
	}

	MyPermissions getCore() {
		return core;
	}

	/**
	 * Lets a player wait until the groups and permissions are loaded
	 * @param connection The connection of the player, who isn't in the world yet
	 * @param done Continues with the login. It isn't called if nobody knows which permissions the player has.
	 */
	public void login(ServerConfigurationPacketListenerImpl connection, Runnable done) {
		load(Game.getId(connection), connection::isAcceptingMessages, loaded -> {
			if (loaded) {
				done.run();
			} else {
				connection.disconnect(Component.literal("Your permissions can't be loaded at the moment. Please try again later."));
			}
		});
	}

	/**
	 * Gets who is about to join
	 * @param connection The connection of the player
	 * @return The UUID
	 */
	public static UUID getUniqueId(ServerConfigurationPacketListenerImpl connection) {
		return Game.getId(connection).id();
	}

	/**
	 * Forgets a player who left before being in the world
	 * @param player The UUID of the player
	 */
	public void loginEnded(UUID player) {
		whileRunning(updater -> updater.leave(player, null));
	}

	/**
	 * Applies everything to a player who just came into the world
	 * @param player The player
	 */
	public void join(ServerPlayer player) {
		whileRunning(updater -> updater.join(player));
	}

	/**
	 * Forgets a player who left
	 * @param player The player
	 */
	public void leave(ServerPlayer player) {
		whileRunning(updater -> updater.leave(player.getUUID(), player));
	}

	/** Players also leave after MyPermissions was stopped */
	private void whileRunning(Consumer<PlayerUpdater> action) {
		PlayerUpdater updater = platform.getUpdater();
		if (updater != null) {
			action.accept(updater);
		}
	}

	/**
	 * Loads a player who is about to join
	 * @param id The player
	 * @param connected Tells if the player still waits. Otherwise nobody would forget the player again.
	 * @param done Runs on the main thread, if the player still waits. It gets false if nobody knows which permissions the player has.
	 */
	private void load(PlayerId id, BooleanSupplier connected, Consumer<Boolean> done) {
		// It can wait for the database
		platform.runAsync(() -> {
			boolean loaded = core.isReady() && core.getPlayerHandler().prepare(id.id(), id.name());
			platform.runOnMainThread(() -> {
				if (!connected.getAsBoolean()) {
					return;
				}
				if (loaded) {
					core.playerConnected(new ModPlayer(platform, id));
					platform.getUpdater().prepare(id);
				}
				done.accept(loaded);
			});
		});
	}

	/**
	 * Loads the permissions of any player, also if the player is offline
	 * @param player The UUID of the player
	 * @param knownName The name, null if it isn't known
	 * @return The permissions in lower case, false if they are negated. Null if nothing is saved for the player.
	 */
	public CompletableFuture<Map<String, Boolean>> loadPermissions(UUID player, String knownName) {
		CompletableFuture<Map<String, Boolean>> result = new CompletableFuture<>();
		if (RUNNING.get() != this) {
			result.complete(null);
			return result;
		}
		platform.runAsync(() -> {
			Map<String, Boolean> permissions = null;
			try {
				permissions = getPermissions(player, knownName);
			} finally {
				result.complete(permissions);
			}
		});
		return result;
	}

	/**
	 * Gets the permissions of any player immediately. This can wait for the database.
	 * @param player The UUID of the player
	 * @param knownName The name, null if it isn't known
	 * @return The permissions in lower case, false if they are negated. Null if nothing is saved for the player.
	 */
	public Map<String, Boolean> getPermissions(UUID player, String knownName) {
		if (RUNNING.get() != this) {
			return null;
		}
		String name = knownName != null ? knownName : platform.getName(player);
		return name != null && core.isReady() && core.canApply(player, name)
				? PermissionResolver.resolve(core.getGroups(name), core.getPlayerHandler().getData(name)) : null;
	}

	/**
	 * Gets how a player is called in the chat and in the player list
	 * @param player The UUID of the player
	 * @return The name with prefix and suffix, null if MyPermissions doesn't change it
	 */
	public static Component getDisplayName(UUID player) {
		ServerMod mod = RUNNING.get();
		PlayerUpdater updater = mod == null ? null : mod.platform.getUpdater();
		return updater == null ? null : updater.getDisplayName(player);
	}

	/**
	 * Remembers that a player got or lost OP by a command or another mod
	 * @param player The UUID of the player
	 * @param playerName The name, null if the server doesn't know it
	 * @param op True if the player got it
	 */
	public static void opChanged(UUID player, String playerName, boolean op) {
		ServerMod mod = RUNNING.get();
		if (mod == null || mod.platform.isChangingOp() || playerName == null) {
			return;
		}
		String name = mod.core.getPlayerHandler().getStoredName(player, playerName);
		if (name != null) {
			mod.core.getPlayerHandler().setManualOp(name, op);
		}
	}
}
