package de.manator.mypermissions.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mojang.brigadier.CommandDispatcher;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * The connection to the events of Fabric. The tests in e2e use real servers.
 */
class FabricModTest {

	@BeforeAll
	static void startMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		new FabricMod().onInitializeServer();
	}

	@Test
	void theCommandsAreRegistered() {
		CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
		CommandRegistrationCallback.EVENT.invoker().register(dispatcher, null, Commands.CommandSelection.DEDICATED);

		for (String command : List.of("mp", "group", "permissions", "excludefromdefault")) {
			assertNotNull(dispatcher.getRoot().getChild(command), command);
		}
	}

	@Test
	void theLoginWaits() {
		ServerConfigurationPacketListenerImpl connection = mock(ServerConfigurationPacketListenerImpl.class);
		List<ConfigurationTask> steps = new ArrayList<>();
		doAnswer(call -> steps.add(call.getArgument(0))).when(connection).addTask(any());

		ServerConfigurationConnectionEvents.CONFIGURE.invoker().onSendConfiguration(connection, null);

		assertEquals(List.of("mypermissions:load"), steps.stream().map(step -> step.type().id()).toList());
	}
}
