package de.manator.mypermissions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;

/**
 * The base of all tests that need the running plugin. They use the simulated server of MockBukkit.
 */
public abstract class PluginTest {

	protected ServerMock server;
	protected Main plugin;

	@BeforeEach
	void startServer() {
		server = MockBukkit.mock();
		// MockBukkit only finds this file by itself for the class that is named in it
		plugin = MockBukkit.loadWith(getPluginClass(), Main.class.getResourceAsStream("/plugin.yml"));
	}

	/** Tests for Folia use {@link FoliaMain} instead */
	protected Class<? extends Main> getPluginClass() {
		return Main.class;
	}

	@AfterEach
	void stopServer() {
		MockBukkit.unmock();
	}

	/** Runs a command in the console and waits until the players are reloaded */
	protected void console(String command) {
		server.dispatchCommand(server.getConsoleSender(), command);
		settle();
	}

	/** Runs a command in the console and returns everything it answered, without colors */
	protected String answer(String command) {
		ConsoleCommandSenderMock console = server.getConsoleSender();
		while (console.nextMessage() != null) {
			// Forget older messages
		}
		console(command);
		StringBuilder answer = new StringBuilder();
		for (String line = console.nextMessage(); line != null; line = console.nextMessage()) {
			answer.append(line.replaceAll("\u00a7.", "")).append('\n');
		}
		return answer.toString();
	}

	/** Waits until the changes made before are applied to all players */
	protected void settle() {
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		do {
			if (System.nanoTime() > timeout) {
				throw new AssertionError("Reloading the files doesn't end");
			}
			server.getScheduler().performOneTick();
		} while (plugin.isReloading());
		// One more for the update of the players that a reload starts
		server.getScheduler().performOneTick();
	}

	/** Replaces the config.yml and enables the plugin again */
	protected void restartWithConfig(String config) throws IOException {
		server.getPluginManager().disablePlugin(plugin);
		Path file = plugin.getDataFolder().toPath().resolve("config.yml");
		Files.writeString(file, config);
		server.getPluginManager().enablePlugin(plugin);
	}
}
