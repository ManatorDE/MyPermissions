package de.manator.mypermissions.mod;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.manator.mypermissions.fabric.FabricPermissions;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.players.NameAndId;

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

	/** What a player without OP has when typing a command. The player can also be asked directly. */
	static CommandSourceStack source(ServerPlayer player, PlayerId id, MinecraftServer server) {
		ServerLevel level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
		when(level.getServer()).thenReturn(server);
		when(server.getProfilePermissions(any())).thenReturn(LevelBasedPermissionSet.ALL);
		when(player.level()).thenReturn(level);
		when(player.nameAndId()).thenReturn(new NameAndId(id.id(), id.name()));
		when(player.getPermissionContext()).thenReturn(PermissionContext.create(id.id(), PermissionContext.Type.PLAYER, PermissionLevel.ALL));
		when(player.checkPermission(any(Identifier.class))).thenCallRealMethod();
		when(player.checkPermission(any(PermissionNode.class))).thenCallRealMethod();
		when(player.checkPermission(any(PermissionNode.class), any())).thenCallRealMethod();

		CommandSourceStack source = mock(CommandSourceStack.class);
		when(source.getPermissionContext()).thenAnswer(call -> player.getPermissionContext());
		when(source.checkPermission(any(PermissionNode.class))).thenCallRealMethod();
		when(source.checkPermission(any(PermissionNode.class), any())).thenCallRealMethod();
		when(source.checkPermission(any(Identifier.class), any(PermissionLevel.class))).thenCallRealMethod();
		return source;
	}
}
