package de.manator.mypermissions.luckperms;

import de.manator.mypermissions.players.PlayerData;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.players.PlayerData.Kind;

/**
 * Imports files in the format of {@code /lp export}
 */
class LuckPermsImportTest extends PluginTest {

	private static final UUID STEVE = UUID.fromString("00000000-0000-4000-8000-000000000001");
	private static final UUID ALEX = UUID.fromString("00000000-0000-4000-8000-000000000002");
	private static final Instant IN_A_WEEK = Instant.now().plus(7, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

	private static final String GROUPS = """
			"default": {"nodes": [{"type": "permission", "key": "essentials.spawn", "value": true}]},
			"admin": {"nodes": [
				{"type": "weight", "key": "weight.100", "value": true},
				{"type": "prefix", "key": "prefix.10.old", "value": true},
				{"type": "prefix", "key": "prefix.100.&c[Admin\\\\.] ", "value": true},
				{"type": "inheritance", "key": "group.default", "value": true},
				{"type": "permission", "key": "a.b", "value": true},
				{"type": "permission", "key": "c.d", "value": false},
				{"type": "permission", "key": "only.nether", "value": true, "context": {"world": "world_nether"}},
				{"type": "meta", "key": "meta.homes.5", "value": true},
				{"type": "permission", "key": "*", "value": true}]}
			""";

	private void export(String name, String groups, String users) throws IOException {
		Path folder = plugin.getDataFolder().toPath().toAbsolutePath().resolveSibling("LuckPerms");
		Files.createDirectories(folder);
		try (Writer writer = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(folder.resolve(name + ".json.gz"))),
				StandardCharsets.UTF_8)) {
			writer.write("{\"metadata\": {}, \"groups\": {" + groups + "}, \"tracks\": {}, \"users\": {" + users + "}}");
		}
	}

	private static String user(UUID uuid, String name, String... nodes) {
		return "\"" + uuid + "\": {\"username\": \"" + name + "\", \"nodes\": [" + String.join(", ", nodes) + "]}";
	}

	private static String node(String key, boolean value, Instant expiry) {
		return "{\"key\": \"" + key + "\", \"value\": " + value + (expiry == null ? "" : ", \"expiry\": " + expiry.getEpochSecond()) + "}";
	}

	private String importFile(String arguments) throws InterruptedException {
		StringBuilder answer = new StringBuilder(answer("mp import " + arguments));
		for (int i = 0; i < 200 && answer.indexOf("Now remove LuckPerms") < 0 && answer.indexOf("Nothing was changed") < 0
				&& answer.indexOf("damaged") < 0; i++) {
			Thread.sleep(10);
			settle();
			for (String line = server.getConsoleSender().nextMessage(); line != null; line = server.getConsoleSender().nextMessage()) {
				answer.append(line.replaceAll("\u00a7.", "")).append('\n');
			}
		}
		return answer.toString();
	}

	private Group group(String name) {
		return plugin.getGroupHandler().getGroup(name);
	}

	@Test
	void importsGroupsAndPlayers() throws Exception {
		export("backup", GROUPS, user(STEVE, "steve", node("group.default", true, null), node("group.admin", true, IN_A_WEEK),
				node("x.y", true, null), node("v.w", false, null), node("old", true, Instant.EPOCH), node("prefix.1.x", true, null))
				+ ", " + user(ALEX, "alex", node("group.default", true, null)));

		String preview = importFile("backup");
		assertTrue(preview.contains("This would import 2 groups and 1 players. The other 1 players only have the default group"), preview);
		assertTrue(preview.contains("1 entries that only apply to one server, world or other context"), preview);
		assertTrue(preview.contains("1 meta values"), preview);
		assertTrue(preview.contains("1 prefixes and suffixes of single players"), preview);
		assertTrue(preview.contains("The group admin has *"), preview);
		assertTrue(plugin.getGroupHandler().getGroups().isEmpty());
		assertTrue(plugin.getPlayerHandler().getPlayers().isEmpty());

		String result = importFile("backup confirm");
		assertTrue(result.contains("Imported 2 groups and 1 players"), result);
		assertEquals(100, group("admin").getRank());
		assertEquals("§c[Admin.] ", group("admin").getPrefix());
		assertEquals(List.of("a.b", "*"), group("admin").getPermissions());
		assertEquals(List.of("c.d"), group("admin").getNegatedPermissions());
		assertEquals("default", group("admin").getParent().getName());
		assertEquals("default", plugin.getGroupHandler().getDefault().getName());
		assertEquals(List.of("default", "admin"), plugin.getPlayerHandler().getGroups("steve"));
		assertEquals(IN_A_WEEK, plugin.getPlayerHandler().getData("steve").getExpiry(Kind.GROUP, "admin"));
		assertEquals(List.of("x.y"), plugin.getPlayerHandler().getPermissions("steve"));
		assertEquals(List.of("v.w"), plugin.getPlayerHandler().getNegatedPermissions("steve"));
	}

	@Test
	void playersGetTheirRightsWithTheRightNameWhenTheyJoin() throws Exception {
		export("backup", GROUPS, user(STEVE, "steve", node("group.admin", true, null)));
		importFile("backup confirm");

		PlayerMock steve = new PlayerMock(server, "Steve", STEVE);
		server.addPlayer(steve);
		settle();

		assertTrue(steve.hasPermission("a.b"));
		assertTrue(steve.hasPermission("essentials.spawn"));
		assertEquals(List.of("Steve"), plugin.getPlayerHandler().getPlayers());
	}

	@Test
	void existingGroupsAndPlayersKeepWhatTheyHave() throws Exception {
		console("group create Admin");
		console("group add Admin mine");
		console("group create Player");
		console("group setdefault Player");
		plugin.getPlayerHandler().connect(STEVE, "Steve");
		plugin.getPlayerHandler().addPermission("Steve", "x.y");
		plugin.getPlayerHandler().addPlayer("Alex");
		export("backup", GROUPS, user(STEVE, "oldname", node("x.y", true, IN_A_WEEK), node("group.default", true, null))
				+ ", " + user(ALEX, "Alex", node("b.c", true, null)));

		String result = importFile("backup confirm");

		assertTrue(result.contains("The group admin already exists"), result);
		assertTrue(result.contains("The default group is still Player"), result);
		assertEquals(List.of("mine"), group("Admin").getPermissions());
		assertEquals("Player", plugin.getGroupHandler().getDefault().getName());
		assertNull(plugin.getPlayerHandler().getData("Steve").getExpiry(Kind.PERMISSION, "x.y"));
		assertTrue(plugin.getPlayerHandler().getGroups("Steve").contains("default"));
		assertFalse(plugin.getPlayerHandler().isKnown("oldname"));
		assertEquals("Alex", plugin.getPlayerHandler().getStoredName(ALEX, ""));
		assertEquals(List.of("b.c"), plugin.getPlayerHandler().getPermissions("Alex"));
	}

	@Test
	void importedGroupsDoNotGetThePlayersOfDeletedOnes() throws Exception {
		plugin.getPlayerHandler().connect(ALEX, "Alex");
		plugin.getPlayerHandler().give("Alex", Kind.GROUP, "admin", null);
		export("backup", GROUPS, user(STEVE, "steve", node("group.admin", true, null)));

		importFile("backup confirm");

		assertEquals(List.of("steve"), plugin.getPlayerHandler().getPlayers(group("admin")));
	}

	@Test
	void playersWithTheSameNameDoNotShareTheirRights() throws Exception {
		export("backup", GROUPS, user(STEVE, "steve", node("a", true, null)) + ", " + user(ALEX, "steve", node("b", true, null)));

		importFile("backup confirm");

		assertEquals(List.of("a"), plugin.getPlayerHandler().getPermissions(plugin.getPlayerHandler().getStoredName(STEVE, "")));
		assertEquals(List.of("b"), plugin.getPlayerHandler().getPermissions(plugin.getPlayerHandler().getStoredName(ALEX, "")));
	}

	@Test
	void copiesThePermissionsOfFurtherParents() throws Exception {
		export("backup", """
				"low": {"nodes": [{"key": "weight.1", "value": true}, {"key": "x", "value": true}, {"key": "low", "value": true}]},
				"high": {"nodes": [{"key": "weight.9", "value": true}, {"key": "x", "value": false}]},
				"vip+": {"nodes": [{"key": "group.low", "value": true}, {"key": "group.high", "value": true}]},
				"a": {"nodes": [{"key": "group.b", "value": true}]},
				"b": {"nodes": [{"key": "group.a", "value": true}]}
				""", "");

		String result = importFile("backup confirm");

		assertEquals("high", group("vip_").getParent().getName());
		assertEquals(List.of("low"), group("vip_").getPermissions());
		assertTrue(result.contains("gets the name vip_"), result);
		assertTrue(result.contains("because they inherit from each other"), result);
	}

	@Test
	void explainsWrongFiles() throws Exception {
		assertTrue(answer("mp import backup").contains("There is no export of LuckPerms"));

		export("broken", "\"a\": []", "");
		assertTrue(answer("mp import other").contains("The export other doesn't exist! Possible are: broken"));
		assertTrue(answer("mp import broken now").contains("Usage: /mp import <export> [confirm]"));
		assertTrue(importFile("broken").contains("damaged"));

		export("time", "", user(STEVE, "steve", "{\"key\": \"a.b\", \"value\": true, \"expiry\": " + Long.MAX_VALUE + "}"));
		assertTrue(importFile("time").contains("damaged"));
	}

	@Test
	void explainsWhatIsLeftOut() throws Exception {
		export("backup", """
				"a.b": {"nodes": [{"key": "suffix.5. &7[x]", "value": true}, {"key": "displayname.Boss", "value": true}, {"key": "r=a\\\\..*", "value": true},
					{"key": " ", "value": true}, {"key": "c.d", "value": true, "expiry": %d}]},
				"a_b": {"nodes": []}""".formatted(IN_A_WEEK.getEpochSecond()),
				user(STEVE, "steve", node("group.missing", true, null), node("x.y", true, null)));

		String result = importFile("backup confirm");
		assertTrue(result.contains("The group a_b gets the name a_b_"), result);
		for (String reason : List.of("display names of groups", "entries for several permissions at once", "empty entries",
				"temporary entries of groups", "groups of players that don't exist or are negated")) {
			assertTrue(result.contains("1 " + reason), reason + ": " + result);
		}
		assertEquals("\u00a77[x]", group("a_b").getSuffix().trim());
		assertEquals(List.of("x.y"), plugin.getPlayerHandler().getPermissions("steve"));
	}

	@Test
	void theLongestTimeOfTheSameEntryCounts() throws Exception {
		Instant tomorrow = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
		export("backup", "", user(STEVE, "steve", node("a", true, tomorrow), node("a", true, IN_A_WEEK), node("b", true, IN_A_WEEK),
				node("b", true, tomorrow), node("c", true, tomorrow), node("c", true, null), node("d", true, null), node("d", true, tomorrow)));
		importFile("backup confirm");

		PlayerData steve = plugin.getPlayerHandler().getData("steve");
		assertEquals(List.of("a", "b", "c", "d"), steve.permissions());
		assertEquals(IN_A_WEEK, steve.getExpiry(Kind.PERMISSION, "a"));
		assertEquals(IN_A_WEEK, steve.getExpiry(Kind.PERMISSION, "b"));
		assertNull(steve.getExpiry(Kind.PERMISSION, "c"));
		assertNull(steve.getExpiry(Kind.PERMISSION, "d"));
	}
}
