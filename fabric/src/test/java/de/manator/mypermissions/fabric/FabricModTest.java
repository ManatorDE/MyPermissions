package de.manator.mypermissions.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;

import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.Services;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.players.UserNameToIdResolver;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The whole mod on a simulated server. The tests in e2e use real ones.
 */
class FabricModTest {

	private static final Identifier HOME = Identifier.fromNamespaceAndPath("testmod", "command/home");
	private static final NameAndId STEVE = new NameAndId(new UUID(0, 1), "Steve");

	@TempDir
	Path folder;

	private final MinecraftServer server = mock(MinecraftServer.class);
	private final PlayerList players = mock(PlayerList.class);
	private final Commands minecraftCommands = mock(Commands.class);
	private final UserNameToIdResolver names = mock(UserNameToIdResolver.class);
	private final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
	private final List<ServerPlayer> online = new ArrayList<>();
	private final Set<NameAndId> ops = new HashSet<>();
	private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
	private final List<String> answers = new ArrayList<>();
	private ServerScoreboard scoreboard;
	private FabricPlatform platform;
	private FabricMod mod;

	@BeforeAll
	static void startMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@BeforeEach
	void start() {
		when(server.getPlayerList()).thenReturn(players);
		when(server.getCommands()).thenReturn(minecraftCommands);
		when(server.getWorldPath(LevelResource.PLAYER_DATA_DIR)).thenReturn(folder.resolve("world"));
		when(server.services()).thenReturn(new Services(null, null, null, names, null));
		when(names.get(any(UUID.class))).thenReturn(Optional.empty());
		when(names.get(anyString())).thenReturn(Optional.empty());
		when(server.wrapRunnable(any())).thenAnswer(call -> new TickTask(0, call.getArgument(0)));
		doAnswer(call -> tasks.add(call.getArgument(0))).when(server).schedule(any());
		scoreboard = new ServerScoreboard(server);
		when(server.getScoreboard()).thenReturn(scoreboard);
		when(server.getProfilePermissions(any())).thenReturn(LevelBasedPermissionSet.ALL);
		when(players.getPlayers()).thenReturn(online);
		when(players.getPlayer(any(UUID.class))).thenAnswer(call -> online.stream()
				.filter(player -> player.getUUID().equals(call.getArgument(0))).findAny().orElse(null));
		when(players.getPlayerByName(any())).thenAnswer(call -> online.stream()
				.filter(player -> player.nameAndId().name().equalsIgnoreCase(call.getArgument(0))).findAny().orElse(null));
		when(players.isOp(any())).thenAnswer(call -> ops.contains(call.getArgument(0)));
		doAnswer(call -> changeOp(call.getArgument(0), true)).when(players).op(any());
		doAnswer(call -> changeOp(call.getArgument(0), false)).when(players).deop(any());
		ServerOpList list = mock(ServerOpList.class);
		when(players.getOps()).thenReturn(list);
		when(list.getEntries()).thenAnswer(call -> ops.stream()
				.map(player -> new ServerOpListEntry(player, LevelBasedPermissionSet.OWNER, false)).toList());

		startMod();
	}

	private void startMod() {
		platform = new FabricPlatform(folder.resolve("config").toFile());
		mod = new FabricMod(platform);
		mod.onInitializeServer();
		CommandRegistrationCallback.EVENT.invoker().register(dispatcher, null, Commands.CommandSelection.DEDICATED);
		mod.start(server);
	}

	@AfterEach
	void stop() {
		mod.stop();
	}

	/** Does the same as the mixin for the real list */
	private Void changeOp(NameAndId player, boolean op) {
		if (op) {
			ops.add(player);
		} else {
			ops.remove(player);
		}
		FabricMod.opChanged(player, op);
		return null;
	}

	/** Runs the tasks of the main thread until something happened */
	private void await(String description, BooleanSupplier condition) {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < end) {
			runTasks();
			if (condition.getAsBoolean()) {
				return;
			}
			try {
				Runnable task = tasks.poll(20, TimeUnit.MILLISECONDS);
				if (task != null) {
					task.run();
				}
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}
		throw new AssertionError("Timed out waiting for: " + description);
	}

	private void runTasks() {
		for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
			task.run();
		}
	}

	private CommandSourceStack console(LevelBasedPermissionSet permissions) {
		return new CommandSourceStack(new CommandSource() {
			@Override
			public void sendSystemMessage(Component message) {
				answers.add(message.getString());
			}

			@Override
			public boolean acceptsSuccess() {
				return true;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		}, Vec3.ZERO, Vec2.ZERO, null, permissions, Component.literal("Console"), server);
	}

	/** Types a command in the console and returns the answers */
	private List<String> run(String command) {
		answers.clear();
		try {
			dispatcher.execute(command, console(LevelBasedPermissionSet.OWNER));
		} catch (CommandSyntaxException e) {
			throw new AssertionError(e);
		}
		runTasks();
		return List.copyOf(answers);
	}

	private void assertAnswer(String expected, String command) {
		List<String> lines = run(command);
		assertTrue(lines.stream().anyMatch(line -> line.contains(expected)), () -> expected + " isn't in " + lines);
	}

	/** Goes through the step of the login and returns the connection */
	private ServerConfigurationPacketListenerImpl configure(NameAndId id) {
		ServerConfigurationPacketListenerImpl connection = mock(ServerConfigurationPacketListenerImpl.class);
		when(connection.getOwner()).thenReturn(new GameProfile(id.id(), id.name()));
		List<ConfigurationTask> steps = new ArrayList<>();
		doAnswer(call -> steps.add(call.getArgument(0))).when(connection).addTask(any());
		List<Object> done = new ArrayList<>();
		doAnswer(call -> done.add("completed")).when(connection).completeTask(any());
		doAnswer(call -> done.add("disconnected")).when(connection).disconnect(any(Component.class));
		ServerConfigurationConnectionEvents.CONFIGURE.invoker().onSendConfiguration(connection, server);
		// The instances of earlier tests are stopped, but still registered
		steps.getLast().start(packet -> { });
		await("the end of the login", () -> !done.isEmpty());
		return connection;
	}

	private ServerPlayer join(NameAndId id) {
		configure(id);
		ServerPlayer player = mock(ServerPlayer.class);
		ServerLevel level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
		when(level.getServer()).thenReturn(server);
		when(player.level()).thenReturn(level);
		when(player.nameAndId()).thenReturn(id);
		when(player.getUUID()).thenReturn(id.id());
		when(player.getPermissionContext()).thenReturn(PermissionContext.create(id.id(), PermissionContext.Type.PLAYER, PermissionLevel.ALL));
		when(player.checkPermission(any(Identifier.class))).thenCallRealMethod();
		when(player.checkPermission(any(PermissionNode.class))).thenCallRealMethod();
		when(player.checkPermission(any(PermissionNode.class), any())).thenCallRealMethod();
		online.add(player);
		ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(connection(player), null, server);
		return player;
	}

	private static ServerGamePacketListenerImpl connection(ServerPlayer player) {
		ServerGamePacketListenerImpl connection = mock(ServerGamePacketListenerImpl.class);
		when(connection.getPlayer()).thenReturn(player);
		return connection;
	}

	private void leave(ServerPlayer player) {
		online.remove(player);
		ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(connection(player), server);
	}

	private String getTeam(String player) {
		return scoreboard.getPlayersTeam(player) == null ? null : scoreboard.getPlayersTeam(player).getName();
	}

	@Test
	void commandsNeedThePermission() throws CommandSyntaxException {
		assertAnswer("/group - ", "mp help");
		assertAnswer("/group create", "group");
		assertAnswer("The group Admin was created!", "group create Admin");
		assertFalse(dispatcher.getRoot().getChild("group").canUse(console(LevelBasedPermissionSet.GAMEMASTER)));

		ServerPlayer steve = join(STEVE);
		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPermissionContext()).thenAnswer(call -> steve.getPermissionContext());
		when(source.checkPermission(any(PermissionNode.class))).thenCallRealMethod();
		when(source.checkPermission(any(PermissionNode.class), any())).thenCallRealMethod();
		when(source.checkPermission(any(Identifier.class), any(PermissionLevel.class))).thenCallRealMethod();
		assertFalse(dispatcher.getRoot().getChild("group").canUse(source));
		run("permissions add Steve mypermissions.admin");
		assertTrue(dispatcher.getRoot().getChild("group").canUse(source));
	}

	@Test
	@SuppressWarnings("unchecked")
	void theLastWordIsCompleted() throws Exception {
		run("group create Admin");
		ArgumentCommandNode<CommandSourceStack, ?> arguments = (ArgumentCommandNode<CommandSourceStack, ?>) dispatcher.getRoot().getChild("group")
				.getChild("arguments");
		CommandContext<CommandSourceStack> context = mock(CommandContext.class);
		SuggestionContext source = mock(SuggestionContext.class);
		when(source.server()).thenReturn(server);
		doReturn(source).when((CommandContext<?>) context).getSource();

		List<Suggestion> found = arguments.getCustomSuggestions().getSuggestions(context, new SuggestionsBuilder("group getprefix Ad", 6))
				.get().getList();

		assertEquals(List.of("Admin"), found.stream().map(Suggestion::getText).toList());
		assertEquals("group getprefix Admin", found.getFirst().apply("group getprefix Ad"));
	}

	@Test
	void otherModsGetThePermissions() {
		ServerPlayer steve = join(STEVE);
		assertEquals(TriState.DEFAULT, steve.checkPermission(HOME));

		run("permissions add Steve testmod.command.home");
		assertEquals(TriState.TRUE, steve.checkPermission(HOME));
		verify(minecraftCommands).sendCommands(steve);

		run("permissions negate Steve testmod:command/home");
		assertEquals(TriState.FALSE, steve.checkPermission(HOME));
		assertNull(steve.checkPermission(PermissionNode.ofInteger(HOME)));
		assertTrue(platform.getKnownPermissions().containsKey("testmod.command.home"));
	}

	@Test
	void modsWithTheOlderApiGetThePermissions() throws Exception {
		ServerPlayer steve = join(STEVE);
		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPermissionContext()).thenAnswer(call -> steve.getPermissionContext());
		when(steve.createCommandSourceStack()).thenReturn(source);
		assertEquals(TriState.DEFAULT, Permissions.getPermissionValue(source, "testmod.Home"));
		assertAnswer("Steve doesn't have the permission testmod.home", "mp check Steve testmod.home");

		run("permissions add Steve testmod.home");
		assertEquals(TriState.TRUE, Permissions.getPermissionValue(source, "testmod.Home"));
		assertEquals(TriState.DEFAULT, Permissions.getPermissionValue(console(LevelBasedPermissionSet.OWNER), "testmod.home"));

		run("permissions negate Steve testmod.home");
		leave(steve);
		when(names.get(STEVE.id())).thenReturn(Optional.of(STEVE));
		assertEquals(TriState.FALSE, Permissions.getPermissionValue(STEVE.id(), "testmod.home").get(10, TimeUnit.SECONDS));
		assertEquals(TriState.DEFAULT, Permissions.getPermissionValue(new UUID(0, 2), "testmod.home").get(10, TimeUnit.SECONDS));
	}

	@Test
	void entitiesAndTheConsoleDontHavePermissions() {
		run("permissions add Steve testmod.command.home");

		assertEquals(TriState.DEFAULT, console(LevelBasedPermissionSet.OWNER).checkPermission(HOME));
	}

	@Test
	void theCheckCommandAsksLikeAMod() {
		ServerPlayer steve = join(STEVE);
		steve.checkPermission(HOME);
		assertAnswer("Steve doesn't have the permission testmod.command.home", "mp check Steve testmod.command.home");

		run("permissions add Steve testmod.command.home");
		assertAnswer("Steve has the permission testmod.command.home", "mp check Steve testmod.command.home");

		ops.add(STEVE);
		assertAnswer("Steve has the permission other.permission", "mp check Steve other.permission");
	}

	@Test
	void playersWhoAreOfflineHavePermissions() throws Exception {
		ServerPlayer steve = join(STEVE);
		run("permissions add Steve testmod.command.home");
		leave(steve);
		assertNull(platform.getUpdater().getPermissions(STEVE.id()));

		PermissionContext offline = PermissionContext.offlinePlayer(STEVE, server).get(10, TimeUnit.SECONDS);
		assertEquals(TriState.TRUE, offline.checkPermission(HOME));
		PermissionContext unknown = PermissionContext.offlinePlayer(new UUID(0, 2), server).get(10, TimeUnit.SECONDS);
		assertEquals(TriState.DEFAULT, unknown.checkPermission(HOME));
	}

	@Test
	void theGroupIsShown() {
		ServerPlayer steve = join(STEVE);
		assertNull(FabricMod.getDisplayName(STEVE.id()));

		run("group create Admin");
		run("group setprefix Admin &c[Admin]");
		run("group addplayer Steve Admin");
		assertEquals("Admin", getTeam("Steve"));
		assertEquals(Texts.parse("\u00a7c[Admin]"), scoreboard.getPlayerTeam("Admin").getPlayerPrefix());
		assertTrue(FabricMod.getDisplayName(STEVE.id()).getString().matches("\\[Admin] ?Steve"));

		run("group removeplayer Steve Admin");
		assertNull(getTeam("Steve"));
		assertNull(FabricMod.getDisplayName(STEVE.id()));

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
		assertNull(FabricMod.getDisplayName(STEVE.id()));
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
		players.op(STEVE);
		run("mp setprefixspace true");
		assertTrue(ops.contains(STEVE));

		leave(steve);
		run("mp setprefixspace false");
		assertTrue(ops.contains(STEVE));

		players.deop(STEVE);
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
		ServerConfigurationPacketListenerImpl connection = configure(STEVE);
		verify(connection).completeTask(any());
		assertFalse(platform.getUpdater().getPermissions(STEVE.id()) == null);

		ServerConfigurationConnectionEvents.DISCONNECT.invoker().onConfigureDisconnect(connection, server);

		assertNull(platform.getUpdater().getPermissions(STEVE.id()));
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

		ServerConfigurationPacketListenerImpl connection = configure(STEVE);

		verify(connection).disconnect(any(Component.class));
		verify(connection, never()).completeTask(any());
	}

	@Test
	void theServerKnowsPlayersByTheirFiles() throws IOException {
		Files.createDirectories(folder.resolve("world"));
		Files.createFile(folder.resolve("world/" + STEVE.id() + ".dat"));
		Files.createFile(folder.resolve("world/other.dat"));
		Files.createFile(folder.resolve("world/" + new UUID(0, 2) + ".dat_old"));
		when(names.get(STEVE.id())).thenReturn(Optional.of(STEVE));

		List<FabricPlayer> known = platform.getKnownPlayers();

		assertEquals(List.of("Steve"), known.stream().map(FabricPlayer::getName).toList());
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
		assertEquals(TriState.TRUE, steve.checkPermission(HOME));

		await("the permission to end", () -> steve.checkPermission(HOME) == TriState.DEFAULT);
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
