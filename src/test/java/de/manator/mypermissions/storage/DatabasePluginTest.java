package de.manator.mypermissions.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerHandler;

/**
 * The whole plugin with a real database, see {@link TestDatabase}
 */
@EnabledIfEnvironmentVariable(named = "TEST_DATABASE", matches = ".+")
class DatabasePluginTest extends PluginTest {

	private TestDatabase database;

	@BeforeEach
	void createDatabase() throws Exception {
		database = new TestDatabase();
	}

	@AfterEach
	void closeDatabase() throws Exception {
		database.close();
	}

	private static String config(String storage, String password) {
		String[] address = TestDatabase.ADDRESS.split("/");
		return String.join("\n", "Storage: " + storage, "Database-Host: " + address[0], "Database-Name: " + address[1],
				"Database-User: " + TestDatabase.USER, "Database-Password: " + password, "Rank-Decides: true", "");
	}

	private void eventually(BooleanSupplier check) throws InterruptedException {
		for (int i = 0; !check.getAsBoolean(); i++) {
			assertTrue(i < 500, "Timed out");
			Thread.sleep(20);
			server.getScheduler().performOneTick();
		}
	}

	private String config() throws IOException {
		return Files.readString(plugin.getDataFolder().toPath().resolve("config.yml"));
	}

	@Test
	void movesToTheDatabaseAndSeesChangesOfAnotherServer() throws Exception {
		restartWithConfig(config("files", TestDatabase.PASSWORD));
		console("group create Admin");
		console("group setdefault Admin");
		PlayerMock steve = server.addPlayer("Steve");
		console("permissions add Steve a.b");

		console("mp migrate database");
		eventually(() -> plugin.getConfigFile().isDatabaseEnabled());
		restartWithConfig(config());
		settle();
		assertEquals(List.of("a.b"), plugin.getPlayerHandler().getPermissions("Steve"));
		assertEquals("Admin", plugin.getGroupHandler().getDefault().getName());

		SqlStorage other = database.createServer();
		GroupHandler groups = new GroupHandler(other);
		groups.loadGroups();
		groups.addPermission(groups.getGroup("Admin"), "from.group");
		new PlayerHandler(other).addPermission("Steve", "from.player");
		eventually(() -> steve.hasPermission("from.group") && steve.hasPermission("from.player"));
		assertTrue(steve.hasPermission("a.b"));

		groups.addGroup("Vip");
		eventually(() -> plugin.getGroupHandler().getGroup("Vip") != null);
		groups.deleteGroup(groups.getGroup("Vip"));
		eventually(() -> plugin.getGroupHandler().getGroup("Vip") == null);
	}

	@Test
	void neverMixesTwoStorages() throws Exception {
		restartWithConfig(config("files", TestDatabase.PASSWORD));
		console("group create Admin");
		SqlStorage other = database.createServer();
		GroupHandler groups = new GroupHandler(other);
		groups.loadGroups();
		groups.addGroup("Other");
		other.readGroups();

		console("mp migrate database");
		eventually(() -> String.valueOf(server.getConsoleSender().nextMessage()).contains("already has groups or players"));

		assertFalse(plugin.getConfigFile().isDatabaseEnabled());
		assertEquals(1, other.readGroups().groups().size());
	}

	@Test
	void changesNothingWithoutTheDatabase() throws Exception {
		restartWithConfig(config("database", "wrong"));

		assertFalse(plugin.isReady());
		assertTrue(answer("group create Admin").contains("can't be loaded"));
		assertFalse(Files.exists(plugin.getDataFolder().toPath().resolve("groups/Admin")));
	}
}
