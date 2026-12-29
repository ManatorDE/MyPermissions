package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.electronwill.nightconfig.core.CommentedConfig;

import de.manator.mypermissions.forge.GamePermissions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.ForgeConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.server.permission.events.PermissionGatherEvent;
import net.minecraftforge.server.permission.handler.IPermissionHandler;
import net.minecraftforge.server.permission.nodes.PermissionNode;
import net.minecraftforge.server.permission.nodes.PermissionTypes;

/**
 * Other mods that use the permission API of Forge
 */
class PermissionHandlerTest extends ModTestBase {

	private static final PlayerId STEVE = new PlayerId(new UUID(0, 1), "Steve");
	private static final PermissionNode<Boolean> HOME = new PermissionNode<>("testmod", "command.home", PermissionTypes.BOOLEAN,
			(player, uuid, context) -> false);
	private static final PermissionNode<Boolean> SPAWN = new PermissionNode<>("testmod", "command.Spawn", PermissionTypes.BOOLEAN,
			(player, uuid, context) -> true);
	private static final PermissionNode<Integer> HOMES = new PermissionNode<>("testmod", "homes", PermissionTypes.INTEGER,
			(player, uuid, context) -> 3);

	private final PermissionGatherEvent.Handler event = new PermissionGatherEvent.Handler();

	@BeforeEach
	void loadSettings() throws ReflectiveOperationException {
		Field settings = ForgeConfig.class.getDeclaredField("serverSpec");
		settings.setAccessible(true);
		((ForgeConfigSpec) settings.get(null)).setConfig(CommentedConfig.inMemory());
		names.put(STEVE.id(), STEVE.name());
	}

	private IPermissionHandler startApi() {
		GamePermissions permissions = (GamePermissions) platform.getPermissions();
		permissions.offer(event);
		return event.getAvailablePermissionHandlerFactories().get(permissions.getIdentifier()).create(List.of(HOME, SPAWN, HOMES));
	}

	@Test
	void forgeUsesMyPermissions() {
		startApi();

		assertEquals("mypermissions:permissions", ForgeConfig.SERVER.permissionHandler.get());
	}

	@Test
	void anotherModThatWasChosenStays() {
		ForgeConfig.SERVER.permissionHandler.set("other:handler");
		startApi();

		assertEquals("other:handler", ForgeConfig.SERVER.permissionHandler.get());
	}

	@Test
	void otherModsGetThePermissions() {
		IPermissionHandler handler = startApi();
		ServerPlayer steve = join(STEVE);
		assertEquals(Set.of(HOME, SPAWN, HOMES), handler.getRegisteredNodes());
		assertFalse(handler.getPermission(steve, HOME));
		assertTrue(handler.getPermission(steve, SPAWN));

		run("permissions add Steve testmod.command.home");
		run("permissions negate Steve testmod.command.spawn");
		run("permissions add Steve testmod.homes");
		assertTrue(handler.getPermission(steve, HOME));
		assertFalse(handler.getPermission(steve, SPAWN));
		assertEquals(3, handler.getPermission(steve, HOMES));
	}

	@Test
	void playersWhoAreOfflineHavePermissions() {
		IPermissionHandler handler = startApi();
		ServerPlayer steve = join(STEVE);
		run("permissions add Steve testmod.command.home");
		assertTrue(handler.getOfflinePermission(STEVE.id(), HOME));
		leave(steve);

		assertTrue(handler.getOfflinePermission(STEVE.id(), HOME));
		assertEquals(3, handler.getOfflinePermission(STEVE.id(), HOMES));
		assertFalse(handler.getOfflinePermission(new UUID(0, 2), HOME));
	}

	@Test
	void allPermissionsAreKnown() {
		startApi();

		Set<String> known = platform.getKnownPermissions().keySet();
		assertTrue(known.containsAll(List.of("testmod.command.home", "testmod.command.spawn")), known::toString);
		assertFalse(known.contains("testmod.homes"));
	}
}
