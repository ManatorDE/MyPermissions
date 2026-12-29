package de.manator.mypermissions.mod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Team;

/**
 * Shows prefix, name color and suffix in the chat. The team alone knows neither the color nor the spaces.
 * @author ManatorDE
 */
@Mixin(Player.class)
abstract class PlayerMixin {

	private static final String FORMAT = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;";

	private Component mypermissions$getName() {
		return ServerMod.getDisplayName(((Player) (Object) this).getUUID());
	}

	/** The name already has everything that the team would add */
	@ModifyArg(method = "getDisplayName", index = 0, at = @At(value = "INVOKE", target = FORMAT))
	private Team mypermissions$team(Team original) {
		return mypermissions$getName() == null ? original : null;
	}

	@ModifyArg(method = "getDisplayName", index = 1, at = @At(value = "INVOKE", target = FORMAT))
	private Component mypermissions$name(Component original) {
		Component name = mypermissions$getName();
		return name == null ? original : name;
	}
}
