package de.manator.mypermissions.storage;

import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.io.FileHandler;
import java.io.File;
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

	/** Runs a copy in the background and returns its answer */
	private String migrate(String target) throws InterruptedException {
		console("mp migrate " + target);
		StringBuilder answers = new StringBuilder();
		eventually(() -> {
			for (String line = server.getConsoleSender().nextMessage(); line != null; line = server.getConsoleSender().nextMessage()) {
				answers.append(line.replaceAll("\u00a7.", "")).append('\n');
			}
			return answers.toString().matches("(?s).*(Copied|still uses its old storage).*");
		});
		return answers.toString();
	}

	private void deleteFiles() {
		FileHandler.removeRecursive(new File(plugin.getDataFolder(), "groups"));
		FileHandler.removeRecursive(new File(plugin.getDataFolder(), "players"));
	}

	@Test
	void movesToTheDatabaseAndBackWithoutLosingAnything() throws Exception {
		restartWithConfig(config("files", TestDatabase.PASSWORD));
		console("group create Admin");
		console("group create Vip");
		console("group setparent Admin Vip");
		console("group setprefix Admin \"&c[\u00c4dmin] \"");
		console("group setrank Admin -3");
		console("group negate Admin c.d");
		console("group setdefault Vip");
		server.addPlayer("Steve");
		console("group addplayer Steve Admin 30d");
		console("permissions negate Steve e.f 1d");
		console("mp setnamecolor Steve &b");
		List<Group> groups = List.copyOf(plugin.getGroupHandler().getGroups());
		PlayerData steve = plugin.getPlayerHandler().getData("Steve");

		assertTrue(migrate("database").contains("Copied 2 groups and 1 players"));
		restartWithConfig(config());
		assertTrue(migrate("files").contains("There are still files of groups or players"));
		assertTrue(migrate("database").contains("already says that the database is used"));
		deleteFiles();
		assertTrue(migrate("files").contains("Copied 2 groups and 1 players"));
		restartWithConfig(config());

		assertFalse(plugin.getConfigFile().isDatabaseEnabled());
		assertEquals(steve, plugin.getPlayerHandler().getData("Steve"));
		for (Group old : groups) {
			Group copy = plugin.getGroupHandler().getGroup(old.getName());
			assertEquals(List.of(String.valueOf(old.getPrefix()), old.getRank(), old.getPermissions(), old.getNegatedPermissions()),
					List.of(String.valueOf(copy.getPrefix()), copy.getRank(), copy.getPermissions(), copy.getNegatedPermissions()));
		}
		assertEquals("Vip", plugin.getGroupHandler().getGroup("Admin").getParent().getName());
		assertEquals("Vip", plugin.getGroupHandler().getDefault().getName());
	}

	@Test
	void doesNotCopyGroupsWithMistakes() throws Exception {
		restartWithConfig(config("files", TestDatabase.PASSWORD));
		console("group create Admin");
		Files.writeString(plugin.getDataFolder().toPath().resolve("groups/Admin/data.yml"), "Name: Admin\nRank: high\n");

		assertTrue(migrate("database").contains("These groups have mistakes in their files: Admin"));
		assertFalse(plugin.getConfigFile().isDatabaseEnabled());
		assertTrue(database.createServer().isEmpty());
	}

	@Test
	void aWrongPasswordChangesNothing() throws Exception {
		restartWithConfig(config("files", "wrong"));
		console("group create Admin");

		assertTrue(migrate("database").contains("The database can't be used"));
		assertFalse(plugin.getConfigFile().isDatabaseEnabled());
	}
}
