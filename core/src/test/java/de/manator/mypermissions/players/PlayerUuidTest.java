package de.manator.mypermissions.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.players.PlayerHandler.Connection;

/**
 * Checks that permissions follow the player and not the name
 */
class PlayerUuidTest {

	private static final UUID STEVE = UUID.fromString("11111111-1111-4111-8111-111111111111");
	private static final UUID OTHER = UUID.fromString("22222222-2222-4222-8222-222222222222");
	private static final UUID OFFLINE = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(StandardCharsets.UTF_8));

	@TempDir
	Path folder;

	private PlayerHandler handler;

	@BeforeEach
	void setUp() {
		handler = new PlayerHandler(folder.toFile());
	}

	private void join(UUID uuid) {
		assertEquals(Connection.NEW, handler.connect(uuid, "Steve"));
		assertTrue(handler.addPermission("Steve", "a.b"));
	}

	/** Reads everything from the disk again, like a restart */
	private void restart() {
		handler = new PlayerHandler(folder.toFile());
	}

	@Test
	void theSamePlayerIsKnown() {
		join(STEVE);

		assertEquals(Connection.KNOWN, handler.connect(STEVE, "Steve"));
		restart();
		assertEquals(Connection.KNOWN, handler.connect(STEVE, "Steve"));
		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
	}

	@Test
	void playersKeepEverythingWithANewName() {
		join(STEVE);

		assertEquals(Connection.RENAMED, handler.connect(STEVE, "Stevie"));

		assertEquals(List.of("a.b"), handler.getPermissions("Stevie"));
		assertFalse(handler.isKnown("Steve"));
		assertEquals("Stevie", handler.getStoredName(STEVE, "Steve"));
		restart();
		assertEquals(List.of("Stevie"), handler.getPlayers());
		assertEquals(Connection.KNOWN, handler.connect(STEVE, "Stevie"));
	}

	@Test
	void aReusedNameGivesNoRightsAway() {
		join(STEVE);

		assertEquals(Connection.NAME_REUSED, handler.connect(OTHER, "Steve"));

		assertEquals(List.of(), handler.getPermissions("Steve"));
		assertEquals(List.of("a.b"), handler.getPermissions(STEVE.toString()));
		restart();
		assertEquals(Connection.RENAMED, handler.connect(STEVE, "Stevie"));
		assertEquals(List.of("a.b"), handler.getPermissions("Stevie"));
		assertEquals(Connection.KNOWN, handler.connect(OTHER, "Steve"));
	}

	@Test
	void twoPlayersCanSwapTheirNames() {
		join(STEVE);
		assertEquals(Connection.NEW, handler.connect(OTHER, "Alex"));
		handler.addPermission("Alex", "c.d");

		assertEquals(Connection.RENAMED, handler.connect(STEVE, "Alex"));
		assertEquals(Connection.RENAMED, handler.connect(OTHER, "Steve"));

		assertEquals(List.of("a.b"), handler.getPermissions("Alex"));
		assertEquals(List.of("c.d"), handler.getPermissions("Steve"));
		assertEquals(2, handler.getPlayers().size());
	}

	@Test
	void filesFromOlderVersionsAreBoundOnce() {
		handler.addPlayer("Steve");
		handler.addPermission("Steve", "a.b");

		assertEquals(Connection.BOUND, handler.connect(STEVE, "Steve"));

		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
		assertEquals(Connection.NAME_REUSED, handler.connect(OTHER, "Steve"));
	}

	@Test
	void playersKeepEverythingWhenTheServerSwitchesToOnlineMode() {
		join(OFFLINE);

		assertEquals(Connection.BOUND, handler.connect(STEVE, "Steve"));

		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
	}

	@Test
	void nobodyCanClaimANameInOfflineMode() {
		join(STEVE);

		assertEquals(Connection.NAME_REUSED, handler.connect(OFFLINE, "Steve"));
		assertEquals(List.of(), handler.getPermissions("Steve"));

		assertEquals(Connection.RENAMED, handler.connect(STEVE, "Steve")); // online mode again
		assertEquals(List.of("a.b"), handler.getPermissions("Steve"));
	}

	@Test
	void anInvalidUuidCountsAsNone() throws IOException {
		join(STEVE);
		Path config = folder.resolve("players/Steve/config.yml");
		Files.writeString(config, Files.readString(config).replace(STEVE.toString(), "broken"));

		handler.reload();

		assertEquals(Connection.BOUND, handler.connect(OTHER, "Steve"));
	}

	@Test
	void ifTheOldFilesCanNotBeMovedNobodyGetsThem() throws IOException {
		join(STEVE);
		Files.createDirectories(folder.resolve("players/" + STEVE + "/something"));

		assertEquals(Connection.FAILED, handler.connect(OTHER, "Steve"));

		assertEquals("Steve", handler.getStoredName(STEVE, "?"));
	}
}
