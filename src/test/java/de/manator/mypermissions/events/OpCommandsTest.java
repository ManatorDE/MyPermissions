package de.manator.mypermissions.events;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;

import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.RemoteServerCommandEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.io.FileHandler;

class OpCommandsTest extends PluginTest {

	private PlayerMock steve;

	@BeforeEach
	void joinPlayer() {
		steve = server.addPlayer("Steve");
	}

	private boolean marked() {
		return plugin.getPlayerHandler().isManualOp("Steve");
	}

	@ParameterizedTest
	@ValueSource(strings = { "op Steve", "minecraft:op steve", "/op Steve", "OP  Steve " })
	void opInTheConsoleMarksThePlayer(String command) {
		server.getPluginManager().callEvent(new ServerCommandEvent(server.getConsoleSender(), command));

		assertTrue(marked());
	}

	@Test
	void deopRemovesTheMark() {
		plugin.getPlayerHandler().setManualOp("Steve", true);

		server.getPluginManager().callEvent(new ServerCommandEvent(server.getConsoleSender(), "deop Steve"));

		assertFalse(marked());
	}

	@Test
	void opOverRconMarksThePlayer() {
		server.getPluginManager().callEvent(new RemoteServerCommandEvent(server.getConsoleSender(), "op Steve"));

		assertTrue(marked());
	}

	@Test
	void playersNeedThePermissionForOp() {
		PlayerMock alex = server.addPlayer("Alex");

		server.getPluginManager().callEvent(new PlayerCommandPreprocessEvent(alex, "/op Steve"));
		assertFalse(marked());

		alex.setOp(true);
		server.getPluginManager().callEvent(new PlayerCommandPreprocessEvent(alex, "/op Steve"));
		assertTrue(marked());
	}

	@ParameterizedTest
	@ValueSource(strings = { "op", "op Steve now", "say op Steve", "opx Steve", "op Alex" })
	void otherCommandsChangeNothing(String command) {
		server.getPluginManager().callEvent(new ServerCommandEvent(server.getConsoleSender(), command));

		assertFalse(marked());
	}

	@Test
	void operatorsOnFirstJoinAreMarked() {
		steve.setOp(true);
		steve.disconnect();
		FileHandler.removeRecursive(new File(plugin.getDataFolder(), "players/Steve")); // now unknown to the plugin
		plugin.getPlayerHandler().reload();

		steve.reconnect();

		assertTrue(marked());
		assertTrue(steve.isOp());
	}
}
