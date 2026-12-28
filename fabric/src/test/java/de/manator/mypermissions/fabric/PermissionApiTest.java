package de.manator.mypermissions.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;

/**
 * Mods that use the permission API of Fabric
 */
class PermissionApiTest extends FabricTestBase {

	private static final Identifier HOME = Identifier.fromNamespaceAndPath("testmod", "command/home");

	@Test
	void otherModsGetThePermissions() {
		ServerPlayer steve = join(STEVE);
		assertEquals(TriState.DEFAULT, steve.checkPermission(HOME));

		run("permissions add Steve testmod.command.home");
		assertEquals(TriState.TRUE, steve.checkPermission(HOME));
		verify(minecraftCommands).sendCommands(steve);

		run("permissions negate Steve testmod:command/home");
		assertEquals(TriState.FALSE, steve.checkPermission(HOME));
		assertNull(steve.checkPermission(PermissionNode.ofInteger(HOME)));
		assertTrue(platform.getKnownPermissions().containsKey("testmod.command.home"));
	}

	@Test
	void entitiesAndTheConsoleDontHavePermissions() {
		run("permissions add Steve testmod.command.home");

		assertEquals(TriState.DEFAULT, console(true).checkPermission(HOME));
	}

	@Test
	void playersWhoAreOfflineHavePermissions() throws Exception {
		ServerPlayer steve = join(STEVE);
		run("permissions add Steve testmod.command.home");
		leave(steve);
		assertNull(platform.getUpdater().getPermissions(STEVE.id()));

		PermissionContext offline = PermissionContext.offlinePlayer(new NameAndId(STEVE.id(), STEVE.name()), server).get(10, TimeUnit.SECONDS);
		assertEquals(TriState.TRUE, offline.checkPermission(HOME));
		PermissionContext unknown = PermissionContext.offlinePlayer(new UUID(0, 2), server).get(10, TimeUnit.SECONDS);
		assertEquals(TriState.DEFAULT, unknown.checkPermission(HOME));
	}
}
