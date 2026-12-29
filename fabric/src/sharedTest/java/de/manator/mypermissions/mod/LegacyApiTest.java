package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Mods that use fabric-permissions-api
 */
class LegacyApiTest extends ModTestBase {

	@Test
	void modsGetThePermissions() throws Exception {
		ServerPlayer steve = join(STEVE);
		CommandSourceStack source = steve.createCommandSourceStack();
		assertEquals(TriState.DEFAULT, Permissions.getPermissionValue(source, "testmod.Home"));
		assertAnswer("Steve doesn't have the permission testmod.home", "mp check Steve testmod.home");

		run("permissions add Steve testmod.home");
		assertEquals(TriState.TRUE, Permissions.getPermissionValue(source, "testmod.Home"));
		assertEquals(TriState.DEFAULT, Permissions.getPermissionValue(console(true), "testmod.home"));

		run("permissions negate Steve testmod.home");
		leave(steve);
		names.put(STEVE.id(), STEVE.name());
		assertEquals(TriState.FALSE, Permissions.getPermissionValue(STEVE.id(), "testmod.home").get(10, TimeUnit.SECONDS));
		assertEquals(TriState.DEFAULT, Permissions.getPermissionValue(new UUID(0, 2), "testmod.home").get(10, TimeUnit.SECONDS));
	}
}
