package de.manator.mypermissions.scheduler;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * The scheduler for Spigot and Paper, where one main thread does everything
 * @param plugin The plugin that owns the tasks
 * @author ManatorDE
 */
public record MainThreadScheduler(Plugin plugin) implements Scheduler {

	@Override
	public boolean hasRegions() {
		return false;
	}

	@Override
	public void run(Runnable task) {
		Bukkit.getScheduler().runTask(plugin, task);
	}

	@Override
	public void runLater(Runnable task, long ticks) {
		Bukkit.getScheduler().runTaskLater(plugin, task, ticks);
	}

	@Override
	public void runTimer(Runnable task, long ticks) {
		Bukkit.getScheduler().runTaskTimer(plugin, task, ticks, ticks);
	}

	@Override
	public void runAsync(Runnable task) {
		Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
	}

	@Override
	public void run(Player player, Runnable task) {
		run(task);
	}

	@Override
	public Task runLater(Player player, Runnable task, long ticks) {
		return Bukkit.getScheduler().runTaskLater(plugin, task, ticks)::cancel;
	}

	@Override
	public boolean owns(Player player) {
		return Bukkit.isPrimaryThread();
	}
}
