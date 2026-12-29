package de.manator.mypermissions.web;

import static de.manator.mypermissions.web.WebClient.assertLoginRequired;
import static de.manator.mypermissions.web.WebClient.assertNotice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.GroupCMD;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.io.FileHandler;
import de.manator.mypermissions.platform.CommandSource;
import de.manator.mypermissions.platform.TestPlatform;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.text.ChatColor;

/**
 * Uses the web interface on a simulated server
 */
class WebInterfaceTest {

	@TempDir
	Path folder;

	private TestPlatform platform;
	private MyPermissions core;
	private WebServerHTTPD server;
	private WebClient web;

	@BeforeEach
	void start() throws IOException {
		platform = new TestPlatform(folder.toFile());
		web = new WebClient(this::settle);
		restart(web.config);
	}

	@AfterEach
	void stop() {
		web.close();
		server.stop();
		core.stop();
	}

	/** Replaces the config.yml and starts everything again */
	private void restart(String config) throws IOException {
		if (server != null) {
			server.stop();
			core.stop();
		}
		Files.writeString(folder.resolve("config.yml"), config);
		core = new MyPermissions(platform);
		core.start();
		server = new WebServerHTTPD(core, web.port);
	}

	private void settle() {
		platform.runTasks();
		assertFalse(core.isReloading());
	}

	/** Adds a player that is online */
	private void addPlayer(String name) {
		assertTrue(core.playerConnected(platform.addPlayer(name)));
	}

	/** Runs /group in the console */
	private void console(String command) {
		assertTrue(command.startsWith("group "), command);
		new GroupCMD(core, null).run(new CommandSource() {
			@Override
			public boolean isPlayer() {
				return false;
			}

			@Override
			public void sendMessage(String message) {
				assertFalse(message.startsWith(ChatColor.RED.toString()), message);
			}
		}, command.substring("group ".length()).split(" "));
		settle();
	}

	@ParameterizedTest
	@ValueSource(strings = { "/", "/groups", "/groups/Admin", "/players", "/manage", "/create-group", "/unknown" })
	void pagesNeedALogin(String path) throws Exception {
		assertLoginRequired(web.get(path));

		web.cookie = "loggedin=true"; // was enough up to 1.3.6
		assertLoginRequired(web.get(path));

		web.cookie = "mypermissions_session=true";
		assertLoginRequired(web.get(path));
	}

	@Test
	void changesNeedALogin() throws Exception {
		console("group create Admin");

		assertLoginRequired(web.post("/create-group", "new-group-name", "Hacker"));
		assertLoginRequired(web.post("/groups/Admin/settings", "group-op", "on"));
		assertLoginRequired(web.post("/groups/Admin/delete"));

		assertNull(core.getGroupHandler().getGroup("Hacker"));
		assertFalse(core.getGroupHandler().getGroup("Admin").isOp());
	}

	@Test
	void wrongCredentialsAreRefused() throws Exception {
		for (String[] login : List.of(new String[] { "marc", "wrong" }, new String[] { "wrong", "secret" }, new String[] { "", "" })) {
			HttpResponse<String> response = web.post("/login", "username", login[0], "password", login[1]);

			assertEquals(200, response.statusCode());
			assertTrue(response.headers().firstValue("Set-Cookie").isEmpty());
			assertTrue(response.body().contains("action=\"/login\""));
			assertNotice("error", "is wrong", response);
		}
	}

	@Test
	void passwordsCannotBeGuessed() throws Exception {
		for (int i = 0; i < LoginThrottle.ATTEMPTS; i++) {
			assertEquals(200, web.post("/login", "username", "marc", "password", "wrong" + i).statusCode());
		}

		HttpResponse<String> response = web.post("/login", "username", "marc", "password", "secret");

		assertEquals(429, response.statusCode());
		assertNotice("error", "Try again in a minute", response);
	}

	@Test
	void loggingOutEndsTheSession() throws Exception {
		web.login();

		HttpResponse<String> response = web.post("/logout");

		assertTrue(response.headers().firstValue("Set-Cookie").orElseThrow().contains("Max-Age=0"));
		assertLoginRequired(web.get("/"));
	}

	@Test
	void usingThePagesExtendsTheSession() throws Exception {
		web.login();

		assertTrue(web.get("/groups").headers().firstValue("Set-Cookie").orElseThrow().startsWith(web.cookie + "; Path=/; Max-Age=1800"));
	}

	@Test
	void theSessionCookieIsProtected() throws Exception {
		String header = web.post("/login", "username", "marc", "password", "secret").headers().firstValue("Set-Cookie").orElseThrow();

		assertTrue(header.contains("HttpOnly"));
		assertTrue(header.contains("SameSite=Strict"));
		assertTrue(header.contains("Max-Age=1800"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/", "/groups", "/groups/Admin", "/players", "/players/Steve", "/manage", "/create-group", "/groups/" })
	void allPagesAreCompleteAfterLogin(String path) throws Exception {
		addPlayer("Steve");
		console("group create Admin");
		web.login();

		HttpResponse<String> response = web.get(path);

		assertEquals(200, response.statusCode());
		assertTrue(response.body().contains("</html>"));
		assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
	}

	@Test
	void unknownPagesAreNotFound() throws Exception {
		web.login();

		assertEquals(404, web.get("/groups/Missing").statusCode());
		assertEquals(404, web.get("/players/Missing").statusCode());
		assertEquals(404, web.get("/unknown").statusCode());
		assertEquals(404, web.post("/groups/Missing/settings").statusCode());
		assertEquals(404, web.post("/players/Missing/permissions").statusCode());
	}

	/** The login page needs them */
	@Test
	void assetsArePublic() throws Exception {
		Matcher links = Pattern.compile("(?:href|src)=\"(/assets/[^\"]+)\"").matcher(web.get("/login").body());
		int count = 0;
		while (links.find()) {
			assertEquals(200, web.get(links.group(1)).statusCode(), links.group(1));
			count++;
		}
		assertTrue(count >= 4);

		assertEquals("image/png", web.get("/assets/logo.png").headers().firstValue("Content-Type").orElseThrow());
		assertEquals("font/woff2", web.get("/assets/fonts/monocraft.woff2").headers().firstValue("Content-Type").orElseThrow());
	}

	@Test
	void unchangedAssetsAreNotSentAgain() throws Exception {
		String etag = web.get("/assets/style.css").headers().firstValue("ETag").orElseThrow();

		HttpResponse<String> response = web.send(HttpRequest.newBuilder(URI.create(web.url + "/assets/style.css")).header("If-None-Match", etag)
				.header("Accept-Encoding", "gzip"));

		assertEquals(304, response.statusCode());
		assertEquals("", response.body());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/assets/", "/assets/../layout.html", "/assets/%2e%2e/layout.html", "/assets/../../plugin.yml", "/layout.html" })
	void otherFilesOfThePluginArePrivate(String path) throws Exception {
		assertLoginRequired(web.get(path));
	}

	@Test
	void pagesOnlyLoadOwnScripts() throws Exception {
		String policy = web.get("/login").headers().firstValue("Content-Security-Policy").orElseThrow();

		assertTrue(policy.contains("default-src 'none'"));
		assertTrue(policy.contains("script-src 'self';"));
	}

	@Test
	void pluginSettingsAreSaved() throws Exception {
		web.login();

		web.change("/settings", "prefix-space", "on");

		assertTrue(core.getConfigFile().isPrefixSpaceEnabled());
		assertFalse(core.getConfigFile().isSuffixSpaceEnabled());
		assertNotice("success", "reloaded", web.reload(platform::runTasks));
	}

	@Test
	void unsafeGroupNamesAreRefused() throws Exception {
		web.login();

		assertNotice("error", "can only contain", web.follow(web.post("/create-group", "new-group-name", "../evil")));
		assertNotice("success", "Good created", web.follow(web.post("/create-group", "new-group-name", "Good")));
		assertNotice("error", "already a group", web.follow(web.post("/create-group", "new-group-name", "good")));

		assertNotNull(core.getGroupHandler().getGroup("Good"));
		assertEquals(1, core.getGroupHandler().getGroups().size());
	}

	@Test
	void markupInValuesIsEscaped() throws Exception {
		console("group create Admin");
		web.login();

		HttpResponse<String> response = web.change("/groups/Admin/settings", "group-prefix", "\"><script>alert(1)</script>", "group-rank", "0");

		assertFalse(response.body().contains("<script>alert(1)"));
		assertTrue(response.body().contains("&lt;script&gt;alert(1)"));
	}

	@Test
	void noticesAreShownOnce() throws Exception {
		web.login();

		assertNotice("success", "Settings saved", web.change("/settings"));
		assertFalse(web.get("/manage").body().contains("class=\"notice"));
	}

	@Test
	void mistakesInTheFilesAreShown() throws Exception {
		console("group create Admin");
		Files.writeString(folder.resolve("groups/Admin/data.yml"), "Name: Admin\nRank: high\n");
		web.login();

		assertNotice("error", "Admin", web.reload(platform::runTasks));
		assertNotNull(core.getGroupHandler().getGroup("Admin"));
	}

	@Test
	void brokenFormsChangeNothing() throws Exception {
		console("group create Admin");
		console("group add Admin a.b");
		web.login();

		assertNotice("error", "not a whole number", web.change("/groups/Admin/settings", "group-op", "on", "group-rank", "high"));
		assertNotice("error", "could not be saved", web.change("/groups/Admin/permissions", "allowed", ""));
		assertNotice("error", "There is no player Nobody", web.change("/groups/Admin/add-player", "player-name", "Nobody"));
		assertNotice("error", "is not in the group", web.change("/groups/Admin/remove-player", "player-name", "Nobody"));
		addPlayer("Steve");
		assertNotice("error", "name color", web.change("/players/Steve/settings", "name-color", "zz"));
		assertNotice("error", "doesn&#39;t exist", web.change("/players/Steve/add-group", "group", "Missing"));

		Group admin = core.getGroupHandler().getGroup("Admin");
		assertFalse(admin.isOp());
		assertEquals(List.of("a.b"), core.getGroupHandler().getPermissions(admin));
	}

	@Test
	void colorsAreTypedWithAnAmpersand() throws Exception {
		console("group create Admin");
		web.login();

		HttpResponse<String> response = web.change("/groups/Admin/settings", "group-prefix", "&c[A & B]", "group-rank", "25");

		assertEquals("\u00a7c[A & B]", core.getGroupHandler().getGroup("Admin").getPrefix());
		assertEquals(25, core.getGroupHandler().getGroup("Admin").getRank());
		assertTrue(response.body().contains("value=\"&amp;c[A &amp; B]\""));
	}

	@Test
	void removingFromTheDefaultGroupTellsAboutTheNextLogin() throws Exception {
		console("group create Player");
		console("group setdefault Player");
		addPlayer("Steve");
		web.login();

		assertNotice("success", "next login", web.change("/players/Steve/remove-group", "group", "Player"));
	}

	@Test
	void manyPlayersAreSplitIntoPagesAndCanBeSearched() throws Exception {
		console("group create Admin");
		for (int i = 100; i < 220; i++) {
			core.getPlayerHandler().addPlayer("Player" + i);
		}
		core.getPlayerHandler().addGroup(core.getGroupHandler().getGroup("Admin"), "Player150");
		web.login();

		String first = web.get("/players").body();
		assertTrue(first.contains("Page 1 of 3") && first.contains("Player149") && !first.contains("Player150"));
		String last = web.get("/players?q=PLAYER&page=99").body();
		assertTrue(last.contains("Page 3 of 3") && last.contains("Player219") && !last.contains("Player199"));
		String found = web.get("/players?q=19&group=").body();
		assertTrue(found.contains("12 players") && found.contains("Player119") && !found.contains("Player120"));
		String members = web.get("/players?group=Admin").body();
		assertTrue(members.contains("1 player<") && members.contains("Player150"));
		assertTrue(web.get("/players?q=%22%3E%3Cb%3E").body().contains("No player matches"));
		assertFalse(web.get("/players?q=%22%3E%3Cb%3E").body().contains("\"><b>"));
	}

	@Test
	void playersAreSuggested() throws Exception {
		addPlayer("Steve");
		addPlayer("Alex");
		assertLoginRequired(web.get("/api/players?q=st"));
		web.login();

		assertEquals("[\"Steve\"]", web.get("/api/players?q=sT").body());
	}

	@Test
	void groupsAreGivenForSomeTime() throws Exception {
		addPlayer("Steve");
		console("group create Vip");
		web.login();

		assertNotice("error", "soon is not a duration", web.change("/groups/Vip/add-player", "player-name", "Steve", "duration", "soon"));
		assertFalse(core.getPlayerHandler().isInGroup("Steve", core.getGroupHandler().getGroup("Vip")));

		assertNotice("success", "left)", web.change("/groups/Vip/add-player", "player-name", "Steve", "duration", "30d"));
		assertEquals(30, daysLeft(Kind.GROUP, "Vip"));
		for (String page : List.of("/groups/Vip", "/players/Steve")) {
			assertTrue(Pattern.compile("<p class=\"hint\">until [^<]+ left</p>").matcher(web.get(page).body()).find(), page);
		}

		web.change("/players/Steve/add-group", "group", "Vip", "duration", "1d");
		assertEquals(31, daysLeft(Kind.GROUP, "Vip"));

		HttpResponse<String> response = web.change("/players/Steve/add-group", "group", "Vip", "duration", "");
		assertNotice("success", "Steve is now in the group Vip.", response);
		assertNull(core.getPlayerHandler().getData("Steve").getExpiry(Kind.GROUP, "Vip"));
		assertFalse(response.body().contains("<option value=\"Vip\""));
		assertNotice("error", "without an end", web.change("/players/Steve/add-group", "group", "Vip", "duration", "1d"));
	}

	private long daysLeft(Kind kind, String value) {
		Instant end = core.getPlayerHandler().getData("Steve").getExpiry(kind, value);
		return Math.round(Duration.between(Instant.now(), end).toMinutes() / 1440.0);
	}

	/** Somebody can open the page before a permission ends and save it afterwards */
	@Test
	void savingAnOldPageDoesNotGiveEndedPermissionsBack() throws Exception {
		addPlayer("Steve");
		web.login();

		web.change("/players/Steve/permissions", "allowed", "ended.one\nc.d", "allowed-temporary", "ended.one",
				"denied", "ended.two", "denied-temporary", "ended.two");

		assertEquals(List.of("c.d"), core.getPlayerHandler().getPermissions("Steve"));
		assertEquals(List.of(), core.getPlayerHandler().getNegatedPermissions("Steve"));
	}

	@Test
	void aNewDefaultGroupAddsOnlinePlayersOnce() throws Exception {
		addPlayer("Steve");
		console("group create Player");
		web.login();
		Group player = core.getGroupHandler().getGroup("Player");

		web.change("/groups/Player/settings", "group-default", "on", "group-rank", "0");
		assertTrue(core.getPlayerHandler().isInGroup("Steve", player));

		web.change("/groups/Player/remove-player", "player-name", "Steve");
		web.change("/groups/Player/settings", "group-default", "on", "group-rank", "1");
		assertFalse(core.getPlayerHandler().isInGroup("Steve", player), "saving other settings must not add the player again");
	}

	@Test
	void permissionsAreSuggested() throws Exception {
		platform.knownPermissions.put("mypermissions.admin", "Gives access to all the MyPermissions Commands");
		web.login();

		String found = web.get("/api/permissions?q=PERMISSIONS.adm").body();

		assertTrue(found.startsWith("{\"mypermissions.admin\":"), found);
		assertEquals("{}", web.get("/api/permissions?q=nothing.like.this").body());
	}

	@Test
	void anUnreachableDatabaseIsExplained() throws Exception {
		restart(web.config + "Storage: database\nDatabase-Host: 127.0.0.1:1\nDatabase-Name: test\nDatabase-User: test\nDatabase-Password: \n");
		assertLoginRequired(web.get("/groups"));
		web.login();

		for (String path : List.of("/", "/groups", "/api/players?q=a")) {
			HttpResponse<String> response = web.get(path);
			assertEquals(503, response.statusCode());
			assertEquals("5", response.headers().firstValue("Refresh").orElseThrow());
			assertNotice("error", "database can&#39;t be used", response);
		}
		assertEquals("/", web.post("/create-group", "new-group-name", "Admin").headers().firstValue("Location").orElseThrow());
		assertEquals("/login", web.post("/logout").headers().firstValue("Location").orElseThrow());
	}

	/** Sends a request with a length that doesn't have to be true and returns the first line of the answer */
	private String sendLength(String path, long length) throws IOException {
		URI address = URI.create(web.url);
		try (Socket socket = new Socket(address.getHost(), address.getPort())) {
			socket.setSoTimeout(3000);
			String cookies = web.cookie == null ? "" : "Cookie: " + web.cookie + "\r\n";
			socket.getOutputStream().write(("POST " + path + " HTTP/1.1\r\nHost: localhost\r\n" + cookies
					+ "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + length + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
		}
	}

	@Test
	void hugeRequestsAreRefusedBeforeTheyAreRead() throws Exception {
		assertTrue(sendLength("/login", 100_000).contains("413"));
		web.login();
		assertTrue(sendLength("/settings", 1_000_000_000_000L).contains("413"));
		assertEquals(200, web.get("/groups").statusCode());
	}

	@Test
	void formsThatAreNotReadDoNotDisturbTheNextRequest() throws Exception {
		web.login();
		assertEquals(303, web.post("/login", "username", "marc", "password", "secret").statusCode());
		assertEquals(200, web.get("/groups").statusCode());

		assertEquals(303, web.post("/logout", "some", "value").statusCode());
		assertLoginRequired(web.get("/groups"));
	}

	@Test
	void tooManyConnectionsAreRefused() throws Exception {
		URI address = URI.create(web.url);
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
		web.login();
		Files.createDirectory(folder.resolve("groups/Admin/data.yml.tmp")); // Blocks every change

		assertNotice("error", "could not be saved", web.change("/groups/Admin/settings", "group-rank", "5"));
		assertEquals(0, core.getGroupHandler().getGroup("Admin").getRank());
	}

	@Test
	void reloadingRemovesMissingGroups() throws Exception {
		console("group create Admin");
		web.login();
		FileHandler.removeRecursive(folder.resolve("groups/Admin").toFile());

		assertNotice("success", "reloaded", web.reload(platform::runTasks));
		assertEquals(List.of("Admin"), platform.removedGroups);
	}
}
