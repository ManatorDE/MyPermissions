package de.manator.mypermissions.neoforge;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.ModTestBase;
import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;

/**
 * The connection to the events of NeoForge. The tests in e2e use real servers.
 */
class NeoForgeModTest {

	private final IEventBus bus = BusBuilder.builder().build();
	private final ServerMod mod = mock(ServerMod.class);
	private final GamePermissions permissions = mock(GamePermissions.class);

	@BeforeAll
	static void startMinecraft() {
		ModTestBase.startMinecraft();
	}

	@BeforeEach
	void register() {
		NeoForgeMod.register(BusBuilder.builder().build(), bus, mod, permissions);
	}

	@Test
	void theModStartsAndStopsWithTheServer() {
		MinecraftServer server = mock(MinecraftServer.class);
		CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();

		bus.post(new RegisterCommandsEvent(dispatcher, Commands.CommandSelection.DEDICATED, null));
		verify(mod).registerCommands(same(dispatcher));
		verify(mod, never()).start(any());

		bus.post(new ServerStartedEvent(server));
		verify(mod).start(server);
		verify(mod, never()).stop();

		bus.post(new ServerStoppingEvent(server));
		verify(mod).stop();
	}

	@Test
	void playersComeAndLeave() {
		ServerPlayer steve = mock(ServerPlayer.class);
		when(steve.getUUID()).thenReturn(new UUID(0, 1));

		bus.post(new PlayerEvent.PlayerLoggedInEvent(steve));
		verify(mod).join(steve);
		bus.post(new PlayerEvent.PlayerLoggedOutEvent(steve));
		verify(mod).leave(steve);
	}

	@Test
	void theApiGetsMyPermissions() {
		PermissionGatherEvent.Handler event = new PermissionGatherEvent.Handler();
		bus.post(event);
		verify(permissions).offer(eq(event));
	}
}
