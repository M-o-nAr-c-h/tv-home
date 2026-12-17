package com.home.tvlauncher;

import java.util.HashSet;
import java.util.Set;

/**
 * Failures that are handled but worth knowing about: each place logs a warning the first time only, so a
 * failure that repeats every few seconds can't fill the TV's log. Expected failures during clean-up
 * (unregistering, closing) stay quiet where they are caught.
 */
final class Oops {
    private Oops() { }

    /** At most this many places are remembered; later ones are not logged. */
    static final int MAX_PLACES = 64;
    private static final Set<String> SEEN = new HashSet<>();

    /** True the first time {@code where} is given, false after that and once {@link #MAX_PLACES} are known (pure, tested). */
    static boolean first(Set<String> seen, String where) {
        synchronized (seen) {
            if (seen.contains(where) || seen.size() >= MAX_PLACES) return false;
            seen.add(where);
            return true;
        }
    }

    /** Logs {@code t} as a warning the first time {@code where} fails. */
    static void once(String where, Throwable t) {
        if (first(SEEN, where)) android.util.Log.w("TVHome", where + " failed (logged once)", t);
    }
}
