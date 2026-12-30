package de.manator.mypermissions.mod;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Who can use the commands of MyPermissions in the mods for Minecraft 1.21. If the permission isn't set, everybody who can
 * give OP can use them. Asking for the level instead is different in every version of Minecraft.
 * <p>
 * With /execute as, a command block or another player can run commands as any player. Minecraft only keeps the
 * level of the real one then, but not the player. So the permission of a player only counts for what the player types.
 * @author ManatorDE
 */
public final class AdminCheck {

	/** Found by its type, because the name depends on the mod loader */
	private static final Field SOURCE = findField(CommandSourceStack.class, CommandSource.class);

	private AdminCheck() {
	}

	/**
	 * Creates the check for the commands
	 * @param permissions The permissions from MyPermissions
	 * @param dispatcher All commands of the server
	 * @return The check
	 */
	public static Predicate<CommandSourceStack> create(ModPermissions permissions, CommandDispatcher<CommandSourceStack> dispatcher) {
		return source -> {
			Map<String, Boolean> found = isPlayer(source) ? permissions.find(source) : null;
			return permissions.get(found, ModPermissions.ADMIN_NAME).orElseGet(() -> {
				CommandNode<CommandSourceStack> op = dispatcher.getRoot().getChild("op");
				return op != null && op.canUse(source);
			});
		};
	}

	/**
	 * Checks if a command comes from the player that it runs as
	 * @param stack Who the command runs as
	 * @return False if it isn't a player or somebody else uses /execute as
	 */
	private static boolean isPlayer(CommandSourceStack stack) {
		ServerPlayer player = stack.getPlayer();
		if (player == null || SOURCE == null) {
			return false;
		}
		Object source = read(SOURCE, stack);
		if (source == null || source == player) { // A player is the source itself before Minecraft 1.21.2
			return source == player;
		}
		// Since then, the source is an object that belongs to the player
		Field owner = findField(source.getClass(), ServerPlayer.class);
		return owner != null && read(owner, source) == player;
	}

	private static Field findField(Class<?> type, Class<?> content) {
		Field found = Arrays.stream(type.getDeclaredFields()).filter(field -> field.getType() == content).findAny().orElse(null);
		return found != null && found.trySetAccessible() ? found : null;
	}

	private static Object read(Field field, Object object) {
		try {
			return field.get(object);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e); // It was made accessible
		}
	}
}
