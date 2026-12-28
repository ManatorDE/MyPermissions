package de.manator.mypermissions.fabric;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The part of {@link TestGame} that is the same in all versions of Minecraft 1.21
 */
class TestCommands {

	/** The command that decides who can use MyPermissions without the permission */
	static void prepareCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("op").requires(source -> source.hasPermission(3)));
	}

	static void preparePlayer(ServerPlayer player, PlayerId id, MinecraftServer server) {
		CommandSourceStack source = source(player);
		when(player.createCommandSourceStack()).thenReturn(source);
	}

	static CommandSourceStack console(CommandSource source, MinecraftServer server, boolean admin) {
		return new CommandSourceStack(source, Vec3.ZERO, Vec2.ZERO, null, admin ? 4 : 2, "Console", Component.literal("Console"), server, null);
	}

	/** What a player without OP has when typing a command */
	static CommandSourceStack source(ServerPlayer player) {
		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPlayer()).thenReturn(player);
		return source;
	}

	/** What the tab completion gets */
	static Object suggestionSource(MinecraftServer server) {
		return mock(CommandSourceStack.class);
	}
}
