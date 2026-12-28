package de.manator.mypermissions.commands;

import java.io.File;
import java.io.IOException;

import org.bukkit.Bukkit;

import com.earth2me.essentials.Essentials;

import de.manator.mypermissions.MyPermissions;

/**
 * The mp command with the settings for EssentialsX, which only exists for Bukkit
 * @author ManatorDE
 */
public class BukkitMP extends MP {

	/**
	 * The constructor of BukkitMP
	 * @param core The groups, players and settings
	 */
	public BukkitMP(MyPermissions core) {
		super(core);
		add("enableEssentialsFix", "Turns the display name of EssentialsX off", in -> setEssentialsFix(in, true));
		add("disableEssentialsFix", "Turns the display name of EssentialsX on again", in -> setEssentialsFix(in, false));
	}

	private void setEssentialsFix(Input in, boolean enabled) {
		core.getConfigFile().setEssentialsDisplayNameDisabled(enabled);
		toggleFix(enabled);
		CMD.success(in.sender(), "Essentials fix was " + (enabled ? "enabled" : "disabled") + "!");
	}

	/**
	 * A method used to toggle the essentials fix
	 * @param toggle boolean that determines if the fix should be activated or not
	 */
	private void toggleFix(boolean toggle) {
		Essentials ess = (Essentials) Bukkit.getPluginManager().getPlugin("Essentials");
		if (ess != null) {
			if(ess.isEnabled()) {
				ess.getConfig().set("change-displayname", !toggle);
				try {
					ess.getConfig().save(new File(ess.getDataFolder() + "/config.yml"));
				} catch (IOException e) {
					e.printStackTrace();
				}
				ess.reloadConfig();
			}
		}
	}
}
