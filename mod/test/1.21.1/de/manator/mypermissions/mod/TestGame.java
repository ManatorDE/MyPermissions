package de.manator.mypermissions.mod;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;

import de.manator.mypermissions.mod.mixin.StoredUserEntryInvoker;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Simulates what is different in other versions of Minecraft
 */
final class TestGame {

	private TestGame() {
	}

	static void prepare(MinecraftServer server, PlayerList players, Map<UUID, String> names, Set<PlayerId> ops, BiConsumer<PlayerId, Boolean> changeOp) {
		GameProfileCache cache = mock(GameProfileCache.class);
		when(cache.get(any(UUID.class))).thenAnswer(call -> Optional.ofNullable(names.get(call.<UUID>getArgument(0)))
				.map(name -> new GameProfile(call.getArgument(0), name)));
		when(server.getProfileCache()).thenReturn(cache);
		when(players.isOp(any())).thenAnswer(call -> ops.contains(toId(call.getArgument(0))));
		doAnswer(call -> {
			changeOp.accept(toId(call.getArgument(0)), true);
			return null;
		}).when(players).op(any());
		doAnswer(call -> {
			changeOp.accept(toId(call.getArgument(0)), false);
			return null;
		}).when(players).deop(any());
		ServerOpList list = mock(ServerOpList.class);
		when(players.getOps()).thenReturn(list);
		when(list.getEntries()).thenAnswer(call -> ops.stream().map(TestGame::toEntry).toList());
	}

	/** Has the method from the mixin, which isn't there without a server */
	private static ServerOpListEntry toEntry(PlayerId player) {
		ServerOpListEntry entry = mock(ServerOpListEntry.class, withSettings().extraInterfaces(StoredUserEntryInvoker.class));
		when(((StoredUserEntryInvoker) entry).mypermissions$getUser()).thenReturn(new GameProfile(player.id(), player.name()));
		return entry;
	}

	private static PlayerId toId(GameProfile player) {
		return new PlayerId(player.getId(), player.getName());
	}

	static Predicate<CommandSourceStack> isAdmin() {
		return source -> source.hasPermission(3);
	}

	static CommandSourceStack console(CommandSource source, MinecraftServer server, boolean admin) {
		return new CommandSourceStack(source, Vec3.ZERO, Vec2.ZERO, null, admin ? 4 : 2, "Console", Component.literal("Console"), server, null);
	}

	/** What the tab completion gets */
	static Object suggestionSource(MinecraftServer server) {
		return mock(CommandSourceStack.class);
	}
}
