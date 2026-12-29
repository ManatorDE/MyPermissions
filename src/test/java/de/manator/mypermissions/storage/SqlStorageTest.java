package de.manator.mypermissions.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.players.PlayerHandler.Connection;

/**
 * Two servers share a database
 */
class SqlStorageTest {

	private static final UUID STEVE = UUID.fromString("00000000-0000-4000-8000-000000000001");
	private static final UUID ALEX = UUID.fromString("00000000-0000-4000-8000-000000000002");

	private TestDatabase database;
	private Server first;
	private Server second;

	/** What the plugin does with the storage, without Minecraft */
	private static final class Server implements SqlStorage.Listener {
		private final SqlStorage storage;
		private final GroupHandler groups;
		private final PlayerHandler players;

		private Server(TestDatabase database) {
			storage = database.createServer();
			storage.start(this);
			groups = new GroupHandler(storage);
			groups.loadGroups();
			players = new PlayerHandler(storage);
		}

		@Override
		public void playerChanged(String name, PlayerData data) {
			if (players != null) {
				players.use(name, data);
			}
		}

		@Override
		public void groupsChanged() {
			groups.loadGroups();
		}

		@Override
		public void everythingChanged() {
			groups.loadGroups();
			players.reload();
		}
	}

	@BeforeEach
	void startServers() throws Exception {
		database = new TestDatabase();
		first = new Server(database);
		second = new Server(database);
	}

	@AfterEach
	void stopServers() throws Exception {
		database.close();
	}

	private static void eventually(BooleanSupplier check) {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
		while (!check.getAsBoolean()) {
			assertTrue(System.nanoTime() < end, "Timed out");
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				throw new AssertionError(e);
			}
		}
	}

	@Test
	void groupsAreSavedAndReachTheOtherServer() throws Exception {
		first.groups.addGroup("Admin");
		first.groups.addGroup("Müller");
		first.groups.setPrefix(first.groups.getGroup("Admin"), "§c[Ädmin] ");
		first.groups.setRank(first.groups.getGroup("Admin"), 10);
		first.groups.addPermission(first.groups.getGroup("Admin"), "a.b");
		first.groups.negatePermission(first.groups.getGroup("Admin"), "c.d");
		first.groups.setOp(first.groups.getGroup("Admin"), true);
		first.groups.setParent(first.groups.getGroup("Admin"), first.groups.getGroup("Müller"));
		first.groups.setDefault(first.groups.getGroup("Müller"));

		eventually(() -> second.groups.getDefault() != null);
		assertEquals(List.of(new GroupData("Admin", 10, "§c[Ädmin] ", null, true, "Müller", List.of("a.b"), List.of("c.d")),
				new GroupData("Müller", 0, null, null, false, null, List.of(), List.of())), second.storage.readGroups().groups());
		assertEquals("§c[Ädmin] ", second.groups.getGroup("Admin").getPrefix());
		assertEquals("Müller", second.groups.getDefault().getName());

		second.groups.deleteGroup(second.groups.getGroup("Müller"));
		eventually(() -> first.groups.getGroup("Müller") == null);
		assertNull(first.groups.getDefault());
		assertNull(first.groups.getGroup("Admin").getParent());
	}

	@Test
	void playersReachTheOtherServerWithEverything() throws Exception {
		first.players.connect(STEVE, "Steve");
		first.players.addPermission("Steve", "a.b");
		first.players.give("Steve", Kind.NEGATION, "c.d", Duration.ofDays(1));
		first.players.setManualOp("Steve", true);

		eventually(() -> second.players.isManualOp("Steve"));
		assertEquals(first.players.getData("Steve"), second.players.getData("Steve"));
		assertEquals(STEVE.toString(), database.run("SELECT uuid FROM mypermissions_players"));
		assertEquals(Connection.KNOWN, second.players.connect(STEVE, "Steve"));
	}

	@Test
	void changesOfBothServersAtTheSameTimeAreKept() {
		first.players.addPlayer("Steve");
		eventually(() -> second.players.isKnown("Steve"));

		for (int i = 0; i < 20; i++) {
			first.players.addPermission("Steve", "first." + i);
			second.players.addPermission("Steve", "second." + i);
		}

		eventually(() -> first.players.getPermissions("Steve").size() == 40 && second.players.getPermissions("Steve").size() == 40);
	}

	@Test
	void joiningPlayersGetTheNewestDataImmediately() throws Exception {
		first.players.connect(STEVE, "Steve");
		first.players.addPermission("Steve", "a.b");
		eventually(() -> !first.storage.isSaving("Steve"));

		assertTrue(second.players.prepare(STEVE, "Steve"));

		assertEquals(List.of("a.b"), second.players.getPermissions("Steve"));
	}

	@Test
	void renamedPlayersAreRenamedOnBothServers() {
		first.players.connect(STEVE, "Steve");
		first.players.addPermission("Steve", "a.b");
		eventually(() -> second.players.getPermissions("Steve").contains("a.b"));

		assertEquals(Connection.RENAMED, first.players.connect(STEVE, "Steve2"));
		assertEquals(Connection.NEW, first.players.connect(ALEX, "Steve"));

		// The other server gets both players one after the other
		eventually(() -> second.players.getStoredName(ALEX, "").equals("Steve")
				&& second.players.getStoredName(STEVE, "").equals("Steve2"));
		assertEquals(List.of("a.b"), second.players.getPermissions("Steve2"));
		assertEquals(List.of(), second.players.getPermissions("Steve"));
	}

	@Test
	void changesWaitWhileTheDatabaseIsDown() {
		first.players.addPlayer("Steve");
		eventually(() -> !first.storage.isSaving("Steve"));
		database.setDown(true);

		assertTrue(first.players.addPermission("Steve", "a.b"));
		assertTrue(first.players.addPermission("Steve", "c.d"));
		assertEquals(List.of("a.b", "c.d"), first.players.getPermissions("Steve"));
		assertThrows(IOException.class, first.storage::readPlayers);

		database.setDown(false);
		eventually(() -> second.players.getPermissions("Steve").equals(List.of("a.b", "c.d")));
	}

	@Test
	void nothingIsOverwrittenIfTheDatabaseIsDownAtTheStart() {
		first.groups.addGroup("Admin");
		first.groups.addPermission(first.groups.getGroup("Admin"), "a.b");
		first.players.addPlayer("Steve");
		eventually(() -> !first.storage.isSaving("Steve"));
		database.setDown(true);
		Server third = new Server(database);

		assertFalse(third.groups.isLoaded());
		assertFalse(third.players.isLoaded());
		assertFalse(third.groups.addGroup("Admin"));
		assertFalse(third.players.addPlayer("Steve"));
		assertFalse(third.players.prepare(STEVE, "Steve"));

		database.setDown(false);
		eventually(() -> third.groups.isLoaded() && third.players.isLoaded());
		assertEquals(List.of("a.b"), third.groups.getPermissions(third.groups.getGroup("Admin")));
		assertTrue(third.players.isKnown("Steve"));
	}

	@Test
	void aPlayerKeepsEverythingIfTheDatabaseGoesDownWhileJoining() {
		first.players.connect(STEVE, "Steve");
		first.players.addPermission("Steve", "a.b");
		eventually(() -> !first.storage.isSaving("Steve"));
		database.setDown(true);

		assertTrue(first.players.prepare(STEVE, "Steve"));
		assertFalse(first.players.prepare(ALEX, "Steve"));
		assertFalse(first.players.prepare(ALEX, "Alex"));
		assertEquals(List.of("a.b"), first.players.getPermissions("Steve"));
	}

	@Test
	void aMistakeOnlyLosesOneChange() {
		String tooLong = "x".repeat(200);

		first.players.addPlayer("Steve");
		first.players.addPlayer(tooLong);
		first.players.addPlayer("Alex");

		eventually(() -> second.players.isKnown("Alex"));
		assertTrue(second.players.isKnown("Steve"));
		assertFalse(second.players.isKnown(tooLong));
	}

	@Test
	void everythingIsWrittenBeforeTheServerStops() throws Exception {
		first.players.addPlayer("Steve");
		for (int i = 0; i < 2000; i++) {
			first.players.addPermission("Steve", "permission." + i);
		}

		first.storage.stop();

		assertEquals(2000, second.storage.readPlayer("Steve").permissions().size());
		assertFalse(first.players.addPermission("Steve", "too.late"));
	}

	@Test
	void manyPlayersReachTheOtherServer() {
		for (int i = 0; i < 1500; i++) {
			first.players.addPlayer("Player" + i);
		}

		eventually(() -> second.players.getPlayers().size() == 1500);
	}

	@Test
	void copiesFilesToTheDatabaseAndBack(@TempDir Path folder, @TempDir Path target) throws Exception {
		GroupHandler groups = new GroupHandler(folder.toFile());
		groups.addGroup("Admin");
		groups.setPrefix(groups.getGroup("Admin"), "[Admin] ");
		groups.setDefault(groups.getGroup("Admin"));
		PlayerHandler players = new PlayerHandler(folder.toFile());
		players.connect(STEVE, "Steve");
		players.give("Steve", Kind.GROUP, "Admin", Duration.ofDays(1));
		players.addPermission("Steve", "a.b");
		players.addPlayer("Alex");
		FileStorage files = new FileStorage(folder.toFile());
		FileStorage back = new FileStorage(target.toFile());
		assertFalse(files.isEmpty());
		assertTrue(first.storage.isEmpty());
		assertTrue(back.isEmpty());

		first.storage.addAll(files.readGroups(), files.readCompletePlayers());
		back.addAll(first.storage.readGroups(), first.storage.readCompletePlayers());

		assertFalse(first.storage.isEmpty());
		Map<String, PlayerData> expected = files.readCompletePlayers();
		assertEquals(2, expected.size());
		assertEquals(expected, back.readCompletePlayers());
		assertEquals(files.readGroups(), back.readGroups());
		eventually(() -> second.players.isKnown("Steve"));
		assertNotNull(second.groups.getDefault());
	}

	/** Lets a group of Steve end while no server looks at it, so it stays in the database */
	private void saveEndedGroup() throws Exception {
		first.groups.addGroup("Vip");
		first.players.connect(STEVE, "Steve");
		eventually(() -> second.players.isKnown("Steve") && !second.storage.isSaving("Steve"));
		database.run("UPDATE mypermissions_players SET player_groups = 'Vip until " + Instant.now().minus(Duration.ofDays(3)) + "'");
		assertTrue(first.players.prepare(STEVE, "Steve"));
		assertEquals(List.of(), first.players.getGroups("Steve"));
	}

	@Test
	void aGroupThatEndedLongAgoStartsAgainNow() throws Exception {
		saveEndedGroup();

		assertTrue(first.players.give("Steve", Kind.GROUP, "Vip", Duration.ofDays(1)));
		eventually(() -> !first.storage.isSaving("Steve"));

		Instant end = first.storage.readPlayer("Steve").getExpiry(Kind.GROUP, "Vip");
		assertTrue(end.isAfter(Instant.now().plus(Duration.ofHours(23))), "Ends " + end);
		assertEquals(List.of("Vip"), first.players.getGroups("Steve"));
	}

	@Test
	void aGroupThatEndedLongAgoCanBecomePermanent() throws Exception {
		saveEndedGroup();

		assertTrue(first.players.addGroup(first.groups.getGroup("Vip"), "Steve"));
		eventually(() -> !first.storage.isSaving("Steve"));

		PlayerData saved = first.storage.readPlayer("Steve");
		assertEquals(List.of("Vip"), saved.groups());
		assertNull(saved.getExpiry(Kind.GROUP, "Vip"));
		assertEquals(List.of("Vip"), first.players.getGroups("Steve"));
	}
}
