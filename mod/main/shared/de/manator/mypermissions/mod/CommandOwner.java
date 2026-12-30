package de.manator.mypermissions.mod;

import java.lang.reflect.Field;
import java.util.Arrays;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Finds out who really typed a command. With /execute as, a command block or another player can run commands
 * as any player. Minecraft only keeps the level of the real one then, but not the player.
 * @author ManatorDE
 */
final class CommandOwner {

	/** Found by its type, because the name depends on the mod loader */
	private static final Field SOURCE = findField(CommandSourceStack.class, CommandSource.class);

	private CommandOwner() {
	}

	/**
	 * Checks if a command comes from the player that it runs as
	 * @param stack Who the command runs as
	 * @return False if it isn't a player or somebody else uses /execute as
	 */
	static boolean isPlayer(CommandSourceStack stack) {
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
