package de.manator.mypermissions.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.server.players.StoredUserEntry;

/**
 * Tells who is in the list of operators
 * @author ManatorDE
 */
@Mixin(StoredUserEntry.class)
public interface StoredUserEntryInvoker {

	/**
	 * Gets the player of an entry
	 * @return The profile, null if the entry is broken
	 */
	@Invoker("getUser")
	Object mypermissions$getUser();
}
