package de.manator.mypermissions.fabric;

import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;

import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * The commands of all versions of Minecraft 1.21
 * @author ManatorDE
 */
class GameCommands {

	/**
	 * Creates an argument that takes the whole rest of a command
	 * @param name The name of the argument
	 * @param suggest Adds the tab completion
	 * @return The argument
	 */
	static RequiredArgumentBuilder<CommandSourceStack, String> argument(String name, UnaryOperator<SuggestionsBuilder> suggest) {
		return Commands.argument(name, StringArgumentType.greedyString()).suggests((context, builder) -> suggest.apply(builder).buildFuture());
	}

	/**
	 * Gets who can use the commands of MyPermissions. If the permission isn't set, everybody who can give OP
	 * can use them. Asking for the level instead is different in Minecraft 1.21.11.
	 * @param dispatcher All commands of the server
	 * @param permissions The permissions of the players
	 * @return The check
	 */
	static Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher, ModPermissions permissions) {
		return source -> {
			TriState result = permissions.get(permissions.find(source), ModPermissions.ADMIN_NAME);
			return result.orElseGet(() -> {
				CommandNode<CommandSourceStack> op = dispatcher.getRoot().getChild("op");
				return op != null && op.canUse(source);
			});
		};
	}
}
