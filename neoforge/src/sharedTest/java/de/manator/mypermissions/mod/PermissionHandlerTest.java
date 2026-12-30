package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.electronwill.nightconfig.core.CommentedConfig;

import de.manator.mypermissions.neoforge.GamePermissions;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * Other mods that use the permission API of NeoForge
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

	private ModConfig file;
	private ModConfigSpec.ConfigValue<String> handlerSetting;

	@BeforeEach
	void loadSettings() throws ReflectiveOperationException {
		ModConfigSpec.Builder settings = new ModConfigSpec.Builder();
		handlerSetting = settings.define("permissionHandler", "neoforge:default_handler");
		ModConfigSpec spec = settings.build();
		file = create(ModConfig.class, ModConfig.Type.values()[0], spec, mock(ModContainer.class), "neoforge-server.toml", new ReentrantLock());
		spec.acceptConfig((IConfigSpec.ILoadedConfig) create(Class.forName("net.neoforged.fml.config.LoadedConfig"), CommentedConfig.inMemory(), null, file));
		names.put(STEVE.id(), STEVE.name());
	}

	/** The mod loader usually creates it */
	private static <T> T create(Class<T> type, Object... values) throws ReflectiveOperationException {
		Constructor<?> constructor = type.getDeclaredConstructors()[0];
		constructor.setAccessible(true);
		return type.cast(constructor.newInstance(values));
	}

	private GamePermissions startApi() {
		GamePermissions permissions = (GamePermissions) platform.getPermissions();
		try (MockedStatic<ModConfigs> configs = mockStatic(ModConfigs.class)) {
			configs.when(() -> ModConfigs.getModConfigs("neoforge")).thenReturn(List.of(file));
			permissions.offer(event);
		}
		event.getAvailablePermissionHandlerFactories().get(permissions.getIdentifier()).create(List.of(HOME, SPAWN, HOMES));
		return permissions;
	}

	@Test
	void neoForgeUsesMyPermissions() {
		startApi();

		assertEquals("mypermissions:permissions", handlerSetting.get());
	}

	@Test
	void anotherModThatWasChosenStays() {
		handlerSetting.set("other:handler");
		startApi();

		assertEquals("other:handler", handlerSetting.get());
	}

	@Test
	void otherModsGetThePermissions() {
		GamePermissions handler = startApi();
		ServerPlayer steve = join(STEVE);
		assertEquals(Set.of(HOME, SPAWN, HOMES), handler.getRegisteredNodes());
		assertFalse(TestLoader.getPermission(handler, steve, HOME));
		assertTrue(TestLoader.getPermission(handler, steve, SPAWN));

		run("permissions add Steve testmod.command.home");
		run("permissions negate Steve testmod.command.spawn");
		run("permissions add Steve testmod.homes");
		assertTrue(TestLoader.getPermission(handler, steve, HOME));
		assertFalse(TestLoader.getPermission(handler, steve, SPAWN));
		assertEquals(3, TestLoader.getPermission(handler, steve, HOMES));
	}

	@Test
	void playersWhoAreOfflineHavePermissions() {
		GamePermissions handler = startApi();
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
