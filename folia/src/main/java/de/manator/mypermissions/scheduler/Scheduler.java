package de.manator.mypermissions.scheduler;

import org.bukkit.entity.Player;

/**
 * Runs tasks on the right thread. Most servers have one main thread for everything. Folia has none:
 * there, every region of a world has its own thread, and only that one may touch the players in it.
 * @author ManatorDE
 */
public interface Scheduler {

	/**
	 * A task that hasn't run yet
	 */
	@FunctionalInterface
	interface Task {
		/** Makes sure that the task doesn't run anymore */
		void cancel();
	}

	/**
	 * Checks if every region has its own thread
	 * @return True on Folia
	 */
	boolean hasRegions();

	/**
	 * Runs something in the next tick on the main thread, or on Folia the thread for everything that
	 * belongs to no region. Can be called from any thread.
	 * @param task The task. It must not touch players directly, see {@link #run(Player, Runnable)}.
	 */
	void run(Runnable task);

	/**
	 * Runs something later on the same thread as {@link #run(Runnable)}
	 * @param task The task
	 * @param ticks How many ticks to wait
	 */
	void runLater(Runnable task, long ticks);

	/**
	 * Runs something again and again on the same thread as {@link #run(Runnable)}
	 * @param task The task
	 * @param ticks How many ticks to wait before every run
	 */
	void runTimer(Runnable task, long ticks);

	/**
	 * Runs something without blocking the server
	 * @param task The task
	 */
	void runAsync(Runnable task);

	/**
	 * Runs something in the next tick on the thread that may touch a player
	 * @param player The player. On Folia, the task is dropped if the player leaves before.
	 * @param task The task
	 */
	void run(Player player, Runnable task);

	/**
	 * Runs something later on the thread that may touch a player
	 * @param player The player. On Folia, the task is dropped if the player leaves before.
	 * @param task The task
	 * @param ticks How many ticks to wait
	 * @return The waiting task
	 */
	Task runLater(Player player, Runnable task, long ticks);

	/**
	 * Checks if the current thread may touch a player
	 * @param player The player
	 * @return True if it may
	 */
	boolean owns(Player player);

	/**
	 * Runs something at once if the current thread may touch the player, otherwise in the next tick
	 * @param player The player
	 * @param task The task
	 */
	default void execute(Player player, Runnable task) {
		if (owns(player)) {
			task.run();
		} else {
			run(player, task);
		}
	}
}
