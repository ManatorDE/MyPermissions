package de.manator.mypermissions.web;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Limits how often an address can try to log in, so passwords can't be guessed
 */
class LoginThrottle {

    /**
     * How many attempts are possible within {@link #WAIT_MILLIS}
     */
    static final int ATTEMPTS = 5;

    static final long WAIT_MILLIS = 60_000;

    private record Attempts(int count, long end) {
    }

    private final Map<String, Attempts> attempts = new HashMap<>();
    private final LongSupplier clock;

    LoginThrottle(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Counts an attempt
     *
     * @return False if the address had too many attempts and has to wait
     */
    synchronized boolean tryLogin(String address) {
        long now = clock.getAsLong();
        attempts.values().removeIf(a -> a.end() <= now);
        Attempts old = attempts.getOrDefault(address, new Attempts(0, now + WAIT_MILLIS));
        if (old.count() >= ATTEMPTS) {
            return false;
        }
        attempts.put(address, new Attempts(old.count() + 1, now + WAIT_MILLIS));
        return true;
    }

    /**
     * Forgets the attempts of an address after the right password
     */
    synchronized void reset(String address) {
        attempts.remove(address);
    }
}
