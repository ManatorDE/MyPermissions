package de.manator.mypermissions.forge;

import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.ServerMod;
import de.manator.mypermissions.mod.commands.AdminPermission;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;

/**
 * What is different since Minecraft 1.21.11
 * @author ManatorDE
 */
public class GamePermissions extends ForgePermissions {

	private static final Identifier ID = Identifier.fromNamespaceAndPath("mypermissions", "permissions");

	@Override
	public void register(ServerMod mod) {
		super.register(mod);
		AdminPermission.register(this);
	}

	@Override
	public Identifier getIdentifier() {
		return ID;
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return AdminPermission.check();
	}
}
