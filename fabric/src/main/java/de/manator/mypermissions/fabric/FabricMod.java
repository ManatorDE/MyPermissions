package de.manator.mypermissions.fabric;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.players.PermissionResolver;
import de.manator.mypermissions.web.WebServerHTTPD;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.permission.v1.MutablePermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.players.NameAndId;

/**
 * MyPermissions for Fabric servers. Clients don't need it.
 * @author ManatorDE
 */
public class FabricMod implements DedicatedServerModInitializer {

	/**
	 * The running mod, for the mixins. Minecraft creates those itself.
	 */
	private static final AtomicReference<FabricMod> RUNNING = new AtomicReference<>();

	private final FabricPlatform platform;
	private final MyPermissions core;
	private final FabricCommands commands;
	private WebServerHTTPD webServer;

	/**
	 * The constructor that Fabric uses
	 */
	public FabricMod() {
		this(new FabricPlatform(FabricLoader.getInstance().getConfigDir().resolve("mypermissions").toFile()));
	}

	/**
	 * The constructor of FabricMod
	 * @param platform The connection to the server
	 */
	FabricMod(FabricPlatform platform) {
		this.platform = platform;
		core = new MyPermissions(platform);
		commands = new FabricCommands(platform);
	}

	/**
	 * Registers everything. The server itself starts later.
	 */
	@Override
	public void onInitializeServer() {
		ServerLog.connect(platform.getLogger());
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> commands.register(dispatcher));
		ServerLifecycleEvents.SERVER_STARTED.register(this::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> login(handler));
		ServerConfigurationConnectionEvents.DISCONNECT.register((handler, server) -> whileRunning(updater -> updater.leave(handler.getOwner().id(), null)));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> whileRunning(updater -> updater.join(handler.getPlayer())));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> whileRunning(
				updater -> updater.leave(handler.getPlayer().getUUID(), handler.getPlayer())));
		PermissionEvents.ON_REQUEST.register(platform.getPermissions());
		if (FabricLoader.getInstance().isModLoaded(LegacyPermissions.MOD)) {
			LegacyPermissions.register(this);
		}
		PermissionEvents.PREPARE_OFFLINE_PLAYER.register((context, server) -> prepareOffline(context));
	}

	/** Players also leave after MyPermissions was stopped */
	private void whileRunning(Consumer<PlayerUpdater> action) {
		PlayerUpdater updater = platform.getUpdater();
		if (updater != null) {
			action.accept(updater);
		}
	}

	/**
	 * Loads everything before players can join
	 * @param server The server
	 */
	void start(MinecraftServer server) {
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
	void stop() {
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
	 */
	private void login(ServerConfigurationPacketListenerImpl handler) {
		NameAndId id = new NameAndId(handler.getOwner());
		handler.addTask(new LoadTask(() -> load(id, loaded -> {
			if (loaded) {
				handler.completeTask(LoadTask.TYPE);
			} else {
				handler.disconnect(Component.literal("Your permissions can't be loaded at the moment. Please try again later."));
			}
		})));
	}

	/**
	 * Loads a player who is about to join
	 * @param id The player
	 * @param done Runs on the main thread. It gets false if nobody knows which permissions the player has.
	 */
	void load(NameAndId id, Consumer<Boolean> done) {
		// It can wait for the database
		platform.runAsync(() -> {
			boolean loaded = core.isReady() && core.getPlayerHandler().prepare(id.id(), id.name());
			platform.runOnMainThread(() -> {
				if (loaded) {
					core.playerConnected(new FabricPlayer(platform, id));
					platform.getUpdater().prepare(id);
				}
				done.accept(loaded);
			});
		});
	}

	/**
	 * Loads the permissions of a player who is offline, because a mod is about to ask for them
	 * @param context What the mod knows about the player
	 * @return What has to be added to the context
	 */
	private CompletableFuture<Consumer<MutablePermissionContext>> prepareOffline(PermissionContext context) {
		return loadPermissions(context.uuid(), context.get(PermissionContext.NAME))
				.thenApply(found -> found == null ? null : target -> target.set(FabricPermissions.OFFLINE, found));
	}

	/**
	 * Loads the permissions of any player, also if the player is offline
	 * @param player The UUID of the player
	 * @param knownName The name, null if it isn't known
	 * @return The permissions in lower case, false if they are negated. Null if nothing is saved for the player.
	 */
	CompletableFuture<Map<String, Boolean>> loadPermissions(UUID player, String knownName) {
		CompletableFuture<Map<String, Boolean>> result = new CompletableFuture<>();
		if (RUNNING.get() != this) {
			result.complete(null);
			return result;
		}
		platform.runAsync(() -> {
			Map<String, Boolean> permissions = null;
			try {
				String name = knownName != null ? knownName : platform.getName(player);
				if (name != null && core.isReady() && core.canApply(player, name)) {
					permissions = PermissionResolver.resolve(core.getGroups(name), core.getPlayerHandler().getData(name));
				}
			} finally {
				result.complete(permissions);
			}
		});
		return result;
	}

	FabricPermissions getPermissions() {
		return platform.getPermissions();
	}

	/**
	 * Gets how a player is called in the chat and in the player list
	 * @param player The UUID of the player
	 * @return The name with prefix and suffix, null if MyPermissions doesn't change it
	 */
	public static Component getDisplayName(UUID player) {
		FabricMod mod = RUNNING.get();
		PlayerUpdater updater = mod == null ? null : mod.platform.getUpdater();
		return updater == null ? null : updater.getDisplayName(player);
	}

	/**
	 * Remembers that a player got or lost OP by a command or another mod
	 * @param player The player
	 * @param op True if the player got it
	 */
	public static void opChanged(NameAndId player, boolean op) {
		FabricMod mod = RUNNING.get();
		if (mod == null || mod.platform.isChangingOp() || player.name() == null) {
			return;
		}
		String name = mod.core.getPlayerHandler().getStoredName(player.id(), player.name());
		if (name != null) {
			mod.core.getPlayerHandler().setManualOp(name, op);
		}
	}

	/**
	 * A step of the login
	 * @param start What starts it
	 */
	private record LoadTask(Runnable start) implements ConfigurationTask {
		private static final Type TYPE = new Type("mypermissions:load");

		@Override
		public void start(Consumer<Packet<?>> connection) {
			start.run();
		}

		@Override
		public Type type() {
			return TYPE;
		}
	}
}
