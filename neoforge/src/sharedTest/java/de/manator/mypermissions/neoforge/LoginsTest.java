package de.manator.mypermissions.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.mojang.authlib.GameProfile;

import de.manator.mypermissions.mod.ModTestBase;
import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

class LoginsTest {

	private static final UUID STEVE = new UUID(0, 1);
	private static final UUID ALEX = new UUID(0, 2);

	private final ServerMod mod = mock(ServerMod.class);
	private final Logins logins = new Logins(mod);
	private final List<ConfigurationTask> steps = new ArrayList<>();

	@BeforeAll
	static void startMinecraft() {
		ModTestBase.startMinecraft();
	}

	private ServerConfigurationPacketListenerImpl login(UUID player) {
		ServerConfigurationPacketListenerImpl listener = mock(ServerConfigurationPacketListenerImpl.class);
		when(listener.getOwner()).thenReturn(new GameProfile(player, "Player"));
		Connection connection = mock(Connection.class);
		when(connection.isConnected()).thenReturn(true);
		when(listener.getConnection()).thenReturn(connection);
		logins.start(listener, steps::add);
		return listener;
	}

	@Test
	void theLoginWaits() {
		ServerConfigurationPacketListenerImpl player = login(STEVE);

		assertEquals(List.of("mypermissions:load"), steps.stream().map(step -> step.type().id()).toList());
		steps.getFirst().start(packet -> { });
		ArgumentCaptor<Runnable> done = ArgumentCaptor.forClass(Runnable.class);
		verify(mod).login(eq(player), done.capture());
		verify(player, never()).finishCurrentTask(any());

		done.getValue().run();
		verify(player).finishCurrentTask(steps.getFirst().type());
	}

	@Test
	void whoLeavesEarlyIsForgotten() {
		ServerConfigurationPacketListenerImpl steve = login(STEVE);
		when(steve.getConnection().isConnected()).thenReturn(false);
		verify(mod, never()).loginEnded(any());

		login(ALEX);
		verify(mod).loginEnded(STEVE);
		verify(mod, never()).loginEnded(ALEX);
	}

	@Test
	void whoIsInTheWorldStays() {
		Connection connection = login(STEVE).getConnection();
		ServerPlayer player = mock(ServerPlayer.class);
		when(player.getUUID()).thenReturn(STEVE);
		logins.join(player);
		verify(mod).join(player);

		when(connection.isConnected()).thenReturn(false);
		login(ALEX);
		verify(mod, never()).loginEnded(any());
	}
}
