package de.manator.mypermissions.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;

/**
 * Checks that players get exactly what changed, and nothing stays behind
 */
class PlayerUpdaterTest extends PluginTest {

	private PlayerMock steve;

	@BeforeEach
	void joinGroup() {
		steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group setprefix Admin [A]");
		console("group add Admin a.b");
		console("group addplayer Steve Admin");
	}

	private Permission permission(PlayerMock player) {
		return server.getPluginManager().getPermission(PermissionResolver.PLAYER_PERMISSION + player.getUniqueId());
	}

	private Team team(String name) {
		return server.getScoreboardManager().getMainScoreboard().getTeam(name);
	}

	@Test
	void unchangedPlayersAreNotTouched() {
		PlayerMock alex = server.addPlayer("Alex");
		Permission before = permission(steve);
		steve.setDisplayName("Changed by another plugin");

		console("permissions add Alex c.d");
		console("group getprefix Admin");

		assertTrue(alex.hasPermission("c.d"));
		assertSame(before, permission(steve));
		assertEquals("Changed by another plugin", steve.getDisplayName());
	}

	@Test
	void manyRequestsStartOneUpdate() {
		int tasks = server.getScheduler().getPendingTasks().size();

		for (int i = 0; i < 100; i++) {
			plugin.reloadPlayers();
		}

		assertEquals(tasks + 1, server.getScheduler().getPendingTasks().size());
	}

	@Test
	void updatesAllPlayersOfAFullServer() {
		server.setPlayers(200);
		for (PlayerMock player : server.getOnlinePlayers()) {
			plugin.getPlayerHandler().addGroup(plugin.getGroupHandler().getGroup("Admin"), player.getName());
		}

		plugin.reloadPlayers();
		server.getScheduler().performTicks(200); // The update only uses a part of each tick

		assertTrue(server.getOnlinePlayers().stream().allMatch(player -> player.hasPermission("a.b")));
	}

	@Test
	void permissionsWithChildrenWork() {
		Permission parent = new Permission("shop.*", PermissionDefault.FALSE);
		parent.getChildren().put("shop.buy", true);
		parent.getChildren().put("shop.sell", true);
		server.getPluginManager().addPermission(parent);

		console("group add Admin shop.*");
		console("permissions negate Steve shop.sell");

		assertTrue(steve.hasPermission("shop.buy"));
		assertFalse(steve.hasPermission("shop.sell"));
	}

	@Test
	void leavingTheLastGroupRemovesPrefixAndTeam() {
		assertTrue(steve.getDisplayName().contains("[A]"));
		assertTrue(team("Admin").hasEntry("Steve"));

		console("group removeplayer Steve Admin");

		assertEquals("Steve", steve.getDisplayName());
		assertEquals("Steve", steve.getPlayerListName());
		assertNull(steve.getCustomName());
		assertFalse(team("Admin").hasEntry("Steve"));
	}

	@Test
	void namesOfPlayersWithoutAGroupBelongToOtherPlugins() {
		PlayerMock alex = server.addPlayer("Alex");
		alex.setDisplayName("Nickname");

		console("permissions add Alex c.d");

		assertEquals("Nickname", alex.getDisplayName());
	}

	@Test
	void nothingStaysBehindWhenAPlayerLeaves() {
		assertNotNull(permission(steve));

		steve.disconnect();

		assertNull(permission(steve));
		assertFalse(team("Admin").hasEntry("Steve"));
		assertNull(steve.getCustomName());

		steve.reconnect();
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(steve.getDisplayName().contains("[A]"));
	}

	@Test
	void nothingStaysBehindWhenThePluginStops() {
		server.getPluginManager().disablePlugin(plugin);

		assertNull(permission(steve));
		assertFalse(steve.hasPermission("a.b"));
		assertEquals("Steve", steve.getDisplayName());
	}

	@Test
	void theTeamComesBackIfAnotherPluginRemovesIt() {
		team("Admin").unregister();

		console("mp rl");

		assertTrue(team("Admin").hasEntry("Steve"));
		assertEquals("[A]", team("Admin").getPrefix());
	}

	@Test
	void reloadingThePermissionsOfTheServerTakesNothingAway() {
		server.getPluginManager().callEvent(new ServerCommandEvent(server.getConsoleSender(), "reload permissions"));
		server.getPluginManager().removePermission(permission(steve)); // This is what the server does

		settle();

		assertNotNull(permission(steve));
		assertTrue(steve.hasPermission("a.b"));
	}

	@Test
	void changesByHandCountAfterAReload() throws IOException {
		Files.write(plugin.getDataFolder().toPath().resolve("players/Steve/permissions.yml"), List.of("by.hand"));

		assertTrue(answer("mp rl").contains("Plugin was reloaded!"));

		assertTrue(steve.hasPermission("by.hand"));
	}

	@Test
	void theConfigIsReadAgainAfterAReload() throws IOException {
		Path config = plugin.getDataFolder().toPath().resolve("config.yml");
		Files.writeString(config, Files.readString(config).replace("Prefix-Space: false", "Prefix-Space: true"));

		console("mp rl");

		assertTrue(steve.getDisplayName().startsWith("[A] "), steve.getDisplayName());
	}

	@Test
	void onlyOneReloadRunsAtTheSameTime() {
		server.dispatchCommand(server.getConsoleSender(), "mp rl");

		assertTrue(answer("mp rl").contains("still running"));

		assertTrue(answer("mp rl").contains("Plugin was reloaded!"));
	}
}
