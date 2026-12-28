package com.classroombooking.web.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Tracks failed form logins for a normalized username and remote address. */
public final class LoginAttemptThrottle {
    private final int maxFailures;
    private final Duration failureWindow;
    private final Duration blockDuration;
    private final int maxTrackedKeys;
    private final Clock clock;
    private final Map<Key, AttemptState> attempts = new LinkedHashMap<>(16, 0.75f, true);

    public LoginAttemptThrottle(int maxFailures, Duration failureWindow, Duration blockDuration,
                                int maxTrackedKeys, Clock clock) {
        if (maxFailures < 1 || maxTrackedKeys < 1) {
            throw new IllegalArgumentException("Login throttling limits must be positive.");
        }
        this.maxFailures = maxFailures;
        this.failureWindow = requirePositive(failureWindow, "failureWindow");
        this.blockDuration = requirePositive(blockDuration, "blockDuration");
        this.maxTrackedKeys = maxTrackedKeys;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public synchronized boolean isBlocked(String username, String remoteAddress) {
        Instant now = clock.instant();
        removeExpired(now);
        AttemptState state = attempts.get(key(username, remoteAddress));
        return state != null && state.blockedUntil() != null && now.isBefore(state.blockedUntil());
    }

    public synchronized void recordFailure(String username, String remoteAddress) {
        Instant now = clock.instant();
        removeExpired(now);
        Key key = key(username, remoteAddress);
        AttemptState current = attempts.get(key);
        if (current != null && current.blockedUntil() != null && now.isBefore(current.blockedUntil())) {
            return;
        }

        int failures = current == null || !now.isBefore(current.windowStartedAt().plus(failureWindow))
                ? 1 : current.failures() + 1;
        Instant windowStartedAt = failures == 1 ? now : current.windowStartedAt();
        Instant blockedUntil = failures >= maxFailures ? now.plus(blockDuration) : null;
        attempts.put(key, new AttemptState(failures, windowStartedAt, blockedUntil));
        trimToCapacity();
    }

    public synchronized void clear(String username, String remoteAddress) {
        attempts.remove(key(username, remoteAddress));
    }

    private synchronized void removeExpired(Instant now) {
        Iterator<AttemptState> states = attempts.values().iterator();
        while (states.hasNext()) {
            AttemptState state = states.next();
            Instant expiresAt = state.blockedUntil() == null
                    ? state.windowStartedAt().plus(failureWindow) : state.blockedUntil();
            if (!now.isBefore(expiresAt)) states.remove();
        }
    }

    private synchronized void trimToCapacity() {
        Iterator<Key> keys = attempts.keySet().iterator();
        while (attempts.size() > maxTrackedKeys && keys.hasNext()) {
            keys.next();
            keys.remove();
        }
    }

    private static Key key(String username, String remoteAddress) {
        String normalizedUsername = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        String address = remoteAddress == null ? "" : remoteAddress.trim();
        return new Key(normalizedUsername, address);
    }

    private static Duration requirePositive(Duration duration, String name) {
        Objects.requireNonNull(duration, name);
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive.");
        }
        return duration;
    }

    private record Key(String username, String remoteAddress) {}
    private record AttemptState(int failures, Instant windowStartedAt, Instant blockedUntil) {}
}
