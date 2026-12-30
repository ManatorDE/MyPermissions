package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

/**
 * The whole mod on a simulated server. The tests in e2e use real ones.
 */
class ServerModTest extends ModTestBase {

	private static final String HOME = "testmod.command.home";

	@Test
	void commandsNeedThePermission() throws CommandSyntaxException {
		assertAnswer("/group - ", "mp help");
		assertAnswer("/group create", "group");
		assertAnswer("The group Admin was created!", "group create Admin");
		assertFalse(dispatcher.getRoot().getChild("group").canUse(console(false)));

		ServerPlayer steve = join(STEVE);
		CommandSourceStack source = steve.createCommandSourceStack();
		assertFalse(dispatcher.getRoot().getChild("group").canUse(source));
		run("permissions add Steve mypermissions.admin");
		assertTrue(dispatcher.getRoot().getChild("group").canUse(source));
	}

	/** Command blocks and data packs can run commands as any player with /execute as */
	@Test
	void commandsRunAsAnAdminNeedTheirOwnPermission() {
		ServerPlayer steve = join(STEVE);
		when(steve.getName()).thenReturn(Component.literal("Steve"));
		when(steve.getDisplayName()).thenReturn(Component.literal("Steve"));
		run("permissions add Steve mypermissions.admin");

		assertFalse(dispatcher.getRoot().getChild("group").canUse(console(false).withEntity(steve)));
		assertTrue(dispatcher.getRoot().getChild("group").canUse(console(true).withEntity(steve)));
	}

	@Test
	@SuppressWarnings("unchecked")
	void theLastWordIsCompleted() throws Exception {
		run("group create Admin");
		ArgumentCommandNode<CommandSourceStack, ?> arguments = (ArgumentCommandNode<CommandSourceStack, ?>) dispatcher.getRoot().getChild("group")
				.getChild("arguments");
		CommandContext<CommandSourceStack> context = mock(CommandContext.class);
		doReturn(TestGame.suggestionSource(server)).when((CommandContext<?>) context).getSource();

		List<Suggestion> found = arguments.getCustomSuggestions().getSuggestions(context, new SuggestionsBuilder("group getprefix Ad", 6))
				.get().getList();

		assertEquals(List.of("Admin"), found.stream().map(Suggestion::getText).toList());
		assertEquals("group getprefix Admin", found.getFirst().apply("group getprefix Ad"));
	}

	@Test
	void modsGetThePermissions() throws Exception {
		ServerPlayer steve = join(STEVE);
		assertEquals(Optional.empty(), platform.getPermissions().check(steve, HOME));

		run("permissions add Steve testmod.command.home");
		assertEquals(Optional.of(true), platform.getPermissions().check(steve, HOME));

		run("permissions negate Steve testmod.command.home");
		assertEquals(Optional.of(false), platform.getPermissions().check(steve, HOME));
		leave(steve);
		names.put(STEVE.id(), STEVE.name());
		assertEquals(false, mod.loadPermissions(STEVE.id(), null).get(10, TimeUnit.SECONDS).get(HOME));
		assertNull(mod.loadPermissions(new UUID(0, 2), null).get(10, TimeUnit.SECONDS));
	}

	@Test
	void theCheckCommandAsksLikeAMod() {
		ServerPlayer steve = join(STEVE);
		platform.getPermissions().check(steve, HOME);
		assertAnswer("Steve doesn't have the permission testmod.command.home", "mp check Steve testmod.command.home");

		run("permissions add Steve testmod.command.home");
		assertAnswer("Steve has the permission testmod.command.home", "mp check Steve testmod.command.home");

		ops.add(STEVE);
		assertAnswer("Steve has the permission other.permission", "mp check Steve other.permission");
	}

	@Test
	void theGroupIsShown() {
		ServerPlayer steve = join(STEVE);
		assertNull(ServerMod.getDisplayName(STEVE.id()));

		run("group create Admin");
		run("group setprefix Admin &c[Admin]");
		run("group addplayer Steve Admin");
		assertEquals("Admin", getTeam("Steve"));
		assertEquals(Texts.parse("\u00a7c[Admin]"), scoreboard.getPlayerTeam("Admin").getPlayerPrefix());
		assertTrue(ServerMod.getDisplayName(STEVE.id()).getString().matches("\\[Admin] ?Steve"));

		run("group removeplayer Steve Admin");
		assertNull(getTeam("Steve"));
		assertNull(ServerMod.getDisplayName(STEVE.id()));

		run("group addplayer Steve Admin");
		leave(steve);
		assertNull(getTeam("Steve"));
	}

	@Test
	void deletedGroupsHaveNoTeam() {
		join(STEVE);
		run("group create Admin");
		run("group addplayer Steve Admin");

		run("group delete Admin");

		assertNull(scoreboard.getPlayerTeam("Admin"));
	}

	@Test
	void teamsOfOthersStay() {
		scoreboard.addPlayerToTeam("Steve", scoreboard.addPlayerTeam("Red"));

		leave(join(STEVE));

		assertEquals("Red", getTeam("Steve"));
	}

	@Test
	void theWorldKeepsNoTeams() {
		join(STEVE);
		run("group create Admin");
		run("group addplayer Steve Admin");

		mod.stop();

		assertNull(scoreboard.getPlayerTeam("Admin"));
		assertNull(ServerMod.getDisplayName(STEVE.id()));
	}

	@Test
	void groupsGiveOp() {
		join(STEVE);
		run("group create Admin");
		run("group addplayer Steve Admin");
		run("group setop Admin true");
		assertTrue(ops.contains(STEVE));
		assertFalse(mod.getCore().getPlayerHandler().isManualOp("Steve"));

		run("group setop Admin false");
		assertFalse(ops.contains(STEVE));
	}

	@Test
	void manualOpStays() {
		ServerPlayer steve = join(STEVE);
		Game.setOp(players, STEVE, true);
		run("mp setprefixspace true");
		assertTrue(ops.contains(STEVE));

		leave(steve);
		run("mp setprefixspace false");
		assertTrue(ops.contains(STEVE));

		Game.setOp(players, STEVE, false);
		assertFalse(mod.getCore().getPlayerHandler().isManualOp("Steve"));
	}

	@Test
	void operatorsFromBeforeAreMarked() {
		leave(join(STEVE));
		mod.stop();
		ops.add(STEVE);

		startMod();

		assertTrue(mod.getCore().getPlayerHandler().isManualOp("Steve"));
	}

	@Test
	void loginsThatEndEarlyAreForgotten() {
		assertTrue(configure(STEVE));
		assertFalse(platform.getUpdater().getPermissions(STEVE.id()) == null);

		mod.loginEnded(STEVE.id());

		assertNull(platform.getUpdater().getPermissions(STEVE.id()));
	}

	@Test
	void loginsThatEndWhileLoadingAreForgotten() {
		ServerConfigurationPacketListenerImpl connection = connection(STEVE);
		AtomicBoolean completed = new AtomicBoolean();
		mod.login(connection, () -> completed.set(true));
		when(connection.isAcceptingMessages()).thenReturn(false);
		mod.loginEnded(STEVE.id());

		runTasks();

		assertNull(platform.getUpdater().getPermissions(STEVE.id()));
		assertFalse(completed.get());
	}

	@Test
	void nobodyJoinsWithoutTheDatabase() throws IOException {
		mod.stop();
		int unused;
		try (ServerSocket socket = new ServerSocket(0)) {
			unused = socket.getLocalPort();
		}
		Files.write(folder.resolve("config/config.yml"), List.of("Storage: database", "Database-Host: 127.0.0.1:" + unused));
		startMod();

		assertFalse(configure(STEVE));
	}

	@Test
	void theServerKnowsPlayersByTheirFiles() throws IOException {
		Files.createDirectories(folder.resolve("world"));
		Files.createFile(folder.resolve("world/" + STEVE.id() + ".dat"));
		Files.createFile(folder.resolve("world/other.dat"));
		Files.createFile(folder.resolve("world/" + new UUID(0, 2) + ".dat_old"));
		names.put(STEVE.id(), STEVE.name());

		List<ModPlayer> known = platform.getKnownPlayers();

		assertEquals(List.of("Steve"), known.stream().map(ModPlayer::getName).toList());
		assertTrue(known.getFirst().hasPlayedBefore());
		assertFalse(known.getFirst().isOnline());
		assertFalse(known.getFirst().hasPermission("mypermissions.admin"));
		assertNull(platform.getName(new UUID(0, 2)));
	}

	@Test
	void onlinePlayersAreFoundByTheirExactName() {
		join(STEVE);

		assertEquals(STEVE.id(), platform.getOnlinePlayer("Steve").getUniqueId());
		assertNull(platform.getOnlinePlayer("steve"));
		assertEquals("Steve", platform.getName(STEVE.id()));
		assertEquals(1, platform.getOnlinePlayers().size());
	}

	@Test
	void temporaryPermissionsEnd() {
		ServerPlayer steve = join(STEVE);
		run("permissions add Steve testmod.command.home 1s");
		assertEquals(Optional.of(true), platform.getPermissions().check(steve, HOME));

		await("the permission to end", () -> platform.getPermissions().check(steve, HOME) .isEmpty());
	}

	@Test
	void nothingChangesWithoutAReason() {
		join(STEVE);
		runTasks();
		reset(minecraftCommands);

		mod.getCore().reloadPlayers();
		platform.updatePlayer("Steve");
		platform.updatePlayer("Alex");
		runTasks();

		verify(minecraftCommands, never()).sendCommands(any());
	}
}
