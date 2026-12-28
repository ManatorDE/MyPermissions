package de.manator.mypermissions.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import de.manator.mypermissions.fabric.FabricMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Shows prefix, name color and suffix in the player list. Names from other mods have priority.
 * @author ManatorDE
 */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {

	@ModifyReturnValue(method = "getTabListDisplayName", at = @At("RETURN"))
	private Component mypermissions$name(Component original) {
		return original != null ? original : FabricMod.getDisplayName(((ServerPlayer) (Object) this).getUUID());
	}
}
