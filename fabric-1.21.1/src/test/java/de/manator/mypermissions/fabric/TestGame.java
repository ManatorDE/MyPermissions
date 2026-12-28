package de.manator.mypermissions.fabric;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;

/**
 * Simulates what is different in other versions of Minecraft
 */
final class TestGame extends TestCommands {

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
		when(list.getEntries()).thenAnswer(call -> ops.stream()
				.map(player -> new ServerOpListEntry(new GameProfile(player.id(), player.name()), 4, false)).toList());
	}

	private static PlayerId toId(GameProfile player) {
		return new PlayerId(player.getId(), player.getName());
	}
}
