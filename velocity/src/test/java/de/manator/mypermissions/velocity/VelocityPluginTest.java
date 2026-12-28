package de.manator.mypermissions.velocity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.slf4j.Logger;

import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.permission.PermissionsSetupEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.permission.PermissionFunction;
import com.velocitypowered.api.permission.PermissionProvider;
import com.velocitypowered.api.permission.Tristate;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.Scheduler;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * The whole plugin on a simulated proxy. The tests in e2e use a real one.
 */
class VelocityPluginTest {

	private static final String SERVER = "velocity.command.server";
	private static final String GLIST = "velocity.command.glist";

	@TempDir
	Path folder;

	private final ProxyServer proxy = mock(ProxyServer.class, RETURNS_DEEP_STUBS);
	private final Logger log = mock(Logger.class);
	private final ConsoleCommandSource console = mock(ConsoleCommandSource.class);
	private final List<Player> online = new CopyOnWriteArrayList<>();
	private VelocityPlugin plugin;
	private SimpleCommand command;

	@BeforeEach
	void start() {
		when(proxy.getAllPlayers()).thenReturn(online);
		when(proxy.getScheduler().buildTask(any(), any(Runnable.class))).thenAnswer(call -> {
			Scheduler.TaskBuilder task = mock(Scheduler.TaskBuilder.class);
			when(task.schedule()).thenAnswer(start -> {
				new Thread(call.<Runnable>getArgument(1)).start();
				return null;
			});
			return task;
		});
		plugin = new VelocityPlugin(proxy, log, folder);
		plugin.onStart(new ProxyInitializeEvent());
		ArgumentCaptor<SimpleCommand> registered = ArgumentCaptor.forClass(SimpleCommand.class);
		verify(proxy.getCommandManager()).register(any(CommandMeta.class), registered.capture());
		command = registered.getValue();
	}

	@AfterEach
	void stop() {
		plugin.onStop(new ProxyShutdownEvent());
	}

	/** Answers like Velocity without a plugin for permissions */
	private static PermissionProvider velocityDefault() {
		return subject -> PermissionFunction.ALWAYS_UNDEFINED;
	}

	private Player connect(String name, UUID uuid) {
		Player player = mock(Player.class);
		when(player.getUsername()).thenReturn(name);
		when(player.getUniqueId()).thenReturn(uuid);
		when(player.isActive()).thenReturn(true);
		when(proxy.getPlayer(name)).thenReturn(Optional.of(player));
		when(proxy.getPlayer(uuid)).thenReturn(Optional.of(player));
		PermissionsSetupEvent setup = new PermissionsSetupEvent(player, velocityDefault());
		plugin.onPermissionsSetup(setup);
		PermissionFunction permissions = setup.createFunction(player);
		when(player.getPermissionValue(any())).thenAnswer(call -> permissions.getPermissionValue(call.getArgument(0)));
		when(player.hasPermission(any())).thenAnswer(call -> permissions.getPermissionValue(call.getArgument(0)).asBoolean());
		online.add(player);
		return player;
	}

	private Player connect(String name) {
		return connect(name, UUID.nameUUIDFromBytes(name.getBytes()));
	}

	private void disconnect(Player player) {
		online.remove(player);
		plugin.onDisconnect(new DisconnectEvent(player, DisconnectEvent.LoginStatus.SUCCESSFUL_LOGIN));
	}

	private static SimpleCommand.Invocation invocation(CommandSource source, String... args) {
		SimpleCommand.Invocation invocation = mock(SimpleCommand.Invocation.class);
		when(invocation.source()).thenReturn(source);
		when(invocation.arguments()).thenReturn(args);
		return invocation;
	}

	/** Runs /mpv in the console and returns everything that it answered since the start */
	private String run(String text) {
		command.execute(invocation(console, text.isEmpty() ? new String[0] : text.split(" ")));
		return answers(console);
	}

	private static String answers(CommandSource source) {
		ArgumentCaptor<Component> messages = ArgumentCaptor.forClass(Component.class);
		verify(source, timeout(5000).atLeastOnce()).sendMessage(messages.capture());
		List<String> lines = new ArrayList<>();
		messages.getAllValues().forEach(message -> lines.add(PlainTextComponentSerializer.plainText().serialize(message)));
		return String.join("\n", lines);
	}

	private static void eventually(BooleanSupplier check) throws InterruptedException {
		for (int i = 0; i < 100 && !check.getAsBoolean(); i++) {
			Thread.sleep(50);
		}
		assertTrue(check.getAsBoolean());
	}

	@Test
	void permissionsOfGroupsAllowAndDenyCommandsAtOnce() throws InterruptedException {
		Player steve = connect("Steve");
		assertEquals(Tristate.UNDEFINED, steve.getPermissionValue(GLIST));
		assertEquals(Tristate.UNDEFINED, steve.getPermissionValue(SERVER));

		run("group create Admin");
		run("group add Admin " + GLIST);
		run("group addplayer Steve Admin");
		eventually(() -> steve.getPermissionValue(GLIST) == Tristate.TRUE);
		run("group negate Admin " + SERVER);
		eventually(() -> steve.getPermissionValue(SERVER) == Tristate.FALSE);
		assertEquals(Tristate.TRUE, steve.getPermissionValue("Velocity.Command.GLIST"));

		run("permissions negate Steve " + GLIST);
		eventually(() -> steve.getPermissionValue(GLIST) == Tristate.FALSE);
	}

	@Test
	void savedPermissionsWorkDuringTheLogin() {
		run("group create Player");
		run("group add Player " + GLIST);
		run("group setdefault Player");

		assertEquals(Tristate.TRUE, connect("Steve").getPermissionValue(GLIST));
	}

	@Test
	void everythingElseIsDecidedByThePreviousProvider() {
		Player player = mock(Player.class);
		when(player.getUsername()).thenReturn("Steve");
		when(player.getUniqueId()).thenReturn(UUID.randomUUID());
		PermissionsSetupEvent event = new PermissionsSetupEvent(player, subject -> PermissionFunction.ALWAYS_TRUE);

		plugin.onPermissionsSetup(event);

		assertEquals(Tristate.TRUE, event.createFunction(player).getPermissionValue("other.plugin"));
	}

	@Test
	void theConsoleKeepsItsPermissions() {
		PermissionProvider before = velocityDefault();
		PermissionsSetupEvent event = new PermissionsSetupEvent(console, before);

		plugin.onPermissionsSetup(event);

		assertEquals(before, event.getProvider());
	}

	@Test
	void temporaryPermissionsEnd() throws InterruptedException {
		Player steve = connect("Steve");
		run("permissions add Steve " + GLIST + " 2s");
		eventually(() -> steve.getPermissionValue(GLIST) == Tristate.TRUE);

		eventually(() -> steve.getPermissionValue(GLIST) == Tristate.UNDEFINED);
	}

	@Test
	void aNewPlayerWithAnOldNameGetsNothing() {
		Player steve = connect("Steve", UUID.randomUUID());
		run("permissions add Steve " + GLIST);
		disconnect(steve);

		assertEquals(Tristate.UNDEFINED, connect("Steve", UUID.randomUUID()).getPermissionValue(GLIST));
	}

	private Player prepareSteve() {
		Player steve = connect("Steve");
		run("permissions add Steve " + GLIST);
		return steve;
	}

	@Test
	void theOldConnectionDoesntRemoveTheNewOne() {
		Player first = prepareSteve();
		Player second = connect("Steve");

		plugin.onDisconnect(new DisconnectEvent(first, DisconnectEvent.LoginStatus.CONFLICTING_LOGIN));

		assertTrue(login(second).getResult().isAllowed());
		assertFalse(login(first).getResult().isAllowed());
	}

	private LoginEvent login(Player player) {
		LoginEvent event = new LoginEvent(player);
		plugin.onLogin(event);
		return event;
	}

	@Test
	void nobodyJoinsBeforeThePermissionsAreLoaded() {
		Player player = mock(Player.class);
		VelocityPlugin stopped = new VelocityPlugin(proxy, log, folder.resolve("other"));
		PermissionsSetupEvent setup = new PermissionsSetupEvent(player, velocityDefault());
		stopped.onPermissionsSetup(setup);
		LoginEvent event = new LoginEvent(player);

		stopped.onLogin(event);

		assertFalse(event.getResult().isAllowed());
	}

	@Test
	void playersNeedThePermissionForTheCommand() throws InterruptedException {
		Player steve = connect("Steve");
		assertFalse(command.hasPermission(invocation(steve)));

		run("permissions add Steve mypermissions.admin");

		eventually(() -> command.hasPermission(invocation(steve)));
	}

	@Test
	void answersNameTheCommandsOfTheProxy() {
		String help = run("help");
		assertTrue(help.contains("/mpv group"), help);
		assertTrue(help.contains("/mpv check"), help);
		assertTrue(run("group help").contains("/mpv group addplayer"));
		assertTrue(run("group create").contains("/mpv group create"));
		assertTrue(run("permissions help").contains("/mpv permissions add"));
		assertTrue(run("excludefromdefault").contains("/mpv excludefromdefault"));
		String all = run("");
		assertFalse(all.contains("/mp "), all);
		assertFalse(all.contains("/group"), all);
		assertFalse(all.contains("/permissions"), all);
	}

	@Test
	void theMenuDoesntExist() {
		Player steve = connect("Steve");
		run("group create Admin");

		command.execute(invocation(steve, "group", "config", "Admin"));

		assertFalse(answers(steve).isEmpty());
	}

	@Test
	void suggestsCommandsAndArguments() {
		connect("Steve");
		run("group create Admin");

		assertTrue(command.suggest(invocation(console)).containsAll(List.of("group", "permissions", "excludefromdefault", "check", "reload")));
		assertEquals(List.of("group"), command.suggest(invocation(console, "gr")));
		assertEquals(List.of("addplayer"), command.suggest(invocation(console, "group", "addp")));
		assertEquals(List.of("Steve"), command.suggest(invocation(console, "group", "addplayer", "St")));
		assertEquals(List.of("Admin"), command.suggest(invocation(console, "GROUP", "addplayer", "Steve", "A")));
		assertTrue(command.suggest(invocation(console, "check", "Steve", "velocity.")).contains(GLIST));
	}

	@Test
	void reloadReadsChangedFiles() throws IOException, InterruptedException {
		Player steve = prepareSteve();
		Files.writeString(folder.resolve("players/Steve/permissions.yml"), "velocity.command.send\n");

		run("reload");

		eventually(() -> steve.getPermissionValue("velocity.command.send") == Tristate.TRUE);
		eventually(() -> steve.getPermissionValue(GLIST) == Tristate.UNDEFINED);
	}

	@Test
	void groupsWithOpAreReportedOnce() throws InterruptedException {
		Player steve = connect("Steve");
		run("group create Admin");
		run("group addplayer Steve Admin");

		run("group setop Admin true");
		verify(log, timeout(5000)).info(contains("ignored for these groups: Admin"), isNull(Throwable.class));
		run("group add Admin " + GLIST);
		eventually(() -> steve.getPermissionValue(GLIST) == Tristate.TRUE);

		verify(log).info(contains("ignored for these groups"), isNull(Throwable.class));
		assertEquals(Tristate.UNDEFINED, steve.getPermissionValue("anything.else"));
	}

	@Test
	void logsWithTheLogOfTheProxy() {
		java.util.logging.Logger logger = java.util.logging.Logger.getLogger("MyPermissions");
		RuntimeException problem = new RuntimeException();

		logger.warning("careful");
		logger.log(java.util.logging.Level.SEVERE, "broken", problem);
		logger.fine("details");

		verify(log).warn("careful", (Throwable) null);
		verify(log).error("broken", problem);
		verify(log, never()).info(contains("details"), isNull(Throwable.class));
	}

	@Test
	void aFailedTaskDoesntStopTheOthers() throws InterruptedException {
		VelocityPlatform platform = new VelocityPlatform(plugin, proxy, log, folder.toFile());
		boolean[] ran = new boolean[1];

		platform.runOnMainThread(() -> {
			throw new IllegalStateException();
		});
		platform.runLater(() -> ran[0] = true, 1);

		eventually(() -> ran[0]);
		verify(log).error(contains("A task of MyPermissions failed"), any(IllegalStateException.class));
		platform.stop();
		platform.runOnMainThread(() -> ran[0] = false);
		platform.runLater(() -> ran[0] = false, 0);
		assertTrue(ran[0]);
	}

	@Test
	void onlyKnowsPlayersThatAreOnline() {
		VelocityPlatform platform = new VelocityPlatform(plugin, proxy, log, folder.toFile());
		when(proxy.getConfiguration().getShowMaxPlayers()).thenReturn(500);
		when(proxy.getPlayer("steve")).thenReturn(Optional.empty());
		Player steve = connect("Steve");

		assertEquals("Steve", platform.getOnlinePlayer("Steve").getName());
		assertNull(platform.getOnlinePlayer("steve"));
		assertEquals("Steve", platform.getName(steve.getUniqueId()));
		assertTrue(platform.getOnlinePlayer("Steve").isOnline());
		assertFalse(platform.getOnlinePlayer("Steve").isOp());
		assertEquals(1, platform.getKnownPlayers().size());
		assertEquals(500, platform.getMaxPlayers());
		platform.stop();
	}

	@Test
	void theWebInterfaceStartsIfItIsTurnedOn() throws IOException {
		int port;
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		Path other = Files.createDirectories(folder.resolve("web"));
		Files.writeString(other.resolve("config.yml"), "Webserver-Enabled: true\nWebserver-Port: " + port + "\n");
		VelocityPlugin web = new VelocityPlugin(proxy, log, other);
		web.onStart(new ProxyInitializeEvent());
		try {
			HttpURLConnection connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/login").toURL().openConnection();
			assertEquals(200, connection.getResponseCode());
		} finally {
			web.onStop(new ProxyShutdownEvent());
		}
	}
}
