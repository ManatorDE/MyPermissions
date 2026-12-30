package de.manator.mypermissions.mod.commands;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import com.mojang.serialization.MapCodec;

import de.manator.mypermissions.mod.ModPermissions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;

/**
 * Who can use the commands of MyPermissions. Since Minecraft 26.4, commands can't look at the player anymore, only
 * at the permissions that Minecraft knows. So the players tell there if they can use MyPermissions. Forge and
 * NeoForge need this, Fabric has an own check for commands.
 * @author ManatorDE
 */
public final class AdminPermission {

	private static final Permission ALLOWED = Permission.Atom.create(Identifier.fromNamespaceAndPath("mypermissions", "admin"));
	private static final Permission DENIED = Permission.Atom.create(Identifier.fromNamespaceAndPath("mypermissions", "admin/denied"));

	/**
	 * Answers for the mixin. Minecraft creates those itself.
	 */
	private static final AtomicReference<ModPermissions> CURRENT = new AtomicReference<>();

	private AdminPermission() {
	}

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
	private record PlayerPermissions(PermissionSet original, ModPermissions permissions, UUID player) implements PermissionSet {
		@Override
		public boolean hasPermission(Permission permission) {
			boolean allowed = permission.equals(ALLOWED);
			if (allowed || permission.equals(DENIED)) {
				Map<String, Boolean> found = permissions.getOnline(player);
				return permissions.get(found, ModPermissions.ADMIN_NAME).filter(value -> value == allowed).isPresent();
			}
			return original.hasPermission(permission);
		}
	}

	/**
	 * Sets what knows the permissions of the players
	 * @param permissions The permissions from MyPermissions
	 */
	public static void register(ModPermissions permissions) {
		CURRENT.set(permissions);
	}

	/**
	 * Gets the check for the commands
	 * @return The only kind of check that Minecraft accepts since 26.4
	 */
	public static Predicate<CommandSourceStack> check() {
		return new PermissionProviderCheck<>(new AdminCheck());
	}

	/**
	 * Adds the permission of MyPermissions to what Minecraft allows a player
	 * @param original The permissions from OP
	 * @param player The UUID of the player
	 * @return All permissions
	 */
	public static PermissionSet extend(PermissionSet original, UUID player) {
		ModPermissions current = CURRENT.get();
		return current == null ? original : new PlayerPermissions(original, current, player);
	}
}
