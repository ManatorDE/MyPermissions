package de.manator.mypermissions.web;

import static de.manator.mypermissions.web.WebClient.assertLoginRequired;
import static de.manator.mypermissions.web.WebClient.assertNotice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.text.ChatColor;

/**
 * Checks that changes in the web interface reach the players on the server. The module web has the
 * other tests of it.
 */
class WebInterfacePluginTest extends PluginTest {

	private WebClient web;

	@BeforeEach
	void startWebInterface() throws IOException {
		web = new WebClient(this::settle);
		restartWithConfig(web.config);
	}

	@AfterEach
	void closeClient() {
		web.close();
	}

	@Test
	void groupChangesAreSavedAndApplied() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		web.login();

		web.change("/create-group", "new-group-name", "Admin", "new-group-super", "");
		web.change("/groups/Admin/settings", "group-op", "on", "group-default", "on", "group-prefix", "[A] ", "group-suffix", "", "group-rank", "4");
		web.change("/groups/Admin/permissions", "allowed", "a.b\r\n\r\n c.d \r\na.b", "denied", "e.f");
		web.change("/groups/Admin/add-player", "player-name", "Steve");

		assertTrue(steve.isOp());
		assertTrue(steve.hasPermission("a.b"));
		assertFalse(steve.hasPermission("e.f"));
		assertTrue(plugin.getGroupHandler().loadGroups()); // from the files
		Group admin = plugin.getGroupHandler().getGroup("Admin");
		assertEquals("[A] ", admin.getPrefix());
		assertNull(admin.getSuffix());
		assertEquals(4, admin.getRank());
		assertTrue(admin.isOp());
		assertEquals("Admin", plugin.getGroupHandler().getDefault().getName());
		assertEquals(List.of("a.b", "c.d"), plugin.getGroupHandler().getPermissions(admin));

		web.change("/groups/Admin/remove-player", "player-name", "Steve");
		assertFalse(steve.isOp());
		assertFalse(steve.hasPermission("a.b"));

		assertNotice("success", "Group Admin deleted", web.change("/groups/Admin/delete"));
		assertNull(plugin.getGroupHandler().getGroup("Admin"));
	}

	@Test
	void playerChangesAreSavedAndApplied() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		web.login();

		web.change("/players/Steve/permissions", "allowed", "a.b\nc.d", "denied", "c.d");
		web.change("/players/Steve/settings", "name-color", "c", "exclude", "on");

		assertTrue(steve.hasPermission("a.b"));
		assertFalse(steve.hasPermission("c.d"));
		assertEquals(ChatColor.RED, plugin.getPlayerHandler().getPlayerNameColor("Steve"));
		assertTrue(plugin.getPlayerHandler().isExcluded("Steve"));
	}

	@Test
	void theKnownPermissionsAreListed() throws Exception {
		server.addPlayer("Steve");
		assertLoginRequired(web.get("/api/permissions"));
		web.login();

		HttpResponse<String> response = web.get("/api/permissions");

		assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
		assertTrue(response.body().contains("\"mypermissions.admin\":"));
		assertFalse(response.body().contains("mypermissions.player."), "internal permissions must not be listed");
	}

	@Test
	void groupsOfAPlayerAreShownAndChanged() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group add Admin a.b");
		web.login();

		HttpResponse<String> response = web.change("/players/Steve/add-group", "group", "Admin");

		assertNotice("success", "Steve is now in the group Admin", response);
		assertTrue(response.body().contains("href=\"/groups/Admin\""));
		assertTrue(steve.hasPermission("a.b"));
		assertNotice("error", "already in the group", web.change("/groups/Admin/add-player", "player-name", "STEVE"));

		assertNotice("success", "no longer", web.change("/players/Steve/remove-group", "group", "Admin"));
		assertFalse(steve.hasPermission("a.b"));
	}

	@Test
	void groupsInheritFromEachOther() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		for (String command : List.of("group create Player", "group create Builder", "group create Other", "group add Player a.b",
				"group setprefix Player &a[P]", "group addplayer Steve Builder")) {
			console(command);
		}
		web.login();

		HttpResponse<String> response = web.change("/groups/Builder/parent", "parent", "Player");

		assertNotice("success", "Builder now inherits from Player", response);
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(response.body().contains("Also has the permissions of Player"));
		assertTrue(response.body().contains("1 allowed, 0 denied"));
		assertTrue(response.body().contains("placeholder=\"&amp;a[P]\""), "the inherited prefix is not shown");
		assertTrue(response.body().contains("prefix=\"\u00a7a[P]\""), "the preview misses the inherited prefix");

		String parent = web.get("/groups/Player").body();
		assertTrue(parent.contains("Passed on to Builder."));
		assertTrue(parent.contains("lose what they inherit from it: Builder."));
		assertTrue(parent.contains("<option value=\"Other\""));
		assertFalse(parent.contains("<option value=\"Builder\""), "a circle must not be offered");
		assertNotice("error", "Builder already inherits from Player", web.change("/groups/Player/parent", "parent", "Builder"));
		assertNotice("error", "Missing doesn&#39;t exist", web.change("/groups/Builder/parent", "parent", "Missing"));
		assertEquals("Player", plugin.getGroupHandler().getGroup("Builder").getParent().getName());

		assertNotice("success", "no longer inherits", web.change("/groups/Builder/parent", "parent", ""));
		assertFalse(steve.hasPermission("a.b"));
	}

	@Test
	void permissionsAreGivenForSomeTime() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		web.login();

		HttpResponse<String> response = web.change("/players/Steve/add-permission", "permission", "a.b", "effect", "allow", "permission-duration", "2d");

		assertNotice("success", "a.b is now allowed for Steve (until", response);
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(response.body().contains("name=\"allowed-temporary\" value=\"a.b\""));
		web.change("/players/Steve/permissions", "allowed", "a.b\nc.d", "allowed-temporary", "a.b", "denied", "");
		assertEquals(2, daysLeft(Kind.PERMISSION, "a.b"));

		assertNotice("success", "denied for Steve", web.change("/players/Steve/add-permission", "permission", "c.d", "effect", "deny", "permission-duration", "1h"));
		assertFalse(steve.hasPermission("c.d"));
		assertNotice("error", "without an end", web.change("/players/Steve/add-permission", "permission", "c.d", "effect", "allow"));
		web.change("/players/Steve/add-permission", "permission", "a.b", "effect", "deny");
		assertNotice("success", "also denied", web.change("/players/Steve/add-permission", "permission", "a.b", "effect", "allow"));
		assertNotice("error", "without spaces", web.change("/players/Steve/add-permission", "permission", "a b"));
	}

	private long daysLeft(Kind kind, String value) {
		Instant end = plugin.getPlayerHandler().getData("Steve").getExpiry(kind, value);
		return Math.round(Duration.between(Instant.now(), end).toMinutes() / 1440.0);
	}
}
