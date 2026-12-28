package de.manator.mypermissions.web;

import java.nio.file.Files;
import java.nio.file.Path;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.commands.Permissions;
import de.manator.mypermissions.commands.SubCommands;
import de.manator.mypermissions.platform.CommandSource;
import de.manator.mypermissions.platform.TestPlatform;
import de.manator.mypermissions.text.ChatColor;

/**
 * Runs the web interface with example data on a simulated server, to look at it and for the browser
 * tests. Start it with "mvn test-compile exec:exec", then log in with admin and preview.
 */
public final class WebPreview {

	private static final int PLAYERS = 120;

	private WebPreview() {
	}

	public static void main(String[] args) throws Exception {
		int port = Integer.getInteger("port", 8080);
		Path folder = Files.createTempDirectory("mypermissions-preview");
		Files.writeString(folder.resolve("config.yml"), """
				Web-Username: admin
				Web-Password: preview
				Webserver-Port: %d
				Webserver-Enabled: true
				""".formatted(port));
		TestPlatform platform = new TestPlatform(folder.toFile());
		MyPermissions core = new MyPermissions(platform);
		core.start();
		createData(platform, core);

		new WebServerHTTPD(core, port);
		System.out.println("The preview runs on http://localhost:" + port + ", log in with admin and preview");

		// The simulated server has no clock of its own
		while (true) {
			platform.runTasks();
			Thread.sleep(50);
		}
	}

	private static void createData(TestPlatform platform, MyPermissions core) {
		platform.knownPermissions.put("mypermissions.admin", "Gives access to all the MyPermissions Commands");
		GroupCMD group = new GroupCMD(core, null);
		Permissions permissions = new Permissions(core);
		for (String command : new String[] { "create Player", "create Builder", "create Moderator",
				"create Admin", "setdefault Player", "setrank Builder 3", "setrank Moderator 7",
				"setrank Admin 10", "setprefix Builder &2Builder&8:&r", "setprefix Moderator &9[Mod]&r",
				"setprefix Admin &c&l[Admin]&r", "setsuffix Admin &6*", "setop Admin true",
				"add Player essentials.home", "add Player essentials.sethome", "add Player essentials.tpa",
				"add Builder worldedit.wand", "add Builder worldedit.region.set", "add Builder worldedit.history.undo",
				"add Builder essentials.gamemode", "negate Builder worldedit.region.delete", "setparent Builder Player",
				"setparent Moderator Builder", "create Vip", "setparent Vip Builder",
				"add Moderator essentials.kick", "add Moderator essentials.mute", "add Admin mypermissions.admin" }) {
			run(group, command);
		}
		for (String name : new String[] { "Steve", "Alex", "Notch_Fan", "Herobrine" }) {
			core.playerConnected(platform.addPlayer(name));
		}
		for (int i = 1; i <= PLAYERS; i++) {
			core.getPlayerHandler().addPlayer("Guest" + i);
		}
		run(group, "addplayer Steve Admin");
		run(group, "addplayer Alex Builder");
		run(group, "addplayer Alex Moderator");
		run(group, "addplayer Notch_Fan Vip 30d");
		run(permissions, "add Notch_Fan essentials.fly 12h");
		run(permissions, "add Notch_Fan essentials.hat");
		core.getPlayerHandler().setPlayerNameColor("Alex", ChatColor.AQUA);
	}

	/** Runs a command and stops the preview if it doesn't work */
	private static void run(SubCommands command, String line) {
		command.run(new CommandSource() {
			@Override
			public boolean isPlayer() {
				return false;
			}

			@Override
			public void sendMessage(String message) {
				if (message.startsWith(ChatColor.RED.toString())) {
					throw new IllegalStateException(line + ": " + message);
				}
			}
		}, line.split(" "));
	}
}
