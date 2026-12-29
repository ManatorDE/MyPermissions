package de.manator.mypermissions.forge;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraftforge.network.config.ConfigurationTaskContext;

/**
 * Lets players wait until their permissions are loaded. Forge doesn't tell if somebody leaves before being
 * in the world, so that gets noticed at the next login.
 * @author ManatorDE
 */
class Logins {

	/**
	 * A step of the login. The one that Forge has for mods would already end after the start.
	 * @param load Starts it and gets what continues with the login
	 */
	private record LoadTask(Consumer<Runnable> load) implements ConfigurationTask {
		private static final Type TYPE = new Type(ServerMod.LOGIN_STEP);

		@Override
		public void start(ConfigurationTaskContext context) {
			load.accept(() -> context.finish(TYPE));
		}

		@Override
		public void start(Consumer<Packet<?>> connection) {
			throw new UnsupportedOperationException("Forge uses the other method");
		}

		@Override
		public Type type() {
			return TYPE;
		}
	}

	private final ServerMod mod;

	/**
	 * Everybody who isn't in the world yet
	 */
	private final Map<Connection, UUID> waiting = new ConcurrentHashMap<>();

	/**
	 * The constructor of Logins
	 * @param mod Knows the permissions
	 */
	Logins(ServerMod mod) {
		this.mod = mod;
	}

	/**
	 * Adds a step to the login
	 * @param connection The connection of the player
	 * @param steps Takes the step
	 */
	void start(Connection connection, Consumer<ConfigurationTask> steps) {
		forgetEnded();
		if (connection.getPacketListener() instanceof ServerConfigurationPacketListenerImpl player) {
			waiting.put(connection, ServerMod.getUniqueId(player));
			steps.accept(new LoadTask(done -> mod.login(player, done)));
		}
	}

	/**
	 * Applies everything to a player who just came into the world
	 * @param player The player
	 */
	void join(ServerPlayer player) {
		waiting.values().removeIf(player.getUUID()::equals);
		mod.join(player);
	}

	private void forgetEnded() {
		waiting.forEach((connection, player) -> {
			// The same player could already be back
			if (!connection.isConnected() && waiting.remove(connection) != null && !waiting.containsValue(player)) {
				mod.loginEnded(player);
			}
		});
	}
}
