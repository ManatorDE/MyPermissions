package testmod;

import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;

/**
 * The events since Minecraft 1.21.6
 */
final class TestEvents {

	private TestEvents() {
	}

	static void register() {
		PermissionGatherEvent.Nodes.BUS.addListener(TestMod::addPermissions);
		RegisterCommandsEvent.BUS.addListener(event -> TestMod.addCommands(event.getDispatcher()));
	}
}
