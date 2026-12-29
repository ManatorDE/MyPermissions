package de.manator.mypermissions.forge;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.GatherLoginConfigurationTasksEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;

/**
 * Connects the mod with the events of Forge, which have their own buses since Minecraft 1.21.6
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
		RegisterCommandsEvent.BUS.addListener(event -> mod.registerCommands(event.getDispatcher()));
		ServerStartedEvent.BUS.addListener(event -> mod.start(event.getServer()));
		ServerStoppingEvent.BUS.addListener(event -> mod.stop());
		PermissionGatherEvent.Handler.BUS.addListener(permissions::offer);
		GatherLoginConfigurationTasksEvent.BUS.addListener(event -> logins.start(event.getConnection(), event::addTask));
		PlayerEvent.PlayerLoggedInEvent.BUS.addListener(event -> logins.join((ServerPlayer) event.getEntity()));
		PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> mod.leave((ServerPlayer) event.getEntity()));
	}
}
