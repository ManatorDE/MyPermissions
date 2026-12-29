package de.manator.mypermissions.mod;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.manator.mypermissions.neoforge.GamePermissions;
import de.manator.mypermissions.mod.commands.AdminPermission;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

/**
 * Simulates what is different with other mod loaders
 */
final class TestLoader {

	private TestLoader() {
	}

	/** Runs before Minecraft */
	static void start() {
		TestFml.start();
	}

	static ModPermissions createPermissions() {
		return new GamePermissions();
	}

	static void register(ModPermissions permissions, ServerMod mod) {
		((GamePermissions) permissions).register(mod);
	}

	/** Asks like NeoForge does it */
	static <T> T getPermission(GamePermissions permissions, ServerPlayer player, PermissionNode<T> node) {
		PermissionSetSupplier target = mock(PermissionSetSupplier.class);
		when(target.player()).thenReturn(player);
		return permissions.getPermission(target, node);
	}

	/** What a player without OP has when typing a command */
	static CommandSourceStack source(ServerPlayer player, PlayerId id, MinecraftServer server) {
		ServerLevel level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
		when(player.level()).thenReturn(level);
		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPlayer()).thenReturn(player);
		// Does the same as the mixin
		when(source.permissions()).thenAnswer(call -> AdminPermission.extend(LevelBasedPermissionSet.ALL, id.id()));
		return source;
	}
}
