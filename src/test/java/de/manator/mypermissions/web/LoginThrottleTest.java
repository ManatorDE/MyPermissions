package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LoginThrottleTest {

	private long now;
	private final LoginThrottle throttle = new LoginThrottle(() -> now);

	private void useAllAttempts() {
		for (int i = 0; i < LoginThrottle.ATTEMPTS; i++) {
			assertTrue(throttle.tryLogin("a"));
		}
	}

	@Test
	void blocksOnlyTheAddressWithTooManyAttempts() {
		useAllAttempts();

		assertFalse(throttle.tryLogin("a"));
		assertTrue(throttle.tryLogin("b"));
	}

	@Test
	void allowsNewAttemptsAfterTheWait() {
		useAllAttempts();
		now += LoginThrottle.WAIT_MILLIS - 1;
		assertFalse(throttle.tryLogin("a"));

		now++;

		assertTrue(throttle.tryLogin("a"));
	}

	@Test
	void forgetsAttemptsAfterTheRightPassword() {
		useAllAttempts();

		throttle.reset("a");

		assertTrue(throttle.tryLogin("a"));
	}
}
