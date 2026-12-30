package de.manator.mypermissions.mod;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The mod on a simulated server
 */
public abstract class ModTestBase {

	protected static final PlayerId STEVE = new PlayerId(new UUID(0, 1), "Steve");

	@TempDir
	Path folder;

	/** The names that the server remembers */
	protected final Map<UUID, String> names = new HashMap<>();
	protected final MinecraftServer server = mock(MinecraftServer.class);
	protected final PlayerList players = mock(PlayerList.class);
	protected final Commands minecraftCommands = mock(Commands.class);
	protected final BlockingQueue<Runnable> tasks = new LinkedBlockingQueue<>();
	protected final List<ServerPlayer> online = new ArrayList<>();
	protected final Set<PlayerId> ops = new HashSet<>();
	protected final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
	protected final List<String> answers = new ArrayList<>();
	protected ServerScoreboard scoreboard;
	protected ModPlatform platform;
	protected ServerMod mod;

	@BeforeAll
	public static void startMinecraft() {
		TestLoader.start();
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@BeforeEach
	void start() {
		when(server.getPlayerList()).thenReturn(players);
		when(server.getCommands()).thenReturn(minecraftCommands);
		when(server.getWorldPath(LevelResource.PLAYER_DATA_DIR)).thenReturn(folder.resolve("world"));
		doAnswer(call -> tasks.add(call.getArgument(0))).when(server).execute(any());
		scoreboard = new ServerScoreboard(server);
		when(server.getScoreboard()).thenReturn(scoreboard);
		when(players.getPlayers()).thenReturn(online);
		when(players.getPlayer(any(UUID.class))).thenAnswer(call -> online.stream()
				.filter(player -> player.getUUID().equals(call.getArgument(0))).findAny().orElse(null));
		when(players.getPlayerByName(any())).thenAnswer(call -> online.stream()
				.filter(player -> player.getScoreboardName().equalsIgnoreCase(call.getArgument(0))).findAny().orElse(null));
		// Who can use it can use MyPermissions, too
		dispatcher.register(Commands.literal("op").requires(TestGame.isAdmin()));
		TestGame.prepare(server, players, names, ops, this::changeOp);

		startMod();
	}

	protected void startMod() {
		ModPermissions permissions = TestLoader.createPermissions();
		platform = new ModPlatform(folder.resolve("config").toFile(), permissions);
		mod = new ServerMod(platform);
		TestLoader.register(permissions, mod);
		mod.registerCommands(dispatcher);
		mod.start(server);
	}

	@AfterEach
	void stop() {
		mod.stop();
	}

	/** Does the same as the mixin for the real list */
	protected void changeOp(PlayerId player, boolean op) {
		if (op) {
			ops.add(player);
		} else {
			ops.remove(player);
		}
		ServerMod.opChanged(player.id(), player.name(), op);
	}

	/** Runs the tasks of the main thread until something happened */
	protected void await(String description, BooleanSupplier condition) {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < end) {
			runTasks();
			if (condition.getAsBoolean()) {
				return;
			}
			Runnable task = poll(20);
			if (task != null) {
				task.run();
			}
		}
		throw new AssertionError("Timed out waiting for: " + description);
	}

	/** Runs all tasks of the main thread, also those that they start */
	protected void runTasks() {
		boolean more = true;
		while (more) {
			more = false;
			AtomicBoolean end = new AtomicBoolean();
			platform.runOnMainThread(() -> end.set(true));
			while (!end.get()) {
				Runnable task = poll(200);
				if (task == null) { // The mod is stopped
					return;
				}
				task.run();
				more |= !end.get();
			}
		}
	}

	protected Runnable poll(int milliseconds) {
		try {
			return tasks.poll(milliseconds, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	protected CommandSourceStack console(boolean admin) {
		return TestGame.console(new CommandSource() {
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
		}, server, admin);
	}

	/** Types a command in the console and returns the answers */
	protected List<String> run(String command) {
		answers.clear();
		try {
			dispatcher.execute(command, console(true));
		} catch (CommandSyntaxException e) {
			throw new AssertionError(e);
		}
		runTasks();
		return List.copyOf(answers);
	}

	protected void assertAnswer(String expected, String command) {
		List<String> lines = run(command);
		assertTrue(lines.stream().anyMatch(line -> line.contains(expected)), () -> expected + " isn't in " + lines);
	}

	/** Somebody who is about to join */
	protected ServerConfigurationPacketListenerImpl connection(PlayerId id) {
		ServerConfigurationPacketListenerImpl connection = mock(ServerConfigurationPacketListenerImpl.class);
		when(connection.getOwner()).thenReturn(new GameProfile(id.id(), id.name()));
		when(connection.isAcceptingMessages()).thenReturn(true);
		return connection;
	}

	/** Goes through the step of the login and returns if it worked */
	protected boolean configure(PlayerId id) {
		ServerConfigurationPacketListenerImpl connection = connection(id);
		List<Object> done = new ArrayList<>();
		doAnswer(call -> done.add("disconnected")).when(connection).disconnect(any(Component.class));
		mod.login(connection, () -> done.add("completed"));
		await("the end of the login", () -> !done.isEmpty());
		return done.getFirst().equals("completed");
	}

	/** What Minecraft uses for commands that a player types */
	private record PlayerSource(ServerPlayer player) implements CommandSource {
		@Override
		public void sendSystemMessage(Component message) {
			// Nobody reads it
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
	}

	/** A simulated source has no fields yet */
	private static void setOwner(CommandSourceStack source, ServerPlayer player) {
		try {
			for (Field field : CommandSourceStack.class.getDeclaredFields()) {
				if (field.getType() == CommandSource.class) {
					field.setAccessible(true);
					field.set(source, new PlayerSource(player));
				}
			}
		} catch (IllegalAccessException e) {
			throw new AssertionError(e);
		}
	}

	protected ServerPlayer join(PlayerId id) {
		configure(id);
		ServerPlayer player = mock(ServerPlayer.class);
		when(player.getUUID()).thenReturn(id.id());
		when(player.getScoreboardName()).thenReturn(id.name());
		CommandSourceStack source = TestLoader.source(player, id, server);
		setOwner(source, player);
		when(player.createCommandSourceStack()).thenReturn(source);
		online.add(player);
		mod.join(player);
		return player;
	}

	protected void leave(ServerPlayer player) {
		online.remove(player);
		mod.leave(player);
	}

	protected String getTeam(String player) {
		return scoreboard.getPlayersTeam(player) == null ? null : scoreboard.getPlayersTeam(player).getName();
	}
}
