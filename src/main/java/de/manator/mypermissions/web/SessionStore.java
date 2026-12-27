package de.manator.mypermissions.web;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the sessions of all users logged in to the web interface. Only this class
 * decides if a session is valid, the browser just holds a random id.
 */
class SessionStore {

    /**
     * The lifetime of a session in seconds
     */
    static final int LIFETIME_SECONDS = 1800;

    private final SecureRandom random = new SecureRandom();

    /**
     * All session ids with their expiry time in milliseconds
     */
    private final Map<String, Long> sessions = new ConcurrentHashMap<>();

    /**
     * Creates a new session
     * @return The random id of the session
     */
    String create() {
        long now = System.currentTimeMillis();
        sessions.values().removeIf(expiry -> expiry <= now);

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(id, now + LIFETIME_SECONDS * 1000L);
        return id;
    }

    /**
     * Checks if a session exists and has not expired
     * @param id The session id sent by the browser
     * @return True if the session is valid
     */
    boolean isValid(String id) {
        if (id == null) {
            return false;
        }
        Long expiry = sessions.get(id);
        return expiry != null && expiry > System.currentTimeMillis();
    }
}
