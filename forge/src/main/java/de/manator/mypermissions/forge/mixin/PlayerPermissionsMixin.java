package de.manator.mypermissions.forge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import de.manator.mypermissions.forge.GamePermissions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;

/**
 * Tells the commands if a player can use MyPermissions
 * @author ManatorDE
 */
@Mixin(ServerPlayer.class)
abstract class PlayerPermissionsMixin {

	@Inject(method = "permissions", at = @At("RETURN"), cancellable = true)
	private void mypermissions$permissions(CallbackInfoReturnable<PermissionSet> info) {
		info.setReturnValue(GamePermissions.extend(info.getReturnValue(), ((ServerPlayer) (Object) this).getUUID()));
	}
}
