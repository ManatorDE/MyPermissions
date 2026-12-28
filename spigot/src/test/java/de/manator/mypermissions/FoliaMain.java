package de.manator.mypermissions;

import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.entity.Player;

import de.manator.mypermissions.scheduler.FoliaScheduler;
import de.manator.mypermissions.scheduler.Scheduler;

/**
 * The plugin as it behaves on Folia. The simulated server also has the schedulers of Folia, but it runs
 * everything on one thread.
 */
public class FoliaMain extends Main {

	@Override
	protected Scheduler createScheduler() {
		return new FoliaScheduler(this) {
			/** The simulated server can't cancel such tasks */
			@Override
			public Task runLater(Player player, Runnable task, long ticks) {
				AtomicBoolean cancelled = new AtomicBoolean();
				super.runLater(player, () -> {
					if (!cancelled.get()) {
						task.run();
					}
				}, ticks);
				return () -> cancelled.set(true);
			}
		};
	}
}
