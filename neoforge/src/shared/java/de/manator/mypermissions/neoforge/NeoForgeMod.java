package de.manator.mypermissions.neoforge;

import java.util.function.Consumer;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;

/**
 * MyPermissions for NeoForge servers. Clients don't need it, and it does nothing there.
 * @author ManatorDE
 */
@Mod(value = "mypermissions", dist = Dist.DEDICATED_SERVER)
public class NeoForgeMod {

	/**
	 * Registers everything. The server itself starts later.
	 * @param bus The events of the mod itself
	 */
	public NeoForgeMod(IEventBus bus) {
		GamePermissions permissions = new GamePermissions();
		ServerMod mod = new ServerMod(FMLPaths.CONFIGDIR.get().resolve("mypermissions").toFile(), permissions);
		permissions.register(mod);
		register(bus, NeoForge.EVENT_BUS, mod, permissions);
	}

	/**
	 * Tells the mod what happens on the server
	 * @param modBus The events of the mod itself
	 * @param gameBus The events of the server
	 * @param mod The mod
	 * @param permissions Answers other mods
	 */
	private static void register(IEventBus modBus, IEventBus gameBus, ServerMod mod, NeoForgePermissions permissions) {
		Logins logins = new Logins(mod);
		on(modBus, RegisterConfigurationTasksEvent.class, event -> {
			if (event.getListener() instanceof ServerConfigurationPacketListenerImpl player) {
				logins.start(player, event::register);
			}
		});
		on(gameBus, RegisterCommandsEvent.class, event -> mod.registerCommands(event.getDispatcher()));
		on(gameBus, ServerStartedEvent.class, event -> mod.start(event.getServer()));
		on(gameBus, ServerStoppingEvent.class, event -> mod.stop());
		on(gameBus, PermissionGatherEvent.Handler.class, permissions::offer);
		on(gameBus, PlayerEvent.PlayerLoggedInEvent.class, event -> logins.join(getPlayer(event)));
		on(gameBus, PlayerEvent.PlayerLoggedOutEvent.class, event -> mod.leave(getPlayer(event)));
	}

	/** The method in PlayerEvent itself has another return type since Minecraft 26.4.1 */
	private static ServerPlayer getPlayer(EntityEvent event) {
		return (ServerPlayer) event.getEntity();
	}

	private static <T extends Event> void on(IEventBus bus, Class<T> type, Consumer<T> action) {
		bus.addListener(type, action);
	}
}
