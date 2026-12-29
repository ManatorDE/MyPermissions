package de.manator.mypermissions.mod;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.manator.mypermissions.fabric.FabricPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Simulates what is different with other mod loaders
 */
final class TestLoader {

	private TestLoader() {
	}

	/** Runs before Minecraft */
	static void start() {
		// Nothing is missing
	}

	static ModPermissions createPermissions() {
		return new FabricPermissions();
	}

	static void register(ModPermissions permissions, ServerMod mod) {
		((FabricPermissions) permissions).register(mod);
	}

	/** What a player without OP has when typing a command */
	static CommandSourceStack source(ServerPlayer player, PlayerId id, MinecraftServer server) {
		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPlayer()).thenReturn(player);
		return source;
	}
}
