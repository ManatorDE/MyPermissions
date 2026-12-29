package de.manator.mypermissions.mod;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.players.ServerOpList;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.players.UserNameToIdResolver;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Simulates what is different in other versions of Minecraft
 */
final class TestGame {

	private TestGame() {
	}

	static void prepare(MinecraftServer server, PlayerList players, Map<UUID, String> names, Set<PlayerId> ops, BiConsumer<PlayerId, Boolean> changeOp) {
		UserNameToIdResolver resolver = mock(UserNameToIdResolver.class);
		when(resolver.get(any(UUID.class))).thenAnswer(call -> Optional.ofNullable(names.get(call.<UUID>getArgument(0)))
				.map(name -> new NameAndId(call.getArgument(0), name)));
		when(server.services()).thenReturn(new Services(null, null, null, resolver, null));
		when(server.getProfilePermissions(any())).thenReturn(LevelBasedPermissionSet.ALL);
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
				.map(player -> new ServerOpListEntry(new NameAndId(player.id(), player.name()), LevelBasedPermissionSet.OWNER, false)).toList());
	}

	static Predicate<CommandSourceStack> isAdmin() {
		return new PermissionProviderCheck<>(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
	}

	private static PlayerId toId(NameAndId player) {
		return new PlayerId(player.id(), player.name());
	}

	static CommandSourceStack console(CommandSource source, MinecraftServer server, boolean admin) {
		return new CommandSourceStack(source, Vec3.ZERO, Vec2.ZERO, null, admin ? LevelBasedPermissionSet.OWNER : LevelBasedPermissionSet.GAMEMASTER,
				Component.literal("Console"), server);
	}

	/** What the tab completion gets */
	static Object suggestionSource(MinecraftServer server) {
		SuggestionContext source = mock(SuggestionContext.class);
		when(source.server()).thenReturn(server);
		return source;
	}
}
