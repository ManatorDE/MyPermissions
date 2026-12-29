package de.manator.mypermissions.neoforge;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * Lets players wait until their permissions are loaded. NeoForge doesn't tell if somebody leaves before being
 * in the world, so that gets noticed at the next login.
 * @author ManatorDE
 */
class Logins {

	/**
	 * A step of the login
	 * @param mod Knows the permissions
	 * @param player The player who waits
	 */
	private record LoadTask(ServerMod mod, ServerConfigurationPacketListenerImpl player) implements ConfigurationTask {
		private static final Type TYPE = new Type(ServerMod.LOGIN_STEP);

		@Override
		public void start(Consumer<Packet<?>> connection) {
			mod.login(player, () -> player.finishCurrentTask(TYPE));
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
	private final Map<ServerConfigurationPacketListenerImpl, UUID> waiting = new ConcurrentHashMap<>();

	/**
	 * The constructor of Logins
	 * @param mod Knows the permissions
	 */
	Logins(ServerMod mod) {
		this.mod = mod;
	}

	/**
	 * Adds a step to the login
	 * @param player The player
	 * @param steps Takes the step
	 */
	void start(ServerConfigurationPacketListenerImpl player, Consumer<ConfigurationTask> steps) {
		forgetEnded();
		waiting.put(player, ServerMod.getUniqueId(player));
		steps.accept(new LoadTask(mod, player));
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
			if (!connection.getConnection().isConnected() && waiting.remove(connection) != null && !waiting.containsValue(player)) {
				mod.loginEnded(player);
			}
		});
	}
}
