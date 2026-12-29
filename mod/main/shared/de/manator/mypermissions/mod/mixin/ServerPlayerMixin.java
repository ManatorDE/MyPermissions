package de.manator.mypermissions.mod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Shows prefix, name color and suffix in the player list. Names from other mods have priority.
 * @author ManatorDE
 */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {

	@Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true)
	private void mypermissions$name(CallbackInfoReturnable<Component> info) {
		if (info.getReturnValue() == null) {
			info.setReturnValue(ServerMod.getDisplayName(((ServerPlayer) (Object) this).getUUID()));
		}
	}
}
