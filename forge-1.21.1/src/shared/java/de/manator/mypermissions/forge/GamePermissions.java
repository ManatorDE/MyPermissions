package de.manator.mypermissions.forge;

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
}
