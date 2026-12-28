package de.manator.mypermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

import org.bukkit.scoreboard.Team;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.text.ChatColor;

/**
 * Checks what players may do and how they are shown after groups and players were changed
 */
class PlayerPermissionsTest extends PluginTest {

	@Test
	void newPlayersJoinTheDefaultGroup() {
		console("group create Player");
		console("group setdefault Player");
		console("group add Player essentials.home");

		PlayerMock steve = server.addPlayer("Steve");

		assertTrue(plugin.getPlayerHandler().getGroups("Steve").contains("Player"));
		assertTrue(steve.hasPermission("essentials.home"));
	}

	@Test
	void onlinePlayersGetANewDefaultGroupImmediately() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Player");
		console("group add Player essentials.home");

		console("group setdefault Player");

		assertTrue(steve.hasPermission("essentials.home"));
	}

	@Test
	void excludedPlayersDoNotJoinTheDefaultGroup() {
		PlayerMock steve = server.addPlayer("Steve");
		console("excludefromdefault Steve true");
		console("group create Player");
		console("group setdefault Player");
		assertFalse(plugin.getPlayerHandler().getGroups("Steve").contains("Player"));

		steve.disconnect();
		steve.reconnect();

		assertFalse(plugin.getPlayerHandler().getGroups("Steve").contains("Player"));
	}

	@Test
	void removedPermissionsStopWorkingWithoutReconnect() {
		PlayerMock steve = server.addPlayer("Steve");
		console("permissions add Steve a.b");
		assertTrue(steve.hasPermission("a.b"));

		console("permissions remove Steve a.b");

		assertFalse(steve.hasPermission("a.b"));
	}

	@Test
	void playerSettingsBeatGroupSettings() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group add Admin allowed.by.group");
		console("group negate Admin denied.by.group");
		assertTrue(steve.hasPermission("allowed.by.group"));
		assertFalse(steve.hasPermission("denied.by.group"));

		console("permissions negate Steve allowed.by.group");
		console("permissions add Steve denied.by.group");

		assertFalse(steve.hasPermission("allowed.by.group"));
		assertTrue(steve.hasPermission("denied.by.group"));
	}

	@Test
	void negationWinsInsideOfAGroup() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group add Admin a.b");
		console("group negate Admin a.b");

		assertFalse(steve.hasPermission("a.b"));

		console("group removenegation Admin a.b");
		assertTrue(steve.hasPermission("a.b"));
	}

	@Test
	void theHighestRankProvidesPrefixAndSuffix() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Player");
		console("group setprefix Player [P]");
		console("group create Admin");
		console("group setprefix Admin [A]");
		console("group setsuffix Admin [S]");
		console("group setrank Admin 10");
		console("group addplayer Steve Admin");
		console("group addplayer Steve Player");

		assertEquals("[A]Steve[S]", ChatColor.stripColor(steve.getDisplayName()));

		console("mp setprefixspace true");
		console("mp setsuffixspace true");
		assertEquals("[A] Steve [S]", ChatColor.stripColor(steve.getDisplayName()));

		Team team = server.getScoreboardManager().getMainScoreboard().getTeam("Admin");
		assertNotNull(team);
		assertTrue(team.hasEntry("Steve"));
		assertEquals("[A]", team.getPrefix());
		assertEquals("[S]", team.getSuffix());
	}

	@Test
	void groupsGiveAndTakeOp() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group setop Admin true");
		assertTrue(steve.isOp());

		console("group removeplayer Steve Admin");

		assertFalse(steve.isOp());
	}

	@Test
	void manualOpIsKeptWithoutAnOppedGroup() {
		PlayerMock steve = server.addPlayer("Steve");
		plugin.getPlayerHandler().setManualOp("Steve", true);
		steve.setOp(true);
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group setop Admin true");

		console("group setop Admin false");

		assertTrue(steve.isOp());
	}

	@Test
	void offlinePlayersLoseGroupOp() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group setop Admin true");
		steve.disconnect();
		assertTrue(isOperator("Steve"));

		console("group setop Admin false");

		assertFalse(isOperator("Steve"));
	}

	private boolean isOperator(String name) {
		return server.getOperators().stream().anyMatch(operator -> name.equals(operator.getName()));
	}

	@Test
	void deletingAGroupRemovesPermissionsAndTeam() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group add Admin a.b");
		console("group addplayer Steve Admin");
		assertTrue(steve.hasPermission("a.b"));

		console("group delete Admin");

		assertFalse(steve.hasPermission("a.b"));
		assertNull(server.getScoreboardManager().getMainScoreboard().getTeam("Admin"));
	}

	@Test
	void aMistakeInAGroupFileTakesNothingAway() throws IOException {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group add Admin a.b");
		console("group setop Admin true");
		Files.writeString(plugin.getDataFolder().toPath().resolve("groups/Admin/data.yml"), "Name: Admin\nRank: \n");

		String answer = answer("mp rl");

		assertTrue(answer.contains("were not reloaded"), answer);
		assertTrue(answer.contains("groups/Admin/data.yml: The rank is missing."), answer);
		assertTrue(steve.isOp());
		assertTrue(steve.hasPermission("a.b"));
	}

	@Test
	void playersOfABrokenGroupKeepOpAfterARestart() throws IOException {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group create Player");
		console("group addplayer Steve Admin");
		console("group setop Admin true");
		Files.writeString(plugin.getDataFolder().toPath().resolve("groups/Admin/data.yml"), "Name: Admin\nRank: \n");

		server.getPluginManager().disablePlugin(plugin);
		server.getPluginManager().enablePlugin(plugin);
		console("group setrank Player 1");

		assertTrue(plugin.isEnabled());
		assertTrue(steve.isOp());
	}

	@Test
	void aNewOwnerOfANameGetsNoRights() {
		PlayerMock steve = server.addPlayer("Steve");
		console("permissions add Steve a.b");
		steve.disconnect();

		PlayerMock stranger = new PlayerMock(server, "Steve", UUID.randomUUID());
		server.addPlayer(stranger);

		assertFalse(stranger.hasPermission("a.b"));
	}

	@Test
	void theUuidCheckCanBeTurnedOff() throws IOException {
		restartWithConfig("UUID-Check: false\n");
		PlayerMock steve = server.addPlayer("Steve");
		console("permissions add Steve a.b");
		steve.disconnect();

		PlayerMock again = new PlayerMock(server, "Steve", UUID.randomUUID());
		server.addPlayer(again);

		assertTrue(again.hasPermission("a.b"));
	}

	@Test
	void withUnusableFilesAPlayerGetsNothing() throws IOException {
		PlayerMock steve = server.addPlayer("Steve");
		console("permissions add Steve a.b");
		steve.disconnect();
		Files.createDirectories(plugin.getDataFolder().toPath().resolve("players/" + steve.getUniqueId() + "/x"));

		PlayerMock stranger = new PlayerMock(server, "Steve", UUID.randomUUID());
		server.addPlayer(stranger);
		console("mp rl");

		assertFalse(stranger.hasPermission("a.b"));
	}

	@Test
	void renamedOperatorsKeepTheirOpWhileOffline() {
		PlayerMock steve = server.addPlayer("Steve");
		server.dispatchCommand(server.getConsoleSender(), "op Steve");
		plugin.getPlayerHandler().setManualOp("Steve", true);
		steve.setOp(true);
		steve.disconnect();
		PlayerMock stranger = new PlayerMock(server, "Steve", UUID.randomUUID());
		server.addPlayer(stranger);

		console("mp rl");

		assertTrue(server.getOperators().stream().anyMatch(operator -> steve.getUniqueId().equals(operator.getUniqueId())));
		assertFalse(stranger.isOp());
	}
}
