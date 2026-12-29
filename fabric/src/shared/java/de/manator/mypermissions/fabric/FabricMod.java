package de.manator.mypermissions.fabric;

import java.util.function.Consumer;

import de.manator.mypermissions.mod.ServerMod;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;

/**
 * MyPermissions for Fabric servers. Clients don't need it.
 * @author ManatorDE
 */
public class FabricMod implements DedicatedServerModInitializer {

	/**
	 * Registers everything. The server itself starts later.
	 */
	@Override
	public void onInitializeServer() {
		FabricPermissions permissions = new FabricPermissions();
		ServerMod mod = new ServerMod(FabricLoader.getInstance().getConfigDir().resolve("mypermissions").toFile(), permissions);
		permissions.register(mod);
		register(mod);
	}

	/**
	 * Tells the mod what happens on the server
	 * @param mod The mod
	 */
	static void register(ServerMod mod) {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> mod.registerCommands(dispatcher));
		ServerLifecycleEvents.SERVER_STARTED.register(mod::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> mod.stop());
		ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> handler.addTask(
				new LoadTask(() -> mod.login(handler, () -> handler.completeTask(LoadTask.TYPE)))));
		ServerConfigurationConnectionEvents.DISCONNECT.register((handler, server) -> mod.loginEnded(ServerMod.getUniqueId(handler)));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> mod.join(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> mod.leave(handler.getPlayer()));
	}

	/**
	 * A step of the login
	 * @param start What starts it
	 */
	private record LoadTask(Runnable start) implements ConfigurationTask {
		private static final Type TYPE = new Type(ServerMod.LOGIN_STEP);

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
