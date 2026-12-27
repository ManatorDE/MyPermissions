package de.manator.mypermissions.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class GroupHandlerTest {

	@TempDir
	Path folder;

	private GroupHandler handler;

	@BeforeEach
	void setUp() {
		handler = new GroupHandler(folder.toFile());
	}

	/** Reads all groups from the disk again, like a server restart */
	private GroupHandler restart() {
		GroupHandler reloaded = new GroupHandler(folder.toFile());
		assertTrue(reloaded.loadGroups());
		return reloaded;
	}

	private Group create(String name) {
		assertTrue(handler.addGroup(name));
		return handler.getGroup(name);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "..", "../evil", "a/b", "a\\b", "with space", "a.b", "<b>", "a\nb" })
	void refusesUnsafeNames(String name) {
		assertFalse(handler.addGroup(name));
		assertNull(handler.getGroup(name));
	}

	@ParameterizedTest
	@ValueSource(strings = { "Admin", "team_1", "Test-Group", "Spieler\u00fc" })
	void acceptsLettersDigitsAndDashes(String name) {
		assertTrue(handler.addGroup(name));
		assertNotNull(restart().getGroup(name));
	}

	@Test
	void refusesDuplicatesInAnyCase() {
		create("Admin");

		assertFalse(handler.addGroup("admin"));
		assertEquals(1, handler.getGroups().size());
	}

	@Test
	void keepsAllSettingsAfterARestart() {
		Group group = create("Admin");
		handler.setPrefix(group, "[Admin] ");
		handler.setSuffix(group, " the great");
		handler.setRank(group, 10);
		handler.setOp(group, true);
		handler.addPermission(group, "essentials.fly");
		handler.negatePermission(group, "essentials.ban");

		GroupHandler reloaded = restart();
		Group loaded = reloaded.getGroup("Admin");

		assertEquals("[Admin] ", loaded.getPrefix());
		assertEquals(" the great", loaded.getSuffix());
		assertEquals(10, loaded.getRank());
		assertTrue(loaded.isOp());
		assertEquals(List.of("essentials.fly"), reloaded.getPermissions(loaded));
		assertEquals(List.of("essentials.ban"), reloaded.getNegatedPermissions(loaded));
	}

	@Test
	void deletingTheSuffixKeepsThePrefix() {
		Group group = create("Admin");
		handler.setPrefix(group, "pre");
		handler.setSuffix(group, "suf");

		assertTrue(handler.deleteSuffix(group));

		Group loaded = restart().getGroup("Admin");
		assertEquals("pre", loaded.getPrefix());
		assertNull(loaded.getSuffix());
	}

	@Test
	void deletingThePrefixKeepsTheSuffix() {
		Group group = create("Admin");
		handler.setPrefix(group, "pre");
		handler.setSuffix(group, "suf");

		assertTrue(handler.deletePrefix(group));

		Group loaded = restart().getGroup("Admin");
		assertNull(loaded.getPrefix());
		assertEquals("suf", loaded.getSuffix());
	}

	@Test
	void copiesPermissionsAndRankOfTheSuperGroup() {
		Group base = create("Base");
		handler.setRank(base, 5);
		handler.addPermission(base, "a.b");

		assertTrue(handler.addGroup("Copy", base));
		handler.addPermission(handler.getGroup("Copy"), "only.copy");

		assertEquals(5, handler.getGroup("Copy").getRank());
		assertEquals(List.of("a.b", "only.copy"), handler.getPermissions(handler.getGroup("Copy")));
		assertEquals(List.of("a.b"), handler.getPermissions(base));
		assertFalse(handler.addGroup("Orphan", null));
	}

	@Test
	void addsAndRemovesPermissionsOnce() {
		Group group = create("Admin");

		assertTrue(handler.addPermission(group, "a.b"));
		assertFalse(handler.addPermission(group, "a.b"));
		assertTrue(handler.removePermission(group, "a.b"));
		assertFalse(handler.removePermission(group, "a.b"));

		assertTrue(handler.negatePermission(group, "c.d"));
		assertFalse(handler.negatePermission(group, "c.d"));
		assertTrue(handler.removeNegatedPermission(group, "c.d"));
		assertFalse(handler.removeNegatedPermission(group, "c.d"));
	}

	@Test
	void replacesWholePermissionLists() {
		Group group = create("Admin");
		handler.addPermission(group, "old");

		assertTrue(handler.setPermissions(List.of("a", "b"), group));
		assertTrue(handler.setNegatedPermissions(List.of("c"), group));

		assertEquals(List.of("a", "b"), handler.getPermissions(group));
		assertEquals(List.of("c"), handler.getNegatedPermissions(group));
	}

	@Test
	void deletesOnlyTheGivenGroup() {
		Group admin = create("Admin");
		create("Player");

		assertTrue(handler.deleteGroup(admin));

		assertFalse(Files.exists(folder.resolve("groups/Admin")));
		GroupHandler reloaded = restart();
		assertNull(reloaded.getGroup("Admin"));
		assertNotNull(reloaded.getGroup("Player"));
	}

	@Test
	void deletingTheDefaultGroupClearsTheDefault() {
		Group group = create("Player");
		assertNull(handler.getDefault());
		assertTrue(handler.setDefault(group));
		assertEquals("Player", restart().getDefault().getName());

		handler.deleteGroup(group);

		assertNull(restart().getDefault());
	}

	@Test
	void reportsUnknownGroups() {
		Group unknown = new Group("Unknown", 0);

		assertFalse(handler.deleteGroup(unknown));
		assertFalse(handler.setPrefix(unknown, "x"));
		assertFalse(handler.setSuffix(unknown, "x"));
		assertFalse(handler.deletePrefix(unknown));
		assertFalse(handler.deleteSuffix(unknown));
		assertFalse(handler.setRank(unknown, 1));
		assertFalse(handler.setOp(null, true));
		assertFalse(handler.addPermission(null, "x"));
		assertFalse(handler.setDefault(null));
		assertEquals(-1, handler.getRank(unknown));
		assertEquals(List.of(), handler.getPermissions(unknown));
	}
}
