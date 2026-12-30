package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SessionStoreTest {

	private long now;
	private final SessionStore sessions = new SessionStore(() -> now);

	@Test
	void onlyKnowsItsOwnSessions() {
		String id = sessions.create();

		assertTrue(sessions.use(id));
		assertFalse(sessions.use(null));
		assertFalse(sessions.use(""));
		assertFalse(sessions.use("true"));
		assertFalse(new SessionStore(() -> now).use(id));
	}

	@Test
	void createsLongRandomIds() {
		String id = sessions.create();

		assertTrue(id.length() >= 43);
		assertNotEquals(id, sessions.create());
	}

	@Test
	void endsAfterTheLastUse() {
		String id = sessions.create();
		long lifetime = SessionStore.LIFETIME_SECONDS * 1000L;

		now += lifetime - 1;
		assertTrue(sessions.use(id));
		now += lifetime - 1;
		assertTrue(sessions.use(id));
		now += lifetime;
		assertFalse(sessions.use(id));
	}

	@Test
	void keepsANoticeForOnePage() {
		String id = sessions.create();
		sessions.setNotice(id, Notice.success("Saved"));
		assertTrue(sessions.use(id));

		assertEquals("Saved", sessions.takeNotice(id).text());
		assertNull(sessions.takeNotice(id));
	}
}
