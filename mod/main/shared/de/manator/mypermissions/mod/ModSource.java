package de.manator.mypermissions.mod;

import de.manator.mypermissions.platform.CommandSource;
import net.minecraft.commands.CommandSourceStack;

/**
 * Somebody who types a command on a server with mods
 * @param source The player, the console, a command block or RCON
 */
record ModSource(CommandSourceStack source) implements CommandSource {

	@Override
	public boolean isPlayer() {
		return source.isPlayer();
	}

	@Override
	public void sendMessage(String message) {
		source.sendSystemMessage(Texts.parse(message));
	}
}
