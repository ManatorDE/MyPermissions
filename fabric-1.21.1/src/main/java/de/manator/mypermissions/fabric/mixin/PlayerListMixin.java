package de.manator.mypermissions.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.authlib.GameProfile;

import de.manator.mypermissions.fabric.FabricMod;
import net.minecraft.server.players.PlayerList;

/**
 * Notices manually given OP, because it has to stay if no group of the player has OP
 * @author ManatorDE
 */
@Mixin(PlayerList.class)
abstract class PlayerListMixin {

	@Inject(method = "op(Lcom/mojang/authlib/GameProfile;)V", at = @At("TAIL"))
	private void mypermissions$op(GameProfile player, CallbackInfo info) {
		FabricMod.opChanged(player.getId(), player.getName(), true);
	}

	@Inject(method = "deop(Lcom/mojang/authlib/GameProfile;)V", at = @At("TAIL"))
	private void mypermissions$deop(GameProfile player, CallbackInfo info) {
		FabricMod.opChanged(player.getId(), player.getName(), false);
	}
}
