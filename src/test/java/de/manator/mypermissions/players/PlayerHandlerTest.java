package de.manator.mypermissions.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedList;
import java.util.List;

import org.bukkit.ChatColor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.groups.Group;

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
}
