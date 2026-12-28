package de.manator.mypermissions.velocity;

import com.velocitypowered.api.proxy.Player;

import de.manator.mypermissions.platform.CommandSource;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * Somebody who types a command on the proxy
 * @param source The player or the console
 */
record VelocitySource(com.velocitypowered.api.command.CommandSource source) implements CommandSource {

	@Override
	public boolean isPlayer() {
		return source instanceof Player;
	}

	@Override
	public void sendMessage(String message) {
		source.sendMessage(LegacyComponentSerializer.legacySection().deserialize(message));
	}
}
