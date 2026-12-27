package de.manator.mypermissions.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.ChatColor;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

	@Test
	void completesTheThirdArgumentOfGroup() {
		server.addPlayer("Steve");
		console("group create Admin");
		console("group create Player");
		console("group add Admin essentials.fly");
		console("group add Admin minecraft.kick");
		console("group negate Admin essentials.ban");

		assertEquals(List.of("Admin", "Player"), sorted(complete("group addplayer Steve ")));
		assertEquals(List.of("Admin"), complete("group addplayer Steve A"));
		assertEquals(List.of("essentials.fly"), complete("group remove Admin ess"));
		assertEquals(List.of("essentials.ban"), complete("group removenegation Admin e"));
		assertEquals(List.of("true"), complete("group setop Admin t"));
		assertEquals(List.of("Admin"), complete("group setsuffix A"));
		assertEquals(List.of("<suffix>"), complete("group setsuffix Admin "));
	}

	@Test
	void theConsoleSetsNameColors() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");

		assertTrue(answer("mp setnamecolor Steve &b").contains("Name color was set to &b!"));
		assertEquals(ChatColor.AQUA, plugin.getPlayerHandler().getPlayerNameColor("Steve"));
		assertTrue(steve.getDisplayName().contains(ChatColor.AQUA + "Steve"));

		assertTrue(answer("mp setnamecolor Steve &x").contains("must be a valid minecraft color code"));
		assertTrue(answer("mp setnamecolor Nobody &b").contains("doesn't exist"));
		assertEquals(ChatColor.AQUA, plugin.getPlayerHandler().getPlayerNameColor("Steve"));
	}

	@Test
	void getDefaultWorksWithAndWithoutADefaultGroup() {
		assertTrue(answer("group getdefault").contains("There is no default group!"));

		console("group create Player");
		console("group setdefault Player");

		assertTrue(answer("group getdefault").contains("The default group is: Player"));
	}

	@Test
	void theMenuIsOnlyForPlayers() {
		console("group create Admin");

		assertTrue(answer("group config Admin").contains("Only players can open the menu!"));
	}

	/** RCON and command blocks have their own types of senders */
	@ParameterizedTest
	@ValueSource(classes = { RemoteConsoleCommandSender.class, BlockCommandSender.class })
	void allCommandsWorkForOtherSenders(Class<? extends CommandSender> type) {
		server.addPlayer("Steve");
		List<String> answers = new ArrayList<>();
		CommandSender sender = (CommandSender) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (proxy, method, args) -> {
			if (method.getName().equals("sendMessage") && args[0] instanceof String message) {
				answers.add(ChatColor.stripColor(message));
				return null;
			}
			return method.invoke(server.getConsoleSender(), args);
		});

		for (String command : List.of("group create Admin", "group addplayer Steve Admin", "permissions add Steve a.b",
				"mp setnamecolor Steve &b", "excludefromdefault Steve true")) {
			server.dispatchCommand(sender, command);
			settle();
		}

		assertEquals(5, answers.size(), answers.toString());
		assertEquals("The group Admin was created!", answers.getFirst());
		assertEquals(List.of("Admin"), plugin.getPlayerHandler().getGroups("Steve"));
		assertEquals(List.of("a.b"), plugin.getPlayerHandler().getPermissions("Steve"));
		assertEquals(ChatColor.AQUA, plugin.getPlayerHandler().getPlayerNameColor("Steve"));
		assertTrue(plugin.getPlayerHandler().isExcluded("Steve"));
	}

	private static List<String> sorted(List<String> list) {
		return list.stream().sorted().toList();
	}

	private List<String> complete(String command) {
		return server.getCommandTabComplete(server.getConsoleSender(), command);
	}
}
