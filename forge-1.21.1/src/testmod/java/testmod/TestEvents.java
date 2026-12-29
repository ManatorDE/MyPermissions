package testmod;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;

/**
 * The events before Minecraft 1.21.6
 */
final class TestEvents {

	private TestEvents() {
	}

	static void register() {
		MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PermissionGatherEvent.Nodes.class, TestMod::addPermissions);
		MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RegisterCommandsEvent.class,
				event -> TestMod.addCommands(event.getDispatcher()));
	}
}
