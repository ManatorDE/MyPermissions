package de.manator.mypermissions.players;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import de.manator.mypermissions.Main;

/**
 * A class used to asynchronously reload all player data
 * 
 * @author ManatorDE
 */
public class PlayerUpdater implements Runnable {

    /**
     * A reference to the Main object of MyPermissions
     */
    private final Main main;

    /**
     * The constructor of PlayerUpdater
     * 
     * @param main A reference to the Main object of MyPermissions
     */
    public PlayerUpdater(Main main) {
        this.main = main;
    }

    /**
     * The run method of runnable. Used to update all players permissions
     */
    @Override
    public void run() {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(main, this);
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            main.reloadPlayer(p);
        }
        main.updateOfflineOps();
    }

}
