package de.manator.mypermissions.fabric.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import de.manator.mypermissions.fabric.FabricMod;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;

/**
 * Shows prefix, name color and suffix in the chat. The team alone knows neither the color nor the spaces.
 * @author ManatorDE
 */
@Mixin(Player.class)
abstract class PlayerMixin {

	@ModifyExpressionValue(method = "getDisplayName", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"))
	private MutableComponent mypermissions$name(MutableComponent original) {
		Component name = FabricMod.getDisplayName(((Player) (Object) this).getUUID());
		return name == null ? original : name.copy();
	}
}
