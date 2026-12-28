package de.manator.mypermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.luckperms.LuckPermsImport;
import de.manator.mypermissions.platform.TestPlatform;
import de.manator.mypermissions.platform.TestPlatform.TestPlayer;
import de.manator.mypermissions.players.Migration;

/**
 * The rules that are the same on every kind of server, tested without one
 */
class MyPermissionsTest {

	@TempDir
	Path folder;

	private TestPlatform platform;
	private MyPermissions core;

	@BeforeEach
	void start() {
		platform = new TestPlatform(folder.toFile());
		restart();
	}

	private void restart() {
		core = new MyPermissions(platform);
		core.start();
	}

	private Group addGroup(String name, int rank) {
		assertTrue(core.getGroupHandler().addGroup(name));
		Group group = core.getGroupHandler().getGroup(name);
		core.getGroupHandler().setRank(group, rank);
		return group;
	}

	private TestPlayer join(String name) {
		TestPlayer player = platform.addPlayer(name);
		assertTrue(core.playerConnected(player));
		return player;
	}

	private List<String> groupsOf(String player) {
		return core.getGroups(player).stream().map(Group::getName).toList();
	}

	@Test
	void newPlayersGetTheDefaultGroup() {
		join("Alex");
		assertTrue(core.setDefaultGroup(addGroup("Member", 1)));
		join("Steve");
		assertEquals(List.of("Member"), groupsOf("Alex")); // was online
		assertEquals(List.of("Member"), groupsOf("Steve"));
	}

	@Test
	void theHigherRankDecides() {
		Group high = addGroup("High", 10);
		Group low = addGroup("Low", 1);
		join("Steve");
		core.getPlayerHandler().addGroup(high, "Steve");
		core.getPlayerHandler().addGroup(low, "Steve");
		assertEquals(List.of("Low", "High"), groupsOf("Steve"));
	}

	@Test
	void groupsGiveAndTakeOp() {
		Group admin = addGroup("Admin", 1);
		core.getGroupHandler().setOp(admin, true);
		TestPlayer steve = join("Steve");
		core.updateOp(steve);
		assertFalse(steve.op);

		core.getPlayerHandler().addGroup(admin, "Steve");
		core.updateOp(steve);
		assertTrue(steve.op);

		core.getPlayerHandler().removeGroup(admin, "Steve");
		steve.online = false;
		core.updateOfflineOps();
		assertFalse(steve.op);
	}

	@Test
	void manualOpStays() {
		TestPlayer steve = platform.addPlayer("Steve");
		steve.op = true;
		core.playerConnected(steve);
		core.updateOp(steve);
		assertTrue(steve.op);

		TestPlayer alex = join("Alex");
		alex.op = true; // while the server is stopped
		restart();
		core.updateOp(alex);
		assertTrue(alex.op);
	}

	@Test
	void aReloadReportsRemovedGroups() throws IOException {
		addGroup("Gone", 1);
		restart();
		try (var files = Files.walk(folder.resolve("groups/Gone"))) {
			files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
		List<Boolean> done = new ArrayList<>();
		assertTrue(core.reload(done::add));
		assertTrue(core.isReloading());
		assertFalse(core.reload(done::add));
		platform.runTasks();
		assertFalse(core.isReloading());
		assertEquals(List.of(true), done);
		assertEquals(List.of("Gone"), platform.removedGroups);
		assertEquals(1, platform.groupChanges);
		assertEquals(1, platform.updates);
	}

	@Test
	void migratesToTheNewRules() throws IOException {
		Path config = folder.resolve("config.yml");
		Files.writeString(config, Files.readString(config).replace("Rank-Decides: true", "Rank-Decides: false"));
		restart();
		assertFalse(core.getConfigFile().isRankDecisive());

		new Migration(core).run(false, report -> { });
		platform.runTasks();
		assertFalse(core.getConfigFile().isRankDecisive());

		List<String> lines = new ArrayList<>();
		new Migration(core).run(true, lines::addAll);
		platform.runTasks();
		assertTrue(core.getConfigFile().isRankDecisive());
		assertTrue(lines.getLast().endsWith("The migration is finished."), lines.toString());
	}

	@Test
	void importsFromLuckPerms() throws IOException {
		TestPlayer steve = platform.addPlayer("Steve");
		Path file = folder.resolve("test.json.gz");
		try (var out = new GZIPOutputStream(Files.newOutputStream(file))) {
			out.write("""
					{"groups": {"vip": {"nodes": [{"type": "permission", "key": "test.fly", "value": true}]}},
					 "users": {"%s": {"username": "steve", "nodes": [{"type": "inheritance", "key": "group.vip", "value": true}]}}}
					""".formatted(steve.getUniqueId()).getBytes(StandardCharsets.UTF_8));
		}
		LuckPermsImport luckPerms = new LuckPermsImport(core);
		assertEquals(List.of(file.toFile()), luckPerms.getFiles());

		luckPerms.run(file.toFile(), false, report -> { });
		platform.runTasks();
		assertNull(core.getGroupHandler().getGroup("vip"));

		luckPerms.run(file.toFile(), true, report -> { });
		platform.runTasks();
		assertEquals(List.of("test.fly"), core.getGroupHandler().getGroup("vip").getPermissions());
		assertEquals(List.of("vip"), groupsOf("Steve")); // the server knows the exact name
	}

	@Test
	void nobodyGetsTheGroupsOfAnOldName() {
		Group admin = addGroup("Admin", 1);
		join("Steve");
		core.getPlayerHandler().addGroup(admin, "Steve");
		assertTrue(core.playerConnected(new TestPlayer(UUID.randomUUID(), "Steve")));
		assertEquals(List.of(), groupsOf("Steve"));
	}
}
