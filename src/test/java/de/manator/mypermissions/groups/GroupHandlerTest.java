package de.manator.mypermissions.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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

	private void writeData(String group, String... lines) throws IOException {
		Files.write(folder.resolve("groups").resolve(group).resolve("data.yml"), List.of(lines));
	}

	@ParameterizedTest
	@ValueSource(strings = { "Rank: ", "Rank: high", "Rank", "" })
	void aMistakeInAFileKeepsTheLoadedGroups(String rank) throws IOException {
		create("Admin");
		create("Player");
		assertTrue(handler.loadGroups());
		writeData("Admin", "Name: Admin", rank);

		assertFalse(handler.loadGroups());

		assertNotNull(handler.getGroup("Admin"));
		assertNotNull(handler.getGroup("Player"));
		assertTrue(handler.isBroken("admin"));
		assertFalse(handler.isBroken("Player"));
		assertEquals(1, handler.getLoadErrors().size());
		assertTrue(handler.getLoadErrors().getFirst().startsWith("groups/Admin/data.yml: The rank "));

		writeData("Admin", "Name: Admin", "Rank: 3");
		assertTrue(handler.loadGroups());
		assertEquals(3, handler.getGroup("Admin").getRank());
		assertEquals(List.of(), handler.getLoadErrors());
		assertFalse(handler.isBroken("Admin"));
	}

	@Test
	void aRestartLoadsAllGroupsWithoutMistakes() throws IOException {
		create("Admin");
		create("Broken");
		create("Player");
		Files.delete(folder.resolve("groups/Broken/data.yml"));

		GroupHandler reloaded = new GroupHandler(folder.toFile());

		assertFalse(reloaded.loadGroups());
		assertEquals(List.of("Admin", "Player"), reloaded.getGroups().stream().map(Group::getName).toList());
		assertEquals(List.of("groups/Broken/data.yml: The file is missing or can't be opened."), reloaded.getLoadErrors());
		assertFalse(reloaded.addGroup("Broken"), "the files of the broken group must not be replaced");
		assertNull(reloaded.getGroup("Broken"));
	}

	@Test
	void refusesNamesThatDifferFromTheFolder() throws IOException {
		create("Admin");
		writeData("Admin", "Name: Boss", "Rank: 0");
		assertFalse(handler.loadGroups());

		writeData("Admin", "Rank: 0");
		assertFalse(handler.loadGroups());
		assertEquals(List.of("groups/Admin/data.yml: The name is missing."), handler.getLoadErrors());
	}

	@Test
	void theOrderOfTheSettingsDoesNotMatter() throws IOException {
		create("Admin");
		writeData("Admin", "OP: true", "Suffix: ", "Rank: 4", "", "Name: Admin", "Prefix: a: b");

		Group loaded = restart().getGroup("Admin");

		assertTrue(loaded.isOp());
		assertEquals(4, loaded.getRank());
		assertEquals("a: b", loaded.getPrefix());
		assertNull(loaded.getSuffix());
	}

	@Test
	void ignoresFilesBetweenTheGroups() throws IOException {
		create("Admin");
		Files.writeString(folder.resolve("groups/default.yml.tmp"), "x");

		assertEquals(1, restart().getGroups().size());
	}

	@Test
	void permissionsChangedByHandCountAfterAReload() throws IOException {
		Group admin = create("Admin");
		handler.addPermission(admin, "a.b");
		Files.writeString(folder.resolve("groups/Admin/permissions.yml"), "c.d\n");
		assertEquals(List.of("a.b"), handler.getPermissions(admin));

		assertTrue(handler.loadGroups());

		assertEquals(List.of("c.d"), handler.getPermissions(handler.getGroup("Admin")));
	}

	@Test
	void anOldReferenceStillChangesTheGroupAfterAReload() {
		Group old = create("Admin");
		assertTrue(handler.loadGroups());

		assertTrue(handler.addPermission(old, "a.b"));
		assertTrue(handler.setPrefix(old, "[A]"));

		assertEquals(List.of("a.b"), handler.getGroup("Admin").getPermissions());
		assertEquals("[A]", restart().getGroup("Admin").getPrefix());
	}

	@Test
	void theDefaultGroupIsGoneWithItsGroup() {
		Group member = create("Member");
		assertTrue(handler.setDefault(member));

		assertTrue(handler.deleteGroup(member));

		assertNull(handler.getDefault());
		assertNull(restart().getDefault());
	}
}
