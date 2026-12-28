package de.manator.mypermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.permissions.KnownPermissions;
import de.manator.mypermissions.players.PermissionResolver;
import de.manator.mypermissions.players.PlayerData.Kind;

/**
 * Checks what is different on Folia
 */
class FoliaTest extends PluginTest {

	private PlayerMock steve;

	@Override
	protected Class<? extends Main> getPluginClass() {
		return FoliaMain.class;
	}

	@BeforeEach
	void joinGroup() {
		steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group setprefix Admin [A]");
		console("group add Admin a.b");
		console("group addplayer Steve Admin");
	}

	@Test
	void prefixesAreShownWithoutTeams() {
		assertTrue(steve.getDisplayName().contains("[A]"));
		assertTrue(steve.getPlayerListName().contains("[A]"));
		assertTrue(server.getScoreboardManager().getMainScoreboard().getTeams().isEmpty(), "Folia doesn't allow teams");

		console("group setprefix Admin [B]");
		assertTrue(steve.getPlayerListName().contains("[B]"));

		console("group delete Admin");
		assertEquals("Steve", steve.getDisplayName());
		assertEquals("Steve", steve.getPlayerListName());
	}

	@Test
	void permissionsAndOpFollowTheGroups() {
		console("group setop Admin true");
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(steve.isOp());

		console("group removeplayer Steve Admin");
		assertFalse(steve.hasPermission("a.b"));
		assertFalse(steve.isOp());
	}

	@Test
	void playersThatAreOfflineLoseOp() {
		console("group setop Admin true");
		steve.disconnect();
		server.getOfflinePlayer(steve.getUniqueId()).setOp(true);

		console("group setop Admin false");

		assertFalse(server.getOfflinePlayer(steve.getUniqueId()).isOp());
	}

	@Test
	void otherPluginsCanCheckPermissionsDuringTheJoin() {
		List<Boolean> seen = new ArrayList<>();
		steve.disconnect();
		server.getPluginManager().registerEvents(new Listener() {
			@EventHandler(priority = EventPriority.LOW)
			public void onJoin(PlayerJoinEvent e) {
				seen.add(e.getPlayer().hasPermission("a.b"));
			}
		}, plugin);

		steve.reconnect();

		assertEquals(List.of(true), seen);
		assertEquals(0, PlayerLoginEvent.getHandlerList().getRegisteredListeners().length, "the login runs on another thread");
	}

	@Test
	void nothingStaysBehind() {
		String name = PermissionResolver.PLAYER_PERMISSION + steve.getUniqueId();
		steve.disconnect();
		assertNull(server.getPluginManager().getPermission(name));

		steve.reconnect();
		assertTrue(steve.hasPermission("a.b"));
		server.getPluginManager().disablePlugin(plugin);
		assertNull(server.getPluginManager().getPermission(name));
		assertEquals("Steve", steve.getDisplayName());
	}

	@Test
	void temporaryPermissionsEnd() {
		plugin.getPlayerHandler().give("Steve", Kind.PERMISSION, "c.d", Duration.ofHours(1));
		plugin.reloadPlayers();
		settle();
		assertTrue(steve.hasPermission("c.d"));

		plugin.removeExpired(Instant.now().plus(Duration.ofHours(2)));
		settle();
		assertFalse(steve.hasPermission("c.d"));
	}

	@Test
	void theFilesAreReadAgain() {
		assertTrue(answer("mp rl").contains("Plugin was reloaded!"));
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(KnownPermissions.get().containsKey("mypermissions.admin"));
	}
}
