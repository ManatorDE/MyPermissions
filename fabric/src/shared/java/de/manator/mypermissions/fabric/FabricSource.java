package de.manator.mypermissions.fabric;

import de.manator.mypermissions.platform.CommandSource;
import net.minecraft.commands.CommandSourceStack;

/**
 * Somebody who types a command on a Fabric server
 * @param source The player, the console, a command block or RCON
 */
record FabricSource(CommandSourceStack source) implements CommandSource {

	@Override
	public boolean isPlayer() {
		return source.isPlayer();
	}

	@Override
	public void sendMessage(String message) {
		source.sendSystemMessage(Texts.parse(message));
	}
}
