package de.manator.mypermissions.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

/**
 * The scheduler for Folia. It uses classes that Spigot doesn't have, so nothing else may use this
 * class before it is clear that the server is Folia.
 * @author ManatorDE
 */
public class FoliaScheduler implements Scheduler {

	/**
	 * The plugin that owns the tasks
	 */
	private final Plugin plugin;

	/**
	 * The constructor of FoliaScheduler
	 * @param plugin The plugin that owns the tasks
	 */
	public FoliaScheduler(Plugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public boolean hasRegions() {
		return true;
	}

	@Override
	public void run(Runnable task) {
		Bukkit.getGlobalRegionScheduler().run(plugin, scheduled -> task.run());
	}

	@Override
	public void runLater(Runnable task, long ticks) {
		Bukkit.getGlobalRegionScheduler().runDelayed(plugin, scheduled -> task.run(), ticks);
	}

	@Override
	public void runTimer(Runnable task, long ticks) {
		Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, scheduled -> task.run(), ticks, ticks);
	}

	@Override
	public void runAsync(Runnable task) {
		Bukkit.getAsyncScheduler().runNow(plugin, scheduled -> task.run());
	}

	@Override
	public void run(Player player, Runnable task) {
		player.getScheduler().run(plugin, scheduled -> task.run(), null);
	}

	@Override
	public Task runLater(Player player, Runnable task, long ticks) {
		ScheduledTask scheduled = player.getScheduler().runDelayed(plugin, running -> task.run(), null, ticks);
		return () -> {
			if (scheduled != null) { // The player could already be gone
				scheduled.cancel();
			}
		};
	}

	@Override
	public boolean owns(Player player) {
		return Bukkit.isOwnedByCurrentRegion(player);
	}
}
