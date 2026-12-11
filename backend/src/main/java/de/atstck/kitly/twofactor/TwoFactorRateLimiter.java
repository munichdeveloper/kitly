package de.atstck.kitly.twofactor;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Begrenzt Fehlversuche je Nutzer: 5 in 15 Minuten (im Speicher der Instanz). */
@Component
public class TwoFactorRateLimiter {

    static final int MAX_FAILURES = 5;
    static final long WINDOW_MILLIS = 15 * 60 * 1000L;

    private final Map<UUID, Deque<Long>> failures = new ConcurrentHashMap<>();
    private Clock clock = Clock.systemUTC();

    void setClock(Clock clock) {
        this.clock = clock;
    }

    public void check(UUID userId) {
        Deque<Long> d = failures.get(userId);
        if (d == null) {
            return;
        }
        synchronized (d) {
            long now = clock.millis();
            while (!d.isEmpty() && d.peekFirst() <= now - WINDOW_MILLIS) {
                d.pollFirst();
            }
            if (d.size() >= MAX_FAILURES) {
                long retryMillis = d.peekFirst() + WINDOW_MILLIS - now;
                throw new TooManyTwoFactorAttemptsException(Math.max(1, (retryMillis + 999) / 1000));
            }
        }
    }

    public void recordFailure(UUID userId) {
        Deque<Long> d = failures.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (d) {
            d.addLast(clock.millis());
        }
    }

    public void reset(UUID userId) {
        failures.remove(userId);
    }
}
