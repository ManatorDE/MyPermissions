package de.manator.mypermissions.fabric.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import de.manator.mypermissions.fabric.FabricMod;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;

/**
 * Notices manually given OP, because it has to stay if no group of the player has OP
 * @author ManatorDE
 */
@Mixin(PlayerList.class)
abstract class PlayerListMixin {

	@Inject(method = "op(Lnet/minecraft/server/players/NameAndId;Ljava/util/Optional;Ljava/util/Optional;)V", at = @At("TAIL"))
	private void mypermissions$op(NameAndId player, Optional<LevelBasedPermissionSet> permissions, Optional<Boolean> bypass, CallbackInfo info) {
		FabricMod.opChanged(player.id(), player.name(), true);
	}

	@Inject(method = "deop(Lnet/minecraft/server/players/NameAndId;)V", at = @At("TAIL"))
	private void mypermissions$deop(NameAndId player, CallbackInfo info) {
		FabricMod.opChanged(player.id(), player.name(), false);
	}
}
