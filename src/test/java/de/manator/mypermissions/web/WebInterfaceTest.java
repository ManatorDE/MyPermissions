package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.ChatColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.io.FileHandler;
import de.manator.mypermissions.players.PlayerData.Kind;

/**
 * Sends real HTTP requests to the web interface
 */
class WebInterfaceTest extends PluginTest {

	private HttpClient client;
	private String config;
	private String url;
	private String cookie;

	@BeforeEach
	void startWebInterface() throws IOException {
		int port;
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		config = """
				Web-Username: marc
				Web-Password: secret
				Webserver-Port: %d
				Webserver-Enabled: true
				""".formatted(port);
		restartWithConfig(config);
		url = "http://127.0.0.1:" + port;
		client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	}

	@AfterEach
	void closeClient() {
		client.close();
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		if (cookie != null) {
			request.header("Cookie", cookie);
		}
		return client.send(request.timeout(Duration.ofSeconds(10)).build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> get(String path) throws Exception {
		return send(HttpRequest.newBuilder(URI.create(url + path)));
	}

	/** Sends a form. The fields are given as name, value, name, value... */
	private HttpResponse<String> post(String path, String... fields) throws Exception {
		StringBuilder body = new StringBuilder();
		for (int i = 0; i < fields.length; i += 2) {
			body.append(i == 0 ? "" : "&").append(fields[i]).append('=')
					.append(URLEncoder.encode(fields[i + 1], StandardCharsets.UTF_8));
		}
		return send(HttpRequest.newBuilder(URI.create(url + path))
				.header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
				.POST(BodyPublishers.ofString(body.toString())));
	}

	/** Sends a form that changes something, waits until the players are updated and opens the next page */
	private HttpResponse<String> change(String path, String... fields) throws Exception {
		HttpResponse<String> response = post(path, fields);
		settle();
		return follow(response);
	}

	private HttpResponse<String> follow(HttpResponse<String> response) throws Exception {
		assertEquals(303, response.statusCode());
		return get(response.headers().firstValue("Location").orElseThrow());
	}

	private static void assertNotice(String kind, String text, HttpResponse<String> response) {
		Matcher notice = Pattern.compile("<p class=\"notice (\\w+)\" role=\"\\w+\">([^<]*)</p>").matcher(response.body());
		assertTrue(notice.find(), "The page has no notice");
		assertEquals(kind, notice.group(1));
		assertTrue(notice.group(2).contains(text), notice.group(2));
	}

	private void login() throws Exception {
		HttpResponse<String> response = post("/login", "username", "marc", "password", "secret");
		assertEquals(303, response.statusCode());
		assertEquals("/", response.headers().firstValue("Location").orElseThrow());
		cookie = response.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
	}

	@ParameterizedTest
	@ValueSource(strings = { "/", "/groups", "/groups/Admin", "/players", "/manage", "/create-group", "/unknown" })
	void pagesNeedALogin(String path) throws Exception {
		assertLoginRequired(get(path));

		cookie = "loggedin=true"; // was enough up to 1.3.6
		assertLoginRequired(get(path));

		cookie = "mypermissions_session=true";
		assertLoginRequired(get(path));
	}

	@Test
	void changesNeedALogin() throws Exception {
		console("group create Admin");

		assertLoginRequired(post("/create-group", "new-group-name", "Hacker"));
		assertLoginRequired(post("/groups/Admin/settings", "group-op", "on"));
		assertLoginRequired(post("/groups/Admin/delete"));

		assertNull(plugin.getGroupHandler().getGroup("Hacker"));
		assertFalse(plugin.getGroupHandler().getGroup("Admin").isOp());
	}

	private void assertLoginRequired(HttpResponse<String> response) {
		assertEquals(303, response.statusCode());
		assertEquals("/login", response.headers().firstValue("Location").orElseThrow());
	}

	@Test
	void wrongCredentialsAreRefused() throws Exception {
		for (String[] login : List.of(new String[] { "marc", "wrong" }, new String[] { "wrong", "secret" }, new String[] { "", "" })) {
			HttpResponse<String> response = post("/login", "username", login[0], "password", login[1]);

			assertEquals(200, response.statusCode());
			assertTrue(response.headers().firstValue("Set-Cookie").isEmpty());
			assertTrue(response.body().contains("action=\"/login\""));
			assertNotice("error", "is wrong", response);
		}
	}

	@Test
	void passwordsCannotBeGuessed() throws Exception {
		for (int i = 0; i < LoginThrottle.ATTEMPTS; i++) {
			assertEquals(200, post("/login", "username", "marc", "password", "wrong" + i).statusCode());
		}

		HttpResponse<String> response = post("/login", "username", "marc", "password", "secret");

		assertEquals(429, response.statusCode());
		assertNotice("error", "Try again in a minute", response);
	}

	/** Tries a wrong password like a reverse proxy that adds its client to what the client sent */
	private int guessThroughProxy(String client, String madeUp) throws Exception {
		return send(HttpRequest.newBuilder(URI.create(url + "/login")).header("X-Forwarded-For", madeUp).header("X-Forwarded-For", client)
				.header("Content-Type", "application/x-www-form-urlencoded").POST(BodyPublishers.ofString("username=marc&password=wrong"))).statusCode();
	}

	@Test
	void usersBehindATrustedProxyDoNotLockOutEachOther() throws Exception {
		restartWithConfig(config + "Web-Trusted-Proxies: 127.0.0.1\n");
		for (int i = 0; i < LoginThrottle.ATTEMPTS; i++) {
			assertEquals(200, guessThroughProxy("192.0.2.1", "192.0.2.10" + i));
		}

		assertEquals(429, guessThroughProxy("192.0.2.1", "192.0.2.109"));
		assertEquals(200, guessThroughProxy("192.0.2.2", "192.0.2.1"));
	}

	@Test
	void unknownProxiesCannotGetAroundTheLimit() throws Exception {
		for (int i = 0; i < LoginThrottle.ATTEMPTS; i++) {
			assertEquals(200, guessThroughProxy("192.0.2." + i, "192.0.2.100"));
		}

		assertEquals(429, guessThroughProxy("192.0.2.99", "192.0.2.100"));
	}

	@Test
	void aNewGroupDoesNotGetThePlayersOfADeletedOne() throws Exception {
		server.addPlayer("Steve");
		login();
		change("/create-group", "new-group-name", "Admin");
		change("/groups/Admin/add-player", "player-name", "Steve");
		Group admin = plugin.getGroupHandler().getGroup("Admin");
		plugin.getGroupHandler().deleteGroup(admin); // Without its players, like before version 2.0.0

		assertNotice("error", "try again in a moment", change("/create-group", "new-group-name", "Admin"));
		server.getScheduler().waitAsyncTasksFinished();

		assertNotice("success", "Group Admin created.", change("/create-group", "new-group-name", "Admin"));
		assertFalse(plugin.getPlayerHandler().isInGroup("Steve", admin));
	}

	@Test
	void loggingOutEndsTheSession() throws Exception {
		login();

		HttpResponse<String> response = post("/logout");

		assertTrue(response.headers().firstValue("Set-Cookie").orElseThrow().contains("Max-Age=0"));
		assertLoginRequired(get("/"));
	}

	@Test
	void usingThePagesExtendsTheSession() throws Exception {
		login();

		assertTrue(get("/groups").headers().firstValue("Set-Cookie").orElseThrow().startsWith(cookie + "; Path=/; Max-Age=1800"));
	}

	@Test
	void theSessionCookieIsProtected() throws Exception {
		String header = post("/login", "username", "marc", "password", "secret").headers().firstValue("Set-Cookie").orElseThrow();

		assertTrue(header.contains("HttpOnly"));
		assertTrue(header.contains("SameSite=Strict"));
		assertTrue(header.contains("Max-Age=1800"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/", "/groups", "/groups/Admin", "/players", "/players/Steve", "/manage", "/create-group", "/groups/" })
	void allPagesAreCompleteAfterLogin(String path) throws Exception {
		server.addPlayer("Steve");
		console("group create Admin");
		login();

		HttpResponse<String> response = get(path);

		assertEquals(200, response.statusCode());
		assertTrue(response.body().contains("</html>"));
		assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
	}

	@Test
	void unknownPagesAreNotFound() throws Exception {
		login();

		assertEquals(404, get("/groups/Missing").statusCode());
		assertEquals(404, get("/players/Missing").statusCode());
		assertEquals(404, get("/unknown").statusCode());
		assertEquals(404, post("/groups/Missing/settings").statusCode());
		assertEquals(404, post("/players/Missing/permissions").statusCode());
	}

	/** The login page needs them */
	@Test
	void assetsArePublic() throws Exception {
		Matcher links = Pattern.compile("(?:href|src)=\"(/assets/[^\"]+)\"").matcher(get("/login").body());
		int count = 0;
		while (links.find()) {
			assertEquals(200, get(links.group(1)).statusCode(), links.group(1));
			count++;
		}
		assertTrue(count >= 4);

		assertEquals("image/png", get("/assets/logo.png").headers().firstValue("Content-Type").orElseThrow());
		assertEquals("font/woff2", get("/assets/fonts/monocraft.woff2").headers().firstValue("Content-Type").orElseThrow());
	}

	@Test
	void unchangedAssetsAreNotSentAgain() throws Exception {
		String etag = get("/assets/style.css").headers().firstValue("ETag").orElseThrow();

		HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(url + "/assets/style.css")).header("If-None-Match", etag)
				.header("Accept-Encoding", "gzip"));

		assertEquals(304, response.statusCode());
		assertEquals("", response.body());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/assets/", "/assets/../layout.html", "/assets/%2e%2e/layout.html", "/assets/../../plugin.yml", "/layout.html" })
	void otherFilesOfThePluginArePrivate(String path) throws Exception {
		assertLoginRequired(get(path));
	}

	@Test
	void pagesOnlyLoadOwnScripts() throws Exception {
		String policy = get("/login").headers().firstValue("Content-Security-Policy").orElseThrow();

		assertTrue(policy.contains("default-src 'none'"));
		assertTrue(policy.contains("script-src 'self';"));
	}

	@Test
	void groupChangesAreSavedAndApplied() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		login();

		change("/create-group", "new-group-name", "Admin", "new-group-super", "");
		change("/groups/Admin/settings", "group-op", "on", "group-default", "on", "group-prefix", "[A] ", "group-suffix", "", "group-rank", "4");
		change("/groups/Admin/permissions", "allowed", "a.b\r\n\r\n c.d \r\na.b", "denied", "e.f");
		change("/groups/Admin/add-player", "player-name", "Steve");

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

		change("/groups/Admin/remove-player", "player-name", "Steve");
		assertFalse(steve.isOp());
		assertFalse(steve.hasPermission("a.b"));

		change("/groups/Admin/add-player", "player-name", "Steve");
		assertNotice("success", "Group Admin deleted", change("/groups/Admin/delete"));
		server.getScheduler().waitAsyncTasksFinished();
		assertEquals(List.of(), plugin.getPlayerHandler().getGroups("Steve"));
		assertNull(plugin.getGroupHandler().getGroup("Admin"));
	}

	@Test
	void playerChangesAreSavedAndApplied() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		login();

		change("/players/Steve/permissions", "allowed", "a.b\nc.d", "denied", "c.d");
		change("/players/Steve/settings", "name-color", "c", "exclude", "on");

		assertTrue(steve.hasPermission("a.b"));
		assertFalse(steve.hasPermission("c.d"));
		assertEquals(ChatColor.RED, plugin.getPlayerHandler().getPlayerNameColor("Steve"));
		assertTrue(plugin.getPlayerHandler().isExcluded("Steve"));
	}

	@Test
	void pluginSettingsAreSaved() throws Exception {
		login();

		change("/settings", "prefix-space", "on");

		assertTrue(plugin.getConfigFile().isPrefixSpaceEnabled());
		assertFalse(plugin.getConfigFile().isSuffixSpaceEnabled());
		assertNotice("success", "reloaded", reload());
	}

	@Test
	void unsafeGroupNamesAreRefused() throws Exception {
		login();

		assertNotice("error", "can only contain", follow(post("/create-group", "new-group-name", "../evil")));
		assertNotice("success", "Good created", follow(post("/create-group", "new-group-name", "Good")));
		assertNotice("error", "already a group", follow(post("/create-group", "new-group-name", "good")));

		assertNotNull(plugin.getGroupHandler().getGroup("Good"));
		assertEquals(1, plugin.getGroupHandler().getGroups().size());
	}

	@Test
	void markupInValuesIsEscaped() throws Exception {
		console("group create Admin");
		login();

		HttpResponse<String> response = change("/groups/Admin/settings", "group-prefix", "\"><script>alert(1)</script>", "group-rank", "0");

		assertFalse(response.body().contains("<script>alert(1)"));
		assertTrue(response.body().contains("&lt;script&gt;alert(1)"));
	}

	@Test
	void noticesAreShownOnce() throws Exception {
		login();

		assertNotice("success", "Settings saved", change("/settings"));
		assertFalse(get("/manage").body().contains("class=\"notice"));
	}

	@Test
	void mistakesInTheFilesAreShown() throws Exception {
		console("group create Admin");
		Files.writeString(plugin.getDataFolder().toPath().resolve("groups/Admin/data.yml"), "Name: Admin\nRank: high\n");
		login();

		assertNotice("error", "Admin", reload());
		assertNotNull(plugin.getGroupHandler().getGroup("Admin"));
	}

	@Test
	void brokenFormsChangeNothing() throws Exception {
		console("group create Admin");
		console("group add Admin a.b");
		login();

		assertNotice("error", "not a whole number", change("/groups/Admin/settings", "group-op", "on", "group-rank", "high"));
		assertNotice("error", "could not be saved", change("/groups/Admin/permissions", "allowed", ""));
		assertNotice("error", "There is no player Nobody", change("/groups/Admin/add-player", "player-name", "Nobody"));
		assertNotice("error", "is not in the group", change("/groups/Admin/remove-player", "player-name", "Nobody"));
		server.addPlayer("Steve");
		assertNotice("error", "name color", change("/players/Steve/settings", "name-color", "zz"));
		assertNotice("error", "doesn&#39;t exist", change("/players/Steve/add-group", "group", "Missing"));

		Group admin = plugin.getGroupHandler().getGroup("Admin");
		assertFalse(admin.isOp());
		assertEquals(List.of("a.b"), plugin.getGroupHandler().getPermissions(admin));
	}

	@Test
	void colorsAreTypedWithAnAmpersand() throws Exception {
		console("group create Admin");
		login();

		HttpResponse<String> response = change("/groups/Admin/settings", "group-prefix", "&c[A & B]", "group-rank", "25");

		assertEquals("\u00a7c[A & B]", plugin.getGroupHandler().getGroup("Admin").getPrefix());
		assertEquals(25, plugin.getGroupHandler().getGroup("Admin").getRank());
		assertTrue(response.body().contains("value=\"&amp;c[A &amp; B]\""));
	}

	@Test
	void theKnownPermissionsAreListed() throws Exception {
		server.addPlayer("Steve");
		assertLoginRequired(get("/api/permissions"));
		login();

		HttpResponse<String> response = get("/api/permissions");

		assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
		assertTrue(response.body().contains("\"mypermissions.admin\":"));
		assertFalse(response.body().contains("mypermissions.player."), "internal permissions must not be listed");
	}

	@Test
	void groupsOfAPlayerAreShownAndChanged() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group add Admin a.b");
		login();

		HttpResponse<String> response = change("/players/Steve/add-group", "group", "Admin");

		assertNotice("success", "Steve is now in the group Admin", response);
		assertTrue(response.body().contains("href=\"/groups/Admin\""));
		assertTrue(steve.hasPermission("a.b"));
		assertNotice("error", "already in the group", change("/groups/Admin/add-player", "player-name", "STEVE"));

		assertNotice("success", "no longer", change("/players/Steve/remove-group", "group", "Admin"));
		assertFalse(steve.hasPermission("a.b"));
	}

	@Test
	void removingFromTheDefaultGroupTellsAboutTheNextLogin() throws Exception {
		console("group create Player");
		console("group setdefault Player");
		server.addPlayer("Steve");
		login();

		assertNotice("success", "next login", change("/players/Steve/remove-group", "group", "Player"));
	}

	@Test
	void manyPlayersAreSplitIntoPagesAndCanBeSearched() throws Exception {
		console("group create Admin");
		for (int i = 100; i < 220; i++) {
			plugin.getPlayerHandler().addPlayer("Player" + i);
		}
		plugin.getPlayerHandler().addGroup(plugin.getGroupHandler().getGroup("Admin"), "Player150");
		login();

		String first = get("/players").body();
		assertTrue(first.contains("Page 1 of 3") && first.contains("Player149") && !first.contains("Player150"));
		String last = get("/players?q=PLAYER&page=99").body();
		assertTrue(last.contains("Page 3 of 3") && last.contains("Player219") && !last.contains("Player199"));
		String found = get("/players?q=19&group=").body();
		assertTrue(found.contains("12 players") && found.contains("Player119") && !found.contains("Player120"));
		String members = get("/players?group=Admin").body();
		assertTrue(members.contains("1 player<") && members.contains("Player150"));
		assertTrue(get("/players?q=%22%3E%3Cb%3E").body().contains("No player matches"));
		assertFalse(get("/players?q=%22%3E%3Cb%3E").body().contains("\"><b>"));
	}

	@Test
	void playersAreSuggested() throws Exception {
		server.addPlayer("Steve");
		server.addPlayer("Alex");
		assertLoginRequired(get("/api/players?q=st"));
		login();

		assertEquals("[\"Steve\"]", get("/api/players?q=sT").body());
	}

	@Test
	void groupsInheritFromEachOther() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		for (String command : List.of("group create Player", "group create Builder", "group create Other", "group add Player a.b",
				"group setprefix Player &a[P]", "group addplayer Steve Builder")) {
			console(command);
		}
		login();

		HttpResponse<String> response = change("/groups/Builder/parent", "parent", "Player");

		assertNotice("success", "Builder now inherits from Player", response);
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(response.body().contains("Also has the permissions of Player"));
		assertTrue(response.body().contains("1 allowed, 0 denied"));
		assertTrue(response.body().contains("placeholder=\"&amp;a[P]\""), "the inherited prefix is not shown");
		assertTrue(response.body().contains("prefix=\"\u00a7a[P]\""), "the preview misses the inherited prefix");

		String parent = get("/groups/Player").body();
		assertTrue(parent.contains("Passed on to Builder."));
		assertTrue(parent.contains("lose what they inherit from it: Builder."));
		assertTrue(parent.contains("<option value=\"Other\""));
		assertFalse(parent.contains("<option value=\"Builder\""), "a circle must not be offered");
		assertNotice("error", "Builder already inherits from Player", change("/groups/Player/parent", "parent", "Builder"));
		assertNotice("error", "Missing doesn&#39;t exist", change("/groups/Builder/parent", "parent", "Missing"));
		assertEquals("Player", plugin.getGroupHandler().getGroup("Builder").getParent().getName());

		assertNotice("success", "no longer inherits", change("/groups/Builder/parent", "parent", ""));
		assertFalse(steve.hasPermission("a.b"));
	}

	@Test
	void groupsAreGivenForSomeTime() throws Exception {
		server.addPlayer("Steve");
		console("group create Vip");
		login();

		assertNotice("error", "soon is not a duration", change("/groups/Vip/add-player", "player-name", "Steve", "duration", "soon"));
		assertFalse(plugin.getPlayerHandler().isInGroup("Steve", plugin.getGroupHandler().getGroup("Vip")));

		assertNotice("success", "left)", change("/groups/Vip/add-player", "player-name", "Steve", "duration", "30d"));
		assertEquals(30, daysLeft(Kind.GROUP, "Vip"));
		for (String page : List.of("/groups/Vip", "/players/Steve")) {
			assertTrue(Pattern.compile("<p class=\"hint\">until [^<]+ left</p>").matcher(get(page).body()).find(), page);
		}

		change("/players/Steve/add-group", "group", "Vip", "duration", "1d");
		assertEquals(31, daysLeft(Kind.GROUP, "Vip"));

		HttpResponse<String> response = change("/players/Steve/add-group", "group", "Vip", "duration", "");
		assertNotice("success", "Steve is now in the group Vip.", response);
		assertNull(plugin.getPlayerHandler().getData("Steve").getExpiry(Kind.GROUP, "Vip"));
		assertFalse(response.body().contains("<option value=\"Vip\""));
		assertNotice("error", "without an end", change("/players/Steve/add-group", "group", "Vip", "duration", "1d"));
	}

	private long daysLeft(Kind kind, String value) {
		Instant end = plugin.getPlayerHandler().getData("Steve").getExpiry(kind, value);
		return Math.round(Duration.between(Instant.now(), end).toMinutes() / 1440.0);
	}

	@Test
	void permissionsAreGivenForSomeTime() throws Exception {
		PlayerMock steve = server.addPlayer("Steve");
		login();

		HttpResponse<String> response = change("/players/Steve/add-permission", "permission", "a.b", "effect", "allow", "permission-duration", "2d");

		assertNotice("success", "a.b is now allowed for Steve (until", response);
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(response.body().contains("name=\"allowed-temporary\" value=\"a.b\""));
		change("/players/Steve/permissions", "allowed", "a.b\nc.d", "allowed-temporary", "a.b", "denied", "");
		assertEquals(2, daysLeft(Kind.PERMISSION, "a.b"));

		assertNotice("success", "denied for Steve", change("/players/Steve/add-permission", "permission", "c.d", "effect", "deny", "permission-duration", "1h"));
		assertFalse(steve.hasPermission("c.d"));
		assertNotice("error", "without an end", change("/players/Steve/add-permission", "permission", "c.d", "effect", "allow"));
		change("/players/Steve/add-permission", "permission", "a.b", "effect", "deny");
		assertNotice("success", "also denied", change("/players/Steve/add-permission", "permission", "a.b", "effect", "allow"));
		assertNotice("error", "without spaces", change("/players/Steve/add-permission", "permission", "a b"));
	}

	/** Somebody can open the page before a permission ends and save it afterwards */
	@Test
	void savingAnOldPageDoesNotGiveEndedPermissionsBack() throws Exception {
		server.addPlayer("Steve");
		login();

		change("/players/Steve/permissions", "allowed", "ended.one\nc.d", "allowed-temporary", "ended.one",
				"denied", "ended.two", "denied-temporary", "ended.two");

		assertEquals(List.of("c.d"), plugin.getPlayerHandler().getPermissions("Steve"));
		assertEquals(List.of(), plugin.getPlayerHandler().getNegatedPermissions("Steve"));
	}

	@Test
	void aNewDefaultGroupAddsOnlinePlayersOnce() throws Exception {
		server.addPlayer("Steve");
		console("group create Player");
		login();
		Group player = plugin.getGroupHandler().getGroup("Player");

		change("/groups/Player/settings", "group-default", "on", "group-rank", "0");
		assertTrue(plugin.getPlayerHandler().isInGroup("Steve", player));

		change("/groups/Player/remove-player", "player-name", "Steve");
		change("/groups/Player/settings", "group-default", "on", "group-rank", "1");
		assertFalse(plugin.getPlayerHandler().isInGroup("Steve", player), "saving other settings must not add the player again");
	}

	@Test
	void permissionsAreSuggested() throws Exception {
		login();

		String found = get("/api/permissions?q=PERMISSIONS.adm").body();

		assertTrue(found.startsWith("{\"mypermissions.admin\":"), found);
		assertEquals("{}", get("/api/permissions?q=nothing.like.this").body());
	}

	@Test
	void anUnreachableDatabaseIsExplained() throws Exception {
		restartWithConfig(config + "Storage: database\nDatabase-Host: 127.0.0.1:1\nDatabase-Name: test\nDatabase-User: test\nDatabase-Password: \n");
		assertLoginRequired(get("/groups"));
		login();

		for (String path : List.of("/", "/groups", "/api/players?q=a")) {
			HttpResponse<String> response = get(path);
			assertEquals(503, response.statusCode());
			assertEquals("5", response.headers().firstValue("Refresh").orElseThrow());
			assertNotice("error", "database can&#39;t be used", response);
		}
		assertEquals("/", post("/create-group", "new-group-name", "Admin").headers().firstValue("Location").orElseThrow());
		assertEquals("/login", post("/logout").headers().firstValue("Location").orElseThrow());
	}

	/** Sends a request with a length that doesn't have to be true and returns the first line of the answer */
	private String sendLength(String path, long length) throws IOException {
		URI address = URI.create(url);
		try (Socket socket = new Socket(address.getHost(), address.getPort())) {
			socket.setSoTimeout(3000);
			String cookies = cookie == null ? "" : "Cookie: " + cookie + "\r\n";
			socket.getOutputStream().write(("POST " + path + " HTTP/1.1\r\nHost: localhost\r\n" + cookies
					+ "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
		}
	}

	@Test
	void hugeRequestsAreRefusedBeforeTheyAreRead() throws Exception {
		assertTrue(sendLength("/login", 100_000).contains("413"));
		login();
		assertTrue(sendLength("/settings", 1_000_000_000_000L).contains("413"));
		assertEquals(200, get("/groups").statusCode());
	}

	@Test
	void formsThatAreNotReadDoNotDisturbTheNextRequest() throws Exception {
		login();
		assertEquals(303, post("/login", "username", "marc", "password", "secret").statusCode());
		assertEquals(200, get("/groups").statusCode());

		assertEquals(303, post("/logout", "some", "value").statusCode());
		assertLoginRequired(get("/groups"));
	}

	@Test
	void tooManyConnectionsAreRefused() throws Exception {
		URI address = URI.create(url);
		List<Socket> sockets = new ArrayList<>();
		try {
			for (int i = 0; i < 150; i++) {
				sockets.add(new Socket(address.getHost(), address.getPort()));
			}
			Socket last = sockets.getLast();
			last.setSoTimeout(2000);
			assertEquals(-1, last.getInputStream().read());
		} finally {
			for (Socket socket : sockets) {
				socket.close();
			}
		}
	}

	@Test
	void changesThatCannotBeSavedAreReported() throws Exception {
		console("group create Admin");
		login();
		Files.createDirectory(plugin.getDataFolder().toPath().resolve("groups/Admin/data.yml.tmp")); // Blocks every change

		assertNotice("error", "could not be saved", change("/groups/Admin/settings", "group-rank", "5"));
		assertEquals(0, plugin.getGroupHandler().getGroup("Admin").getRank());
	}

	@Test
	void reloadingRemovesTheTeamsOfMissingGroups() throws Exception {
		console("group create Admin");
		server.addPlayer("Steve");
		console("group addplayer Steve Admin");
		assertNotNull(server.getScoreboardManager().getMainScoreboard().getTeam("Admin"));
		login();
		FileHandler.removeRecursive(new File(plugin.getDataFolder(), "groups/Admin"));

		assertNotice("success", "reloaded", reload());
		settle();
		assertNull(server.getScoreboardManager().getMainScoreboard().getTeam("Admin"));
	}

	/** The answer waits for the main thread, which is the one of the test */
	private HttpResponse<String> reload() throws Exception {
		var response = client.sendAsync(HttpRequest.newBuilder(URI.create(url + "/settings/reload")).header("Cookie", cookie)
				.timeout(Duration.ofSeconds(10)).POST(BodyPublishers.noBody()).build(), BodyHandlers.ofString());
		while (!response.isDone()) {
			server.getScheduler().performOneTick();
			Thread.sleep(5);
		}
		return follow(response.get());
	}
}
