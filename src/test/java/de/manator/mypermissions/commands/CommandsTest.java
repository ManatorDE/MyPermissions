package de.manator.mypermissions.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.bukkit.ChatColor;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.groups.Group;

class CommandsTest extends PluginTest {

	@Test
	void playersWithoutPermissionCanNotUseTheCommands() {
		PlayerMock steve = server.addPlayer("Steve");

		steve.performCommand("group create Hacker");
		steve.performCommand("permissions add Steve mypermissions.admin");

		assertNull(plugin.getGroupHandler().getGroup("Hacker"));
		assertFalse(steve.hasPermission("mypermissions.admin"));
	}

	@Test
	void adminsCanUseTheCommandsInGame() {
		PlayerMock steve = server.addPlayer("Steve");
		console("permissions add Steve mypermissions.admin");

		steve.performCommand("group create Admin");
		steve.performCommand("group setprefix Admin &c[Admin]");
		steve.performCommand("group setrank Admin 7");
		steve.performCommand("group setop Admin true");
		steve.performCommand("group addplayer Steve Admin");
		steve.performCommand("mp setnamecolor Steve &b");
		settle();

		Group admin = plugin.getGroupHandler().getGroup("Admin");
		assertEquals(ChatColor.RED + "[Admin]", admin.getPrefix());
		assertEquals(7, admin.getRank());
		assertTrue(steve.isOp());
		assertEquals(ChatColor.AQUA, plugin.getPlayerHandler().getPlayerNameColor("Steve"));
		assertTrue(steve.getDisplayName().contains(ChatColor.AQUA + "Steve"));
	}

	@Test
	void consoleCommandsReportSuccessAndFailure() {
		assertTrue(answer("group create Admin").contains("The group Admin was created!"));
		assertTrue(answer("group create Admin").contains("The group already exists!"));
		assertTrue(answer("group create ../evil").contains("may only contain letters"));
		assertTrue(answer("group add Admin a.b").contains("The permission a.b was added to the group Admin!"));
		assertTrue(answer("group add Unknown a.b").contains("Adding the permission failed!"));
		assertTrue(answer("group setsuffix Admin x").contains("was set to x"));
		assertTrue(answer("group getsuffix Admin").contains("is: x"));
		assertTrue(answer("group deletesuffix Admin").contains("was deleted!"));
		assertTrue(answer("group addplayer Nobody Admin").contains("Adding the player failed!"));
		assertTrue(answer("group delete Admin").contains("The group Admin was deleted!"));
		assertTrue(answer("group delete Admin").contains("The group doesn't exists!"));
	}

	@Test
	void consoleListsPlayersAndGroups() {
		server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");

		assertTrue(answer("group getplayers Admin").contains("-Steve"));
		assertTrue(answer("group getgroups Steve").contains("-Admin"));
	}

	@Test
	void helpListsAllCommands() {
		String help = answer("mp help");

		for (String command : List.of("/mp", "/group", "/permissions", "/excludefromdefault")) {
			assertTrue(help.contains(command + " - "), command);
		}
	}

	@Test
	void reloadReadsTheFilesAgain() {
		console("group create Admin");
		Group before = plugin.getGroupHandler().getGroup("Admin");
		before.setRank(99); // only in memory

		console("mp rl");

		assertEquals(0, plugin.getGroupHandler().getGroup("Admin").getRank());
	}

	@Test
	void completesCommandsGroupsAndPlayers() {
		server.addPlayer("Steve");
		console("group create Admin");

		assertEquals(List.of("setprefix"), complete("group setp"));
		assertEquals(List.of("Admin"), complete("group delete A"));
		assertEquals(List.of("Steve"), complete("group addplayer S"));
		assertEquals(List.of("setprefixspace"), complete("mp setp"));
		assertEquals(List.of("true"), complete("mp setprefixspace t"));
		assertEquals(List.of("Steve"), complete("excludefromdefault S"));
	}

	private List<String> complete(String command) {
		return server.getCommandTabComplete(server.getConsoleSender(), command);
	}
}
