package de.manator.mypermissions.web;

import java.nio.file.Files;
import java.nio.file.Path;

import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.Main;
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
		ServerMock server = MockBukkit.mock();
		server.setMaxPlayers(20);
		Main plugin = MockBukkit.load(Main.class);
		createData(server, plugin);

		server.getPluginManager().disablePlugin(plugin);
		Path config = plugin.getDataFolder().toPath().resolve("config.yml");
		Files.writeString(config, """
				Web-Username: admin
				Web-Password: preview
				Webserver-Port: %d
				Webserver-Enabled: true
				""".formatted(port));
		server.getPluginManager().enablePlugin(plugin);
		System.out.println("The preview runs on http://localhost:" + port + ", log in with admin and preview");

		// The simulated server has no clock of its own
		while (true) {
			server.getScheduler().performOneTick();
			Thread.sleep(50);
		}
	}

	private static void createData(ServerMock server, Main plugin) {
		for (String command : new String[] { "group create Player", "group create Builder", "group create Moderator",
				"group create Admin", "group setdefault Player", "group setrank Builder 3", "group setrank Moderator 7",
				"group setrank Admin 10", "group setprefix Builder &2Builder&8:&r", "group setprefix Moderator &9[Mod]&r",
				"group setprefix Admin &c&l[Admin]&r", "group setsuffix Admin &6*", "group setop Admin true",
				"group add Player essentials.home", "group add Player essentials.sethome", "group add Player essentials.tpa",
				"group add Builder worldedit.wand", "group add Builder worldedit.region.set", "group add Builder worldedit.history.undo",
				"group add Builder essentials.gamemode", "group negate Builder worldedit.region.delete", "group setparent Builder Player",
				"group setparent Moderator Builder", "group create Vip", "group setparent Vip Builder",
				"group add Moderator essentials.kick", "group add Moderator essentials.mute", "group add Admin mypermissions.admin" }) {
			server.dispatchCommand(server.getConsoleSender(), command);
		}
		for (String name : new String[] { "Steve", "Alex", "Notch_Fan", "Herobrine" }) {
			PlayerMock player = server.addPlayer(name);
			player.setPlayerListName(name);
		}
		for (int i = 1; i <= PLAYERS; i++) {
			plugin.getPlayerHandler().addPlayer("Guest" + i);
		}
		server.dispatchCommand(server.getConsoleSender(), "group addplayer Steve Admin");
		server.dispatchCommand(server.getConsoleSender(), "group addplayer Alex Builder");
		server.dispatchCommand(server.getConsoleSender(), "group addplayer Alex Moderator");
		server.dispatchCommand(server.getConsoleSender(), "group addplayer Notch_Fan Vip 30d");
		server.dispatchCommand(server.getConsoleSender(), "permissions add Notch_Fan essentials.fly 12h");
		server.dispatchCommand(server.getConsoleSender(), "permissions add Notch_Fan essentials.hat");
		plugin.getPlayerHandler().setPlayerNameColor("Alex", ChatColor.AQUA);
	}
}
