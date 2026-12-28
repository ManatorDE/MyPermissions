package de.manator.mypermissions.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/**
 * Runs tasks with the schedulers of Folia on a simulated server
 */
class FoliaSchedulerTest {

	private final AtomicInteger runs = new AtomicInteger();
	private ServerMock server;
	private PlayerMock player;
	private Scheduler scheduler;

	@BeforeEach
	void start() {
		server = MockBukkit.mock();
		player = server.addPlayer();
		scheduler = new FoliaScheduler(MockBukkit.createMockPlugin());
	}

	@AfterEach
	void stop() {
		MockBukkit.unmock();
	}

	private void assertRunsAfter(int ticks, int expected) {
		server.getScheduler().performTicks(ticks);
		assertEquals(expected, runs.get());
	}

	@Test
	void runsTasksInTheNextTick() {
		assertTrue(scheduler.hasRegions());
		scheduler.run(runs::incrementAndGet);
		scheduler.run(player, runs::incrementAndGet);
		assertEquals(0, runs.get());

		assertRunsAfter(2, 2);
	}

	@Test
	void runsTasksLater() {
		scheduler.runLater(runs::incrementAndGet, 10);
		scheduler.runLater(player, runs::incrementAndGet, 10);

		assertRunsAfter(5, 0);
		assertRunsAfter(10, 2);
	}

	@Test
	void repeatsTasks() {
		scheduler.runTimer(runs::incrementAndGet, 5);

		server.getScheduler().performTicks(21);
		assertTrue(runs.get() >= 4, "it only ran " + runs + " times");
	}

	@Test
	void runsTasksInTheBackground() throws InterruptedException {
		CountDownLatch done = new CountDownLatch(1);

		scheduler.runAsync(done::countDown);
		server.getScheduler().performTicks(2);

		assertTrue(done.await(10, TimeUnit.SECONDS));
	}

	@Test
	void runsAtOnceOnTheThreadOfThePlayer() {
		assertTrue(scheduler.owns(player));
		scheduler.execute(player, runs::incrementAndGet);

		assertEquals(1, runs.get());
	}
}
