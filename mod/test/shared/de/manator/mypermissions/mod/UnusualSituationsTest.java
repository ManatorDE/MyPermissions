package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/**
 * What happens before the start, after the end and if something goes wrong
 */
class UnusualSituationsTest extends ModTestBase {

	private static final PlayerId ALEX = new PlayerId(new UUID(0, 3), "Alex");

	@Test
	void theWebInterfaceRunsAsLongAsTheMod() throws Exception {
		mod.stop();
		int port;
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		Files.write(folder.resolve("config/config.yml"), List.of("Web-Username: marc", "Web-Password: secret", "Webserver-Enabled: true", "Webserver-Port: " + port));

		startMod();
		assertDoesNotThrow(() -> new Socket("127.0.0.1", port).close());

		mod.stop();
		assertThrows(java.io.IOException.class, () -> new Socket("127.0.0.1", port).close());
	}

	@Test
	@SuppressWarnings("unchecked")
	void commandsDoNothingBeforeTheStart() throws Exception {
		ModPermissions permissions = TestLoader.createPermissions();
		ServerMod early = new ServerMod(folder.resolve("early").toFile(), permissions);
		CommandDispatcher<CommandSourceStack> commands = new CommandDispatcher<>();
		commands.register(Commands.literal("op").requires(TestGame.isAdmin()));
		early.registerCommands(commands);

		assertEquals(0, commands.execute("mp help", console(true)));
		assertTrue(answers.isEmpty());
		ArgumentCommandNode<CommandSourceStack, ?> arguments = (ArgumentCommandNode<CommandSourceStack, ?>) commands.getRoot().getChild("mp").getChild("arguments");
		CommandContext<CommandSourceStack> context = mock(CommandContext.class);
		doReturn(TestGame.suggestionSource(server)).when((CommandContext<?>) context).getSource();
		assertTrue(arguments.getCustomSuggestions().getSuggestions(context, new SuggestionsBuilder("mp he", 3)).get().isEmpty());

		early.loginEnded(STEVE.id());
		assertNull(early.getPermissions(STEVE.id(), "Steve"));
		assertNull(permissions.getOnline(STEVE.id()));
		early.stop();
	}

	@Test
	void nothingHappensAfterTheEnd() throws Exception {
		ServerPlayer steve = join(STEVE);
		run("permissions add Steve a.b");
		mod.stop();
		tasks.clear();
		AtomicInteger ran = new AtomicInteger();

		platform.runAsync(ran::incrementAndGet);
		platform.runOnMainThread(ran::incrementAndGet);
		platform.runLater(ran::incrementAndGet, 1);
		platform.updatePlayer("Steve");
		platform.updateAllPlayers();
		mod.join(steve);
		mod.leave(steve);
		ServerMod.opChanged(STEVE.id(), "Steve", true);

		assertNull(tasks.poll(200, TimeUnit.MILLISECONDS));
		assertEquals(0, ran.get());
		assertNull(ServerMod.getDisplayName(STEVE.id()));
		assertNull(platform.getPermissions().getOnline(STEVE.id()));
		assertNull(mod.getPermissions(STEVE.id(), "Steve"));
		assertNull(mod.loadPermissions(STEVE.id(), "Steve").get(10, TimeUnit.SECONDS));
		assertFalse(mod.getCore().getPlayerHandler().isManualOp("Steve"));
	}

	@Test
	void tasksThatAlreadyWaitDoNotRunAfterTheEnd() {
		AtomicInteger ran = new AtomicInteger();
		platform.runOnMainThread(ran::incrementAndGet);
		Runnable waiting = poll(5000);
		mod.stop();

		waiting.run();

		assertEquals(0, ran.get());
	}

	@Test
	void theEndCanBeInterrupted() {
		Thread.currentThread().interrupt();
		mod.stop();
		assertTrue(Thread.interrupted(), "whoever interrupted it has to notice");
	}

	@Test
	void failedTasksDoNotStopTheOthers() {
		AtomicInteger ran = new AtomicInteger();
		Runnable broken = () -> {
			ran.incrementAndGet();
			throw new IllegalStateException("This is only a test");
		};
		platform.runAsync(broken);
		platform.runOnMainThread(broken);
		platform.runLater(broken, 1);
		platform.runLater(ran::incrementAndGet, 2);

		await("all tasks", () -> ran.get() == 4);
	}

	@Test
	void failedCommandsAreReported() {
		CommandSource broken = mock(CommandSource.class);
		when(broken.acceptsSuccess()).thenReturn(true);
		doThrow(new IllegalStateException("This is only a test")).when(broken).sendSystemMessage(any());

		assertThrows(IllegalStateException.class, () -> dispatcher.execute("mp help", TestGame.console(broken, server, true)));
	}

	@Test
	void slowUpdatesAreSpreadOverSeveralTicks() {
		List<PlayerId> ids = List.of(STEVE, ALEX, new PlayerId(new UUID(0, 4), "Kai"));
		ids.forEach(this::join);
		run("group create Admin");
		for (PlayerId id : ids) {
			run("group addplayer " + id.name() + " Admin");
		}
		when(server.getScoreboard()).thenAnswer(call -> {
			Thread.sleep(15); // More than one tick may take
			return scoreboard;
		});

		run("group setprefix Admin [A]");

		await("the prefix of all players", () -> ids.stream().allMatch(id -> ServerMod.getDisplayName(id.id()) != null
				&& ServerMod.getDisplayName(id.id()).getString().startsWith("[A]")));
	}

	@Test
	void prefixAndSuffixChangeOnTheirOwn() {
		join(STEVE);
		run("group create Admin");
		run("group setprefix Admin [A]");
		run("group addplayer Steve Admin");
		assertEquals("", scoreboard.getPlayerTeam("Admin").getPlayerSuffix().getString());

		run("group setsuffix Admin [S]");
		assertTrue(scoreboard.getPlayerTeam("Admin").getPlayerSuffix().getString().contains("[S]"));
		assertTrue(scoreboard.getPlayerTeam("Admin").getPlayerPrefix().getString().contains("[A]"));

		// Something else takes the player out of the team
		scoreboard.removePlayerFromTeam("Steve");
		mod.getCore().reloadPlayers();
		runTasks();
		assertEquals("Admin", getTeam("Steve"));
	}

	@Test
	void theTeamOfSomethingElseIsNotTakenAway() {
		ServerPlayer steve = join(STEVE);
		run("group create Admin");
		run("group addplayer Steve Admin");
		scoreboard.addPlayerToTeam("Steve", scoreboard.addPlayerTeam("Red"));

		leave(steve);

		assertEquals("Red", getTeam("Steve"));
	}

	@Test
	void anOldConnectionDoesNotEndTheNewOne() {
		ServerPlayer old = join(STEVE);
		online.remove(old);
		join(STEVE);

		mod.leave(old);
		mod.loginEnded(STEVE.id());

		assertNotNull(platform.getPermissions().getOnline(STEVE.id()));

		ServerPlayer alex = mock(ServerPlayer.class);
		when(alex.getUUID()).thenReturn(ALEX.id());
		mod.leave(alex); // Never joined
		assertNull(platform.getPermissions().getOnline(ALEX.id()));
	}

	@Test
	void permissionsOfAnyPlayerCanBeAskedImmediately() {
		join(STEVE);
		run("permissions add Steve a.b");

		assertEquals(Map.of("a.b", true), mod.getPermissions(STEVE.id(), "Steve"));
		assertEquals(Map.of("a.b", true), mod.getPermissions(STEVE.id(), null));
		assertNull(mod.getPermissions(ALEX.id(), null), "nobody knows the name");
		assertNull(mod.getPermissions(ALEX.id(), "Steve"), "the name belongs to another player");
	}

	@Test
	void opOfUnknownPlayersIsIgnored() {
		join(STEVE);

		ServerMod.opChanged(STEVE.id(), null, true);
		ServerMod.opChanged(ALEX.id(), "Alex", true);

		assertFalse(mod.getCore().getPlayerHandler().isManualOp("Steve"));
	}

	@Test
	void theServerTellsHowManyPlayersFit() {
		when(players.getMaxPlayers()).thenReturn(42);
		assertEquals(42, platform.getMaxPlayers());
		assertTrue(platform.getKnownPlayers().isEmpty(), "the world has no folder for players yet");
		assertTrue(platform.getPermissionChildren("a.b").isEmpty());
		assertNull(new ModPlayer(platform, new PlayerId(ALEX.id(), "")).getName());
		assertNull(new ModPlayer(platform, new PlayerId(ALEX.id(), null)).getName());
	}

	@Test
	void onlySomePermissionsAreRemembered() {
		ModPermissions permissions = platform.getPermissions();
		for (int i = 0; i < 2100; i++) {
			permissions.remember("test.permission" + i);
		}
		assertTrue(permissions.getKnown().size() < 2100);
		assertTrue(permissions.getKnown().containsKey(ModPermissions.ADMIN_NAME));
	}
}
