package de.manator.mypermissions.web;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * Keeps the sessions of all users logged in to the web interface. Only this class
 * decides if a session is valid, the browser just holds a random id.
 */
class SessionStore {

    /**
     * How long a session stays valid after its last use, in seconds
     */
    static final int LIFETIME_SECONDS = 1800;

    private record Session(long expiry, AtomicReference<Notice> notice) {
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    /**
     * The constructor of the SessionStore
     * @param clock Gets the current time in milliseconds
     */
    SessionStore(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Creates a new session
     * @return The random id of the session
     */
    String create() {
        long now = clock.getAsLong();
        sessions.values().removeIf(session -> session.expiry() <= now);

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(id, new Session(now + LIFETIME_SECONDS * 1000L, new AtomicReference<>()));
        return id;
    }

    /**
     * Checks if a session exists and has not expired. A valid session is extended.
     * @param id The session id sent by the browser
     * @return True if the session is valid
     */
    boolean use(String id) {
        if (id == null) {
            return false;
        }
        long now = clock.getAsLong();
        return sessions.computeIfPresent(id, (key, session) -> session.expiry() <= now ? null
                : new Session(now + LIFETIME_SECONDS * 1000L, session.notice())) != null;
    }

    /**
     * Ends a session
     */
    void remove(String id) {
        sessions.remove(id);
    }

    /**
     * Keeps a notice for the next page of a session
     */
    void setNotice(String id, Notice notice) {
        Session session = sessions.get(id);
        if (session != null) {
            session.notice().set(notice);
        }
    }

    /**
     * Gets the notice for the next page and forgets it
     * @return The notice or null
     */
    Notice takeNotice(String id) {
        Session session = id == null ? null : sessions.get(id);
        return session == null ? null : session.notice().getAndSet(null);
    }
}
