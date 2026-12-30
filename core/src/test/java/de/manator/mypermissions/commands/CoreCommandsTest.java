package de.manator.mypermissions.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.platform.CommandSource;
import de.manator.mypermissions.platform.TestPlatform;
import de.manator.mypermissions.text.ChatColor;

/**
 * The commands on a platform without a menu. Everything else is tested in the module spigot.
 */
class CoreCommandsTest {

	private static final class Source implements CommandSource {
		private final boolean player;
		private final List<String> messages = new ArrayList<>();

		private Source(boolean player) {
			this.player = player;
		}

		@Override
		public boolean isPlayer() {
			return player;
		}

		@Override
		public void sendMessage(String message) {
			messages.add(ChatColor.stripColor(message));
		}
	}

	@TempDir
	Path folder;

	private TestPlatform platform;
	private MyPermissions core;
	private GroupCMD group;
	private Permissions permissions;
	private MP mp;

	@BeforeEach
	void start() {
		platform = new TestPlatform(folder.toFile());
		core = new MyPermissions(platform);
		core.start();
		core.playerConnected(platform.addPlayer("Steve"));
		group = new GroupCMD(core, null);
		permissions = new Permissions(core);
		mp = new MP(core);
	}

	private static List<String> run(SubCommands command, String line) {
		Source console = new Source(false);
		command.run(console, line.split(" "));
		return console.messages;
	}

	@Test
	void groupsCanBeManaged() {
		assertEquals(List.of("The group Vip was created!"), run(group, "create Vip"));
		assertEquals(List.of("The permission test.fly was added to the group Vip!"), run(group, "add Vip test.fly"));
		assertEquals(List.of("Added Steve to the group Vip!"), run(group, "addplayer steve vip"));
		assertEquals(List.of("Vip"), core.getGroups("Steve").stream().map(Group::getName).toList());
		assertEquals(List.of("The group Vip was deleted!"), run(group, "delete Vip"));
		assertEquals(List.of("Vip"), platform.removedGroups);
	}

	@Test
	void theMenuIsOnlyOfferedIfItExists() {
		assertTrue(run(group, "config Vip").getFirst().startsWith("/group config doesn't exist!"));
		assertFalse(group.complete(new String[] { "" }).contains("config"));

		run(group, "create Vip");
		List<String> opened = new ArrayList<>();
		GroupCMD withMenu = new GroupCMD(core, (player, g) -> opened.add(g.getName()));
		assertEquals(List.of("Only players can open the menu!"), run(withMenu, "config Vip"));
		withMenu.run(new Source(true), new String[] { "config", "Vip" });
		assertEquals(List.of("Vip"), opened);
	}

	/** Its place depends on the kind of server */
	@Test
	void theMigrationNamesTheFolderOfTheServer() {
		core.getConfigFile().setRankDecisive(false);
		Source console = new Source(false);

		mp.run(console, new String[] { "migrate" });
		platform.runTasks();

		assertTrue(console.messages.stream().anyMatch(line -> line.contains("the folder " + folder + " ")), console.messages::toString);
	}

	@Test
	void onlyPlayersSeeThePrefixOfThePlugin() {
		Source player = new Source(true);
		permissions.run(player, new String[] { "add", "Steve", "test.fly" });
		assertEquals(List.of("[MyPermissions] The permission test.fly was given to the player Steve!"), player.messages);
	}

	@Test
	void permissionsOfThePlatformAreSuggested() {
		assertEquals(List.of("test.fly"), permissions.complete(new String[] { "add", "Steve", "t" }));
	}

	@Test
	void checkKnowsContainedPermissions() {
		platform.players.getFirst().online = false;
		run(permissions, "add Steve test.all");
		assertEquals(List.of("Steve has the permission test.fly.", "- The player has test.all, which contains it (decides)"),
				run(mp, "check Steve test.fly"));
	}

	@Test
	void theHelpListsTheCommandsOfThePlatform() {
		List<String> help = run(mp, "help");
		assertEquals("/mp - The main command", help.getFirst());
		assertFalse(String.join("\n", help).contains("Essentials"));
	}
}
