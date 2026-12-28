package de.manator.mypermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.players.PlayerHandler;

/**
 * Checks groups and permissions that end
 */
class TemporaryTest extends PluginTest {

	private static final Duration DAY = Duration.ofDays(1);

	private PlayerMock steve;
	private PlayerHandler ph;

	@BeforeEach
	void createGroup() {
		steve = server.addPlayer("Steve");
		ph = plugin.getPlayerHandler();
		console("group create Vip");
		console("group add Vip vip.x");
		console("group setop Vip true");
	}

	private void pass(Duration time) {
		plugin.removeExpired(Instant.now().plus(time));
		settle();
	}

	private Duration left(Kind kind, String value) {
		return Duration.between(Instant.now(), ph.getData("Steve").getExpiry(kind, value));
	}

	private Path file(String name) {
		return plugin.getDataFolder().toPath().resolve("players/Steve/" + name);
	}

	@Test
	void groupsEnd() {
		String answer = answer("group addplayer Steve Vip 30d");
		assertTrue(answer.matches("(?s)Added Steve to the group Vip! \\(until .* 29d 23h left\\).*"), answer);
		assertTrue(steve.hasPermission("vip.x"));
		assertTrue(steve.isOp());
		assertTrue(answer("group getgroups Steve").contains("-Vip (until "));

		pass(DAY.multipliedBy(29));
		assertTrue(steve.hasPermission("vip.x"));

		pass(DAY.multipliedBy(31));
		assertFalse(steve.hasPermission("vip.x"));
		assertFalse(steve.isOp());
		assertEquals(List.of(), ph.getGroups("Steve"));
	}

	@Test
	void permissionsAndNegationsEnd() {
		console("group setop Vip false"); // Operators have every permission that isn't negated
		console("group addplayer Steve Vip");
		console("permissions add Steve a.b 1d12h");
		console("permissions negate Steve vip.x 2h");
		assertTrue(steve.hasPermission("a.b"));
		assertFalse(steve.hasPermission("vip.x"));
		assertTrue(answer("permissions info Steve").contains("- Negated: vip.x (until "));

		pass(Duration.ofHours(3));
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(steve.hasPermission("vip.x"));

		pass(Duration.ofHours(37));
		assertFalse(steve.hasPermission("a.b"));
		assertEquals(List.of("Vip"), ph.getGroups("Steve"));
	}

	@Test
	void theTimeIsExtendedOrBecomesPermanent() {
		console("group addplayer Steve Vip 30d");
		console("group addplayer Steve Vip 30d");
		assertEquals(59, left(Kind.GROUP, "Vip").toDays());

		console("group addplayer Steve Vip");
		assertNull(ph.getData("Steve").getExpiry(Kind.GROUP, "Vip"));
		assertTrue(answer("group addplayer Steve Vip 30d").contains("Steve is already in the group Vip!"));
	}

	@Test
	void removingForgetsTheEnd() {
		console("group addplayer Steve Vip 30d");
		console("group removeplayer Steve Vip");
		console("group addplayer Steve Vip");

		pass(DAY.multipliedBy(31));

		assertEquals(List.of("Vip"), ph.getGroups("Steve"));
	}

	@Test
	void theEndIsStillThereAfterARestart() throws IOException {
		console("group addplayer Steve Vip 30d");
		console("permissions add Steve a.b 30d");
		assertTrue(Files.readString(file("groups.yml")).startsWith("Vip until 20"));

		console("mp rl");

		assertTrue(steve.hasPermission("vip.x"));
		assertEquals(29, left(Kind.GROUP, "Vip").toDays());
		assertEquals(29, left(Kind.PERMISSION, "a.b").toDays());
	}

	@Test
	void whatEndedWhileTheServerWasStoppedIsGone() throws IOException {
		Files.writeString(file("groups.yml"), "Vip until 2020-01-01T00:00:00Z\n");
		Files.writeString(file("permissions.yml"), "old.x until 2020-01-01T00:00:00Z\nnew.x\n");

		console("mp rl");

		assertFalse(steve.hasPermission("vip.x"));
		assertFalse(steve.hasPermission("old.x"));
		assertTrue(steve.hasPermission("new.x"));
		assertEquals("new.x", Files.readString(file("permissions.yml")).trim());
	}

	@Test
	void anUnreadableEndGivesNothing() throws IOException {
		Files.writeString(file("groups.yml"), "Vip until tomorrow\n");

		console("mp rl");

		assertFalse(steve.hasPermission("vip.x"));
	}

	@Test
	void offlinePlayersLoseGroupsToo() {
		console("group addplayer Steve Vip 1d");
		steve.disconnect();
		assertEquals(List.of("Steve"), ph.getPlayers(plugin.getGroupHandler().getGroup("Vip")));

		pass(DAY.multipliedBy(2));

		assertEquals(List.of(), ph.getPlayers(plugin.getGroupHandler().getGroup("Vip")));
		assertFalse(server.getOperators().stream().anyMatch(operator -> "Steve".equals(operator.getName())));
	}

	@Test
	void changingTheWholeListKeepsTheEnd() {
		console("permissions add Steve a.b 1d");

		ph.setPermissions(List.of("a.b", "c.d"), "Steve");

		assertNotNull(ph.getData("Steve").getExpiry(Kind.PERMISSION, "a.b"));
		assertNull(ph.getData("Steve").getExpiry(Kind.PERMISSION, "c.d"));
	}
}
