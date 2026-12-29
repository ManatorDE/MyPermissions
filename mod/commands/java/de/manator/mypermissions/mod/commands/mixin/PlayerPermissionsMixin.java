package de.manator.mypermissions.mod.commands.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import de.manator.mypermissions.mod.commands.AdminPermission;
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
		info.setReturnValue(AdminPermission.extend(info.getReturnValue(), ((ServerPlayer) (Object) this).getUUID()));
	}
}
