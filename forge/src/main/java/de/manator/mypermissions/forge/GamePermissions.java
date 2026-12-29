package de.manator.mypermissions.forge;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.MapCodec;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;

/**
 * What is different since Minecraft 1.21.11. Since 26.4, commands can't look at the player anymore, only at
 * the permissions that Minecraft knows. So the players tell there if they can use MyPermissions.
 * @author ManatorDE
 */
public class GamePermissions extends ForgePermissions {

	private static final Identifier ID = Identifier.fromNamespaceAndPath("mypermissions", "permissions");

	private static final Permission ALLOWED = Permission.Atom.create(Identifier.fromNamespaceAndPath("mypermissions", "admin"));
	private static final Permission DENIED = Permission.Atom.create(Identifier.fromNamespaceAndPath("mypermissions", "admin/denied"));

	/**
	 * Answers for the mixin. Minecraft creates those itself.
	 */
	private static final AtomicReference<GamePermissions> CURRENT = new AtomicReference<>();

	/**
	 * Everybody with the permission, or who can give OP if the permission isn't set
	 */
	private static final class AdminCheck implements PermissionCheck {
		@Override
		public boolean check(PermissionSet source) {
			return source.hasPermission(ALLOWED) || source.hasPermission(Permissions.COMMANDS_ADMIN) && !source.hasPermission(DENIED);
		}

		@Override
		public MapCodec<? extends PermissionCheck> codec() {
			return MapCodec.unit(this);
		}
	}

	/**
	 * What Minecraft allows a player, together with the permission of MyPermissions
	 * @param original The permissions from OP
	 * @param permissions The permissions from MyPermissions
	 * @param player The UUID of the player
	 */
	private record PlayerPermissions(PermissionSet original, GamePermissions permissions, UUID player) implements PermissionSet {
		@Override
		public boolean hasPermission(Permission permission) {
			boolean allowed = permission.equals(ALLOWED);
			if (allowed || permission.equals(DENIED)) {
				Map<String, Boolean> found = permissions.getOnline(player);
				return permissions.get(found, ADMIN_NAME).filter(value -> value == allowed).isPresent();
			}
			return original.hasPermission(permission);
		}
	}

	@Override
	public void register(ServerMod mod) {
		super.register(mod);
		CURRENT.set(this);
	}

	@Override
	public Identifier getIdentifier() {
		return ID;
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return new PermissionProviderCheck<>(new AdminCheck());
	}

	/**
	 * Adds the permission of MyPermissions to what Minecraft allows a player
	 * @param original The permissions from OP
	 * @param player The UUID of the player
	 * @return All permissions
	 */
	public static PermissionSet extend(PermissionSet original, UUID player) {
		GamePermissions current = CURRENT.get();
		return current == null ? original : new PlayerPermissions(original, current, player);
	}
}
