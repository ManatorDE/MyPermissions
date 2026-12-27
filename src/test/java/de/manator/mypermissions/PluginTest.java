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
		plugin = MockBukkit.load(Main.class);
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

	/**
	 * Waits until the change made before is applied to all players. The plugin starts such updates
	 * asynchronously and then continues on the main thread. Fails if no update was started.
	 */
	protected void settle() {
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (server.getScheduler().getPendingTasks().stream().noneMatch(task -> task.getOwner() == plugin && task.isSync())) {
			if (System.nanoTime() > timeout) {
				throw new AssertionError("The players were not updated");
			}
			Thread.onSpinWait();
		}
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
