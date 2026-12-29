package com.classroombooking.web.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginAttemptThrottleTest {
    @Test
    void blocksAtThresholdAndAutomaticallyRecoversAfterCooldown() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
        LoginAttemptThrottle throttle = new LoginAttemptThrottle(2, Duration.ofMinutes(15), Duration.ofMinutes(5),
                100, clock);

        throttle.recordFailure(" Person@Example.Test ", "192.0.2.1");
        assertFalse(throttle.isBlocked("person@example.test", "192.0.2.1"));
        throttle.recordFailure("person@example.test", "192.0.2.1");
        assertTrue(throttle.isBlocked("PERSON@example.test", "192.0.2.1"));
        assertFalse(throttle.isBlocked("person@example.test", "192.0.2.2"));

        clock.advance(Duration.ofMinutes(5));
        assertFalse(throttle.isBlocked("person@example.test", "192.0.2.1"));
    }

    @Test
    void successfulLoginClearsFailuresAndWindowExpiryStartsOver() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
        LoginAttemptThrottle throttle = new LoginAttemptThrottle(2, Duration.ofMinutes(15), Duration.ofMinutes(5),
                100, clock);

        throttle.recordFailure("person@example.test", "192.0.2.1");
        throttle.clear("person@example.test", "192.0.2.1");
        throttle.recordFailure("person@example.test", "192.0.2.1");
        assertFalse(throttle.isBlocked("person@example.test", "192.0.2.1"));

        clock.advance(Duration.ofMinutes(15));
        throttle.recordFailure("person@example.test", "192.0.2.1");
        assertFalse(throttle.isBlocked("person@example.test", "192.0.2.1"));
    }

    @Test
    void fullCapacityEvictsLeastRecentlyUsedKeyInsteadOfBlockingAllNewLogins() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
        LoginAttemptThrottle throttle = new LoginAttemptThrottle(2, Duration.ofMinutes(15), Duration.ofMinutes(5),
                2, clock);

        throttle.recordFailure("blocked@example.test", "192.0.2.1");
        throttle.recordFailure("blocked@example.test", "192.0.2.1");
        throttle.recordFailure("other@example.test", "192.0.2.2");
        assertTrue(throttle.isBlocked("blocked@example.test", "192.0.2.1"));
        assertTrue(throttle.isBlocked("blocked@example.test", "192.0.2.1")); // Refresh LRU position.
        throttle.recordFailure("untracked@example.test", "192.0.2.3");
        assertTrue(throttle.isBlocked("blocked@example.test", "192.0.2.1"));
        assertFalse(throttle.isBlocked("untracked@example.test", "192.0.2.3"));
        assertFalse(throttle.isBlocked("other@example.test", "192.0.2.2"));

        throttle.recordFailure("third@example.test", "192.0.2.3");
        assertFalse(throttle.isBlocked("third@example.test", "192.0.2.3"));
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
