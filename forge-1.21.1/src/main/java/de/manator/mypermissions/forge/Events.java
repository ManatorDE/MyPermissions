package de.manator.mypermissions.forge;

import java.util.function.Consumer;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.GatherLoginConfigurationTasksEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;

/**
 * Connects the mod with the events of Forge, which all have the same bus before Minecraft 1.21.6
 * @author ManatorDE
 */
final class Events {

	private Events() {
	}

	/**
	 * Tells the mod what happens on the server
	 * @param mod The mod
	 * @param permissions Answers other mods
	 * @param logins Everybody who is about to join
	 */
	static void register(ServerMod mod, ForgePermissions permissions, Logins logins) {
		on(RegisterCommandsEvent.class, event -> mod.registerCommands(event.getDispatcher()));
		on(ServerStartedEvent.class, event -> mod.start(event.getServer()));
		on(ServerStoppingEvent.class, event -> mod.stop());
		on(PermissionGatherEvent.Handler.class, permissions::offer);
		on(GatherLoginConfigurationTasksEvent.class, event -> logins.start(event.getConnection(), event::addTask));
		on(PlayerEvent.PlayerLoggedInEvent.class, event -> logins.join((ServerPlayer) event.getEntity()));
		on(PlayerEvent.PlayerLoggedOutEvent.class, event -> mod.leave((ServerPlayer) event.getEntity()));
	}

	private static <T extends Event> void on(Class<T> type, Consumer<T> action) {
		MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, type, action);
	}
}
