package de.manator.mypermissions.commands;

import de.manator.mypermissions.players.PlayerData;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.ChatColor;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.CommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
		assertTrue(answer("group add Unknown a.b").contains("There is no group Unknown!"));
		assertTrue(answer("group setsuffix Admin x").contains("was set to x"));
		assertTrue(answer("group getsuffix Admin").contains("is: x"));
		assertTrue(answer("group deletesuffix Admin").contains("was deleted!"));
		assertTrue(answer("group addplayer Nobody Admin").contains("The player Nobody doesn't exist"));
		assertTrue(answer("group delete Admin").contains("The group Admin was deleted!"));
		assertTrue(answer("group delete Admin").contains("There is no group Admin!"));
	}

	/** Every wrong input needs an answer that tells what is wrong */
	@ParameterizedTest
	@CsvSource(delimiterString = "=>", textBlock = """
			group creat X                    => /group creat doesn't exist! Did you mean /group create <group> [group to copy]?
			group nonsense                   => /group nonsense doesn't exist! Use /group help for a list of all commands.
			group addplayer Steve            => Usage: /group addplayer <player> <group> [duration]
			group create A B C               => Usage: /group create <group> [group to copy]
			group add Admn a.b               => There is no group Admn! Did you mean Admin?
			group create New Nothing         => There is no group Nothing!
			group add Admin a.b              => The group Admin already has the permission a.b!
			group remove Admin x             => The group Admin doesn't have the permission x!
			group negate Admin c.d           => The permission c.d is already negated for the group Admin!
			group removenegation Admin x     => The permission x isn't negated for the group Admin!
			group addplayer Steve Admin      => Steve is already in the group Admin!
			group removeplayer Steve Empty   => Steve isn't in the group Empty!
			group setrank Admin high         => high is not a whole number!
			group setrank Admin 99999999999  => 99999999999 is not a whole number!
			group setop Admin ture           => ture is not possible here, use true or false!
			group setprefix Admin " "        => The prefix can't be empty!
			group getprefix Admin            => The group Admin has no prefix!
			group getplayers Empty           => The group Empty has no players.
			group getgroups Alex             => The player Alex is in no group.
			permissions add Nobody a.b       => The player Nobody doesn't exist or was never on this server!
			permissions add Steve p.q        => The player Steve already has the permission p.q!
			permissions remove Steve x       => The player Steve doesn't have the permission x directly, it can still come from a group!
			permissions negate Steve n.m     => The player Steve already has the negated permission n.m!
			permissions removenegation Steve x => The permission x isn't negated for the player Steve!
			permissions add Steve            => Usage: /permissions add <player> <permission> [duration]
			excludefromdefault Steve         => Usage: /excludefromdefault <player> <true|false>
			excludefromdefault Steve maybe   => maybe is not possible here, use true or false!
			group addplayer Alex Admin 5     => 5 is not a duration! Use for example 30m, 12h, 30d or 1d12h.
			group addplayer Alex Admin 0d    => 0d is not a duration! Use for example 30m, 12h, 30d or 1d12h.
			group addplayer Alex Admin 1dx2h => 1dx2h is not a duration! Use for example 30m, 12h, 30d or 1d12h.
			mp setprefixspace                => Usage: /mp setprefixspace <true|false>
			mp setnamecolor Steve &l         => The color code must be a valid minecraft color code, for example &b!
			""", quoteCharacter = '\'')
	void explainsMistakes(String command, String expected) {
		server.addPlayer("Steve");
		server.addPlayer("Alex");
		for (String setup : List.of("group create Admin", "group create Empty", "group add Admin a.b", "group negate Admin c.d",
				"group addplayer Steve Admin", "permissions add Steve p.q", "permissions negate Steve n.m")) {
			console(setup);
		}

		assertEquals(expected, answer(command).trim());
	}

	@Test
	void playersAndGroupsAreFoundInUpperAndLowerCase() {
		server.addPlayer("Steve");
		console("group create Admin");

		assertTrue(answer("GROUP ADDPLAYER steve ADMIN").contains("Added Steve to the group Admin!"));
		assertTrue(answer("permissions add STEVE a.b").contains("to the player Steve!"));

		assertEquals(List.of("Admin"), plugin.getPlayerHandler().getGroups("Steve"));
		assertEquals(List.of("Steve"), complete("group addplayer st"));
	}

	@Test
	void prefixesCanContainSpaces() {
		console("group create Admin");

		console("group setprefix Admin &c[The Admin]");
		assertEquals(ChatColor.RED + "[The Admin]", plugin.getGroupHandler().getGroup("Admin").getPrefix());

		console("group setprefix Admin \"&c[Admin] \"");
		assertEquals(ChatColor.RED + "[Admin] ", plugin.getGroupHandler().getGroup("Admin").getPrefix());
	}

	@Test
	void warnsIfAChangeHasNoEffect() {
		server.addPlayer("Steve");
		console("group create Admin");
		console("group negate Admin a.b");
		console("permissions negate Steve a.b");

		assertTrue(answer("group add Admin a.b").contains("Use /group removenegation Admin a.b"));
		assertTrue(answer("permissions add Steve a.b").contains("Use /permissions removenegation Steve a.b"));

		console("group setdefault Admin");
		assertTrue(answer("group removeplayer Steve Admin").contains("Use /excludefromdefault Steve true"));
	}

	@Test
	void commandsWithoutArgumentsShowTheHelp() {
		assertTrue(answer("group").contains("/group addplayer <player> <group> [duration] - "));
		assertEquals(answer("group"), answer("group help"));
		assertTrue(answer("mp").contains("/mp reload - "));
		assertTrue(answer("permissions help").contains("/permissions add <player> <permission> [duration] - "));
		assertTrue(answer("excludefromdefault").contains("/excludefromdefault <player> <true|false> - "));
	}

	/** The website and the README have to contain every command */
	@Test
	void allCommandsAreDocumented() throws IOException {
		String readme = Files.readString(Path.of("README.md")).replace("\\|", "|");
		String website = Files.readString(Path.of("website/mypermissions.json"));

		for (String name : plugin.getCommands()) {
			SubCommands command = (SubCommands) plugin.getCommand(name).getExecutor();
			for (String usage : command.getUsages()) {
				String subCommand = usage.split(" ")[0];
				assertTrue(readme.contains(("/" + name + " " + subCommand)), "README: /" + name + " " + usage);
				assertTrue(website.contains("\"command\": \"" + subCommand), "Website: /" + name + " " + usage);
			}
		}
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

		assertEquals(List.of("setprefix"), complete("group setpre"));
		assertEquals(List.of("Admin"), complete("group delete A"));
		assertEquals(List.of("Steve"), complete("group addplayer S"));
		assertEquals(List.of("setprefixspace"), complete("mp setp"));
		assertEquals(List.of("true"), complete("mp setprefixspace t"));
		assertEquals(List.of("Steve"), complete("excludefromdefault S"));
		assertEquals(List.of("mypermissions.admin"), complete("group add Admin mypermissions."));
		assertEquals(List.of("mypermissions.admin"), complete("permissions negate Steve MYPERM"));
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

	@Test
	void deletingAGroupRemovesItsPlayers() throws IOException {
		PlayerMock steve = server.addPlayer("Steve");
		server.addPlayer("Alex");
		for (String command : List.of("group create Admin", "group create Vip", "group addplayer Steve Admin 30d", "group addplayer Steve Vip",
				"group addplayer Alex Admin", "permissions add Steve c.d")) {
			console(command);
		}

		assertTrue(answer("group delete Admin").contains("Players who lost the group: 2"));
		server.getScheduler().waitAsyncTasksFinished();

		assertEquals(List.of("Vip"), plugin.getPlayerHandler().getGroups("Steve"));
		assertEquals(List.of(), plugin.getPlayerHandler().getGroups("Alex"));
		assertEquals(List.of("Vip"), Files.readAllLines(plugin.getDataFolder().toPath().resolve("players/Steve/groups.yml")));
		assertTrue(answer("group create admin").contains("The group admin was created!"));
		console("group add admin a.b");
		assertFalse(steve.hasPermission("a.b"));
		assertTrue(steve.hasPermission("c.d"));
		assertFalse(answer("group delete admin").contains("lost the group"));
	}

	/** Until version 2.0.0, players stayed in deleted groups */
	@Test
	void aNewGroupWaitsUntilNobodyBelongsToTheDeletedOne() {
		server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		Group admin = plugin.getGroupHandler().getGroup("Admin");
		plugin.getGroupHandler().deleteGroup(admin);

		assertTrue(answer("group create admin").contains("1 players still belong to a deleted group with this name."));
		assertNull(plugin.getGroupHandler().getGroup("Admin"));
		server.getScheduler().waitAsyncTasksFinished();

		assertTrue(answer("group create admin").contains("The group admin was created!"));
		assertFalse(plugin.getPlayerHandler().isInGroup("Steve", admin));
	}

	@Test
	void playersOfAnExistingGroupAreNotRemoved() {
		server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");

		assertFalse(plugin.removeFormerPlayers("Admin"));

		assertEquals(List.of("Admin"), plugin.getPlayerHandler().getGroups("Steve"));
	}

	@Test
	void playersThatCannotBeSavedKeepTheNameOfTheGroupBlocked() throws IOException {
		server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		Files.createDirectory(plugin.getDataFolder().toPath().resolve("players/Steve/groups.yml.tmp")); // Blocks every change
		plugin.getGroupHandler().deleteGroup(plugin.getGroupHandler().getGroup("Admin"));

		assertFalse(plugin.removeFormerPlayers("Admin"));

		assertTrue(answer("group create Admin").contains("still belong"));
		server.getScheduler().waitAsyncTasksFinished();
	}

	@Test
	void everythingThatWasGivenCanBeTakenAwayAgain() {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group addplayer Steve Admin");
		console("group add Admin a.b");
		console("group setprefix Admin [A]");
		console("group setsuffix Admin [S]");
		console("group create Base");
		console("group setparent Admin Base");
		console("permissions add Steve c.d");
		console("permissions negate Steve e.f");

		assertTrue(answer("group remove Admin a.b").contains("was removed from the group Admin!"));
		assertTrue(answer("group remove Admin a.b").contains("doesn't have the permission a.b!"));
		assertFalse(steve.hasPermission("a.b"));
		assertTrue(answer("group deleteprefix Admin").contains("The prefix of the group Admin was deleted!"));
		assertTrue(answer("group getprefix Admin").contains("The group Admin has no prefix!"));
		assertTrue(answer("group getsuffix Admin").contains("[S]"));
		assertTrue(answer("group removeparent Admin").contains("no longer inherits"));
		assertTrue(answer("group removeparent Admin").contains("doesn't inherit from another group!"));
		assertTrue(answer("permissions remove Steve c.d").contains("was removed from the player Steve!"));
		assertTrue(answer("permissions remove Steve c.d").contains("doesn't have the permission c.d directly"));
		assertTrue(answer("permissions removenegation Steve e.f").contains("is no longer negated for the player Steve!"));
		assertTrue(answer("permissions removenegation Steve e.f").contains("isn't negated for the player Steve!"));
		assertEquals(PlayerData.EMPTY.permissions(), plugin.getPlayerHandler().getPermissions("Steve"));
	}
}
