package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import de.manator.mypermissions.neoforge.GamePermissions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * Commands of other mods that need a permission since Minecraft 26.4.1
 */
class CommandPermissionTest extends ModTestBase {

	private static final PermissionNode<Boolean> HOME = new PermissionNode<>("testmod", "command.home", PermissionTypes.BOOLEAN,
			(target, uuid, context) -> uuid == null);

	private final PermissionSetSupplier target = mock(PermissionSetSupplier.class);

	private boolean isAllowed() {
		return ((GamePermissions) platform.getPermissions()).getPermission(target, HOME);
	}

	@Test
	void playersNeedThePermission() {
		ServerPlayer steve = join(STEVE);
		when(target.player()).thenReturn(steve);
		assertFalse(isAllowed());

		run("permissions add Steve testmod.command.home");
		assertTrue(isAllowed());
	}

	@Test
	void theModDecidesAboutTheConsole() {
		assertTrue(isAllowed());
	}
}
