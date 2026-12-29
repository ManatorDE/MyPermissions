package de.manator.mypermissions.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.storage.FileStorage;
import de.manator.mypermissions.text.ChatColor;

class PlayerHandlerTest {

	@TempDir
	Path folder;

	private PlayerHandler handler;

	@BeforeEach
	void setUp() {
		handler = new PlayerHandler(folder.toFile());
		assertTrue(handler.addPlayer("Steve"));
	}

	@Test
	void addsAPlayerOnlyOnce() {
		assertFalse(handler.addPlayer("Steve"));

		assertEquals(List.of("Steve"), handler.getPlayers());
		assertEquals(List.of(), handler.getGroups("Steve"));
		assertEquals(List.of(), handler.getPermissions("Steve"));
		assertEquals(List.of(), handler.getNegatedPermissions("Steve"));
	}

	@Test
	void addsAndRemovesGroups() {
		Group admin = new Group("Admin", 0);

		assertTrue(handler.addGroup(admin, "Steve"));
		assertFalse(handler.addGroup(admin, "Steve"));
		assertTrue(handler.isInGroup("Steve", admin));
		assertTrue(handler.removeGroup(admin, "Steve"));
		assertFalse(handler.removeGroup(admin, "Steve"));
		assertFalse(handler.isInGroup("Steve", admin));
	}

	@Test
	void refusesUnknownPlayersAndGroups() {
		assertFalse(handler.addGroup(null, "Steve"));
		assertFalse(handler.addGroup(new Group("Admin", 0), "Alex"));
		assertFalse(handler.removeGroup(null, "Steve"));
		assertFalse(handler.setPermissions(new LinkedList<>(), "Alex"));
		assertFalse(handler.excludeFromDefault("Alex", true));
		assertEquals(List.of("Steve"), handler.getPlayers());
	}

	@Test
	void addsAndRemovesPermissions() {
		assertTrue(handler.addPermission("Steve", "a.b"));
		assertFalse(handler.addPermission("Steve", "a.b"));
		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
		assertTrue(handler.removePermission("Steve", "a.b"));
		assertFalse(handler.removePermission("Steve", "a.b"));

		assertTrue(handler.negatePermission("Steve", "c.d"));
		assertFalse(handler.negatePermission("Steve", "c.d"));
		assertEquals(List.of("c.d"), handler.getNegatedPermissions("Steve"));
		assertTrue(handler.removeNegatedPermission("Steve", "c.d"));
		assertFalse(handler.removeNegatedPermission("Steve", "c.d"));
	}

	@Test
	void replacesWholePermissionLists() {
		assertTrue(handler.setPermissions(new LinkedList<>(List.of("a", "b")), "Steve"));
		assertTrue(handler.setNegatedPermissions(new LinkedList<>(List.of("c")), "Steve"));

		assertEquals(List.of("a", "b"), handler.getPermissions("Steve"));
		assertEquals(List.of("c"), handler.getNegatedPermissions("Steve"));
	}

	@Test
	void settingsDoNotOverwriteEachOther() {
		assertEquals(ChatColor.WHITE, handler.getPlayerNameColor("Steve"));
		assertFalse(handler.isExcluded("Steve"));
		assertFalse(handler.isManualOp("Steve"));

		handler.setPlayerNameColor("Steve", ChatColor.RED);
		handler.setManualOp("Steve", true);
		handler.excludeFromDefault("Steve", true);

		PlayerHandler reloaded = new PlayerHandler(folder.toFile());
		assertEquals(ChatColor.RED, reloaded.getPlayerNameColor("Steve"));
		assertTrue(reloaded.isManualOp("Steve"));
		assertTrue(reloaded.isExcluded("Steve"));
	}

	@Test
	void everythingIsStillThereAfterARestart() {
		handler.addGroup(new Group("Admin", 0), "Steve");
		handler.addPermission("Steve", "a.b");
		handler.negatePermission("Steve", "c.d");

		PlayerHandler reloaded = new PlayerHandler(folder.toFile());

		assertEquals(List.of("Admin"), reloaded.getGroups("Steve"));
		assertEquals(List.of("a.b"), reloaded.getPermissions("Steve"));
		assertEquals(List.of("c.d"), reloaded.getNegatedPermissions("Steve"));
	}

	@Test
	void changesByHandCountAfterAReload() throws IOException {
		assertEquals(List.of(), handler.getPermissions("Steve"));
		Files.writeString(folder.resolve("players/Steve/permissions.yml"), "a.b\n\n  c.d  \n");
		Files.writeString(folder.resolve("players/Steve/groups.yml"), "Admin\n");
		assertEquals(List.of(), handler.getPermissions("Steve"));

		handler.reload();

		assertEquals(List.of("a.b", "c.d"), handler.getPermissions("Steve"));
		assertEquals(List.of("Admin"), handler.getGroups("Steve"));
	}

	@Test
	void copiedPlayerFoldersAreNotOverwritten() throws IOException {
		Files.createDirectories(folder.resolve("players/Alex"));
		Files.writeString(folder.resolve("players/Alex/groups.yml"), "Admin\n");

		assertFalse(handler.addPlayer("Alex"));

		assertTrue(handler.isKnown("Alex"));
		assertEquals(List.of("Admin"), handler.getGroups("Alex"));
	}

	@Test
	void listsThePlayersOfAGroup() {
		Group admin = new Group("Admin", 0);
		handler.addPlayer("bob");
		handler.addPlayer("Alex");
		handler.addGroup(admin, "Steve");
		handler.addGroup(admin, "bob");
		assertEquals(List.of("bob", "Steve"), handler.getPlayers(admin));

		handler.removeGroup(admin, "bob");
		assertEquals(List.of("Steve"), handler.getPlayers(admin));
		assertEquals(List.of(), handler.getPlayers(null));
	}

	@Test
	void changingAReturnedListChangesNothing() {
		handler.addPermission("Steve", "a.b");

		handler.getPermissions("Steve").clear();
		handler.getGroups("Steve").add("Admin");

		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
		assertEquals(List.of(), handler.getGroups("Steve"));
	}

	@Test
	void aFailedSaveIsReportedAndChangesNothing() throws IOException {
		Path file = folder.resolve("players/Steve/permissions.yml");
		Files.delete(file);
		Files.createDirectories(file.resolve("blocked")); // a folder can't be replaced by a file

		assertFalse(handler.addPermission("Steve", "a.b"));

		assertEquals(List.of(), handler.getPermissions("Steve"));
	}

	@Test
	void forgottenPlayersAreReadAgain() {
		handler.addPermission("Steve", "a.b");
		for (int i = 0; i < 5001; i++) { // more than the cache holds
			assertTrue(handler.addPlayer("p" + i));
		}

		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
		assertEquals(5002, handler.getPlayers().size());
	}

	@Test
	void parallelChangesDoNotGetLost() {
		IntStream.range(0, 200).parallel().forEach(i -> assertTrue(handler.addPermission("Steve", "p." + i)));

		assertEquals(200, handler.getPermissions("Steve").size());
		assertEquals(200, new PlayerHandler(folder.toFile()).getPermissions("Steve").size());
	}

	@Test
	void changesDuringAReloadDoNotGetLost() throws InterruptedException {
		Group admin = new Group("Admin", 0);
		for (int i = 0; i < 300; i++) {
			handler.addPlayer("p" + i);
		}
		Thread reload = new Thread(() -> {
			for (int i = 0; i < 20; i++) {
				handler.reload();
			}
		});

		reload.start();
		for (int i = 0; i < 300; i++) {
			assertTrue(handler.addGroup(admin, "p" + i));
		}
		reload.join();

		assertEquals(300, handler.getPlayers(admin).size());
	}

	/** Replaces a file by a folder, so that reading it fails also for administrators */
	private Path makeUnreadable(String file) throws IOException {
		Path path = folder.resolve("players/Steve").resolve(file);
		Files.move(path, path.resolveSibling(file + ".backup"));
		return Files.createDirectory(path);
	}

	private void makeReadable(Path path) throws IOException {
		Files.delete(path);
		Files.move(path.resolveSibling(path.getFileName() + ".backup"), path);
	}

	@Test
	void permissionsStayIfTheirFileCannotBeRead() throws IOException {
		handler.addPermission("Steve", "a.b");
		Path file = makeUnreadable("permissions.yml");
		handler.reload();

		assertFalse(handler.load("Steve"));
		assertFalse(handler.addPermission("Steve", "c.d"));

		makeReadable(file);
		assertTrue(handler.addPermission("Steve", "c.d"));
		assertEquals(List.of("a.b", "c.d"), handler.getPermissions("Steve"));
	}

	@Test
	void aPlayerWithUnreadableGroupsIsLeftOutAndNotOverwritten() throws IOException {
		handler.addPlayer("Alex");
		handler.addGroup(new Group("Admin", 0), "Steve");
		Path file = makeUnreadable("groups.yml");

		assertTrue(handler.reload());
		assertEquals(List.of("Alex"), handler.getPlayers());
		assertEquals(PlayerHandler.Connection.FAILED, handler.connect(new java.util.UUID(0, 1), "Steve"));

		makeReadable(file);
		handler.reload();
		assertEquals(List.of("Admin"), handler.getGroups("Steve"));
	}

	@Test
	void anUnreadablePlayerStopsTheCopyToAnotherStorage() throws IOException {
		makeUnreadable("groups.yml");

		assertThrows(IOException.class, () -> new FileStorage(folder.toFile()).readCompletePlayers());
	}
}
