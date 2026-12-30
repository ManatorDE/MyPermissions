package de.manator.mypermissions.forge;

import java.util.function.Predicate;

import com.mojang.brigadier.CommandDispatcher;

import de.manator.mypermissions.mod.AdminCheck;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;

/**
 * What is different in Minecraft before 1.21.11
 * @author ManatorDE
 */
public class GamePermissions extends ForgePermissions {

	private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mypermissions", "permissions");

	@Override
	public ResourceLocation getIdentifier() {
		return ID;
	}

	@Override
	protected Predicate<CommandSourceStack> isAdmin(CommandDispatcher<CommandSourceStack> dispatcher) {
		return AdminCheck.create(this, dispatcher);
	}
}
