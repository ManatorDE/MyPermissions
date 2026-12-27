package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SessionStoreTest {

	private final SessionStore sessions = new SessionStore();

	@Test
	void onlyKnowsItsOwnSessions() {
		String id = sessions.create();

		assertTrue(sessions.isValid(id));
		assertFalse(sessions.isValid(null));
		assertFalse(sessions.isValid(""));
		assertFalse(sessions.isValid("true"));
		assertFalse(new SessionStore().isValid(id));
	}

	@Test
	void createsLongRandomIds() {
		String id = sessions.create();

		assertTrue(id.length() >= 43);
		assertNotEquals(id, sessions.create());
	}
}
