package de.manator.mypermissions.mod;

import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Optional;

import org.mockito.stubbing.Answer;

import de.manator.mypermissions.forge.GamePermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLLoader;

/**
 * Simulates what is different with other mod loaders
 */
final class TestLoader {

	private TestLoader() {
	}

	/** Runs before Minecraft, which asks for the list of mods and where they are. The launcher usually sets both. */
	static void start() {
		set("loadingModList", RETURNS_DEFAULTS);
		set("moduleLayerManager", call -> Optional.of(ModuleLayer.boot()));
	}

	private static void set(String name, Answer<?> answer) {
		try {
			Field field = FMLLoader.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(null, mock(field.getType(), answer));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static ModPermissions createPermissions() {
		return new GamePermissions();
	}

	static void register(ModPermissions permissions, ServerMod mod) {
		((GamePermissions) permissions).register(mod);
	}

	/** What a player without OP has when typing a command */
	static CommandSourceStack source(ServerPlayer player, PlayerId id, MinecraftServer server) {
		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPlayer()).thenReturn(player);
		return source;
	}
}
