package de.manator.mypermissions.forge;

import de.manator.mypermissions.mod.ServerMod;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * MyPermissions for Forge servers. Clients don't need it, and it does nothing there.
 * @author ManatorDE
 */
@Mod("mypermissions")
public class ForgeMod {

	/**
	 * Registers everything. The server itself starts later.
	 */
	public ForgeMod() {
		if (FMLEnvironment.dist.isDedicatedServer()) {
			GamePermissions permissions = new GamePermissions();
			ServerMod mod = new ServerMod(FMLPaths.CONFIGDIR.get().resolve("mypermissions").toFile(), permissions);
			permissions.register(mod);
			Events.register(mod, permissions, new Logins(mod));
		}
	}
}
